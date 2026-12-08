package com.lksbaas.mx.service.security.impl;

import com.lksbaas.mx.dao.security.IControlAccesoUsuarioDAO;
import com.lksbaas.mx.model.security.ControlAccesoUsuario;
import com.lksbaas.mx.service.security.IBitacoraAccesoService;
import com.lksbaas.mx.service.security.IControlAccesoService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * Servicio de control de acceso por intentos fallidos de inicio de sesión.
 * Bloquea la cuenta (activo = FALSE) cuando se superan los intentos permitidos (por defecto 3).
 */
@Service
public class ImplControlAccesoService implements IControlAccesoService {

    private static final Logger log = LoggerFactory.getLogger(ImplControlAccesoService.class);

    @Value("${seguridad.login.max-intentos-fallidos:3}")
    private int maxIntentosPermitidos = 3;

    private final IControlAccesoUsuarioDAO dao;
    private final IBitacoraAccesoService bitacoraAccesoService;

    public ImplControlAccesoService(IControlAccesoUsuarioDAO dao,
                                    IBitacoraAccesoService bitacoraAccesoService) {
        this.dao = dao;
        this.bitacoraAccesoService = bitacoraAccesoService;
    }

    @Override
    public int getMaxIntentosPermitidos() {
        return Math.max(1, maxIntentosPermitidos);
    }

    public void setMaxIntentosPermitidos(int maxIntentosPermitidos) {
        this.maxIntentosPermitidos = maxIntentosPermitidos;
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

        int limite = getMaxIntentosPermitidos();
        String motivoBloqueo = "Cuenta bloqueada por superar " + limite + " intentos fallidos de inicio de sesión";
        ControlAccesoUsuario estado = dao.registrarIntentoFallido(identificadorUsuario.trim(), limite, motivoBloqueo);

        boolean bloqueado = estado != null && estado.isBloqueado();
        Integer intentos = estado != null ? estado.getIntentosFallidos() : null;
        String evento = bloqueado ? "LOGIN_CUENTA_BLOQUEADA" : "LOGIN_INTENTO_FALLIDO";
        String detalleCompleto = (detalle != null ? detalle : "Intento fallido de inicio de sesión")
                + (bloqueado ? " — " + motivoBloqueo : "");

        registrarEventoAcceso(identificadorUsuario.trim(), correoElectronico, evento, false,
                intentos, detalleCompleto, ipOrigen, userAgent);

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
