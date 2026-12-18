package com.lksbaas.mx.service.security.impl;

import com.lksbaas.mx.dao.security.IControlAccesoUsuarioDAO;
import com.lksbaas.mx.model.security.ControlAccesoUsuario;
import com.lksbaas.mx.service.security.IAlertaSeguridadEmailService;
import com.lksbaas.mx.service.security.IBitacoraAccesoService;
import com.lksbaas.mx.service.security.IControlAccesoService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * Servicio de control de acceso por intentos fallidos de inicio de sesión.
 * Emite alerta por correo al 5to intento fallido y bloquea la cuenta (activo = FALSE) al 7mo intento.
 */
@Service
public class ImplControlAccesoService implements IControlAccesoService {

    private static final Logger log = LoggerFactory.getLogger(ImplControlAccesoService.class);

    @Value("${seguridad.login.max-intentos-fallidos:7}")
    private int maxIntentosPermitidos = 7;

    @Value("${seguridad.login.alerta-intentos-fallidos:5}")
    private int umbralAlertaIntentos = 5;

    private final IControlAccesoUsuarioDAO dao;
    private final IBitacoraAccesoService bitacoraAccesoService;
    private final IAlertaSeguridadEmailService alertaSeguridadEmailService;

    public ImplControlAccesoService(IControlAccesoUsuarioDAO dao,
                                    IBitacoraAccesoService bitacoraAccesoService) {
        this(dao, bitacoraAccesoService, null);
    }

    @Autowired
    public ImplControlAccesoService(
            IControlAccesoUsuarioDAO dao,
            IBitacoraAccesoService bitacoraAccesoService,
            @Autowired(required = false) IAlertaSeguridadEmailService alertaSeguridadEmailService) {
        this.dao = dao;
        this.bitacoraAccesoService = bitacoraAccesoService;
        this.alertaSeguridadEmailService = alertaSeguridadEmailService;
    }

    @Override
    public int getMaxIntentosPermitidos() {
        return Math.max(1, maxIntentosPermitidos);
    }

    public void setMaxIntentosPermitidos(int maxIntentosPermitidos) {
        this.maxIntentosPermitidos = maxIntentosPermitidos;
    }

    @Override
    public int getUmbralAlertaIntentos() {
        return Math.max(1, umbralAlertaIntentos);
    }

    public void setUmbralAlertaIntentos(int umbralAlertaIntentos) {
        this.umbralAlertaIntentos = umbralAlertaIntentos;
    }

    @Override
    public boolean estaBloqueado(String identificadorUsuario) {
        if (identificadorUsuario == null || identificadorUsuario.isBlank()) {
            return false;
        }
        try {
            Optional<ControlAccesoUsuario> opt = dao.obtenerPorUsuario(identificadorUsuario.trim());
            return opt.isPresent() && opt.get().isBloqueado();
        } catch (Exception e) {
            log.error("Error consultando bloqueo de acceso para usuario {}: {}. Se niega acceso por seguridad.",
                    identificadorUsuario, e.getMessage());
            return true;
        }
    }

    @Override
    public ControlAccesoUsuario registrarIntentoFallido(String identificadorUsuario,
                                                        String correoElectronico,
                                                        String detalle,
                                                        String ipOrigen,
                                                        String userAgent) {
        if (identificadorUsuario == null || identificadorUsuario.isBlank()) {
            return null;
        }

        String usuario = identificadorUsuario.trim();
        int limite = getMaxIntentosPermitidos();
        int umbralAlerta = getUmbralAlertaIntentos();
        String motivoBloqueo = "Cuenta bloqueada por alcanzar " + limite + " intentos fallidos de inicio de sesión";
        ControlAccesoUsuario estado = dao.registrarIntentoFallido(usuario, limite, motivoBloqueo);

        boolean bloqueado = estado != null && estado.isBloqueado();
        Integer intentos = estado != null ? estado.getIntentosFallidos() : null;
        String baseDetalle = detalle != null ? detalle : "Intento fallido de inicio de sesión";

        if (bloqueado) {
            registrarEventoAcceso(usuario, correoElectronico, "LOGIN_CUENTA_BLOQUEADA", false,
                    intentos, baseDetalle + " — " + motivoBloqueo, ipOrigen, userAgent);
            if (alertaSeguridadEmailService != null) {
                alertaSeguridadEmailService.enviarAlertaCuentaBloqueada(
                        usuario, correoElectronico, limite, ipOrigen, userAgent);
            }
        } else if (intentos != null && intentos == umbralAlerta) {
            String detalleAlerta = baseDetalle + " — Alerta de seguridad enviada (" + intentos + " de " + limite + " intentos)";
            registrarEventoAcceso(usuario, correoElectronico, "LOGIN_ALERTA_INTENTOS", false,
                    intentos, detalleAlerta, ipOrigen, userAgent);
            if (alertaSeguridadEmailService != null) {
                alertaSeguridadEmailService.enviarAlertaIntentosFallidos(
                        usuario, correoElectronico, intentos, limite, ipOrigen, userAgent);
            }
        } else {
            registrarEventoAcceso(usuario, correoElectronico, "LOGIN_INTENTO_FALLIDO", false,
                    intentos, baseDetalle, ipOrigen, userAgent);
        }

        return estado;
    }

    @Override
    public void registrarLoginExitoso(String identificadorUsuario,
                                      String correoElectronico,
                                      String ipOrigen,
                                      String userAgent) {
        if (identificadorUsuario == null || identificadorUsuario.isBlank()) {
            return;
        }
        String usuario = identificadorUsuario.trim();
        dao.reiniciarIntentos(usuario);
        registrarEventoAcceso(usuario, correoElectronico, "LOGIN_EXITOSO", true, 0,
                "Inicio de sesión completo con verificación 2FA", ipOrigen, userAgent);
    }

    @Override
    public void registrarEventoAcceso(String identificadorUsuario,
                                      String correoElectronico,
                                      String evento,
                                      boolean exitoso,
                                      Integer intentosFallidos,
                                      String detalle,
                                      String ipOrigen,
                                      String userAgent) {
        if (bitacoraAccesoService != null) {
            bitacoraAccesoService.registrarEvento(
                    identificadorUsuario,
                    correoElectronico,
                    evento,
                    exitoso,
                    intentosFallidos,
                    detalle,
                    ipOrigen,
                    userAgent
            );
        }
    }
}
