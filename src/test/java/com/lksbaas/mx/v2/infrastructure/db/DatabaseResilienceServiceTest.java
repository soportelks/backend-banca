package com.lksbaas.mx.v2.infrastructure.db;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DatabaseResilienceServiceTest {

    @Mock
    private DataSource dataSource;

    @InjectMocks
    private DatabaseResilienceService service;

    @Test
    @DisplayName("verificarYReconectar marca caida sin lanzar excepcion y se recupera cuando vuelve la BD")
    void testCaidaYReconexionExitosa() throws Exception {
        assertTrue(service.isDisponible());

        // Simular caída de BD en dos intentos consecutivos
        when(dataSource.getConnection()).thenThrow(new SQLException("Connection refused"));
        assertDoesNotThrow(() -> service.verificarYReconectar());
        assertFalse(service.isDisponible());
        assertEquals(1L, service.getEstadoSalud().get("intentosReconexion"));
        assertNotNull(service.getEstadoSalud().get("caidaDesde"));

        assertDoesNotThrow(() -> service.verificarYReconectar());
        assertFalse(service.isDisponible());
        assertEquals(2L, service.getEstadoSalud().get("intentosReconexion"));

        // Simular recuperación de PostgreSQL
        Connection conn = mock(Connection.class);
        PreparedStatement stmt = mock(PreparedStatement.class);
        ResultSet rs = mock(ResultSet.class);
        doReturn(conn).when(dataSource).getConnection();
        when(conn.prepareStatement("SELECT 1")).thenReturn(stmt);
        when(stmt.executeQuery()).thenReturn(rs);
        when(rs.next()).thenReturn(true);

        assertDoesNotThrow(() -> service.verificarYReconectar());
        assertTrue(service.isDisponible());

        Map<String, Object> salud = service.getEstadoSalud();
        assertEquals("UP", salud.get("status"));
        assertEquals("UP", salud.get("database"));
        assertEquals(0L, salud.get("intentosReconexion"));
        assertNull(salud.get("caidaDesde"));
    }
}
