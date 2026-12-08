package com.lksbaas.mx.service.security;

/**
 * Servicio de bitácora para registrar eventos de acceso, intentos fallidos,
 * bloqueos de cuentas y rechazos por dominio de correo.
 */
public interface IBitacoraAccesoService {

    void registrarEvento(String identificadorUsuario,
                         String correoElectronico,
                         String evento,
                         boolean exitoso,
                         Integer intentosFallidos,
                         String detalle,
                         String ipOrigen,
                         String userAgent);
}
