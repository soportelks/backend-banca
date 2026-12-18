package com.lksbaas.mx.service.security.impl;

import com.lksbaas.mx.dao.security.IBitacoraAccesoDAO;
import com.lksbaas.mx.model.security.BitacoraAcceso;
import com.lksbaas.mx.service.security.IBitacoraAccesoService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * Implementación de bitácora de accesos con transacción independiente (REQUIRES_NEW)
 * para preservar trazabilidad de intentos fallidos y bloqueos en logs y base de datos.
 */
@Service
public class ImplBitacoraAccesoService implements IBitacoraAccesoService {

    private static final Logger log = LoggerFactory.getLogger(ImplBitacoraAccesoService.class);

    private final IBitacoraAccesoDAO dao;

    public ImplBitacoraAccesoService(IBitacoraAccesoDAO dao) {
        this.dao = dao;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void registrarEvento(String identificadorUsuario,
                                String correoElectronico,
                                String evento,
                                boolean exitoso,
                                Integer intentosFallidos,
                                String detalle,
                                String ipOrigen,
                                String userAgent) {
        String usuarioLimpio = recorte(identificadorUsuario, 100);
        String correoLimpio = recorte(correoElectronico, 150);
        String eventoLimpio = (evento == null || evento.isBlank()) ? "EVENTO_ACCESO" : recorte(evento.trim(), 60);
        String ipLimpia = recorte(ipOrigen, 64);
        String uaLimpio = recorte(userAgent, 255);

        if (exitoso) {
            log.debug("[SEGURIDAD-ACCESO] evento={} | usuario={} | correo={} | ip={} | detalle={}",
                    eventoLimpio, usuarioLimpio, correoLimpio, ipLimpia, detalle);
        } else {
            log.debug("[SEGURIDAD-ACCESO] evento={} | usuario={} | correo={} | intentos={} | ip={} | detalle={}",
                    eventoLimpio, usuarioLimpio, correoLimpio, intentosFallidos, ipLimpia, detalle);
        }

        try {
            BitacoraAcceso registro = new BitacoraAcceso();
            registro.setIdentificadorUsuario(usuarioLimpio);
            registro.setCorreoElectronico(correoLimpio);
            registro.setEvento(eventoLimpio);
            registro.setExitoso(exitoso);
            registro.setIntentosFallidos(intentosFallidos);
            registro.setDetalle(detalle);
            registro.setIpOrigen(ipLimpia);
            registro.setUserAgent(uaLimpio);
            registro.setFechaEvento(LocalDateTime.now());
            dao.registrar(registro);
        } catch (Exception e) {
            log.error("No se pudo persistir el evento '{}' en seguridad.bitacora_accesos: {}",
                    eventoLimpio, e.getMessage());
        }
    }

    private String recorte(String valor, int maxLen) {
        if (valor == null) {
            return null;
        }
        String limpio = valor.trim();
        if (limpio.isEmpty()) {
            return null;
        }
        return limpio.length() > maxLen ? limpio.substring(0, maxLen) : limpio;
    }
}
