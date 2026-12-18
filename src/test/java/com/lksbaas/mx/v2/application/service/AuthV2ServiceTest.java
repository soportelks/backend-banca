package com.lksbaas.mx.v2.application.service;

import com.lksbaas.mx.config.JwtFilter;
import com.lksbaas.mx.model.security.RespuestaCodigoSeguridadDTO;
import com.lksbaas.mx.model.security.RespuestaValidarCodigoDTO;
import com.lksbaas.mx.model.security.TipoTransaccionSeguridad;
import com.lksbaas.mx.service.security.ICodigoSeguridadService;
import com.lksbaas.mx.service.security.IControlAccesoService;
import com.lksbaas.mx.service.security.IDominioCorreoService;
import com.lksbaas.mx.util.AESUtil;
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
import com.lksbaas.mx.v2.infrastructure.totp.TotpService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthV2ServiceTest {

    @Mock
    private ProspectoJpaRepository prospectoRepository;
    @Mock
    private UsuarioMfaTotpJpaRepository mfaTotpRepository;
    @Mock
    private ChallengeMfaJpaRepository challengeRepository;
    @Mock
    private SesionUsuarioJpaRepository sesionRepository;
    @Mock
    private AESUtil aesUtil;
    @Mock
    private IControlAccesoService controlAccesoService;
    @Mock
    private IDominioCorreoService dominioCorreoService;
    @Mock
    private ICodigoSeguridadService codigoSeguridadService;

    private PasswordEncoder passwordEncoder;
    private AesGcmCryptoService cryptoService;
    private TotpService totpService;
    private JwtUtil jwtUtil;
    private PasswordSecurityService passwordSecurityService;
    private AuthV2Service authV2Service;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder(10);
        cryptoService = new AesGcmCryptoService("TestMfaAes256KeyParaPruebasUnitarias2026");
        totpService = new TotpService(1);
        jwtUtil = new JwtUtil();
        ReflectionTestUtils.setField(jwtUtil, "secretKey", "1k9J8hXyT2p5vYwL4ZgP7m8Wj9qJ0s7U");
        ReflectionTestUtils.setField(jwtUtil, "jwtExpirationInMs", 600000L);
        ReflectionTestUtils.setField(jwtUtil, "v2SecretKey",
                "LksBaasV2JwtSecretKey2026SuperSeguroConLongitudMinima64Caracteres01");
        ReflectionTestUtils.setField(jwtUtil, "v2AccessExpirationInMs", 600000L);

        passwordSecurityService = new PasswordSecurityService(passwordEncoder, aesUtil, "TempReset#2026");
        authV2Service = new AuthV2Service(
                prospectoRepository, mfaTotpRepository, challengeRepository, sesionRepository,
                passwordSecurityService, cryptoService, totpService, jwtUtil,
                controlAccesoService, dominioCorreoService, codigoSeguridadService,
                "RDAM-Banca", 600L, 86400000L
        );
    }

    @Test
    @DisplayName("Si el usuario no tiene TOTP, exige verificación de correo antes de generar y mostrar el QR")
    void enrolamientoRequiereCorreoAntesDeQr() {
        ProspectoEntity prospecto = crearProspectoBase("MiClave#2026", false);
        when(controlAccesoService.estaBloqueado("5511223344")).thenReturn(false);
        when(prospectoRepository.findByNumeroTelefono("5511223344")).thenReturn(Optional.of(prospecto));
        when(prospectoRepository.findNumeroClienteByProspectoId(15)).thenReturn(Optional.of("CLI-015"));
        when(mfaTotpRepository.findByProspectoId(15)).thenReturn(Optional.empty());
        when(codigoSeguridadService.solicitarCodigo(eq("5511223344"), any()))
                .thenReturn(RespuestaCodigoSeguridadDTO.exito("Enviado", "da***@empresa.com",
                        "INICIO_SESION", 120, "tok-sol-email"));

        LoginV2Response paso1 = authV2Service.login(
                new LoginV2Request("5511223344", "MiClave#2026", null, null),
                "tab-1", "127.0.0.1", "JUnit"
        );

        assertEquals(AuthV2Service.ESTADO_REQUIERE_VERIFICACION_CORREO_ENROLAMIENTO, paso1.estado());
        assertNotNull(paso1.challengeId());
        assertNull(paso1.accessToken());
        assertNull(paso1.numeroCliente());
        assertNull(paso1.nombreCompleto());
        verify(dominioCorreoService).validarCorreoPermitido("daniel@empresa.com", "5511223344", "INICIO_SESION");
        verify(mfaTotpRepository, never()).save(any());

        ArgumentCaptor<ChallengeMfaEntity> challengeCaptor = ArgumentCaptor.forClass(ChallengeMfaEntity.class);
        verify(challengeRepository).save(challengeCaptor.capture());
        ChallengeMfaEntity challengeEmail = challengeCaptor.getValue();

        // Paso 2: Validar correo para liberar el QR TOTP
        when(challengeRepository.findByChallengeIdForUpdate(challengeEmail.getChallengeId()))
                .thenReturn(Optional.of(challengeEmail));
        when(prospectoRepository.findById(15)).thenReturn(Optional.of(prospecto));
        when(codigoSeguridadService.validarCodigo(eq("5511223344"), any()))
                .thenReturn(RespuestaValidarCodigoDTO.exito("OK", "tok-aut-email", 2));
        when(codigoSeguridadService.consumirTokenAutorizacion(
                "5511223344", TipoTransaccionSeguridad.INICIO_SESION, "tok-aut-email"))
                .thenReturn(true);

        EnrolamientoTotpQrResponse qr = authV2Service.verificarCorreoParaEnrolamiento(
                new VerificarCorreoEnrolamientoRequest(challengeEmail.getChallengeId(), "123456"),
                "127.0.0.1", "JUnit"
        );

        assertNotNull(qr.otpauthUri());
        assertTrue(qr.otpauthUri().startsWith("otpauth://totp/"));
        assertNotNull(qr.secretoManual());

        ArgumentCaptor<UsuarioMfaTotpEntity> mfaCaptor = ArgumentCaptor.forClass(UsuarioMfaTotpEntity.class);
        verify(mfaTotpRepository).save(mfaCaptor.capture());
        UsuarioMfaTotpEntity mfaGuardado = mfaCaptor.getValue();
        assertFalse(mfaGuardado.isTotpActivo());

        ArgumentCaptor<ChallengeMfaEntity> totpChallengeCaptor = ArgumentCaptor.forClass(ChallengeMfaEntity.class);
        verify(challengeRepository, times(3)).save(totpChallengeCaptor.capture());
        ChallengeMfaEntity challengeTotp = totpChallengeCaptor.getAllValues().get(2);

        // Paso 3: Confirmar primer código de Google Authenticator
        String codigoActual = totpService.generateCodeAtStep(
                qr.secretoManual(), Instant.now().getEpochSecond() / 30L);
        when(challengeRepository.findByChallengeIdForUpdate(challengeTotp.getChallengeId()))
                .thenReturn(Optional.of(challengeTotp));
        when(mfaTotpRepository.findByProspectoIdForUpdate(15)).thenReturn(Optional.of(mfaGuardado));

        LoginV2Response loginFinal = authV2Service.confirmarEnrolamientoTotp(
                new ConfirmarEnrolamientoTotpRequest(challengeTotp.getChallengeId(), codigoActual, null),
                "tab-1", "127.0.0.1", "JUnit"
        );

        assertEquals(AuthV2Service.ESTADO_AUTENTICADO, loginFinal.estado());
        assertTrue(mfaGuardado.isTotpActivo());
        assertNotNull(loginFinal.accessToken());
        assertNotNull(loginFinal.refreshToken());
        assertEquals("CLI-015", loginFinal.numeroCliente());
    }

    @Test
    @DisplayName("Refresh token rota par de tokens y detecta reuso de sesión revocada")
    void refreshRotaYDetectaReuso() {
        SesionUsuarioEntity sesion = new SesionUsuarioEntity();
        sesion.setSessionId("sess-1");
        sesion.setProspectoId(15);
        sesion.setNumeroCliente("CLI-015");
        sesion.setNumeroTelefono("5511223344");
        sesion.setJtiActual("jti-1");
        sesion.setRefreshTokenHash(HashUtil.sha256Hex("refresh-token-secreto-123456"));
        sesion.setTabIdHash(HashUtil.sha256Hex("tab-abc"));
        sesion.setScope(AuthV2Service.SCOPE_FULL);
        sesion.setEstado(AuthV2Service.SESION_ACTIVA);
        sesion.setExpiraEn(LocalDateTime.now().plusHours(4));

        when(sesionRepository.findByRefreshTokenHashForUpdate(sesion.getRefreshTokenHash()))
                .thenReturn(Optional.of(sesion));

        LoginV2Response renovado = authV2Service.refresh(
                new RefreshTokenRequest("refresh-token-secreto-123456", null),
                "tab-abc", "127.0.0.1", "JUnit"
        );

        assertEquals(AuthV2Service.ESTADO_AUTENTICADO, renovado.estado());
        assertNotEquals("refresh-token-secreto-123456", renovado.refreshToken());
        assertNotEquals("jti-1", sesion.getJtiActual());

        // Sesión reemplazada por nuevo login NO revoca la nueva sesión activa
        sesion.setEstado(AuthV2Service.SESION_REEMPLAZADA);
        ApiV2Exception exReemplazada = assertThrows(ApiV2Exception.class, () -> authV2Service.refresh(
                new RefreshTokenRequest("refresh-token-secreto-123456", null),
                "tab-abc", "127.0.0.1", "JUnit"
        ));
        assertEquals("SESION_REEMPLAZADA", exReemplazada.getErrorCode());
        verify(sesionRepository, never()).revocarSesionesActivasPorProspecto(15);

        // Intento de reuso de refresh revocado debe revocar sesiones activas del usuario
        sesion.setEstado(AuthV2Service.SESION_REVOCADA);
        ApiV2Exception ex = assertThrows(ApiV2Exception.class, () -> authV2Service.refresh(
                new RefreshTokenRequest("refresh-token-secreto-123456", null),
                "tab-abc", "127.0.0.1", "JUnit"
        ));
        assertEquals("SESION_REVOCADA_REUSO", ex.getErrorCode());
        verify(sesionRepository).revocarSesionesActivasPorProspecto(15);
    }

    @Test
    @DisplayName("Login con contraseña temporal emite scope PASSWORD_CHANGE_REQUIRED y cambiarContrasena lo limpia")
    void loginConContrasenaTemporalFuerzaCambio() {
        ProspectoEntity prospecto = crearProspectoBase("TempReset#2026", true);
        String secret = totpService.generateSecretBase32();
        AesGcmCryptoService.EncryptedSecret enc = cryptoService.encrypt(secret);
        UsuarioMfaTotpEntity mfa = new UsuarioMfaTotpEntity();
        mfa.setProspectoId(15);
        mfa.setSecretoCifrado(enc.cipherTextBase64());
        mfa.setIvGcm(enc.ivBase64());
        mfa.setTotpActivo(true);

        String code = totpService.generateCodeAtStep(secret, Instant.now().getEpochSecond() / 30L);

        when(controlAccesoService.estaBloqueado("5511223344")).thenReturn(false);
        when(prospectoRepository.findByNumeroTelefono("5511223344")).thenReturn(Optional.of(prospecto));
        when(prospectoRepository.findNumeroClienteByProspectoId(15)).thenReturn(Optional.of("CLI-015"));
        when(mfaTotpRepository.findByProspectoId(15)).thenReturn(Optional.of(mfa));
        when(mfaTotpRepository.findByProspectoIdForUpdate(15)).thenReturn(Optional.of(mfa));

        LoginV2Response response = authV2Service.login(
                new LoginV2Request("5511223344", "TempReset#2026", code, "tab-1"),
                "tab-1", "127.0.0.1", "JUnit"
        );

        assertEquals(AuthV2Service.ESTADO_REQUIERE_CAMBIO_CONTRASENA, response.estado());
        assertEquals(JwtFilter.SCOPE_PASSWORD_CHANGE_REQUIRED, response.scope());
        assertTrue(response.requiereCambioContrasena());

        when(prospectoRepository.findById(15)).thenReturn(Optional.of(prospecto));
        SessionPrincipalDetails principal = new SessionPrincipalDetails(
                15, "CLI-015", "5511223344", response.sessionId(), "jti", JwtFilter.SCOPE_PASSWORD_CHANGE_REQUIRED);

        authV2Service.cambiarContrasena(principal,
                new CambiarContrasenaRequest("TempReset#2026", "NuevaClaveSegura#2026"));

        assertFalse(Boolean.TRUE.equals(prospecto.getRequiereCambioContrasena()));
        assertTrue(passwordEncoder.matches("NuevaClaveSegura#2026", prospecto.getContrasenaHash()));
        verify(sesionRepository).reemplazarSesionesActivasPorProspecto(15);
        verify(sesionRepository).revocarSesionesActivasPorProspecto(15);
    }

    @Test
    @DisplayName("Login rechaza teléfonos triviales/inválidos, contraseñas excesivas y muestra mensaje de suspensión temporal")
    void loginValidaTelefonoContrasenaYSuspension() {
        assertThrows(IllegalArgumentException.class, () -> authV2Service.login(
                new LoginV2Request("0000000000", "MiClave#2026", null, "tab-1"),
                "tab-1", "127.0.0.1", "JUnit"));
        assertThrows(IllegalArgumentException.class, () -> authV2Service.login(
                new LoginV2Request("1111111111", "MiClave#2026", null, "tab-1"),
                "tab-1", "127.0.0.1", "JUnit"));
        assertThrows(IllegalArgumentException.class, () -> authV2Service.login(
                new LoginV2Request("1234567890", "MiClave#2026", null, "tab-1"),
                "tab-1", "127.0.0.1", "JUnit"));
        assertThrows(IllegalArgumentException.class, () -> authV2Service.login(
                new LoginV2Request("5511223344", "A".repeat(65), null, "tab-1"),
                "tab-1", "127.0.0.1", "JUnit"));

        when(controlAccesoService.estaBloqueado("5511223344")).thenReturn(true);
        ApiV2Exception bloqueada = assertThrows(ApiV2Exception.class, () -> authV2Service.login(
                new LoginV2Request("5511223344", "MiClave#2026", null, "tab-1"),
                "tab-1", "127.0.0.1", "JUnit"));
        assertEquals("CUENTA_BLOQUEADA", bloqueada.getErrorCode());
        assertEquals(AuthV2Service.MSG_CUENTA_SUSPENDIDA, bloqueada.getMessage());

        // No debe permitir cambiar a la misma contraseña actual
        SessionPrincipalDetails principal = new SessionPrincipalDetails(
                15, "CLI-015", "5511223344", "sess-1", "jti", "FULL");
        when(prospectoRepository.findById(15)).thenReturn(Optional.of(crearProspectoBase("MiClave#2026", false)));
        ApiV2Exception mismaPwd = assertThrows(ApiV2Exception.class, () -> authV2Service.cambiarContrasena(
                principal, new CambiarContrasenaRequest("MiClave#2026", "MiClave#2026")));
        assertEquals("CONTRASENA_IGUAL_ACTUAL", mismaPwd.getErrorCode());
    }

    @Test
    @DisplayName("Fallo de código TOTP registra intento en controlAccesoService y /me retorna perfil sin saldo")
    void totpInvalidoYPerfilMe() {
        ProspectoEntity prospecto = crearProspectoBase("MiClave#2026", false);
        String secret = totpService.generateSecretBase32();
        AesGcmCryptoService.EncryptedSecret enc = cryptoService.encrypt(secret);
        UsuarioMfaTotpEntity mfa = new UsuarioMfaTotpEntity();
        mfa.setProspectoId(15);
        mfa.setSecretoCifrado(enc.cipherTextBase64());
        mfa.setIvGcm(enc.ivBase64());
        mfa.setTotpActivo(true);

        when(controlAccesoService.estaBloqueado("5511223344")).thenReturn(false);
        when(prospectoRepository.findByNumeroTelefono("5511223344")).thenReturn(Optional.of(prospecto));
        when(prospectoRepository.findNumeroClienteByProspectoId(15)).thenReturn(Optional.of("CLI-015"));
        when(mfaTotpRepository.findByProspectoId(15)).thenReturn(Optional.of(mfa));
        when(mfaTotpRepository.findByProspectoIdForUpdate(15)).thenReturn(Optional.of(mfa));

        ApiV2Exception ex = assertThrows(ApiV2Exception.class, () -> authV2Service.login(
                new LoginV2Request("5511223344", "MiClave#2026", "000000", "tab-1"),
                "tab-1", "10.0.0.9", "JUnit"));
        assertEquals("TOTP_INVALIDO", ex.getErrorCode());
        verify(controlAccesoService).registrarIntentoFallido(
                "5511223344", "daniel@empresa.com", "Código Google Authenticator incorrecto", "10.0.0.9", "JUnit");

        when(prospectoRepository.findById(15)).thenReturn(Optional.of(prospecto));
        when(prospectoRepository.findClabeByProspectoId(15)).thenReturn(Optional.of("646180606500000330"));
        PerfilUsuarioV2Response perfil = authV2Service.obtenerPerfil(
                new SessionPrincipalDetails(15, "CLI-015", "5511223344", "sess-1", "jti-1", "FULL"));
        assertEquals("CLI-015", perfil.numeroCliente());
        assertEquals("646180606500000330", perfil.clabe());
        assertTrue(perfil.totpActivo());
    }

    @Test
    @DisplayName("Cambio voluntario de contraseña exige código TOTP válido de Google Authenticator")
    void cambioContrasenaVoluntarioExigeTotp() {
        ProspectoEntity prospecto = crearProspectoBase("MiClave#2026", false);
        String secret = totpService.generateSecretBase32();
        AesGcmCryptoService.EncryptedSecret enc = cryptoService.encrypt(secret);
        UsuarioMfaTotpEntity mfa = new UsuarioMfaTotpEntity();
        mfa.setProspectoId(15);
        mfa.setSecretoCifrado(enc.cipherTextBase64());
        mfa.setIvGcm(enc.ivBase64());
        mfa.setTotpActivo(true);

        SessionPrincipalDetails principal = new SessionPrincipalDetails(
                15, "CLI-015", "5511223344", "sess-1", "jti-1", "FULL");
        when(prospectoRepository.findById(15)).thenReturn(Optional.of(prospecto));

        ApiV2Exception sinTotp = assertThrows(ApiV2Exception.class, () -> authV2Service.cambiarContrasena(
                principal, new CambiarContrasenaRequest("MiClave#2026", "NuevaClaveSegura#2026")));
        assertEquals("TOTP_REQUERIDO", sinTotp.getErrorCode());

        when(mfaTotpRepository.findByProspectoIdForUpdate(15)).thenReturn(Optional.of(mfa));
        ApiV2Exception totpMal = assertThrows(ApiV2Exception.class, () -> authV2Service.cambiarContrasena(
                principal, new CambiarContrasenaRequest("MiClave#2026", "NuevaClaveSegura#2026", "000000")));
        assertEquals("TOTP_INVALIDO", totpMal.getErrorCode());

        long step = Instant.now().getEpochSecond() / 30L;
        String code = totpService.generateCodeAtStep(secret, step);
        authV2Service.cambiarContrasena(
                principal, new CambiarContrasenaRequest("MiClave#2026", "NuevaClaveSegura#2026", code));

        assertTrue(passwordEncoder.matches("NuevaClaveSegura#2026", prospecto.getContrasenaHash()));
        verify(sesionRepository).revocarSesionesActivasPorProspecto(15);
    }

    private ProspectoEntity crearProspectoBase(String plainPassword, boolean requiereCambio) {
        ProspectoEntity p = new ProspectoEntity();
        p.setProspectoId(15);
        p.setNumeroTelefono("5511223344");
        p.setCorreoElectronico("daniel@empresa.com");
        p.setNombreProspecto("Daniel");
        p.setApellidoPaterno("Loza");
        p.setContrasenaHash(passwordEncoder.encode(plainPassword));
        p.setContrasenaAlgoritmo(PasswordSecurityService.ALGO_BCRYPT);
        p.setRequiereCambioContrasena(requiereCambio);
        return p;
    }
}
