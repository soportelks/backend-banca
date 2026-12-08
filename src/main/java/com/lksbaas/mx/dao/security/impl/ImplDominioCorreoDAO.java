package com.lksbaas.mx.dao.security.impl;

import com.lksbaas.mx.dao.security.IDominioCorreoDAO;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Implementación JDBC para consultar los dominios de correo permitidos en seguridad.dominios_correo_permitidos.
 */
@Repository
public class ImplDominioCorreoDAO implements IDominioCorreoDAO {

    private final JdbcTemplate jdbcTemplate;

    public ImplDominioCorreoDAO(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public boolean estaDominioPermitido(String dominio) {
        if (dominio == null || dominio.isBlank()) {
            return false;
        }
        String sql = "SELECT COUNT(*) FROM seguridad.dominios_correo_permitidos " +
                "WHERE LOWER(dominio) = LOWER(?) AND activo = TRUE";
        Integer count = jdbcTemplate.queryForObject(sql, Integer.class, dominio.trim());
        return count != null && count > 0;
    }
}
