package com.lksbaas.mx.dao.security.impl;

import com.lksbaas.mx.dao.security.IBitacoraCorreoDAO;
import com.lksbaas.mx.model.security.BitacoraCorreo;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;

/**
 * Implementación JDBC para persistir la bitácora de correos en seguridad.bitacora_correos.
 */
@Repository
public class ImplBitacoraCorreoDAO implements IBitacoraCorreoDAO {

    private final JdbcTemplate jdbcTemplate;

    public ImplBitacoraCorreoDAO(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    private final RowMapper<BitacoraCorreo> rowMapper = new BitacoraCorreoRowMapper();

    @Override
    public void registrar(BitacoraCorreo registro) {
        String sql = "INSERT INTO seguridad.bitacora_correos " +
                "(identificador_usuario, correo_destino, remitente, tipo_correo, asunto, " +
                "estado, intentos, token_solicitud, detalle_error, es_entorno_prueba, fecha_envio) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, COALESCE(?, NOW()))";

        Timestamp fechaEnvio = registro.getFechaEnvio() != null
                ? Timestamp.valueOf(registro.getFechaEnvio())
                : null;

        jdbcTemplate.update(sql,
                registro.getIdentificadorUsuario(),
                registro.getCorreoDestino(),
                registro.getRemitente(),
                registro.getTipoCorreo(),
                registro.getAsunto(),
                registro.getEstado(),
                registro.getIntentos(),
                registro.getTokenSolicitud(),
                registro.getDetalleError(),
                registro.isEsEntornoPrueba(),
                fechaEnvio
        );
    }

    @Override
    public List<BitacoraCorreo> listarPorUsuario(String identificadorUsuario, int limite) {
        int lim = Math.max(1, Math.min(limite, 200));
        String sql = "SELECT id, identificador_usuario, correo_destino, remitente, tipo_correo, asunto, " +
                "estado, intentos, token_solicitud, detalle_error, es_entorno_prueba, fecha_envio " +
                "FROM seguridad.bitacora_correos " +
                "WHERE identificador_usuario = ? " +
                "ORDER BY fecha_envio DESC LIMIT ?";
        return jdbcTemplate.query(sql, rowMapper, identificadorUsuario, lim);
    }

    private static class BitacoraCorreoRowMapper implements RowMapper<BitacoraCorreo> {
        @Override
        public BitacoraCorreo mapRow(ResultSet rs, int rowNum) throws SQLException {
            BitacoraCorreo item = new BitacoraCorreo();
            item.setId(rs.getLong("id"));
            item.setIdentificadorUsuario(rs.getString("identificador_usuario"));
            item.setCorreoDestino(rs.getString("correo_destino"));
            item.setRemitente(rs.getString("remitente"));
            item.setTipoCorreo(rs.getString("tipo_correo"));
            item.setAsunto(rs.getString("asunto"));
            item.setEstado(rs.getString("estado"));
            item.setIntentos(rs.getInt("intentos"));
            item.setTokenSolicitud(rs.getString("token_solicitud"));
            item.setDetalleError(rs.getString("detalle_error"));
            item.setEsEntornoPrueba(rs.getBoolean("es_entorno_prueba"));

            Timestamp fecha = rs.getTimestamp("fecha_envio");
            if (fecha != null) {
                item.setFechaEnvio(fecha.toLocalDateTime());
            }
            return item;
        }
    }
}
