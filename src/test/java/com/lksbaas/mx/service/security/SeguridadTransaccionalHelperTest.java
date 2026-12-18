package com.lksbaas.mx.service.security;

import com.lksbaas.mx.exception.CodigoSeguridadException;
import com.lksbaas.mx.model.security.TipoTransaccionSeguridad;
import com.lksbaas.mx.service.ProspectoService;
import com.lksbaas.mx.v2.application.service.AutorizacionOperacionTotpService;
import com.lksbaas.mx.v2.infrastructure.security.SessionPrincipalDetails;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SeguridadTransaccionalHelperTest {

    @Mock
    private ProspectoService prospectoService;

    @Mock
    private ICodigoSeguridadService codigoSeguridadService;

    @Mock
    private AutorizacionOperacionTotpService autorizacionTotpService;

    @InjectMocks
    private SeguridadTransaccionalHelper helper;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private SessionPrincipalDetails autenticarV2() {
        SessionPrincipalDetails principal = new SessionPrincipalDetails(
                7, "7", "5512345678", "sess-1", "jti-1", "FULL_ACCESS"
        );
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                "5512345678", null, Collections.emptyList()
        );
        auth.setDetails(principal);
        SecurityContextHolder.getContext().setAuthentication(auth);
        return principal;
    }

    @Test
    @DisplayName("exigirYConsumirAutorizacion consume token TOTP v2 ligado al payloadCanonica sin usar servicio legacy de correo")
    void testExigirYConsumirAutorizacion_V2() {
        SessionPrincipalDetails principal = autenticarV2();
        String payload = SeguridadTransaccionalHelper.construirPayloadSpeiIndividual(
                "7", "012180001234567890", new BigDecimal("1500.5"), "Pago   factura  1"
        );
        assertEquals("SPEI|7|012180001234567890|1500.50|Pago factura 1", payload);

        when(autorizacionTotpService.consumirAutorizacion(principal, "tok-v2", "TRANSFERENCIA_SPEI", payload))
                .thenReturn(true);

        assertDoesNotThrow(() -> helper.exigirYConsumirAutorizacion(
                TipoTransaccionSeguridad.TRANSFERENCIA_SPEI, " tok-v2 ", payload));
        verify(autorizacionTotpService).consumirAutorizacion(principal, "tok-v2", "TRANSFERENCIA_SPEI", payload);
        verifyNoInteractions(codigoSeguridadService);

        String payloadAlterado = SeguridadTransaccionalHelper.construirPayloadSpeiIndividual(
                "7", "012180009999999999", new BigDecimal("1500.50"), "Pago factura 1"
        );
        when(autorizacionTotpService.consumirAutorizacion(principal, "tok-v2", "TRANSFERENCIA_SPEI", payloadAlterado))
                .thenReturn(false);
        assertThrows(
                CodigoSeguridadException.class,
                () -> helper.exigirYConsumirAutorizacion(
                        TipoTransaccionSeguridad.TRANSFERENCIA_SPEI, "tok-v2", payloadAlterado)
        );
    }

    @Test
    @DisplayName("exigirAutorizacionVigente valida token TOTP v2 ligado a payloadCanonica y rechaza tokens o payloads invalidos")
    void testExigirAutorizacionVigente_V2() {
        SessionPrincipalDetails principal = autenticarV2();
        String payloadMasivo = SeguridadTransaccionalHelper.construirPayloadDispersionMasiva(
                "7", 2, new BigDecimal("300.00"), List.of("012180001234567890:100.00", "012180001234567891:200.00")
        );
        assertEquals("DISPERSION_MASIVA|7|2|300.00|012180001234567890:100.00;012180001234567891:200.00", payloadMasivo);

        when(autorizacionTotpService.validarAutorizacionVigente(principal, "tok-v2", "DISPERSION_MASIVA", payloadMasivo))
                .thenReturn(true);

        assertDoesNotThrow(() -> helper.exigirAutorizacionVigente(
                TipoTransaccionSeguridad.DISPERSION_MASIVA, "tok-v2", payloadMasivo));
        verify(autorizacionTotpService).validarAutorizacionVigente(principal, "tok-v2", "DISPERSION_MASIVA", payloadMasivo);
        verifyNoInteractions(codigoSeguridadService);

        when(autorizacionTotpService.validarAutorizacionVigente(principal, "tok-expirado", "DISPERSION_MASIVA", payloadMasivo))
                .thenReturn(false);
        assertThrows(
                CodigoSeguridadException.class,
                () -> helper.exigirAutorizacionVigente(
                        TipoTransaccionSeguridad.DISPERSION_MASIVA, "tok-expirado", payloadMasivo)
        );
    }
}
