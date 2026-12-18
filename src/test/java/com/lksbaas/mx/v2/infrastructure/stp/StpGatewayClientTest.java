package com.lksbaas.mx.v2.infrastructure.stp;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class StpGatewayClientTest {

    @Test
    @DisplayName("EmulatedStpGatewayClient responde sin realizar llamadas externas")
    void emulacionRetornaRespuestasControladas() {
        StpGatewayClient client = new EmulatedStpGatewayClient();

        Map<String, Object> orden = client.registrarOrden(Map.of("monto", 100));
        assertEquals(0, orden.get("codigo"));
        assertEquals(true, orden.get("emulado"));
        assertNotNull(orden.get("idStp"));

        assertEquals(0, client.consultarSaldo(Map.of()).get("codigo"));
        assertEquals(0, client.consultarComprobante(Map.of()).get("codigo"));
    }

    @Test
    @DisplayName("HttpStpGatewayClient falla de forma controlada cuando la URL no está configurada")
    void httpClientValidaUrl() {
        HttpStpGatewayClient client = new HttpStpGatewayClient("", "http://localhost/saldos", "http://localhost/comp", 500, 500);
        assertThrows(StpGatewayException.class, () -> client.registrarOrden(Map.of("monto", 10)));
    }
}
