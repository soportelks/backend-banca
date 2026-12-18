package com.lksbaas.mx.v2.infrastructure.stp;

/**
 * Excepción controlada para errores de conectividad o respuesta de STP.
 */
public class StpGatewayException extends RuntimeException {

    public StpGatewayException(String message) {
        super(message);
    }

    public StpGatewayException(String message, Throwable cause) {
        super(message, cause);
    }
}
