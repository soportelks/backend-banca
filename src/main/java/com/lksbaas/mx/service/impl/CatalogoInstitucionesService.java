package com.lksbaas.mx.service.impl;

import com.lksbaas.mx.v2.api.dto.InstitucionSpeiDto;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class CatalogoInstitucionesService {

    private static final String SQL_LISTAR_INSTITUCIONES = """
            SELECT clave, participante
            FROM spei.catalogo_instituciones
            WHERE clave IS NOT NULL AND participante IS NOT NULL
            ORDER BY participante ASC
            """;

    private final JdbcTemplate jdbcTemplate;

    public CatalogoInstitucionesService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<InstitucionSpeiDto> listarInstituciones() {
        return jdbcTemplate.query(
                SQL_LISTAR_INSTITUCIONES,
                (rs, rowNum) -> {
                    Integer clave = rs.getInt("clave");
                    String participante = rs.getString("participante");
                    String nombreLimpio = participante != null ? participante.trim() : "";
                    return new InstitucionSpeiDto(clave, nombreLimpio, calcularInicioClabe(clave));
                }
        );
    }

    static String calcularInicioClabe(Integer clave) {
        if (clave == null) {
            return "";
        }
        String texto = String.valueOf(Math.abs(clave));
        if (texto.length() >= 3) {
            return texto.substring(texto.length() - 3);
        }
        return String.format("%03d", Math.abs(clave));
    }
}
