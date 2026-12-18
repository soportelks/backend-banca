package com.lksbaas.mx.service.security;

/**
 * Servicio para el envío de alertas de seguridad por correo ante múltiples
 * intentos fallidos de acceso y bloqueo preventivo de cuenta.
 */
public interface IAlertaSeguridadEmailService {

    void enviarAlertaIntentosFallidos(String usuario,
                                      String correoElectronico,
                                      int intentosActuales,
                                      int maxIntentos,
                                      String ipOrigen,
                                      String userAgent);

    void enviarAlertaCuentaBloqueada(String usuario,
                                     String correoElectronico,
                                     int maxIntentos,
                                     String ipOrigen,
                                     String userAgent);
}
