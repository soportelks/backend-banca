package com.lksbaas.mx.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.lksbaas.mx.exception.CodigoSeguridadException;
import com.lksbaas.mx.model.Prospecto;
import com.lksbaas.mx.service.security.IBitacoraCorreoService;
import com.lksbaas.mx.service.security.IDominioCorreoService;
import com.lksbaas.mx.service.security.SeguridadTransaccionalHelper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ComprobantesServiceTest {

    @Mock
    private ImplFirmaServices firma;

    @Mock
    private IBitacoraCorreoService bitacoraCorreoService;

    @Mock
    private IDominioCorreoService dominioCorreoService;

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Mock
    private SeguridadTransaccionalHelper seguridadHelper;

    @InjectMocks
    private ComprobantesService comprobantesService;

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    @DisplayName("comprobantePagoSTP bloquea IDOR cuando la orden no pertenece a la CLABE autenticada")
    void testComprobantePagoSTP_IdorBloqueado() {
        Prospecto prospecto = new Prospecto();
        prospecto.setClabe("646180606500000385");
        when(seguridadHelper.obtenerProspectoAutenticado()).thenReturn(prospecto);
        when(jdbcTemplate.queryForObject(
                anyString(),
                eq(Integer.class),
                eq("646RDAMC2026121152930000"),
                eq(20261211),
                eq("646180606500000385"),
                eq("646180606500000385")))
                .thenReturn(0);

        ObjectNode datos = mapper.createObjectNode();
        datos.put("claveRastreo", "646RDAMC2026121152930000");
        datos.put("fechaOperacion", 20261211);

        assertThrows(CodigoSeguridadException.class, () -> comprobantesService.comprobantePagoSTP(datos));
        verifyNoInteractions(firma);
    }

    @Test
    @DisplayName("comprobantePagoSTP firma y devuelve JSON limpio cuando pertenece al cliente (modo emulado)")
    void testComprobantePagoSTP_PropioEmulado() throws Exception {
        ReflectionTestUtils.setField(comprobantesService, "stpEmulacionEnabled", true);

        Prospecto prospecto = new Prospecto();
        prospecto.setClabe("646180606500000385");
        when(seguridadHelper.obtenerProspectoAutenticado()).thenReturn(prospecto);
        when(jdbcTemplate.queryForObject(
                anyString(),
                eq(Integer.class),
                eq("646RDAMC2026121152930000"),
                eq(20261211),
                eq("646180606500000385"),
                eq("646180606500000385")))
                .thenReturn(1);
        when(firma.firmarDatos("||CAJA_RDAM|646RDAMC2026121152930000||20261211||"))
                .thenReturn("FIRMA_MOCK");

        ObjectNode datos = mapper.createObjectNode();
        datos.put("claveRastreo", "646RDAMC2026121152930000");
        datos.put("fechaOperacion", "20261211");

        String respuesta = comprobantesService.comprobantePagoSTP(datos);
        JsonNode json = mapper.readTree(respuesta);

        verify(firma).firmarDatos("||CAJA_RDAM|646RDAMC2026121152930000||20261211||");
        assertTrue(json.hasNonNull("mensaje"));
        assertEquals("Comprobante emulado en modo prueba STP", json.get("mensaje").asText());
        assertTrue(!json.has("estado"));
        assertTrue(!json.has("folio"));
    }
}
