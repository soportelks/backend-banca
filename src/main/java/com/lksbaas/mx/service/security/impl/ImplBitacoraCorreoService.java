package com.lksbaas.mx.service.security.impl;

import com.lksbaas.mx.dao.security.IBitacoraCorreoDAO;
import com.lksbaas.mx.model.security.BitacoraCorreo;
import com.lksbaas.mx.service.security.IBitacoraCorreoService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * Implementación de bitácora de correos con transacción independiente (REQUIRES_NEW)
 * para conservar trazabilidad incluso cuando el flujo padre falla o revierte.
 */
@Service
public class ImplBitacoraCorreoService implements IBitacoraCorreoService {

    private static final Logger log = LoggerFactory.getLogger(ImplBitacoraCorreoService.class);

    private final IBitacoraCorreoDAO dao;

    public ImplBitacoraCorreoService(IBitacoraCorreoDAO dao) {
        this.dao = dao;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void registrarEnvio(BitacoraCorreo registro) {
        if (registro == null || registro.getCorreoDestino() == null || registro.getCorreoDestino().isBlank()) {
            return;
        }
        try {
            if (registro.getFechaEnvio() == null) {
                registro.setFechaEnvio(LocalDateTime.now());
            }
            if (registro.getEstado() == null || registro.getEstado().isBlank()) {
                registro.setEstado("ENVIADO");
            }
            if (registro.getTipoCorreo() == null || registro.getTipoCorreo().isBlank()) {
                registro.setTipoCorreo("GENERAL");
            }
            if (registro.getIntentos() <= 0) {
                registro.setIntentos(1);
            }
            dao.registrar(registro);
        } catch (Exception e) {
            log.error("No se pudo guardar el registro en bitácora de correos ({}): {}",
                    registro.getTipoCorreo(), e.getMessage());
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void registrarResultado(String usuario, String correoDestino, String remitente,
                                   String tipoCorreo, String asunto, boolean exitoso,
                                   int intentos, String tokenSolicitud, String detalleError,
                                   boolean esEntornoPrueba) {
        BitacoraCorreo registro = new BitacoraCorreo();
        registro.setIdentificadorUsuario(usuario);
        registro.setCorreoDestino(correoDestino != null ? correoDestino.trim() : null);
        registro.setRemitente(remitente);
        registro.setTipoCorreo(tipoCorreo);
        registro.setAsunto(asunto);
        registro.setEstado(exitoso ? "ENVIADO" : "FALLIDO");
        registro.setIntentos(Math.max(1, intentos));
        registro.setTokenSolicitud(tokenSolicitud);
        registro.setDetalleError(detalleError);
        registro.setEsEntornoPrueba(esEntornoPrueba);
        registro.setFechaEnvio(LocalDateTime.now());
        registrarEnvio(registro);
    }
}
