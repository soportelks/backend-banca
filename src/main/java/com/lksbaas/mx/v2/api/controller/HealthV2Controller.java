package com.lksbaas.mx.v2.api.controller;

import com.lksbaas.mx.v2.infrastructure.db.DatabaseResilienceService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v2/health")
public class HealthV2Controller {

    private final DatabaseResilienceService databaseResilienceService;

    public HealthV2Controller(DatabaseResilienceService databaseResilienceService) {
        this.databaseResilienceService = databaseResilienceService;
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> health() {
        Map<String, Object> estado = databaseResilienceService.getEstadoSalud();
        HttpStatus status = databaseResilienceService.isDisponible()
                ? HttpStatus.OK
                : HttpStatus.SERVICE_UNAVAILABLE;
        return ResponseEntity.status(status).body(estado);
    }
}
