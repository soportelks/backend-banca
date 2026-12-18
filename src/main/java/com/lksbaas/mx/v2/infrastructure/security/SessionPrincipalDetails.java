package com.lksbaas.mx.v2.infrastructure.security;

/**
 * Detalles de la sesión autenticada v2 adjuntos al SecurityContext.
 */
public record SessionPrincipalDetails(
        Integer prospectoId,
        String numeroCliente,
        String numeroTelefono,
        String sessionId,
        String jti,
        String scope
) {
}
