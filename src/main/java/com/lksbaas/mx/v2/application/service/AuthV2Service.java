package com.lksbaas.mx.v2.application.service;

import com.lksbaas.mx.config.JwtFilter;
import com.lksbaas.mx.config.SeguridadCodigoProperties;
import com.lksbaas.mx.model.security.ControlAccesoUsuario;
import com.lksbaas.mx.model.security.RespuestaCodigoSeguridadDTO;
import com.lksbaas.mx.model.security.RespuestaValidarCodigoDTO;
import com.lksbaas.mx.model.security.SolicitudCodigoSeguridadDTO;
import com.lksbaas.mx.model.security.SolicitudValidarCodigoDTO;
import com.lksbaas.mx.model.security.TipoTransaccionSeguridad;
import com.lksbaas.mx.service.security.ICodigoSeguridadService;
import com.lksbaas.mx.service.security.IControlAccesoService;
import com.lksbaas.mx.service.security.IDominioCorreoService;
import com.lksbaas.mx.util.JwtUtil;
import com.lksbaas.mx.v2.api.dto.CambiarContrasenaRequest;
import com.lksbaas.mx.v2.api.dto.ConfirmarEnrolamientoTotpRequest;
import com.lksbaas.mx.v2.api.dto.EnrolamientoTotpQrResponse;
import com.lksbaas.mx.v2.api.dto.LoginV2Request;
import com.lksbaas.mx.v2.api.dto.LoginV2Response;
import com.lksbaas.mx.v2.api.dto.PerfilUsuarioV2Response;
import com.lksbaas.mx.v2.api.dto.RefreshTokenRequest;
import com.lksbaas.mx.v2.api.dto.VerificarCorreoEnrolamientoRequest;
import com.lksbaas.mx.v2.domain.entity.ChallengeMfaEntity;
import com.lksbaas.mx.v2.domain.entity.ProspectoEntity;
import com.lksbaas.mx.v2.domain.entity.SesionUsuarioEntity;
import com.lksbaas.mx.v2.domain.entity.UsuarioMfaTotpEntity;
import com.lksbaas.mx.v2.domain.exception.ApiV2Exception;
import com.lksbaas.mx.v2.domain.repository.ChallengeMfaJpaRepository;
import com.lksbaas.mx.v2.domain.repository.ProspectoJpaRepository;
import com.lksbaas.mx.v2.domain.repository.SesionUsuarioJpaRepository;
import com.lksbaas.mx.v2.domain.repository.UsuarioMfaTotpJpaRepository;
import com.lksbaas.mx.v2.infrastructure.crypto.AesGcmCryptoService;
import com.lksbaas.mx.v2.infrastructure.crypto.HashUtil;
import com.lksbaas.mx.v2.infrastructure.security.PasswordSecurityService;
import com.lksbaas.mx.v2.infrastructure.security.SessionPrincipalDetails;
import com.lksbaas.mx.v2.infrastructure.security.ValidadorAuthInput;
import com.lksbaas.mx.v2.infrastructure.totp.TotpService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

/**
 * Orquestador de autenticación v2:
 * - Login híbrido (BCrypt + migración transparente desde AES heredado)
 * - Verificación de correo previa antes de enrolar Google Authenticator
 * - Google Authenticator (TOTP) con protección anti-replay
 * - Sesión única por dispositivo/pestaña y rotación real de Refresh Token
 */
@Service
public class AuthV2Service {

    public static final String ESTADO_AUTENTICADO = "AUTENTICADO";
    public static final String ESTADO_REQUIERE_TOTP = "REQUIERE_TOTP";
    public static final String ESTADO_REQUIERE_VERIFICACION_CORREO_ENROLAMIENTO = "REQUIERE_VERIFICACION_CORREO_ENROLAMIENTO";
    public static final String ESTADO_REQUIERE_CAMBIO_CONTRASENA = "REQUIERE_CAMBIO_CONTRASENA";

    public static final String PROPOSITO_ENROLAMIENTO_EMAIL = "ENROLAMIENTO_EMAIL";
    public static final String PROPOSITO_ENROLAMIENTO_TOTP = "ENROLAMIENTO_TOTP";

    public static final String CHALLENGE_PENDIENTE = "PENDIENTE";
    public static final String CHALLENGE_VERIFICADO = "VERIFICADO";
    public static final String CHALLENGE_EXPIRADO = "EXPIRADO";
    public static final String CHALLENGE_BLOQUEADO = "BLOQUEADO";

    public static final String SESION_ACTIVA = "ACTIVA";
    public static final String SESION_REEMPLAZADA = "REEMPLAZADA";
    public static final String MSG_CUENTA_SUSPENDIDA = "Tu cuenta fue suspendida temporalmente, contacta con soporte.";
    public static final String SESION_REVOCADA = "REVOCADA";
    public static final String SESION_EXPIRADA = "EXPIRADA";

    public static final String SCOPE_FULL = "FULL";

    private static final int MAX_TOTP_INTENTOS = 5;
    private static final int BLOQUEO_TOTP_MINUTOS = 15;
    private static final Logger log = LoggerFactory.getLogger(AuthV2Service.class);

    private final ProspectoJpaRepository prospectoRepository;
    private final UsuarioMfaTotpJpaRepository mfaTotpRepository;
    private final ChallengeMfaJpaRepository challengeRepository;
    private final SesionUsuarioJpaRepository sesionRepository;
    private final PasswordSecurityService passwordSecurityService;
    private final AesGcmCryptoService cryptoService;
    private final TotpService totpService;
    private final JwtUtil jwtUtil;
    private final IControlAccesoService controlAccesoService;
    private final IDominioCorreoService dominioCorreoService;
    private final ICodigoSeguridadService codigoSeguridadService;
    private final String issuer;
    private final long enrolamientoTtlSeconds;
    private final long refreshExpirationMs;
    private final BitacoraTrazabilidadService trazabilidadService;
    private final SecureRandom secureRandom = new SecureRandom();

    public AuthV2Service(
            ProspectoJpaRepository prospectoRepository,
            UsuarioMfaTotpJpaRepository mfaTotpRepository,
            ChallengeMfaJpaRepository challengeRepository,
            SesionUsuarioJpaRepository sesionRepository,
            PasswordSecurityService passwordSecurityService,
            AesGcmCryptoService cryptoService,
            TotpService totpService,
            JwtUtil jwtUtil,
            IControlAccesoService controlAccesoService,
            IDominioCorreoService dominioCorreoService,
            ICodigoSeguridadService codigoSeguridadService,
            String issuer,
            long enrolamientoTtlSeconds,
            long refreshExpirationMs) {
        this(prospectoRepository, mfaTotpRepository, challengeRepository, sesionRepository,
                passwordSecurityService, cryptoService, totpService, jwtUtil,
                controlAccesoService, dominioCorreoService, codigoSeguridadService,
                issuer, enrolamientoTtlSeconds, refreshExpirationMs, null);
    }

    @Autowired
    public AuthV2Service(
            ProspectoJpaRepository prospectoRepository,
            UsuarioMfaTotpJpaRepository mfaTotpRepository,
            ChallengeMfaJpaRepository challengeRepository,
            SesionUsuarioJpaRepository sesionRepository,
            PasswordSecurityService passwordSecurityService,
            AesGcmCryptoService cryptoService,
            TotpService totpService,
            JwtUtil jwtUtil,
            IControlAccesoService controlAccesoService,
            IDominioCorreoService dominioCorreoService,
            ICodigoSeguridadService codigoSeguridadService,
            @Value("${security.mfa.issuer:RDAM-Banca}") String issuer,
            @Value("${security.mfa.enrolamiento-ttl-seconds:600}") long enrolamientoTtlSeconds,
            @Value("${security.jwt.refresh-expiration-ms:86400000}") long refreshExpirationMs,
            @Autowired(required = false) BitacoraTrazabilidadService trazabilidadService) {
        this.prospectoRepository = prospectoRepository;
        this.mfaTotpRepository = mfaTotpRepository;
        this.challengeRepository = challengeRepository;
        this.sesionRepository = sesionRepository;
        this.passwordSecurityService = passwordSecurityService;
        this.cryptoService = cryptoService;
        this.totpService = totpService;
        this.jwtUtil = jwtUtil;
        this.controlAccesoService = controlAccesoService;
        this.dominioCorreoService = dominioCorreoService;
        this.codigoSeguridadService = codigoSeguridadService;
        this.issuer = issuer;
        this.enrolamientoTtlSeconds = Math.max(60L, enrolamientoTtlSeconds);
        this.refreshExpirationMs = Math.max(60000L, refreshExpirationMs);
        this.trazabilidadService = trazabilidadService;
    }

    @Transactional(noRollbackFor = ApiV2Exception.class)
    public LoginV2Response login(LoginV2Request request, String tabIdHeader, String ipOrigen, String userAgent) {
        String telefono = ValidadorAuthInput.validarTelefonoEstricto(request.numeroTelefono());
        ValidadorAuthInput.validarContrasenaEntrada(request.contrasena());
        String tabId = resolverTabId(tabIdHeader, request.tabId());

        verificarCuentaNoBloqueada(telefono);

        ProspectoEntity prospecto = prospectoRepository.findByNumeroTelefono(telefono)
                .orElseThrow(() -> {
                    passwordSecurityService.verifyDummyTiming(request.contrasena());
                    registrarFalloAcceso(telefono, null, "Usuario no encontrado", ipOrigen, userAgent);
                    return new ApiV2Exception(HttpStatus.UNAUTHORIZED, "CREDENCIALES_INVALIDAS",
                            "Credenciales incorrectas");
                });

        PasswordSecurityService.PasswordCheckResult passwordResult =
                passwordSecurityService.verifyPassword(prospecto, request.contrasena());
        if (!passwordResult.valid()) {
            registrarFalloAcceso(telefono, prospecto.getCorreoElectronico(), "Contraseña incorrecta", ipOrigen, userAgent);
            throw new ApiV2Exception(HttpStatus.UNAUTHORIZED, "CREDENCIALES_INVALIDAS",
                    "Credenciales incorrectas");
        }

        passwordSecurityService.upgradePasswordIfNeeded(prospecto, request.contrasena(), passwordResult, prospectoRepository);

        String numeroCliente = resolverNumeroCliente(prospecto.getProspectoId());
        Optional<UsuarioMfaTotpEntity> mfaOpt = mfaTotpRepository.findByProspectoId(prospecto.getProspectoId());

        if (mfaOpt.isEmpty() || !mfaOpt.get().isTotpActivo()) {
            return iniciarEnrolamientoConVerificacionCorreo(prospecto, numeroCliente, ipOrigen, userAgent);
        }

        if (request.codigoTotp() == null || request.codigoTotp().isBlank()) {
            return new LoginV2Response(
                    ESTADO_REQUIERE_TOTP,
                    "Ingresa el código de 6 dígitos de Google Authenticator",
                    null, null, null, null, null,
                    null, null,
                    false,
                    null,
                    null
            );
        }

        verificarTotpConBloqueo(prospecto, request.codigoTotp(), ipOrigen, userAgent);
        return emitirNuevaSesion(prospecto, numeroCliente, passwordResult.requiresPasswordChange(),
                tabId, ipOrigen, userAgent);
    }

    @Transactional(noRollbackFor = ApiV2Exception.class)
    public EnrolamientoTotpQrResponse verificarCorreoParaEnrolamiento(
            VerificarCorreoEnrolamientoRequest request,
            String ipOrigen,
            String userAgent) {
        ChallengeMfaEntity challengeEmail = challengeRepository.findByChallengeIdForUpdate(request.challengeId().trim())
                .orElseThrow(() -> new ApiV2Exception(HttpStatus.BAD_REQUEST, "CHALLENGE_INVALIDO",
                        "La solicitud de verificación no existe"));

        validarChallengeVigente(challengeEmail, PROPOSITO_ENROLAMIENTO_EMAIL);

        ProspectoEntity prospecto = prospectoRepository.findById(challengeEmail.getProspectoId())
                .orElseThrow(() -> new ApiV2Exception(HttpStatus.NOT_FOUND, "USUARIO_NO_ENCONTRADO",
                        "Usuario no encontrado"));

        RespuestaValidarCodigoDTO validacion = codigoSeguridadService.validarCodigo(
                prospecto.getNumeroTelefono(),
                new SolicitudValidarCodigoDTO(
                        TipoTransaccionSeguridad.INICIO_SESION.name(),
                        request.codigoCorreo().trim(),
                        challengeEmail.getTokenCorreoAsociado()
                )
        );

        if (!validacion.isValido()) {
            incrementarIntentoChallenge(challengeEmail);
            throw new ApiV2Exception(HttpStatus.UNAUTHORIZED, "CODIGO_CORREO_INVALIDO", validacion.getMensaje());
        }

        boolean consumido = codigoSeguridadService.consumirTokenAutorizacion(
                prospecto.getNumeroTelefono(),
                TipoTransaccionSeguridad.INICIO_SESION,
                validacion.getTokenAutorizacion()
        );
        if (!consumido) {
            throw new ApiV2Exception(HttpStatus.UNAUTHORIZED, "CODIGO_CORREO_CONSUMIDO",
                    "El código de correo ya fue utilizado o expiró");
        }

        challengeEmail.setEstado(CHALLENGE_VERIFICADO);
        challengeRepository.save(challengeEmail);

        String secretBase32 = totpService.generateSecretBase32();
        AesGcmCryptoService.EncryptedSecret encrypted = cryptoService.encrypt(secretBase32);

        UsuarioMfaTotpEntity mfa = mfaTotpRepository.findByProspectoId(prospecto.getProspectoId())
                .orElseGet(UsuarioMfaTotpEntity::new);
        mfa.setProspectoId(prospecto.getProspectoId());
        mfa.setNumeroCliente(challengeEmail.getNumeroCliente());
        mfa.setSecretoCifrado(encrypted.cipherTextBase64());
        mfa.setIvGcm(encrypted.ivBase64());
        mfa.setVersionLlave("v1");
        mfa.setTotpActivo(false);
        mfa.setIntentosFallidos(0);
        mfa.setBloqueadoHasta(null);
        mfa.setFechaActualizacion(LocalDateTime.now());
        mfaTotpRepository.save(mfa);

        challengeRepository.revocarChallengesPendientes(prospecto.getProspectoId(), PROPOSITO_ENROLAMIENTO_TOTP);

        ChallengeMfaEntity challengeTotp = new ChallengeMfaEntity();
        challengeTotp.setChallengeId(UUID.randomUUID().toString());
        challengeTotp.setProspectoId(prospecto.getProspectoId());
        challengeTotp.setNumeroCliente(challengeEmail.getNumeroCliente());
        challengeTotp.setProposito(PROPOSITO_ENROLAMIENTO_TOTP);
        challengeTotp.setEstado(CHALLENGE_PENDIENTE);
        challengeTotp.setIpOrigen(ipOrigen);
        challengeTotp.setUserAgent(limitarUserAgent(userAgent));
        challengeTotp.setExpiraEn(LocalDateTime.now().plusSeconds(enrolamientoTtlSeconds));
        challengeRepository.save(challengeTotp);

        String accountLabel = prospecto.getCorreoElectronico() != null && !prospecto.getCorreoElectronico().isBlank()
                ? prospecto.getCorreoElectronico().trim()
                : prospecto.getNumeroTelefono();
        String otpAuthUri = totpService.buildOtpAuthUri(issuer, accountLabel, secretBase32);

        return new EnrolamientoTotpQrResponse(
                challengeTotp.getChallengeId(),
                otpAuthUri,
                secretBase32,
                issuer,
                accountLabel,
                enrolamientoTtlSeconds
        );
    }

    @Transactional(noRollbackFor = ApiV2Exception.class)
    public LoginV2Response confirmarEnrolamientoTotp(ConfirmarEnrolamientoTotpRequest request,
                                                     String tabIdHeader,
                                                     String ipOrigen,
                                                     String userAgent) {
        String tabId = resolverTabId(tabIdHeader, request.tabId());
        ChallengeMfaEntity challengeTotp = challengeRepository.findByChallengeIdForUpdate(request.challengeId().trim())
                .orElseThrow(() -> new ApiV2Exception(HttpStatus.BAD_REQUEST, "CHALLENGE_INVALIDO",
                        "La solicitud de enrolamiento TOTP no existe"));

        validarChallengeVigente(challengeTotp, PROPOSITO_ENROLAMIENTO_TOTP);

        UsuarioMfaTotpEntity mfa = mfaTotpRepository.findByProspectoIdForUpdate(challengeTotp.getProspectoId())
                .orElseThrow(() -> new ApiV2Exception(HttpStatus.BAD_REQUEST, "MFA_NO_INICIALIZADO",
                        "Debes verificar tu correo antes de activar Google Authenticator"));

        String secretBase32 = cryptoService.decrypt(mfa.getSecretoCifrado(), mfa.getIvGcm());
        Optional<Long> matchedStep = totpService.verifyAndGetMatchedStep(secretBase32, request.codigoTotp(), null);
        if (matchedStep.isEmpty()) {
            incrementarIntentoChallenge(challengeTotp);
            throw new ApiV2Exception(HttpStatus.UNAUTHORIZED, "TOTP_INVALIDO",
                    "Código de Google Authenticator incorrecto");
        }

        mfa.setTotpActivo(true);
        mfa.setEnroladoEn(LocalDateTime.now());
        mfa.setUltimoPasoUsado(matchedStep.get());
        mfa.setIntentosFallidos(0);
        mfa.setBloqueadoHasta(null);
        mfa.setFechaActualizacion(LocalDateTime.now());
        mfaTotpRepository.save(mfa);

        challengeTotp.setEstado(CHALLENGE_VERIFICADO);
        challengeRepository.save(challengeTotp);

        ProspectoEntity prospecto = prospectoRepository.findById(challengeTotp.getProspectoId())
                .orElseThrow(() -> new ApiV2Exception(HttpStatus.NOT_FOUND, "USUARIO_NO_ENCONTRADO",
                        "Usuario no encontrado"));

        boolean requiereCambio = Boolean.TRUE.equals(prospecto.getRequiereCambioContrasena());
        String numeroCliente = challengeTotp.getNumeroCliente() != null
                ? challengeTotp.getNumeroCliente()
                : resolverNumeroCliente(prospecto.getProspectoId());

        registrarEventoSeguridad(prospecto.getNumeroTelefono(), prospecto.getCorreoElectronico(),
                "ENROLAMIENTO_TOTP_ACTIVADO", true,
                "Google Authenticator activado exitosamente", ipOrigen, userAgent);

        return emitirNuevaSesion(prospecto, numeroCliente, requiereCambio, tabId, ipOrigen, userAgent);
    }

    @Transactional(noRollbackFor = ApiV2Exception.class)
    public LoginV2Response refresh(RefreshTokenRequest request, String tabIdHeader, String ipOrigen, String userAgent) {
        String tabId = resolverTabId(tabIdHeader, request.tabId());
        String refreshHash = HashUtil.sha256Hex(request.refreshToken().trim());

        SesionUsuarioEntity sesion = sesionRepository.findByRefreshTokenHashForUpdate(refreshHash)
                .orElseThrow(() -> new ApiV2Exception(HttpStatus.UNAUTHORIZED, "REFRESH_INVALIDO",
                        "Refresh token inválido"));

        if (SESION_REEMPLAZADA.equals(sesion.getEstado())) {
            throw new ApiV2Exception(HttpStatus.UNAUTHORIZED, "SESION_REEMPLAZADA",
                    "Se detectó un inicio de sesión activo en otro dispositivo o pestaña. Esta sesión se cerrará.");
        }

        if (!SESION_ACTIVA.equals(sesion.getEstado())) {
            sesionRepository.revocarSesionesActivasPorProspecto(sesion.getProspectoId());
            log.debug("[SEGURIDAD-SESION] Posible reuso de refresh token revocado para prospecto {}",
                    sesion.getProspectoId());
            registrarEventoSeguridad(sesion.getNumeroTelefono(), null,
                    "REFRESH_REUSO_DETECTADO", false,
                    "Intento de reuso de refresh token revocado; sesiones cerradas", ipOrigen, userAgent);
            throw new ApiV2Exception(HttpStatus.UNAUTHORIZED, "SESION_REVOCADA_REUSO",
                    "La sesión fue revocada por seguridad. Inicia sesión nuevamente.");
        }

        LocalDateTime ahora = LocalDateTime.now();
        if (sesion.getExpiraEn() == null || !sesion.getExpiraEn().isAfter(ahora)) {
            sesion.setEstado(SESION_EXPIRADA);
            sesionRepository.save(sesion);
            throw new ApiV2Exception(HttpStatus.UNAUTHORIZED, "REFRESH_EXPIRADO",
                    "Tu sesión expiró. Inicia sesión nuevamente.");
        }

        if (!HashUtil.constantTimeEquals(HashUtil.sha256Hex(tabId), sesion.getTabIdHash())) {
            throw new ApiV2Exception(HttpStatus.UNAUTHORIZED, "TAB_NO_AUTORIZADA",
                    "La sesión pertenece a otra pestaña o dispositivo");
        }

        String nuevoJti = UUID.randomUUID().toString();
        String nuevoRefreshRaw = generarTokenAleatorio();
        sesion.setJtiActual(nuevoJti);
        sesion.setRefreshTokenHash(HashUtil.sha256Hex(nuevoRefreshRaw));
        sesion.setUltimoUsoEn(ahora);
        sesion.setIpOrigen(ipOrigen);
        sesion.setUserAgent(limitarUserAgent(userAgent));
        sesionRepository.save(sesion);

        String nuevoAccessToken = jwtUtil.generateV2AccessToken(
                sesion.getNumeroTelefono(),
                sesion.getSessionId(),
                nuevoJti,
                sesion.getScope(),
                sesion.getNumeroCliente(),
                sesion.getProspectoId()
        );

        boolean requiereCambio = JwtFilter.SCOPE_PASSWORD_CHANGE_REQUIRED.equals(sesion.getScope());
        return new LoginV2Response(
                requiereCambio ? ESTADO_REQUIERE_CAMBIO_CONTRASENA : ESTADO_AUTENTICADO,
                "Sesión renovada exitosamente",
                nuevoAccessToken,
                nuevoRefreshRaw,
                jwtUtil.getV2AccessExpirationSeconds(),
                sesion.getSessionId(),
                sesion.getScope(),
                null,
                null,
                requiereCambio,
                sesion.getNumeroCliente(),
                null
        );
    }

    @Transactional(noRollbackFor = ApiV2Exception.class)
    public void cambiarContrasena(SessionPrincipalDetails principal, CambiarContrasenaRequest request) {
        if (principal == null || principal.prospectoId() == null) {
            throw new ApiV2Exception(HttpStatus.UNAUTHORIZED, "NO_AUTENTICADO", "Sesión inválida");
        }

        ProspectoEntity prospecto = prospectoRepository.findById(principal.prospectoId())
                .orElseThrow(() -> new ApiV2Exception(HttpStatus.NOT_FOUND, "USUARIO_NO_ENCONTRADO",
                        "Usuario no encontrado"));

        PasswordSecurityService.PasswordCheckResult check =
                passwordSecurityService.verifyPassword(prospecto, request.contrasenaActual());
        if (!check.valid()) {
            throw new ApiV2Exception(HttpStatus.UNAUTHORIZED, "CONTRASENA_ACTUAL_INCORRECTA",
                    "La contraseña actual es incorrecta");
        }

        if (HashUtil.constantTimeEquals(request.contrasenaActual(), request.nuevaContrasena())) {
            throw new ApiV2Exception(HttpStatus.BAD_REQUEST, "CONTRASENA_IGUAL_ACTUAL",
                    "La nueva contraseña debe ser diferente a la contraseña actual");
        }

        boolean esCambioVoluntario = !JwtFilter.SCOPE_PASSWORD_CHANGE_REQUIRED.equals(principal.scope())
                && !Boolean.TRUE.equals(prospecto.getRequiereCambioContrasena());
        if (esCambioVoluntario) {
            String codigoTotp = request.codigoTotp() != null ? request.codigoTotp().trim() : "";
            if (codigoTotp.isEmpty()) {
                throw new ApiV2Exception(HttpStatus.BAD_REQUEST, "TOTP_REQUERIDO",
                        "Ingresa el código de 6 dígitos de Google Authenticator para confirmar el cambio de contraseña");
            }
            verificarTotpConBloqueo(prospecto, codigoTotp, null, null);
        }

        String encodedNew = passwordSecurityService.validateAndEncodeNewPassword(request.nuevaContrasena());
        passwordSecurityService.applyPasswordChange(prospecto, encodedNew, prospectoRepository);

        sesionRepository.revocarSesionesActivasPorProspecto(prospecto.getProspectoId());
        registrarEventoSeguridad(prospecto.getNumeroTelefono(), prospecto.getCorreoElectronico(),
                "CAMBIO_CONTRASENA", true,
                "Contraseña actualizada y sesiones previas revocadas", null, null);
    }

    @Transactional
    public void logout(SessionPrincipalDetails principal) {
        if (principal == null || principal.sessionId() == null) {
            throw new ApiV2Exception(HttpStatus.UNAUTHORIZED, "NO_AUTENTICADO", "Sesión inválida");
        }
        sesionRepository.revocarSesionPorId(principal.sessionId());
        registrarEventoSeguridad(principal.numeroTelefono(), null,
                "LOGOUT", true, "Cierre de sesión explícito", null, null);
    }

    @Transactional(readOnly = true)
    public PerfilUsuarioV2Response obtenerPerfil(SessionPrincipalDetails principal) {
        if (principal == null || principal.prospectoId() == null) {
            throw new ApiV2Exception(HttpStatus.UNAUTHORIZED, "NO_AUTENTICADO", "Sesión inválida");
        }

        ProspectoEntity prospecto = prospectoRepository.findById(principal.prospectoId())
                .orElseThrow(() -> new ApiV2Exception(HttpStatus.NOT_FOUND, "USUARIO_NO_ENCONTRADO",
                        "Usuario no encontrado"));

        String numeroCliente = principal.numeroCliente() != null && !principal.numeroCliente().isBlank()
                ? principal.numeroCliente()
                : resolverNumeroCliente(prospecto.getProspectoId());
        String clabe = prospectoRepository.findClabeByProspectoId(prospecto.getProspectoId()).orElse("");
        boolean totpActivo = mfaTotpRepository.findByProspectoId(prospecto.getProspectoId())
                .map(UsuarioMfaTotpEntity::isTotpActivo)
                .orElse(false);

        return new PerfilUsuarioV2Response(
                prospecto.getProspectoId(),
                numeroCliente,
                prospecto.getNombreCompleto(),
                SeguridadCodigoProperties.enmascararCorreo(prospecto.getCorreoElectronico()),
                clabe,
                Boolean.TRUE.equals(prospecto.getRequiereCambioContrasena()),
                totpActivo
        );
    }

    private LoginV2Response iniciarEnrolamientoConVerificacionCorreo(ProspectoEntity prospecto,
                                                                     String numeroCliente,
                                                                     String ipOrigen,
                                                                     String userAgent) {
        String correo = prospecto.getCorreoElectronico();
        if (correo == null || correo.isBlank()) {
            throw new ApiV2Exception(HttpStatus.BAD_REQUEST, "CORREO_NO_REGISTRADO",
                    "El usuario no tiene un correo registrado para verificar el enrolamiento MFA");
        }

        dominioCorreoService.validarCorreoPermitido(
                correo,
                prospecto.getNumeroTelefono(),
                TipoTransaccionSeguridad.INICIO_SESION.name()
        );

        RespuestaCodigoSeguridadDTO respuestaCorreo = codigoSeguridadService.solicitarCodigo(
                prospecto.getNumeroTelefono(),
                new SolicitudCodigoSeguridadDTO(TipoTransaccionSeguridad.INICIO_SESION.name())
        );

        challengeRepository.revocarChallengesPendientes(prospecto.getProspectoId(), PROPOSITO_ENROLAMIENTO_EMAIL);

        ChallengeMfaEntity challenge = new ChallengeMfaEntity();
        challenge.setChallengeId(UUID.randomUUID().toString());
        challenge.setProspectoId(prospecto.getProspectoId());
        challenge.setNumeroCliente(numeroCliente);
        challenge.setProposito(PROPOSITO_ENROLAMIENTO_EMAIL);
        challenge.setTokenCorreoAsociado(respuestaCorreo.getTokenSolicitud());
        challenge.setEstado(CHALLENGE_PENDIENTE);
        challenge.setIpOrigen(ipOrigen);
        challenge.setUserAgent(limitarUserAgent(userAgent));
        challenge.setExpiraEn(LocalDateTime.now().plusSeconds(enrolamientoTtlSeconds));
        challengeRepository.save(challenge);

        registrarEventoSeguridad(prospecto.getNumeroTelefono(), prospecto.getCorreoElectronico(),
                "ENROLAMIENTO_EMAIL_ENVIADO", true,
                "Código de verificación enviado por correo antes de enrolar Google Authenticator", ipOrigen, userAgent);

        return new LoginV2Response(
                ESTADO_REQUIERE_VERIFICACION_CORREO_ENROLAMIENTO,
                "Se envió un código de verificación a tu correo para configurar Google Authenticator",
                null,
                null,
                null,
                null,
                null,
                challenge.getChallengeId(),
                respuestaCorreo.getDestinatarioEnmascarado(),
                false,
                null,
                null
        );
    }

    private void verificarTotpConBloqueo(ProspectoEntity prospecto,
                                         String codigoTotp,
                                         String ipOrigen,
                                         String userAgent) {
        UsuarioMfaTotpEntity mfa = mfaTotpRepository.findByProspectoIdForUpdate(prospecto.getProspectoId())
                .orElseThrow(() -> new ApiV2Exception(HttpStatus.UNAUTHORIZED, "MFA_NO_ACTIVO",
                        "Autenticación de dos factores no configurada"));

        LocalDateTime ahora = LocalDateTime.now();
        if (mfa.getBloqueadoHasta() != null && mfa.getBloqueadoHasta().isAfter(ahora)) {
            throw new ApiV2Exception(HttpStatus.LOCKED, "MFA_BLOQUEADO",
                    "Autenticación temporalmente bloqueada por múltiples códigos TOTP incorrectos");
        }

        String secretBase32 = cryptoService.decrypt(mfa.getSecretoCifrado(), mfa.getIvGcm());
        Optional<Long> matchedStep = totpService.verifyAndGetMatchedStep(
                secretBase32, codigoTotp, mfa.getUltimoPasoUsado());

        if (matchedStep.isEmpty()) {
            int fallos = mfa.getIntentosFallidos() + 1;
            mfa.setIntentosFallidos(fallos);
            if (fallos >= MAX_TOTP_INTENTOS) {
                mfa.setBloqueadoHasta(ahora.plusMinutes(BLOQUEO_TOTP_MINUTOS));
            }
            mfa.setFechaActualizacion(ahora);
            mfaTotpRepository.save(mfa);
            registrarFalloAcceso(prospecto.getNumeroTelefono(), prospecto.getCorreoElectronico(),
                    "Código Google Authenticator incorrecto", ipOrigen, userAgent);
            throw new ApiV2Exception(HttpStatus.UNAUTHORIZED, "TOTP_INVALIDO",
                    "Código de Google Authenticator inválido o ya utilizado");
        }

        mfa.setUltimoPasoUsado(matchedStep.get());
        mfa.setIntentosFallidos(0);
        mfa.setBloqueadoHasta(null);
        mfa.setFechaActualizacion(ahora);
        mfaTotpRepository.save(mfa);
    }

    private void registrarEventoSeguridad(String usuario,
                                          String correo,
                                          String evento,
                                          boolean exitoso,
                                          String detalle,
                                          String ipOrigen,
                                          String userAgent) {
        if (controlAccesoService != null) {
            controlAccesoService.registrarEventoAcceso(
                    usuario, correo, evento, exitoso, null, detalle, ipOrigen, userAgent);
        }
        if (trazabilidadService != null) {
            trazabilidadService.registrar(
                    exitoso ? "INFO" : "WARN",
                    "AUTH",
                    evento,
                    usuario,
                    null,
                    null,
                    "/api/v2/auth",
                    "POST",
                    exitoso ? 200 : 401,
                    ipOrigen,
                    userAgent,
                    detalle,
                    null
            );
        }
    }

    private LoginV2Response emitirNuevaSesion(ProspectoEntity prospecto,
                                              String numeroCliente,
                                              boolean requiereCambioContrasena,
                                              String tabId,
                                              String ipOrigen,
                                              String userAgent) {
        int reemplazadas = sesionRepository.reemplazarSesionesActivasPorProspecto(prospecto.getProspectoId());
        if (reemplazadas > 0) {
            registrarEventoSeguridad(prospecto.getNumeroTelefono(), prospecto.getCorreoElectronico(),
                    "SESION_REEMPLAZADA_POR_NUEVO_LOGIN", true,
                    "Se cerró la sesión previa al abrir sesión en otro dispositivo o pestaña",
                    ipOrigen, userAgent);
        }

        String sessionId = UUID.randomUUID().toString();
        String jti = UUID.randomUUID().toString();
        String refreshTokenRaw = generarTokenAleatorio();
        String scope = requiereCambioContrasena ? JwtFilter.SCOPE_PASSWORD_CHANGE_REQUIRED : SCOPE_FULL;
        LocalDateTime ahora = LocalDateTime.now();

        SesionUsuarioEntity sesion = new SesionUsuarioEntity();
        sesion.setSessionId(sessionId);
        sesion.setProspectoId(prospecto.getProspectoId());
        sesion.setNumeroCliente(numeroCliente);
        sesion.setNumeroTelefono(prospecto.getNumeroTelefono());
        sesion.setJtiActual(jti);
        sesion.setRefreshTokenHash(HashUtil.sha256Hex(refreshTokenRaw));
        sesion.setTabIdHash(HashUtil.sha256Hex(tabId));
        sesion.setIpOrigen(ipOrigen);
        sesion.setUserAgent(limitarUserAgent(userAgent));
        sesion.setScope(scope);
        sesion.setEstado(SESION_ACTIVA);
        sesion.setExpiraEn(ahora.plusNanos(refreshExpirationMs * 1_000_000L));
        sesion.setUltimoUsoEn(ahora);
        sesionRepository.save(sesion);

        String accessToken = jwtUtil.generateV2AccessToken(
                prospecto.getNumeroTelefono(),
                sessionId,
                jti,
                scope,
                numeroCliente,
                prospecto.getProspectoId()
        );

        if (controlAccesoService != null) {
            controlAccesoService.registrarLoginExitoso(
                    prospecto.getNumeroTelefono(),
                    prospecto.getCorreoElectronico(),
                    ipOrigen,
                    userAgent
            );
        }

        return new LoginV2Response(
                requiereCambioContrasena ? ESTADO_REQUIERE_CAMBIO_CONTRASENA : ESTADO_AUTENTICADO,
                requiereCambioContrasena
                        ? "Inicio de sesión exitoso. Debes cambiar tu contraseña temporal antes de operar."
                        : "Inicio de sesión exitoso",
                accessToken,
                refreshTokenRaw,
                jwtUtil.getV2AccessExpirationSeconds(),
                sessionId,
                scope,
                null,
                null,
                requiereCambioContrasena,
                numeroCliente,
                prospecto.getNombreCompleto(),
                reemplazadas > 0
        );
    }

    private void verificarCuentaNoBloqueada(String telefono) {
        if (controlAccesoService != null && controlAccesoService.estaBloqueado(telefono)) {
            throw new ApiV2Exception(HttpStatus.LOCKED, "CUENTA_BLOQUEADA", MSG_CUENTA_SUSPENDIDA);
        }
    }

    private void registrarFalloAcceso(String telefono, String correo, String detalle, String ip, String ua) {
        if (controlAccesoService == null) {
            return;
        }
        ControlAccesoUsuario estado = controlAccesoService.registrarIntentoFallido(telefono, correo, detalle, ip, ua);
        if (estado != null && !estado.isActivo()) {
            throw new ApiV2Exception(HttpStatus.LOCKED, "CUENTA_BLOQUEADA", MSG_CUENTA_SUSPENDIDA);
        }
    }

    private void validarChallengeVigente(ChallengeMfaEntity challenge, String propositoEsperado) {
        if (!propositoEsperado.equals(challenge.getProposito())) {
            throw new ApiV2Exception(HttpStatus.BAD_REQUEST, "CHALLENGE_PROPOSITO_INVALIDO",
                    "El challenge no corresponde a la operación solicitada");
        }
        if (!CHALLENGE_PENDIENTE.equals(challenge.getEstado())) {
            throw new ApiV2Exception(HttpStatus.BAD_REQUEST, "CHALLENGE_NO_PENDIENTE",
                    "La solicitud de verificación ya fue procesada o revocada");
        }
        if (challenge.getExpiraEn() == null || !challenge.getExpiraEn().isAfter(LocalDateTime.now())) {
            challenge.setEstado(CHALLENGE_EXPIRADO);
            challengeRepository.save(challenge);
            throw new ApiV2Exception(HttpStatus.UNAUTHORIZED, "CHALLENGE_EXPIRADO",
                    "El tiempo de verificación expiró. Inicia sesión nuevamente.");
        }
    }

    private void incrementarIntentoChallenge(ChallengeMfaEntity challenge) {
        int fallos = challenge.getIntentosFallidos() + 1;
        challenge.setIntentosFallidos(fallos);
        if (fallos >= challenge.getMaxIntentos()) {
            challenge.setEstado(CHALLENGE_BLOQUEADO);
        }
        challengeRepository.save(challenge);
    }

    private String resolverTabId(String tabIdHeader, String tabIdBody) {
        String candidate = (tabIdHeader != null && !tabIdHeader.isBlank()) ? tabIdHeader : tabIdBody;
        if (candidate == null || candidate.isBlank()) {
            throw new ApiV2Exception(HttpStatus.BAD_REQUEST, "TAB_ID_REQUERIDO",
                    "El identificador único de pestaña (X-Tab-Id) es obligatorio");
        }
        return ValidadorAuthInput.validarTabId(candidate);
    }

    private String resolverNumeroCliente(Integer prospectoId) {
        return prospectoRepository.findNumeroClienteByProspectoId(prospectoId).orElse("");
    }

    private String generarTokenAleatorio() {
        byte[] bytes = new byte[48];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String limitarUserAgent(String ua) {
        if (ua == null) {
            return null;
        }
        return ua.length() > 255 ? ua.substring(0, 255) : ua;
    }
}
