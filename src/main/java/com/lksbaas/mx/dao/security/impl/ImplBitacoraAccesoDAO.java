package com.lksbaas.mx.dao.security.impl;

import com.lksbaas.mx.dao.security.IBitacoraAccesoDAO;
import com.lksbaas.mx.model.security.BitacoraAcceso;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;

/**
 * Implementación JDBC para persistir eventos en seguridad.bitacora_accesos.
 */
@Repository
public class ImplBitacoraAccesoDAO implements IBitacoraAccesoDAO {

    private final JdbcTemplate jdbcTemplate;

    public ImplBitacoraAccesoDAO(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void registrar(BitacoraAcceso registro) {
        String sql = "INSERT INTO seguridad.bitacora_accesos " +
                "(identificador_usuario, correo_electronico, evento, exitoso, intentos_fallidos, " +
                "detalle, ip_origen, user_agent, fecha_evento) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, COALESCE(?, NOW()))";

        Timestamp fechaEvento = registro.getFechaEvento() != null
                ? Timestamp.valueOf(registro.getFechaEvento())
                : null;

        jdbcTemplate.update(sql,
                registro.getIdentificadorUsuario(),
                registro.getCorreoElectronico(),
                registro.getEvento(),
                registro.isExitoso(),
                registro.getIntentosFallidos(),
                registro.getDetalle(),
                registro.getIpOrigen(),
                registro.getUserAgent(),
                fechaEvento
        );
    }
}
