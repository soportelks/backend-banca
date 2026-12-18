package com.lksbaas.mx.v2.api.dto;

import jakarta.validation.constraints.Size;

/**
 * Solicitud opcional de renovación y rotación de Access + Refresh Token (prioriza cookie HttpOnly).
 */
public record RefreshTokenRequest(
        @Size(min = 16, max = 256, message = "refreshToken inválido")
        String refreshToken,

        @Size(max = 128, message = "Identificador de pestaña inválido")
        String tabId
) {
}
