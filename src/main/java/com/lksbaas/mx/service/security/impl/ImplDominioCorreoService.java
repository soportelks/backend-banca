package com.lksbaas.mx.service.security.impl;

import com.lksbaas.mx.dao.security.IDominioCorreoDAO;
import com.lksbaas.mx.exception.CodigoSeguridadException;
import com.lksbaas.mx.model.security.BitacoraCorreo;
import com.lksbaas.mx.service.security.IBitacoraAccesoService;
import com.lksbaas.mx.service.security.IBitacoraCorreoService;
import com.lksbaas.mx.service.security.IDominioCorreoService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Locale;

/**
 * Valida que todo correo destinatario de códigos o notificaciones pertenezca a un dominio activo
 * registrado en seguridad.dominios_correo_permitidos (fail-closed).
 */
@Service
public class ImplDominioCorreoService implements IDominioCorreoService {

    private static final Logger log = LoggerFactory.getLogger(ImplDominioCorreoService.class);

    private final IDominioCorreoDAO dao;
    private final IBitacoraCorreoService bitacoraCorreoService;
    private final IBitacoraAccesoService bitacoraAccesoService;

    public ImplDominioCorreoService(IDominioCorreoDAO dao,
                                    IBitacoraCorreoService bitacoraCorreoService,
                                    IBitacoraAccesoService bitacoraAccesoService) {
        this.dao = dao;
        this.bitacoraCorreoService = bitacoraCorreoService;
        this.bitacoraAccesoService = bitacoraAccesoService;
    }

    @Override
    public String extraerDominio(String correo) {
        if (correo == null) {
            return null;
        }
        String limpio = correo.trim().toLowerCase(Locale.ROOT);
        if (limpio.isEmpty()) {
            return null;
        }

        // Rechazar espacios, caracteres de control o múltiples destinatarios
        for (int i = 0; i < limpio.length(); i++) {
            char c = limpio.charAt(i);
            if (Character.isWhitespace(c) || Character.isISOControl(c) || c == ',' || c == ';') {
                return null;
            }
        }

        int atIdx = limpio.indexOf('@');
        if (atIdx <= 0 || atIdx != limpio.lastIndexOf('@') || atIdx == limpio.length() - 1) {
            return null;
        }

        String dominio = limpio.substring(atIdx + 1);
        if (!dominio.contains(".") || dominio.startsWith(".") || dominio.endsWith(".")) {
            return null;
        }
        return dominio;
    }

    @Override
    public boolean esCorreoPermitido(String correo) {
        String dominio = extraerDominio(correo);
        if (dominio == null) {
            return false;
        }
        try {
            return dao.estaDominioPermitido(dominio);
        } catch (Exception e) {
            log.error("Error al consultar dominio permitido '{}': {}. Se rechaza por seguridad (fail-closed).",
                    dominio, e.getMessage());
            return false;
        }
    }

    @Override
    public void validarCorreoPermitido(String correo, String identificadorUsuario, String tipoOperacion) {
        String dominio = extraerDominio(correo);
        boolean permitido = dominio != null && esCorreoPermitido(correo);

        if (!permitido) {
            String dominioMostrar = dominio != null ? dominio : "formato_invalido";
            String operacion = (tipoOperacion != null && !tipoOperacion.isBlank()) ? tipoOperacion.trim() : "CORREO";
            String detalle = "Dominio de correo no autorizado: " + dominioMostrar;

            log.warn("[SEGURIDAD-DOMINIO] Correo rechazado por dominio no permitido | usuario={} | operacion={} | dominio={}",
                    identificadorUsuario, operacion, dominioMostrar);

            if (bitacoraCorreoService != null && correo != null && !correo.isBlank()) {
                BitacoraCorreo reg = new BitacoraCorreo();
                reg.setIdentificadorUsuario(identificadorUsuario);
                reg.setCorreoDestino(correo.trim());
                reg.setTipoCorreo(operacion);
                reg.setAsunto("Envío bloqueado por dominio");
                reg.setEstado("BLOQUEADO_DOMINIO");
                reg.setIntentos(1);
                reg.setDetalleError(detalle);
                reg.setEsEntornoPrueba(false);
                reg.setFechaEnvio(LocalDateTime.now());
                bitacoraCorreoService.registrarEnvio(reg);
            }

            if (bitacoraAccesoService != null) {
                bitacoraAccesoService.registrarEvento(
                        identificadorUsuario,
                        correo,
                        "DOMINIO_CORREO_RECHAZADO",
                        false,
                        null,
                        "Operación " + operacion + " bloqueada. " + detalle,
                        null,
                        null
                );
            }

            throw new CodigoSeguridadException(
                    "El dominio del correo electrónico no está autorizado para recibir códigos ni notificaciones.");
        }
    }
}
