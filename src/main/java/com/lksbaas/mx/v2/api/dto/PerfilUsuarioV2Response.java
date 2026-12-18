package com.lksbaas.mx.v2.api.dto;

/**
 * Perfil seguro del usuario autenticado v2 (nunca incluye contraseña, secreto MFA ni saldo cacheado).
 */
public record PerfilUsuarioV2Response(
        Integer prospectoId,
        String numeroCliente,
        String nombreCompleto,
        String correoEnmascarado,
        String clabe,
        boolean requiereCambioContrasena,
        boolean totpActivo
) {
}
