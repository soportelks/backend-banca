package com.lksbaas.mx.v2.api.dto;

/**
 * Respuesta de autenticación v2 (nunca expone entidades de base de datos ni secretos).
 */
public record LoginV2Response(
        String estado,
        String mensaje,
        String accessToken,
        String refreshToken,
        Long expiresInSeconds,
        String sessionId,
        String scope,
        String challengeId,
        String destinatarioEnmascarado,
        boolean requiereCambioContrasena,
        String numeroCliente,
        String nombreCompleto,
        boolean sesionAnteriorCerrada
) {
    public LoginV2Response(
            String estado,
            String mensaje,
            String accessToken,
            String refreshToken,
            Long expiresInSeconds,
            String sessionId,
            String scope,
            String challengeId,
            String destinatarioEnmascarado,
            boolean requiereCambioContrasena,
            String numeroCliente,
            String nombreCompleto) {
        this(estado, mensaje, accessToken, refreshToken, expiresInSeconds, sessionId, scope,
                challengeId, destinatarioEnmascarado, requiereCambioContrasena, numeroCliente, nombreCompleto, false);
    }

    public LoginV2Response sinRefreshTokenEnBody() {
        if (refreshToken == null) {
            return this;
        }
        return new LoginV2Response(
                estado, mensaje, accessToken, null, expiresInSeconds, sessionId, scope,
                challengeId, destinatarioEnmascarado, requiereCambioContrasena, numeroCliente, nombreCompleto,
                sesionAnteriorCerrada
        );
    }
}
