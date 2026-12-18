package com.lksbaas.mx.v2.infrastructure.totp;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class TotpServiceTest {

    private final TotpService totpService = new TotpService(1);

    @Test
    @DisplayName("Genera secreto Base32 válido y URI otpauth compatible con Google Authenticator")
    void debeGenerarSecretoYUriValida() {
        String secret = totpService.generateSecretBase32();
        assertNotNull(secret);
        assertEquals(32, secret.length());
        assertTrue(secret.matches("^[A-Z2-7]+$"));

        String uri = totpService.buildOtpAuthUri("RDAM-Banca", "usuario@empresa.com", secret);
        assertTrue(uri.startsWith("otpauth://totp/RDAM-Banca:usuario%40empresa.com?"));
        assertTrue(uri.contains("secret=" + secret));
        assertTrue(uri.contains("digits=6"));
        assertTrue(uri.contains("period=30"));
    }

    @Test
    @DisplayName("Valida código TOTP en ventana y bloquea reuso en el mismo paso temporal (anti-replay)")
    void debeValidarYPrevenirReplay() {
        String secret = totpService.generateSecretBase32();
        long epochSeconds = 1_700_000_010L;
        long step = epochSeconds / 30L;
        String code = totpService.generateCodeAtStep(secret, step);

        Optional<Long> primera = totpService.verifyAndGetMatchedStep(secret, code, epochSeconds, null);
        assertTrue(primera.isPresent());
        assertEquals(step, primera.get());

        // Replay del mismo código en el mismo paso o anterior debe fallar
        Optional<Long> replay = totpService.verifyAndGetMatchedStep(secret, code, epochSeconds, primera.get());
        assertTrue(replay.isEmpty());

        // Siguiente paso debe volver a aceptar
        String nextCode = totpService.generateCodeAtStep(secret, step + 1);
        Optional<Long> siguiente = totpService.verifyAndGetMatchedStep(secret, nextCode, epochSeconds + 30, primera.get());
        assertTrue(siguiente.isPresent());
        assertEquals(step + 1, siguiente.get());
    }

    @Test
    @DisplayName("Rechaza códigos con formato inválido o incorrectos")
    void debeRechazarCodigoInvalido() {
        String secret = totpService.generateSecretBase32();
        assertTrue(totpService.verifyAndGetMatchedStep(secret, "abc123", 1_700_000_010L, null).isEmpty());
        assertTrue(totpService.verifyAndGetMatchedStep(secret, "12345", 1_700_000_010L, null).isEmpty());
        assertTrue(totpService.verifyAndGetMatchedStep(secret, null, 1_700_000_010L, null).isEmpty());
    }
}
