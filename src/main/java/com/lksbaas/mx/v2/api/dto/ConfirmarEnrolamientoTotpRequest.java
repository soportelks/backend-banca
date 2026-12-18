package com.lksbaas.mx.v2.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Confirmación de activación TOTP con el primer código generado en Google Authenticator.
 */
public record ConfirmarEnrolamientoTotpRequest(
        @NotBlank(message = "El challengeId es obligatorio")
        @Size(max = 64, message = "challengeId inválido")
        String challengeId,

        @NotBlank(message = "El código de Google Authenticator es obligatorio")
        @Pattern(regexp = "^\\d{6}$", message = "El código TOTP debe tener 6 dígitos")
        String codigoTotp,

        @Size(max = 128, message = "Identificador de pestaña inválido")
        String tabId
) {
}
