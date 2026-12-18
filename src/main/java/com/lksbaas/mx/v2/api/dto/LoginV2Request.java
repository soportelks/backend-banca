package com.lksbaas.mx.v2.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Solicitud de inicio de sesión v2.
 */
public record LoginV2Request(
        @NotBlank(message = "El número de teléfono es obligatorio")
        @Pattern(regexp = "^[1-9]\\d{9}$", message = "El número de teléfono debe tener exactamente 10 dígitos válidos")
        String numeroTelefono,

        @NotBlank(message = "La contraseña es obligatoria")
        @Size(min = 1, max = 64, message = "La contraseña no debe exceder 64 caracteres")
        String contrasena,

        @Pattern(regexp = "^$|^\\d{6}$", message = "El código TOTP debe tener 6 dígitos")
        String codigoTotp,

        @Size(max = 128, message = "Identificador de pestaña inválido")
        String tabId
) {
}
