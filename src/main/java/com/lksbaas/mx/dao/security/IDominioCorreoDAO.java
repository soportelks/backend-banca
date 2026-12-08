package com.lksbaas.mx.dao.security;

/**
 * DAO para consultar la lista blanca de dominios de correo permitidos en esquema seguridad.
 */
public interface IDominioCorreoDAO {

    /**
     * Verifica si el dominio indicado existe y está activo en seguridad.dominios_correo_permitidos.
     *
     * @param dominio Dominio en minúsculas (sin '@')
     * @return true si está permitido y activo
     */
    boolean estaDominioPermitido(String dominio);
}
