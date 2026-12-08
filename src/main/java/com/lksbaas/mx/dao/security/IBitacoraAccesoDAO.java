package com.lksbaas.mx.dao.security;

import com.lksbaas.mx.model.security.BitacoraAcceso;

/**
 * DAO para persistir eventos de auditoría de acceso en seguridad.bitacora_accesos.
 */
public interface IBitacoraAccesoDAO {

    void registrar(BitacoraAcceso registro);
}
