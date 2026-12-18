package com.lksbaas.mx.v2.infrastructure.db;

import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Monitor continuo de disponibilidad y reconexión automática a PostgreSQL.
 * Evita que el microservicio caiga o sature hilos cuando la base de datos se reinicia o desconecta.
 */
@Service
public class DatabaseResilienceService {

    private static final Logger log = LoggerFactory.getLogger(DatabaseResilienceService.class);

    private final DataSource dataSource;
    private final AtomicBoolean disponible = new AtomicBoolean(true);
    private final AtomicLong intentosReconexion = new AtomicLong(0);
    private volatile Instant caidaDesde;

    public DatabaseResilienceService(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Scheduled(fixedDelayString = "${db.reconnect.interval-ms:10000}")
    public void verificarYReconectar() {
        try (Connection conn = dataSource.getConnection();
             PreparedStatement stmt = conn.prepareStatement("SELECT 1")) {
            stmt.setQueryTimeout(3);
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    marcarRecuperada();
                    return;
                }
            }
            marcarRecuperada();
        } catch (SQLException | RuntimeException e) {
            marcarCaida(e.getMessage());
        }
    }

    public boolean isDisponible() {
        return disponible.get();
    }

    public void marcarCaida(String motivo) {
        if (disponible.compareAndSet(true, false)) {
            caidaDesde = Instant.now();
        }
        long intento = intentosReconexion.incrementAndGet();
        desalojarConexionesMuertas();
        log.warn("Base de datos no disponible (intento #{}). Reintentando automáticamente... Motivo: {}",
                intento, resumirMotivo(motivo));
    }

    public Map<String, Object> getEstadoSalud() {
        boolean up = disponible.get();
        Map<String, Object> estado = new LinkedHashMap<>();
        estado.put("status", up ? "UP" : "DEGRADED");
        estado.put("database", up ? "UP" : "DOWN");
        estado.put("intentosReconexion", intentosReconexion.get());
        estado.put("caidaDesde", caidaDesde != null ? caidaDesde.toString() : null);
        return estado;
    }

    private void marcarRecuperada() {
        boolean estabaCaida = disponible.compareAndSet(false, true);
        Instant inicioCaida = caidaDesde;
        caidaDesde = null;
        long intentos = intentosReconexion.getAndSet(0);
        if (estabaCaida) {
            long duracionMs = inicioCaida != null ? Duration.between(inicioCaida, Instant.now()).toMillis() : 0L;
            log.info("Conexión a PostgreSQL restablecida después de {} intentos ({} ms).", intentos, duracionMs);
        }
    }

    private void desalojarConexionesMuertas() {
        if (dataSource instanceof HikariDataSource hikari) {
            try {
                HikariPoolMXBean poolMXBean = hikari.getHikariPoolMXBean();
                if (poolMXBean != null) {
                    poolMXBean.softEvictConnections();
                }
            } catch (Exception ignored) {
                // Evita interrumpir el ciclo de reconexión si el pool aún no expone MXBean
            }
        }
    }

    private String resumirMotivo(String motivo) {
        if (motivo == null || motivo.isBlank()) {
            return "Sin conexión";
        }
        String limpio = motivo.replaceAll("\\s+", " ").trim();
        return limpio.length() > 160 ? limpio.substring(0, 160) : limpio;
    }
}
