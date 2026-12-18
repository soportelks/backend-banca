package com.lksbaas.mx.service.security;

import com.lksbaas.mx.model.security.ControlAccesoUsuario;

/**
 * Servicio para controlar intentos fallidos de inicio de sesión, bloqueo automático de cuentas
 * y registro de auditoría de accesos.
 */
public interface IControlAccesoService {

    boolean estaBloqueado(String identificadorUsuario);

    ControlAccesoUsuario registrarIntentoFallido(String identificadorUsuario,
                                                 String correoElectronico,
                                                 String detalle,
                                                 String ipOrigen,
                                                 String userAgent);

    void registrarLoginExitoso(String identificadorUsuario,
                               String correoElectronico,
                               String ipOrigen,
                               String userAgent);

    void registrarEventoAcceso(String identificadorUsuario,
                               String correoElectronico,
                               String evento,
                               boolean exitoso,
                               Integer intentosFallidos,
                               String detalle,
                               String ipOrigen,
                               String userAgent);

    int getMaxIntentosPermitidos();

    default int getUmbralAlertaIntentos() {
        return 5;
    }
}
