package com.lksbaas.mx.service.security;

/**
 * Servicio para validar que los correos destinatarios pertenezcan a dominios autorizados en base de datos.
 */
public interface IDominioCorreoService {

    String extraerDominio(String correo);

    boolean esCorreoPermitido(String correo);

    void validarCorreoPermitido(String correo, String identificadorUsuario, String tipoOperacion);
}
