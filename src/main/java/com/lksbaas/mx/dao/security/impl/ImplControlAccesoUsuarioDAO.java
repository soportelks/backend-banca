package com.lksbaas.mx.dao.security.impl;

import com.lksbaas.mx.dao.security.IControlAccesoUsuarioDAO;
import com.lksbaas.mx.model.security.ControlAccesoUsuario;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Optional;

/**
 * Implementación JDBC para controlar intentos fallidos y bloqueo de cuentas en seguridad.control_acceso_usuario.
 */
@Repository
public class ImplControlAccesoUsuarioDAO implements IControlAccesoUsuarioDAO {

    private final JdbcTemplate jdbcTemplate;

    private final RowMapper<ControlAccesoUsuario> rowMapper = new ControlAccesoRowMapper();

    public ImplControlAccesoUsuarioDAO(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Optional<ControlAccesoUsuario> obtenerPorUsuario(String identificadorUsuario) {
        if (identificadorUsuario == null || identificadorUsuario.isBlank()) {
            return Optional.empty();
        }
        String sql = "SELECT id, identificador_usuario, activo, intentos_fallidos, motivo_bloqueo, " +
                "fecha_ultimo_intento, fecha_bloqueo, fecha_actualizacion " +
                "FROM seguridad.control_acceso_usuario " +
                "WHERE identificador_usuario = ?";
        try {
            ControlAccesoUsuario resultado = jdbcTemplate.queryForObject(sql, rowMapper, identificadorUsuario.trim());
            return Optional.ofNullable(resultado);
        } catch (EmptyResultDataAccessException e) {
            return Optional.empty();
        }
    }

    @Override
    public ControlAccesoUsuario registrarIntentoFallido(String identificadorUsuario,
                                                        int maxIntentosPermitidos,
                                                        String motivoBloqueo) {
        String usuario = identificadorUsuario.trim();
        int limite = Math.max(1, maxIntentosPermitidos);

        String sql = """
                INSERT INTO seguridad.control_acceso_usuario
                    (identificador_usuario, activo, intentos_fallidos, motivo_bloqueo, fecha_ultimo_intento, fecha_bloqueo, fecha_actualizacion)
                VALUES
                    (?, TRUE, 1, NULL, NOW(), NULL, NOW())
                ON CONFLICT (identificador_usuario) DO UPDATE SET
                    activo = CASE
                        WHEN seguridad.control_acceso_usuario.activo = FALSE THEN FALSE
                        WHEN (CASE WHEN seguridad.control_acceso_usuario.intentos_fallidos >= ? THEN 1 ELSE seguridad.control_acceso_usuario.intentos_fallidos + 1 END) >= ? THEN FALSE
                        ELSE TRUE
                    END,
                    intentos_fallidos = CASE
                        WHEN seguridad.control_acceso_usuario.activo = TRUE AND seguridad.control_acceso_usuario.intentos_fallidos >= ? THEN 1
                        ELSE seguridad.control_acceso_usuario.intentos_fallidos + 1
                    END,
                    motivo_bloqueo = CASE
                        WHEN seguridad.control_acceso_usuario.activo = FALSE THEN COALESCE(seguridad.control_acceso_usuario.motivo_bloqueo, ?)
                        WHEN (CASE WHEN seguridad.control_acceso_usuario.intentos_fallidos >= ? THEN 1 ELSE seguridad.control_acceso_usuario.intentos_fallidos + 1 END) >= ? THEN ?
                        ELSE NULL
                    END,
                    fecha_ultimo_intento = NOW(),
                    fecha_bloqueo = CASE
                        WHEN seguridad.control_acceso_usuario.activo = FALSE THEN COALESCE(seguridad.control_acceso_usuario.fecha_bloqueo, NOW())
                        WHEN (CASE WHEN seguridad.control_acceso_usuario.intentos_fallidos >= ? THEN 1 ELSE seguridad.control_acceso_usuario.intentos_fallidos + 1 END) >= ? THEN NOW()
                        ELSE NULL
                    END,
                    fecha_actualizacion = NOW()
                RETURNING id, identificador_usuario, activo, intentos_fallidos, motivo_bloqueo, fecha_ultimo_intento, fecha_bloqueo, fecha_actualizacion
                """;

        return jdbcTemplate.queryForObject(
                sql,
                rowMapper,
                usuario,
                limite,
                limite,
                limite,
                motivoBloqueo,
                limite,
                limite,
                motivoBloqueo,
                limite,
                limite
        );
    }

    @Override
    public void reiniciarIntentos(String identificadorUsuario) {
        if (identificadorUsuario == null || identificadorUsuario.isBlank()) {
            return;
        }
        String sql = "UPDATE seguridad.control_acceso_usuario " +
                "SET intentos_fallidos = 0, motivo_bloqueo = NULL, fecha_bloqueo = NULL, fecha_actualizacion = NOW() " +
                "WHERE identificador_usuario = ? AND activo = TRUE";
        jdbcTemplate.update(sql, identificadorUsuario.trim());
    }

    private static class ControlAccesoRowMapper implements RowMapper<ControlAccesoUsuario> {
        @Override
        public ControlAccesoUsuario mapRow(ResultSet rs, int rowNum) throws SQLException {
            ControlAccesoUsuario item = new ControlAccesoUsuario();
            item.setId(rs.getLong("id"));
            item.setIdentificadorUsuario(rs.getString("identificador_usuario"));
            item.setActivo(rs.getBoolean("activo"));
            item.setIntentosFallidos(rs.getInt("intentos_fallidos"));
            item.setMotivoBloqueo(rs.getString("motivo_bloqueo"));

            Timestamp ultimoIntento = rs.getTimestamp("fecha_ultimo_intento");
            if (ultimoIntento != null) {
                item.setFechaUltimoIntento(ultimoIntento.toLocalDateTime());
            }

            Timestamp bloqueo = rs.getTimestamp("fecha_bloqueo");
            if (bloqueo != null) {
                item.setFechaBloqueo(bloqueo.toLocalDateTime());
            }

            Timestamp actualizacion = rs.getTimestamp("fecha_actualizacion");
            if (actualizacion != null) {
                item.setFechaActualizacion(actualizacion.toLocalDateTime());
            }
            return item;
        }
    }
}
