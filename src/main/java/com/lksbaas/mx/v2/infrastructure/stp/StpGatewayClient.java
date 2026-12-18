package com.lksbaas.mx.v2.infrastructure.stp;

import java.util.Map;

/**
 * Puerto de comunicación desacoplado hacia la pasarela STP.
 */
public interface StpGatewayClient {

    Map<String, Object> registrarOrden(Map<String, Object> payload);

    Map<String, Object> consultarSaldo(Map<String, Object> payload);

    Map<String, Object> consultarComprobante(Map<String, Object> payload);
}
