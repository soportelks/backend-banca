package com.lksbaas.mx.v2.api.dto;

/**
 * Token de autorización atómico emitido para una sola operación del cliente autenticado.
 */
public record AutorizarOperacionTotpResponse(
        String tokenAutorizacion,
        String tipoOperacion,
        String numeroCliente,
        String sessionId,
        long expiraEnSegundos
) {
}
