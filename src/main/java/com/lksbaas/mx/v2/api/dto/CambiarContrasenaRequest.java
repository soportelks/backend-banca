package com.lksbaas.mx.v2.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Solicitud de actualización de contraseña temporal o voluntaria.
 */
public record CambiarContrasenaRequest(
        @NotBlank(message = "La contraseña actual es obligatoria")
        @Size(min = 1, max = 64, message = "La contraseña actual no debe exceder 64 caracteres")
        String contrasenaActual,

        @NotBlank(message = "La nueva contraseña es obligatoria")
        @Size(min = 8, max = 64, message = "La nueva contraseña debe tener entre 8 y 64 caracteres")
        String nuevaContrasena,

        @Pattern(regexp = "^(\\d{6})?$", message = "El código de Google Authenticator debe tener 6 dígitos")
        String codigoTotp
) {
    public CambiarContrasenaRequest(String contrasenaActual, String nuevaContrasena) {
        this(contrasenaActual, nuevaContrasena, null);
    }
}
