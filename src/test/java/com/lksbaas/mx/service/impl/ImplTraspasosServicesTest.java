package com.lksbaas.mx.service.impl;

import com.lksbaas.mx.exception.CodigoSeguridadException;
import com.lksbaas.mx.exception.ErrorOperacionException;
import com.lksbaas.mx.model.Prospecto;
import com.lksbaas.mx.model.security.TipoTransaccionSeguridad;
import com.lksbaas.mx.service.security.SeguridadTransaccionalHelper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ImplTraspasosServicesTest {

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Mock
    private SeguridadTransaccionalHelper seguridadHelper;

    @Mock
    private ImplSaldoServices saldos;

    @InjectMocks
    private ImplTraspasosServices traspasosServices;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(traspasosServices, "usuarioTraspasos", "usr-traspaso");
        ReflectionTestUtils.setField(traspasosServices, "cveSucursal", "TIJ");
        ReflectionTestUtils.setField(traspasosServices, "cveCaja", "01TIJ");
        ReflectionTestUtils.setField(traspasosServices, "zonaMexico", "America/Mexico_City");
    }

    @Test
    @DisplayName("procesarMovimientoTraspaso exige tokenAutorizacion TRASPASO ligado a payloadCanonica antes de validar saldo o mover dinero")
    void testTraspaso_SinToken() {
        Prospecto p = new Prospecto();
        p.setNumeroCliente("1001");
        when(seguridadHelper.obtenerProspectoAutenticado()).thenReturn(p);

        Map<String, Object> reqSinToken = Map.of("tipoCuentaOrigen", "0002", "tipoCuentaDestino", "0001", "monto", 100);
        assertThrows(CodigoSeguridadException.class, () -> traspasosServices.procesarMovimientoTraspaso(reqSinToken));

        doThrow(new CodigoSeguridadException("Autorización inválida"))
                .when(seguridadHelper).exigirYConsumirAutorizacion(
                        TipoTransaccionSeguridad.TRASPASO, "tok-mal", "TRASPASO|1001|0002|1001|0001|100.00");
        Map<String, Object> reqAlterado = Map.of(
                "tokenAutorizacion", "tok-mal",
                "tipoCuentaOrigen", "0002",
                "tipoCuentaDestino", "0001",
                "monto", 100
        );
        assertThrows(CodigoSeguridadException.class, () -> traspasosServices.procesarMovimientoTraspaso(reqAlterado));
        verifyNoInteractions(saldos, jdbcTemplate);
    }

    @Test
    @DisplayName("procesarMovimientoTraspaso rechaza cuando el saldo es insuficiente")
    void testTraspaso_SaldoInsuficiente() {
        Prospecto p = new Prospecto();
        p.setNumeroCliente("1001");
        when(seguridadHelper.obtenerProspectoAutenticado()).thenReturn(p);
        when(saldos.validarSaldoCliente("1001", new BigDecimal("250.00"), 1)).thenReturn(false);

        Map<String, Object> req = Map.of(
                "tokenAutorizacion", "tok-1",
                "tipoCuentaOrigen", "0002",
                "tipoCuentaDestino", "0001",
                "monto", "250"
        );
        Map<String, Object> resp = traspasosServices.procesarMovimientoTraspaso(req);
        assertEquals(1, resp.get("codigo"));
        assertTrue(resp.get("error").toString().contains("Saldo insuficiente"));
        verifyNoInteractions(jdbcTemplate);
    }

    @Test
    @DisplayName("procesarMovimientoTraspaso ejecuta retiro y abono atomicamente")
    void testTraspaso_ExitoPropiasYTerceros() {
        Prospecto p = new Prospecto();
        p.setNumeroCliente("1001");
        when(seguridadHelper.obtenerProspectoAutenticado()).thenReturn(p);
        when(saldos.validarSaldoCliente("1001", new BigDecimal("150.00"), 1)).thenReturn(true);
        when(jdbcTemplate.execute(any(ConnectionCallback.class)))
                .thenReturn("{0,OK,10,20}")
                .thenReturn("{0,OK,11,21}");

        Map<String, Object> req = Map.of(
                "tokenAutorizacion", "tok-ok",
                "tipoCuentaOrigen", "0002",
                "tipoCuentaDestino", "0002",
                "cveClienteDestino", "2002",
                "monto", "150"
        );

        Map<String, Object> resp = traspasosServices.procesarMovimientoTraspaso(req);
        assertEquals(0, resp.get("codigo"));
        verify(seguridadHelper).exigirYConsumirAutorizacion(
                TipoTransaccionSeguridad.TRASPASO, "tok-ok", "TRASPASO|1001|0002|2002|0002|150.00");
        verify(jdbcTemplate, times(2)).execute(any(ConnectionCallback.class));
    }

    @Test
    @DisplayName("procesarMovimientoTraspaso lanza ErrorOperacionException para revertir si falla el abono")
    void testTraspaso_FallaAbonoRevierte() {
        Prospecto p = new Prospecto();
        p.setNumeroCliente("1001");
        when(seguridadHelper.obtenerProspectoAutenticado()).thenReturn(p);
        when(saldos.validarSaldoCliente("1001", new BigDecimal("150.00"), 1)).thenReturn(true);
        when(jdbcTemplate.execute(any(ConnectionCallback.class)))
                .thenReturn("{0,OK,10,20}")
                .thenReturn("{1,ERROR}");

        Map<String, Object> req = Map.of(
                "tokenAutorizacion", "tok-ok",
                "tipoCuentaOrigen", "0002",
                "tipoCuentaDestino", "0001",
                "monto", "150"
        );

        assertThrows(ErrorOperacionException.class, () -> traspasosServices.procesarMovimientoTraspaso(req));
    }
}
