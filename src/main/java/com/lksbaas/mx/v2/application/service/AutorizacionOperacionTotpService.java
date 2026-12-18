package com.lksbaas.mx.v2.application.service;

import com.lksbaas.mx.model.security.TipoTransaccionSeguridad;
import com.lksbaas.mx.v2.api.dto.AutorizarOperacionTotpRequest;
import com.lksbaas.mx.v2.api.dto.AutorizarOperacionTotpResponse;
import com.lksbaas.mx.v2.domain.entity.AutorizacionOperacionEntity;
import com.lksbaas.mx.v2.domain.entity.UsuarioMfaTotpEntity;
import com.lksbaas.mx.v2.domain.exception.ApiV2Exception;
import com.lksbaas.mx.v2.domain.repository.AutorizacionOperacionJpaRepository;
import com.lksbaas.mx.v2.domain.repository.UsuarioMfaTotpJpaRepository;
import com.lksbaas.mx.v2.infrastructure.crypto.AesGcmCryptoService;
import com.lksbaas.mx.v2.infrastructure.crypto.HashUtil;
import com.lksbaas.mx.v2.infrastructure.security.SessionPrincipalDetails;
import com.lksbaas.mx.v2.infrastructure.totp.TotpService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * Emisión y consumo atómico de tokens de autorización TOTP ligados estrictamente a:
 * (prospectoId, numeroCliente, sessionId, tipoOperacion, payloadHash).
 * Previene reutilización entre distintos clientes, sesiones u operaciones.
 */
@Service
public class AutorizacionOperacionTotpService {

    private static final int MAX_TOTP_INTENTOS = 5;
    private static final int BLOQUEO_MINUTOS = 15;

    private final UsuarioMfaTotpJpaRepository mfaTotpRepository;
    private final AutorizacionOperacionJpaRepository autorizacionRepository;
    private final AesGcmCryptoService cryptoService;
    private final TotpService totpService;
    private final long operacionTtlSeconds;
    private final BitacoraTrazabilidadService trazabilidadService;

    public AutorizacionOperacionTotpService(
            UsuarioMfaTotpJpaRepository mfaTotpRepository,
            AutorizacionOperacionJpaRepository autorizacionRepository,
            AesGcmCryptoService cryptoService,
            TotpService totpService,
            long operacionTtlSeconds) {
        this(mfaTotpRepository, autorizacionRepository, cryptoService, totpService, operacionTtlSeconds, null);
    }

    @Autowired
    public AutorizacionOperacionTotpService(
            UsuarioMfaTotpJpaRepository mfaTotpRepository,
            AutorizacionOperacionJpaRepository autorizacionRepository,
            AesGcmCryptoService cryptoService,
            TotpService totpService,
            @Value("${security.mfa.operacion-ttl-seconds:120}") long operacionTtlSeconds,
            @Autowired(required = false) BitacoraTrazabilidadService trazabilidadService) {
        this.mfaTotpRepository = mfaTotpRepository;
        this.autorizacionRepository = autorizacionRepository;
        this.cryptoService = cryptoService;
        this.totpService = totpService;
        this.operacionTtlSeconds = Math.max(30L, operacionTtlSeconds);
        this.trazabilidadService = trazabilidadService;
    }

    @Transactional(noRollbackFor = ApiV2Exception.class)
    public AutorizarOperacionTotpResponse autorizarOperacion(SessionPrincipalDetails principal,
                                                             AutorizarOperacionTotpRequest request) {
        if (principal == null || principal.prospectoId() == null || principal.sessionId() == null) {
            throw new ApiV2Exception(HttpStatus.UNAUTHORIZED, "SESION_INVALIDA",
                    "Se requiere una sesión v2 activa para autorizar operaciones");
        }

        if (request.numeroClienteEsperado() != null && !request.numeroClienteEsperado().isBlank()
                && !request.numeroClienteEsperado().trim().equals(principal.numeroCliente())) {
            registrarTraza("WARN", "CLIENTE_NO_CORRESPONDE", principal, 403,
                    "Intento de autorizar operación de otro cliente: " + request.numeroClienteEsperado());
            throw new ApiV2Exception(HttpStatus.FORBIDDEN, "CLIENTE_NO_CORRESPONDE",
                    "La operación solicitada no pertenece al cliente autenticado en esta sesión");
        }

        TipoTransaccionSeguridad tipo = TipoTransaccionSeguridad.desdeCadena(request.tipoOperacion());

        UsuarioMfaTotpEntity mfa = mfaTotpRepository.findByProspectoIdForUpdate(principal.prospectoId())
                .orElseThrow(() -> new ApiV2Exception(HttpStatus.FORBIDDEN, "MFA_NO_ENROLADO",
                        "Debes activar Google Authenticator antes de autorizar operaciones"));

        if (!mfa.isTotpActivo()) {
            throw new ApiV2Exception(HttpStatus.FORBIDDEN, "MFA_NO_ACTIVO",
                    "Google Authenticator aún no ha sido activado para esta cuenta");
        }

        LocalDateTime ahora = LocalDateTime.now();
        if (mfa.getBloqueadoHasta() != null && mfa.getBloqueadoHasta().isAfter(ahora)) {
            throw new ApiV2Exception(HttpStatus.LOCKED, "MFA_BLOQUEADO",
                    "Autorización temporalmente bloqueada por múltiples códigos incorrectos");
        }

        String secretBase32 = cryptoService.decrypt(mfa.getSecretoCifrado(), mfa.getIvGcm());
        Optional<Long> matchedStep = totpService.verifyAndGetMatchedStep(
                secretBase32, request.codigoTotp(), mfa.getUltimoPasoUsado());

        if (matchedStep.isEmpty()) {
            int fallos = mfa.getIntentosFallidos() + 1;
            mfa.setIntentosFallidos(fallos);
            if (fallos >= MAX_TOTP_INTENTOS) {
                mfa.setBloqueadoHasta(ahora.plusMinutes(BLOQUEO_MINUTOS));
            }
            mfa.setFechaActualizacion(ahora);
            mfaTotpRepository.save(mfa);
            registrarTraza("WARN", "TOTP_OPERACION_INVALIDO", principal, 401,
                    "Código TOTP inválido para " + tipo.name() + " (fallos=" + fallos + ")");
            throw new ApiV2Exception(HttpStatus.UNAUTHORIZED, "TOTP_OPERACION_INVALIDO",
                    "Código de Google Authenticator inválido o ya utilizado");
        }

        mfa.setUltimoPasoUsado(matchedStep.get());
        mfa.setIntentosFallidos(0);
        mfa.setBloqueadoHasta(null);
        mfa.setFechaActualizacion(ahora);
        mfaTotpRepository.save(mfa);

        String tokenAutorizacion = UUID.randomUUID().toString();
        AutorizacionOperacionEntity entity = new AutorizacionOperacionEntity();
        entity.setTokenAutorizacion(tokenAutorizacion);
        entity.setProspectoId(principal.prospectoId());
        entity.setNumeroCliente(principal.numeroCliente());
        entity.setSessionId(principal.sessionId());
        entity.setTipoOperacion(tipo.name());
        entity.setPayloadHash(HashUtil.sha256Hex(request.payloadCanonica()));
        entity.setUsada(false);
        entity.setExpiraEn(ahora.plusSeconds(operacionTtlSeconds));
        entity.setFechaCreacion(ahora);
        autorizacionRepository.save(entity);
        registrarTraza("INFO", "OPERACION_AUTORIZADA_TOTP", principal, 200,
                "Autorización TOTP emitida para " + tipo.name());

        return new AutorizarOperacionTotpResponse(
                tokenAutorizacion,
                tipo.name(),
                principal.numeroCliente(),
                principal.sessionId(),
                operacionTtlSeconds
        );
    }

    @Transactional
    public boolean consumirAutorizacion(SessionPrincipalDetails principal,
                                        String tokenAutorizacion,
                                        String tipoOperacion,
                                        String payloadCanonica) {
        if (principal == null
                || principal.prospectoId() == null
                || principal.sessionId() == null
                || tokenAutorizacion == null
                || tokenAutorizacion.isBlank()) {
            return false;
        }
        TipoTransaccionSeguridad tipo = TipoTransaccionSeguridad.desdeCadena(tipoOperacion);
        String payloadHash = HashUtil.sha256Hex(payloadCanonica != null ? payloadCanonica : "");
        int actualizados = autorizacionRepository.consumirAtomicamente(
                tokenAutorizacion.trim(),
                principal.prospectoId(),
                principal.numeroCliente(),
                principal.sessionId(),
                tipo.name(),
                payloadHash,
                LocalDateTime.now()
        );
        return actualizados == 1;
    }

    @Transactional
    public boolean consumirAutorizacionPorSesion(SessionPrincipalDetails principal,
                                                 String tokenAutorizacion,
                                                 String tipoOperacion) {
        if (principal == null
                || principal.prospectoId() == null
                || principal.sessionId() == null
                || tokenAutorizacion == null
                || tokenAutorizacion.isBlank()) {
            return false;
        }
        TipoTransaccionSeguridad tipo = TipoTransaccionSeguridad.desdeCadena(tipoOperacion);
        int actualizados = autorizacionRepository.consumirAtomicamentePorSesion(
                tokenAutorizacion.trim(),
                principal.prospectoId(),
                principal.numeroCliente(),
                principal.sessionId(),
                tipo.name(),
                LocalDateTime.now()
        );
        return actualizados == 1;
    }

    @Transactional(readOnly = true)
    public boolean validarAutorizacionVigente(SessionPrincipalDetails principal,
                                              String tokenAutorizacion,
                                              String tipoOperacion,
                                              String payloadCanonica) {
        if (principal == null
                || principal.prospectoId() == null
                || principal.sessionId() == null
                || tokenAutorizacion == null
                || tokenAutorizacion.isBlank()) {
            return false;
        }
        TipoTransaccionSeguridad tipo = TipoTransaccionSeguridad.desdeCadena(tipoOperacion);
        String payloadHash = HashUtil.sha256Hex(payloadCanonica != null ? payloadCanonica : "");
        return autorizacionRepository.existeAutorizacionVigente(
                tokenAutorizacion.trim(),
                principal.prospectoId(),
                principal.numeroCliente(),
                principal.sessionId(),
                tipo.name(),
                payloadHash,
                LocalDateTime.now()
        );
    }

    @Transactional(readOnly = true)
    public boolean validarAutorizacionVigentePorSesion(SessionPrincipalDetails principal,
                                                       String tokenAutorizacion,
                                                       String tipoOperacion) {
        if (principal == null
                || principal.prospectoId() == null
                || principal.sessionId() == null
                || tokenAutorizacion == null
                || tokenAutorizacion.isBlank()) {
            return false;
        }
        TipoTransaccionSeguridad tipo = TipoTransaccionSeguridad.desdeCadena(tipoOperacion);
        return autorizacionRepository.existeAutorizacionVigentePorSesion(
                tokenAutorizacion.trim(),
                principal.prospectoId(),
                principal.numeroCliente(),
                principal.sessionId(),
                tipo.name(),
                LocalDateTime.now()
        );
    }

    private void registrarTraza(String nivel,
                                String evento,
                                SessionPrincipalDetails principal,
                                int status,
                                String mensaje) {
        if (trazabilidadService != null && principal != null) {
            trazabilidadService.registrar(
                    nivel, "MFA", evento, principal.numeroTelefono(), principal.numeroCliente(),
                    principal.sessionId(), "/api/v2/mfa/autorizar-operacion", "POST", status,
                    null, null, mensaje, null
            );
        }
    }
}
