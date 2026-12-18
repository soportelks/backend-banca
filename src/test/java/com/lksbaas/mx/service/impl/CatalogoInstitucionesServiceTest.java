package com.lksbaas.mx.service.impl;

import com.lksbaas.mx.v2.api.dto.InstitucionSpeiDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.sql.ResultSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CatalogoInstitucionesServiceTest {

    @Mock
    private JdbcTemplate jdbcTemplate;

    @InjectMocks
    private CatalogoInstitucionesService service;

    @Test
    @DisplayName("calcularInicioClabe extrae los últimos 3 dígitos con padding si aplica")
    void testCalcularInicioClabe() {
        assertEquals("001", CatalogoInstitucionesService.calcularInicioClabe(2001));
        assertEquals("012", CatalogoInstitucionesService.calcularInicioClabe(40012));
        assertEquals("646", CatalogoInstitucionesService.calcularInicioClabe(90646));
        assertEquals("007", CatalogoInstitucionesService.calcularInicioClabe(7));
    }

    @Test
    @DisplayName("listarInstituciones mapea clave, participante limpio e inicioClabe desde JdbcTemplate")
    @SuppressWarnings("unchecked")
    void testListarInstituciones() throws Exception {
        ResultSet rs1 = mock(ResultSet.class);
        when(rs1.getInt("clave")).thenReturn(40012);
        when(rs1.getString("participante")).thenReturn(" BBVA MEXICO ");

        ResultSet rs2 = mock(ResultSet.class);
        when(rs2.getInt("clave")).thenReturn(90646);
        when(rs2.getString("participante")).thenReturn("STP");

        when(jdbcTemplate.query(anyString(), any(RowMapper.class))).thenAnswer(inv -> {
            RowMapper<InstitucionSpeiDto> rowMapper = inv.getArgument(1);
            return List.of(rowMapper.mapRow(rs1, 0), rowMapper.mapRow(rs2, 1));
        });

        List<InstitucionSpeiDto> lista = service.listarInstituciones();

        assertEquals(2, lista.size());
        assertEquals(new InstitucionSpeiDto(40012, "BBVA MEXICO", "012"), lista.get(0));
        assertEquals(new InstitucionSpeiDto(90646, "STP", "646"), lista.get(1));
    }
}
