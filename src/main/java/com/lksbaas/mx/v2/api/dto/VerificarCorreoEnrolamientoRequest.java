package com.lksbaas.mx.v2.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Verificación del código enviado al correo antes de generar y mostrar el QR de Google Authenticator.
 */
public record VerificarCorreoEnrolamientoRequest(
        @NotBlank(message = "El challengeId es obligatorio")
        @Size(max = 64, message = "challengeId inválido")
        String challengeId,

        @NotBlank(message = "El código de verificación por correo es obligatorio")
        @Pattern(regexp = "^\\d{6}$", message = "El código de correo debe tener 6 dígitos")
        String codigoCorreo
) {
}
