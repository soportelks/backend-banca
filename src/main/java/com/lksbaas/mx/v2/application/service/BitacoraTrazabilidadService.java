package com.lksbaas.mx.v2.application.service;

import com.lksbaas.mx.v2.domain.entity.BitacoraTrazabilidadEntity;
import com.lksbaas.mx.v2.domain.repository.BitacoraTrazabilidadJpaRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Servicio fail-safe de trazabilidad persistente en PostgreSQL (seguridad.bitacora_trazabilidad)
 * con transacción independiente REQUIRES_NEW para garantizar auditoría incluso si falla el flujo principal.
 */
@Service
public class BitacoraTrazabilidadService {

    private static final Logger log = LoggerFactory.getLogger(BitacoraTrazabilidadService.class);
    private static final int MAX_STACK_LENGTH = 4000;

    private final BitacoraTrazabilidadJpaRepository repository;

    public BitacoraTrazabilidadService(BitacoraTrazabilidadJpaRepository repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String registrar(String nivel,
                            String categoria,
                            String evento,
                            String identificadorUsuario,
                            String numeroCliente,
                            String sessionId,
                            String ruta,
                            String metodoHttp,
                            Integer codigoHttp,
                            String ipOrigen,
                            String userAgent,
                            String mensaje,
                            String detalle) {
        String traceId = UUID.randomUUID().toString();
        try {
            BitacoraTrazabilidadEntity entity = new BitacoraTrazabilidadEntity();
            entity.setTraceId(traceId);
            entity.setNivel(normalizar(nivel, "INFO", 16));
            entity.setCategoria(normalizar(categoria, "GENERAL", 40));
            entity.setEvento(normalizar(evento, "EVENTO", 80));
            entity.setIdentificadorUsuario(recorte(identificadorUsuario, 100));
            entity.setNumeroCliente(recorte(numeroCliente, 50));
            entity.setSessionId(recorte(sessionId, 64));
            entity.setRuta(recorte(ruta, 160));
            entity.setMetodoHttp(recorte(metodoHttp, 10));
            entity.setCodigoHttp(codigoHttp);
            entity.setIpOrigen(recorte(ipOrigen, 64));
            entity.setUserAgent(recorte(userAgent, 255));
            entity.setMensaje(recorte(mensaje, 500));
            entity.setDetalle(recorte(detalle, MAX_STACK_LENGTH));
            entity.setFechaEvento(LocalDateTime.now());
            repository.save(entity);
        } catch (Exception ex) {
            log.error("Fallo guardando trazabilidad en BD [traceId={}, evento={}]: {}",
                    traceId, evento, ex.getMessage());
        }
        return traceId;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String registrarError(String categoria,
                                 String evento,
                                 String identificadorUsuario,
                                 String numeroCliente,
                                 String sessionId,
                                 String ruta,
                                 String metodoHttp,
                                 Integer codigoHttp,
                                 String ipOrigen,
                                 String userAgent,
                                 Throwable throwable) {
        String mensaje = throwable != null ? throwable.getClass().getSimpleName() + ": " + throwable.getMessage() : null;
        String stack = throwable != null ? extractStackTrace(throwable) : null;
        return registrar("ERROR", categoria, evento, identificadorUsuario, numeroCliente, sessionId,
                ruta, metodoHttp, codigoHttp, ipOrigen, userAgent, mensaje, stack);
    }

    private String extractStackTrace(Throwable throwable) {
        StringWriter sw = new StringWriter();
        throwable.printStackTrace(new PrintWriter(sw));
        return recorte(sw.toString(), MAX_STACK_LENGTH);
    }

    private String normalizar(String value, String fallback, int maxLen) {
        String clean = recorte(value, maxLen);
        return clean != null ? clean : fallback;
    }

    private String recorte(String value, int maxLen) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() > maxLen ? trimmed.substring(0, maxLen) : trimmed;
    }
}
