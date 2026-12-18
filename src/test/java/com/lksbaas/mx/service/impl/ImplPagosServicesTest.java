package com.lksbaas.mx.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.lksbaas.mx.exception.CodigoSeguridadException;
import com.lksbaas.mx.model.Prospecto;
import com.lksbaas.mx.model.security.TipoTransaccionSeguridad;
import com.lksbaas.mx.service.IDinamicoService;
import com.lksbaas.mx.service.security.SeguridadTransaccionalHelper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ImplPagosServicesTest {

    @Mock
    private IDinamicoService service;

    @Mock
    private ImplUtilsServices utils;

    @Mock
    private ImplSaldoServices saldos;

    @Mock
    private ImplFirmaServices firma;

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Mock
    private ImplComicionesServices comiciones;

    @Mock
    private SeguridadTransaccionalHelper seguridadHelper;

    @InjectMocks
    private ImplPagosServices pagosServices;

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    @DisplayName("enviarPagos en modo emulado STP retorna respuesta emulada valida")
    void testEnviarPagos_Emulado() {
        ReflectionTestUtils.setField(pagosServices, "stpEmulacionEnabled", true);

        ObjectNode json = mapper.createObjectNode();
        json.put("monto", "100.00");

        String resp = pagosServices.enviarPagos(json);
        assertNotNull(resp);
        assertTrue(resp.contains("MOCK"));
    }

    @Test
    @DisplayName("registrarSPEI sobrescribe ordenante con JWT, calcula saldo en servidor y normaliza antes de firmar")
    void testRegistrarSPEI_NormalizaYSobrescribeOrdenante() throws Exception {
        ImplPagosServices spyPagos = Mockito.spy(pagosServices);

        Prospecto autenticado = new Prospecto();
        autenticado.setNumeroCliente("1001");
        autenticado.setClabe("646180606500000424");
        autenticado.setNombreProspecto("APC ASESORIA INTEGRAL CONTABLE  - FISCAL");

        when(seguridadHelper.obtenerProspectoAutenticado()).thenReturn(autenticado);
        when(seguridadHelper.resolverTipoCuenta("646180606500000424")).thenReturn("40");
        when(seguridadHelper.resolverNombreOrdenante(autenticado)).thenReturn("APC ASESORIA INTEGRAL CONTABLE - FISCAL");
        when(comiciones.obtenerComisionesPorNumeroCliente("1001")).thenReturn(Map.of(
                "codigo", 0,
                "info", List.of(Map.of("estatus", true, "comision_spei", "10.00", "saldo_minimo", "100.00"))
        ));
        when(utils.obtenerFechaOperacion()).thenReturn(Map.of("fechaOperacion", "20261113"));
        when(utils.generarUltimaClaveRastreo()).thenReturn(Map.of("nuevaClave", "646RDAMB2026111300000127"));
        when(saldos.validarSaldoCliente("1001", new BigDecimal("6248.40"), 1)).thenReturn(true);
        doCallRealMethod().when(firma).normalizarPagoStp(any());
        doCallRealMethod().when(firma).generarCadenaFirma(any());
        when(firma.firmarDatos(any())).thenReturn("FIRMA_TEST");
        doReturn("{\"resultado\":{\"descripcionError\":\"Error validando la firma\",\"id\":0}}")
                .when(spyPagos).enviarPagos(any());

        ObjectNode pago = mapper.createObjectNode();
        pago.put("conceptoPago", "pago");
        pago.put("cuentaOrdenante", "646180606500000000"); // intento de suplantar concentradora
        pago.put("cuentaBeneficiario", "012028015499143465");
        pago.put("empresa", "CAJA_RDAM");
        pago.put("institucionContraparte", "40012");
        pago.put("institucionOperante", "90646");
        pago.put("monto", "6136.8");
        pago.put("nombreBeneficiario", "Edgar Falcon");
        pago.put("nombreOrdenante", "CAJA POPULAR RDAM");
        pago.put("referenciaNumerica", "1451166");
        pago.put("rfcCurpBeneficiario", "ND");
        pago.put("rfcCurpOrdenante", "ND");
        pago.put("tipoCuentaBeneficiario", "40");
        pago.put("tipoCuentaOrdenante", "40");
        pago.put("tipoPago", "1");

        ObjectNode clienteFalso = mapper.createObjectNode();
        clienteFalso.putObject("datos").put("numero_cliente", "9999").put("montoConComicion", 1);

        ObjectNode root = mapper.createObjectNode();
        root.put("tokenAutorizacion", "tok-valido-1");
        root.set("pago", pago);
        root.set("cliente", clienteFalso);

        String respJson = spyPagos.registrarSPEI(root);
        JsonNode resp = mapper.readTree(respJson);

        String expectedPayload = "SPEI|1001|012028015499143465|6136.80|pago";
        verify(seguridadHelper).exigirAutorizacionVigente(
                TipoTransaccionSeguridad.TRANSFERENCIA_SPEI, "tok-valido-1", expectedPayload);
        verify(seguridadHelper).exigirYConsumirAutorizacion(
                TipoTransaccionSeguridad.TRANSFERENCIA_SPEI, "tok-valido-1", expectedPayload);
        assertEquals("646180606500000424", pago.get("cuentaOrdenante").asText());
        assertEquals("6136.80", pago.get("monto").asText());
        assertEquals("APC ASESORIA INTEGRAL CONTABLE - FISCAL", pago.get("nombreOrdenante").asText());
        verify(firma).firmarDatos(argThat(cadena ->
                cadena.contains("|6136.80|1|") && cadena.contains("|APC ASESORIA INTEGRAL CONTABLE - FISCAL|646180606500000424|")));
        assertEquals("1", resp.get("codigo").asText());
        assertEquals("Error validando la firma", resp.get("mensaje").asText());
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("registrarSPEI rechaza operacion sin tokenAutorizacion o payload alterado antes de consultar saldo o enviar a STP")
    void testRegistrarSPEI_SinTokenAutorizacion() {
        Prospecto autenticado = new Prospecto();
        autenticado.setNumeroCliente("1001");
        autenticado.setClabe("646180606500000424");
        when(seguridadHelper.obtenerProspectoAutenticado()).thenReturn(autenticado);

        ObjectNode sinToken = mapper.createObjectNode();
        sinToken.putObject("pago").put("monto", "10.00");
        assertThrows(CodigoSeguridadException.class, () -> pagosServices.registrarSPEI(sinToken));

        when(utils.obtenerFechaOperacion()).thenReturn(Map.of("fechaOperacion", "20261113"));
        when(utils.generarUltimaClaveRastreo()).thenReturn(Map.of("nuevaClave", "646RDAMB2026111300000127"));
        doThrow(new CodigoSeguridadException("Autorización por código de seguridad inválida, expirada o ya utilizada."))
                .when(seguridadHelper).exigirAutorizacionVigente(
                        eq(TipoTransaccionSeguridad.TRANSFERENCIA_SPEI), eq("tok-alterado"), any());

        ObjectNode pagoAlterado = mapper.createObjectNode();
        pagoAlterado.put("conceptoPago", "pago");
        pagoAlterado.put("cuentaBeneficiario", "012028015499143465");
        pagoAlterado.put("institucionContraparte", "40012");
        pagoAlterado.put("monto", "10.00");
        pagoAlterado.put("nombreBeneficiario", "Edgar Falcon");
        pagoAlterado.put("referenciaNumerica", "1451166");

        ObjectNode conTokenAlterado = mapper.createObjectNode();
        conTokenAlterado.put("tokenAutorizacion", "tok-alterado");
        conTokenAlterado.set("pago", pagoAlterado);

        assertThrows(CodigoSeguridadException.class, () -> pagosServices.registrarSPEI(conTokenAlterado));
        verify(saldos, Mockito.never()).validarSaldoCliente(any(), any(), anyInt());
    }
}

