package com.lksbaas.mx.v2.api.advice;

import com.lksbaas.mx.v2.infrastructure.db.DatabaseResilienceService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

/**
 * Maneja fallos de conectividad a PostgreSQL en controladores (/tesoreria, /catalogo, etc.)
 * activando la reconexión automática y respondiendo 503 JSON sin caer el servicio.
 */
@RestControllerAdvice(basePackages = "com.lksbaas.mx.controller")
@Order(Ordered.HIGHEST_PRECEDENCE)
public class DatabaseExceptionAdvice {

    private final DatabaseResilienceService databaseResilienceService;

    public DatabaseExceptionAdvice(
            @Autowired(required = false) DatabaseResilienceService databaseResilienceService) {
        this.databaseResilienceService = databaseResilienceService;
    }

    @ExceptionHandler({
            CannotGetJdbcConnectionException.class,
            DataAccessResourceFailureException.class,
            TransientDataAccessException.class
    })
    public ResponseEntity<Map<String, Object>> handleDatabaseUnavailable(Exception ex) {
        if (databaseResilienceService != null) {
            databaseResilienceService.marcarCaida(ex.getMessage());
        }
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "codigo", "1",
                        "errorCode", "SERVICIO_BD_NO_DISPONIBLE",
                        "mensaje", "Base de datos temporalmente no disponible. Reconectando automáticamente, intenta de nuevo en unos segundos."
                ));
    }
}
