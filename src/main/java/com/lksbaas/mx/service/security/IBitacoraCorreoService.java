package com.lksbaas.mx.service.security;

import com.lksbaas.mx.model.security.BitacoraCorreo;

/**
 * Servicio de auditoría para registrar todos los envíos de correo electrónico del sistema.
 */
public interface IBitacoraCorreoService {

    /**
     * Persiste una entrada en la bitácora sin propagar errores hacia el flujo principal.
     */
    void registrarEnvio(BitacoraCorreo registro);

    /**
     * Construye y registra el resultado de un envío de correo electrónico.
     */
    void registrarResultado(String usuario, String correoDestino, String remitente,
                            String tipoCorreo, String asunto, boolean exitoso,
                            int intentos, String tokenSolicitud, String detalleError,
                            boolean esEntornoPrueba);
}
