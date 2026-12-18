package com.lksbaas.mx.v2.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Solicitud de autorización transaccional con Google Authenticator vinculada al cliente y operación exacta.
 */
public record AutorizarOperacionTotpRequest(
        @NotBlank(message = "El tipo de operación es obligatorio")
        @Size(max = 50, message = "Tipo de operación inválido")
        String tipoOperacion,

        @NotBlank(message = "El código TOTP es obligatorio")
        @Pattern(regexp = "^\\d{6}$", message = "El código TOTP debe tener 6 dígitos")
        String codigoTotp,

        @NotBlank(message = "El detalle canónico de la operación es obligatorio")
        @Size(max = 16384, message = "Detalle de operación excede el límite permitido")
        String payloadCanonica,

        @Size(max = 50, message = "Número de cliente esperado inválido")
        String numeroClienteEsperado
) {
}
