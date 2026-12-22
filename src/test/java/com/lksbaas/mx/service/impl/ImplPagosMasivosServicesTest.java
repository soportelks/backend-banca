package com.lksbaas.mx.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.lksbaas.mx.exception.CodigoSeguridadException;
import com.lksbaas.mx.model.Prospecto;
import com.lksbaas.mx.model.security.TipoTransaccionSeguridad;
import com.lksbaas.mx.service.IDinamicoService;
import com.lksbaas.mx.service.security.SeguridadTransaccionalHelper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ImplPagosMasivosServicesTest {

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
    private ImplPagosMasivosServices pagosMasivosServices;

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    @DisplayName("quitarComillasExtremos elimina comillas en extremos respetando cadenas vacias y comillas individuales")
    void testQuitarComillasExtremos() {
        assertNull(ReflectionTestUtils.invokeMethod(ImplPagosMasivosServices.class, "quitarComillasExtremos", (Object) null));
        assertEquals("", ReflectionTestUtils.invokeMethod(ImplPagosMasivosServices.class, "quitarComillasExtremos", ""));
        assertEquals("", ReflectionTestUtils.invokeMethod(ImplPagosMasivosServices.class, "quitarComillasExtremos", "\""));
        assertEquals("", ReflectionTestUtils.invokeMethod(ImplPagosMasivosServices.class, "quitarComillasExtremos", "\"\""));
        assertEquals("test", ReflectionTestUtils.invokeMethod(ImplPagosMasivosServices.class, "quitarComillasExtremos", "\"test\""));
        assertEquals("test", ReflectionTestUtils.invokeMethod(ImplPagosMasivosServices.class, "quitarComillasExtremos", "test"));
        assertEquals("test", ReflectionTestUtils.invokeMethod(ImplPagosMasivosServices.class, "quitarComillasExtremos", "\"test"));
        assertEquals("test", ReflectionTestUtils.invokeMethod(ImplPagosMasivosServices.class, "quitarComillasExtremos", "test\""));
        assertEquals("te\"st", ReflectionTestUtils.invokeMethod(ImplPagosMasivosServices.class, "quitarComillasExtremos", "\"te\"st\""));
        assertEquals("\"", ReflectionTestUtils.invokeMethod(ImplPagosMasivosServices.class, "quitarComillasExtremos", "\"\"\""));
    }

    @Test
    @DisplayName("enviarPagos en modo emulado STP retorna respuesta emulada valida")
    void testEnviarPagos_Emulado() {
        ReflectionTestUtils.setField(pagosMasivosServices, "stpEmulacionEnabled", true);

        ObjectNode json = mapper.createObjectNode();
        json.put("monto", "500.00");

        String resp = pagosMasivosServices.enviarPagos(json);
        assertNotNull(resp);
        assertTrue(resp.contains("MOCK"));
    }

    @Test
    @DisplayName("registrarSPEI masivo exige tokenAutorizacion DISPERSION_MASIVA y payloadCanonica exacto")
    void testRegistrarSpeiMasivo_ExigeToken() {
        Prospecto p = new Prospecto();
        p.setNumeroCliente("1001");
        p.setClabe("646180606500000424");

        when(seguridadHelper.obtenerProspectoAutenticado()).thenReturn(p);

        ObjectNode sinToken = mapper.createObjectNode();
        ArrayNode pagosSinToken = sinToken.putArray("pago");
        pagosSinToken.addObject().put("monto", "50.00");
        assertThrows(CodigoSeguridadException.class, () -> pagosMasivosServices.registrarSPEI(sinToken));

        when(seguridadHelper.resolverTipoCuenta("646180606500000424")).thenReturn("40");
        when(seguridadHelper.resolverNombreOrdenante(p)).thenReturn("EMPRESA TEST");
        when(utils.obtenerFechaOperacion()).thenReturn(Map.of("fechaOperacion", "20261218"));
        String expectedPayload = "DISPERSION_MASIVA|1001|1|50.00|012028015499143465:50.00";
        doThrow(new CodigoSeguridadException("Autorización por código de seguridad inválida"))
                .when(seguridadHelper).exigirAutorizacionVigente(
                        eq(TipoTransaccionSeguridad.DISPERSION_MASIVA), eq("tok-alterado"), eq(expectedPayload));

        ObjectNode conToken = mapper.createObjectNode();
        conToken.put("tokenAutorizacion", "tok-alterado");
        ObjectNode item = conToken.putArray("pago").addObject();
        item.put("cuentaBeneficiario", "012028015499143465");
        item.put("institucionContraparte", "40012");
        item.put("nombreBeneficiario", "BENEFICIARIO UNO");
        item.put("conceptoPago", "NOMINA");
        item.put("referenciaNumerica", "123456");
        item.put("monto", "50.00");

        assertThrows(CodigoSeguridadException.class, () -> pagosMasivosServices.registrarSPEI(conToken));
    }

    @Test
    @DisplayName("consultarCooldown utiliza cliente y cuenta del JWT autenticado")
    void testConsultarCooldown_UsaClienteJwt() throws Exception {
        Prospecto p = new Prospecto();
        p.setNumeroCliente("1001");
        p.setClabe("646180606500000424");
        when(seguridadHelper.obtenerProspectoAutenticado()).thenReturn(p);

        String resp = pagosMasivosServices.consultarCooldown(mapper.createObjectNode());
        assertNotNull(resp);
        assertTrue(mapper.readTree(resp).has("bloqueado"));
    }

    @Test
    @DisplayName("registrarSPEI masivo rechaza lotes que superan 250 ordenes")
    void testRegistrarSpeiMasivo_RechazaMasDe250Ordenes() {
        Prospecto p = new Prospecto();
        p.setNumeroCliente("1001");
        p.setClabe("646180606500000424");

        when(seguridadHelper.obtenerProspectoAutenticado()).thenReturn(p);
        when(seguridadHelper.resolverTipoCuenta("646180606500000424")).thenReturn("40");
        when(seguridadHelper.resolverNombreOrdenante(p)).thenReturn("EMPRESA TEST");
        when(utils.obtenerFechaOperacion()).thenReturn(Map.of("fechaOperacion", "20261218"));

        ObjectNode root = mapper.createObjectNode();
        root.put("tokenAutorizacion", "token-valido");
        ArrayNode pagos = root.putArray("pago");
        for (int i = 0; i < 251; i++) {
            pagos.addObject().put("monto", "10.00");
        }

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> pagosMasivosServices.registrarSPEI(root)
        );
        assertTrue(ex.getMessage().contains("250"));
    }

    @Test
    @DisplayName("registrarSPEI masivo asigna rfcCurpOrdenante ND y defaults STP cuando el front no los envia")
    void testRegistrarSpeiMasivo_AsignaDefaultsStpYFirma() throws Exception {
        ReflectionTestUtils.setField(pagosMasivosServices, "stpEmulacionEnabled", true);
        ReflectionTestUtils.setField(pagosMasivosServices, "queryInsertarDispersionesMasivo", "SELECT spei.crud_orden_masivo(?::jsonb)");

        Prospecto p = new Prospecto();
        p.setNumeroCliente("31");
        p.setClabe("646180606500000893");

        when(seguridadHelper.obtenerProspectoAutenticado()).thenReturn(p);
        when(seguridadHelper.resolverTipoCuenta("646180606500000893")).thenReturn("40");
        when(seguridadHelper.resolverNombreOrdenante(p)).thenReturn("SEFINOM S.A. de C.V.");
        when(utils.obtenerFechaOperacion()).thenReturn(Map.of("fechaOperacion", "20261222"));
        when(utils.generarUltimaClaveRastreo()).thenReturn(Map.of("nuevaClave", "646RDAMB2026122200001508"));
        when(utils.obtenerNumeroSecuencialDesdeClave("646RDAMB2026122200001508")).thenReturn("1508");
        when(jdbcTemplate.update(anyString(), any(Object[].class))).thenReturn(1);
        when(saldos.validarSaldoCliente(eq("31"), any(), eq(1))).thenReturn(true);
        when(firma.generarCadenaFirma(any(ObjectNode.class))).thenAnswer(inv -> {
            ImplFirmaServices realFirma = new ImplFirmaServices();
            return realFirma.generarCadenaFirma(inv.getArgument(0));
        });
        when(firma.firmarDatos(anyString())).thenReturn("FIRMA_OK");
        when(service.execQueryDinamico1Param(any(), anyString()))
                .thenReturn("{\"id\":101,\"monto\":100.00}");

        ObjectNode request = mapper.createObjectNode();
        request.put("idempotencyKey", "LOTE_31_TEST_DEFAULTS");
        request.put("tokenAutorizacion", "tok-valido");
        ObjectNode item = request.putArray("pago").addObject();
        item.put("nombreBeneficiario", "JUAN PEREZ");
        item.put("cuentaBeneficiario", "012028015499143465");
        item.put("institucionContraparte", "40012");
        item.put("monto", "100.00");
        item.put("conceptoPago", "NOMINA");
        item.put("referenciaNumerica", "123456");
        item.put("tipoCuentaBeneficiario", "40");
        // Omitidos intencionalmente igual que TransferenciasPage.tsx:
        // rfcCurpOrdenante, rfcCurpBeneficiario, institucionOperante, tipoPago, empresa, latitud, longitud

        String resp = pagosMasivosServices.registrarSPEI(request);
        assertNotNull(resp);
        var jsonResp = mapper.readTree(resp);
        assertEquals("0", jsonResp.get("codigo").asText());
        assertEquals(1, jsonResp.get("exitosos").asInt());
        assertEquals(0, jsonResp.get("fallidos").asInt());

        ArgumentCaptor<ObjectNode> captor = ArgumentCaptor.forClass(ObjectNode.class);
        verify(firma).generarCadenaFirma(captor.capture());
        ObjectNode ordenFirmada = captor.getValue();
        assertEquals("ND", ordenFirmada.get("rfcCurpOrdenante").asText());
        assertEquals("ND", ordenFirmada.get("rfcCurpBeneficiario").asText());
        assertEquals("90646", ordenFirmada.get("institucionOperante").asText());
        assertEquals("1", ordenFirmada.get("tipoPago").asText());
        assertEquals("CAJA_RDAM", ordenFirmada.get("empresa").asText());
        assertEquals("0.0", ordenFirmada.get("latitud").asText());
        assertEquals("0.0", ordenFirmada.get("longitud").asText());
    }
}
