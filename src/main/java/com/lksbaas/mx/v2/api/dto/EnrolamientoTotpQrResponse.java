package com.lksbaas.mx.v2.api.dto;

/**
 * Datos para configurar Google Authenticator tras haber validado el correo del usuario.
 */
public record EnrolamientoTotpQrResponse(
        String challengeId,
        String otpauthUri,
        String secretoManual,
        String issuer,
        String cuenta,
        long expiraEnSegundos
) {
}
