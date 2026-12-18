package com.lksbaas.mx.v2.infrastructure.stp;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Implementación emulada de la pasarela STP para entornos locales y de pruebas.
 */
@Component
@ConditionalOnProperty(name = "stp.emulacion.enabled", havingValue = "true")
public class EmulatedStpGatewayClient implements StpGatewayClient {

    @Override
    public Map<String, Object> registrarOrden(Map<String, Object> payload) {
        Map<String, Object> respuesta = new HashMap<>();
        respuesta.put("codigo", 0);
        respuesta.put("mensaje", "Operación emulada registrada correctamente en STP");
        respuesta.put("idStp", UUID.randomUUID().toString());
        respuesta.put("emulado", true);
        return respuesta;
    }

    @Override
    public Map<String, Object> consultarSaldo(Map<String, Object> payload) {
        Map<String, Object> respuesta = new HashMap<>();
        respuesta.put("codigo", 0);
        respuesta.put("mensaje", "Consulta emulada exitosa");
        respuesta.put("saldo", "0.00");
        respuesta.put("emulado", true);
        return respuesta;
    }

    @Override
    public Map<String, Object> consultarComprobante(Map<String, Object> payload) {
        Map<String, Object> respuesta = new HashMap<>();
        respuesta.put("codigo", 0);
        respuesta.put("mensaje", "Comprobante emulado disponible");
        respuesta.put("emulado", true);
        return respuesta;
    }
}
