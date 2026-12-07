package com.lksbaas.mx.dao.security;

import com.lksbaas.mx.model.security.BitacoraCorreo;

import java.util.List;

/**
 * Contrato de persistencia para la bitácora de correos electrónicos enviados.
 */
public interface IBitacoraCorreoDAO {

    /**
     * Registra un evento de envío o fallo de correo en la bitácora.
     */
    void registrar(BitacoraCorreo registro);

    /**
     * Consulta los últimos envíos registrados para un usuario ordenados del más reciente al más antiguo.
     */
    List<BitacoraCorreo> listarPorUsuario(String identificadorUsuario, int limite);
}
