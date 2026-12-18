package com.lksbaas.mx.v2.application.service;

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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AutorizacionOperacionTotpServiceTest {

    @Mock
    private UsuarioMfaTotpJpaRepository mfaTotpRepository;
    @Mock
    private AutorizacionOperacionJpaRepository autorizacionRepository;

    private AesGcmCryptoService cryptoService;
    private TotpService totpService;
    private AutorizacionOperacionTotpService service;

    @BeforeEach
    void setUp() {
        cryptoService = new AesGcmCryptoService("TestMfaAes256KeyParaPruebasUnitarias2026");
        totpService = new TotpService(1);
        service = new AutorizacionOperacionTotpService(
                mfaTotpRepository, autorizacionRepository, cryptoService, totpService, 120L);
    }

    @Test
    @DisplayName("Impide autorizar si numeroClienteEsperado no corresponde al cliente de la sesión")
    void debeRechazarClienteDistinto() {
        SessionPrincipalDetails principalClienteA = new SessionPrincipalDetails(
                10, "CLI-A", "5511111111", "sess-A", "jti-A", "FULL");

        ApiV2Exception ex = assertThrows(ApiV2Exception.class, () -> service.autorizarOperacion(
                principalClienteA,
                new AutorizarOperacionTotpRequest("TRANSFERENCIA_SPEI", "123456",
                        "SPEI|CLI-B|1000.00|012180001234567890", "CLI-B")
        ));

        assertEquals("CLIENTE_NO_CORRESPONDE", ex.getErrorCode());
        verifyNoInteractions(mfaTotpRepository, autorizacionRepository);
    }

    @Test
    @DisplayName("Emite y consume autorización ligada al cliente, sesión y payload exacto; bloquea replay")
    void debeEmitirYConsumirAtomicamenteSinReplay() {
        String secret = totpService.generateSecretBase32();
        AesGcmCryptoService.EncryptedSecret enc = cryptoService.encrypt(secret);
        UsuarioMfaTotpEntity mfa = new UsuarioMfaTotpEntity();
        mfa.setProspectoId(10);
        mfa.setNumeroCliente("CLI-A");
        mfa.setSecretoCifrado(enc.cipherTextBase64());
        mfa.setIvGcm(enc.ivBase64());
        mfa.setTotpActivo(true);

        long step = Instant.now().getEpochSecond() / 30L;
        String code = totpService.generateCodeAtStep(secret, step);
        SessionPrincipalDetails principal = new SessionPrincipalDetails(
                10, "CLI-A", "5511111111", "sess-A", "jti-A", "FULL");
        String payload = "SPEI|CLI-A|2500.00|012180001234567890";

        when(mfaTotpRepository.findByProspectoIdForUpdate(10)).thenReturn(Optional.of(mfa));

        AutorizarOperacionTotpResponse resp = service.autorizarOperacion(
                principal,
                new AutorizarOperacionTotpRequest("TRANSFERENCIA_SPEI", code, payload, "CLI-A")
        );

        assertEquals("CLI-A", resp.numeroCliente());
        assertEquals("sess-A", resp.sessionId());
        assertEquals(step, mfa.getUltimoPasoUsado());

        ArgumentCaptor<AutorizacionOperacionEntity> cap = ArgumentCaptor.forClass(AutorizacionOperacionEntity.class);
        verify(autorizacionRepository).save(cap.capture());
        assertEquals(HashUtil.sha256Hex(payload), cap.getValue().getPayloadHash());

        // Mismo código TOTP en el mismo paso temporal no debe volver a funcionar
        ApiV2Exception replayEx = assertThrows(ApiV2Exception.class, () -> service.autorizarOperacion(
                principal,
                new AutorizarOperacionTotpRequest("TRANSFERENCIA_SPEI", code, payload, "CLI-A")
        ));
        assertEquals("TOTP_OPERACION_INVALIDO", replayEx.getErrorCode());

        // Consumo atómico exitoso sólo cuando todo coincide
        when(autorizacionRepository.existeAutorizacionVigente(
                eq(resp.tokenAutorizacion()), eq(10), eq("CLI-A"), eq("sess-A"),
                eq("TRANSFERENCIA_SPEI"), eq(HashUtil.sha256Hex(payload)), any()))
                .thenReturn(true);
        assertTrue(service.validarAutorizacionVigente(principal, resp.tokenAutorizacion(), "TRANSFERENCIA_SPEI", payload));
        assertFalse(service.validarAutorizacionVigente(
                principal, resp.tokenAutorizacion(), "TRANSFERENCIA_SPEI", "SPEI|CLI-A|9999.00|012180001234567890"));

        when(autorizacionRepository.consumirAtomicamente(
                eq(resp.tokenAutorizacion()), eq(10), eq("CLI-A"), eq("sess-A"),
                eq("TRANSFERENCIA_SPEI"), eq(HashUtil.sha256Hex(payload)), any()))
                .thenReturn(1);
        assertTrue(service.consumirAutorizacion(principal, resp.tokenAutorizacion(), "TRANSFERENCIA_SPEI", payload));

        // Consumo desde sesión de otro cliente o payload alterado falla
        SessionPrincipalDetails otroCliente = new SessionPrincipalDetails(
                20, "CLI-B", "5522222222", "sess-B", "jti-B", "FULL");
        assertFalse(service.consumirAutorizacion(otroCliente, resp.tokenAutorizacion(), "TRANSFERENCIA_SPEI", payload));
    }
}
