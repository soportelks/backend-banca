package com.lksbaas.mx.dao.security;

import com.lksbaas.mx.model.security.ControlAccesoUsuario;

import java.util.Optional;

/**
 * DAO para gestionar el estado de bloqueo y contador de intentos fallidos por usuario.
 */
public interface IControlAccesoUsuarioDAO {

    Optional<ControlAccesoUsuario> obtenerPorUsuario(String identificadorUsuario);

    ControlAccesoUsuario registrarIntentoFallido(String identificadorUsuario, int maxIntentosPermitidos, String motivoBloqueo);

    void reiniciarIntentos(String identificadorUsuario);
}
