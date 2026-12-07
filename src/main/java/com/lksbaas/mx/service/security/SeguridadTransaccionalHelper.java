package com.lksbaas.mx.service.security;

import com.lksbaas.mx.exception.CodigoSeguridadException;
import com.lksbaas.mx.model.Prospecto;
import com.lksbaas.mx.model.security.TipoTransaccionSeguridad;
import com.lksbaas.mx.service.ProspectoService;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Componente auxiliar centralizado para resolver al cliente autenticado en el JWT,
 * validar pertenencia de cuentas/operaciones y exigir tokens OTP de un solo uso.
 */
@Component
public class SeguridadTransaccionalHelper {

    private static final int MAX_NOMBRE_ORDENANTE = 40;

    private final ProspectoService prospectoService;
    private final ICodigoSeguridadService codigoSeguridadService;

    public SeguridadTransaccionalHelper(ProspectoService prospectoService,
                                        ICodigoSeguridadService codigoSeguridadService) {
        this.prospectoService = prospectoService;
        this.codigoSeguridadService = codigoSeguridadService;
    }

    /**
     * Obtiene el identificador del usuario (número de teléfono) del contexto JWT activo.
     */
    public String obtenerUsuarioAutenticado() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth.getName() == null
                || auth.getName().isBlank() || "anonymousUser".equals(auth.getName())) {
            throw new CodigoSeguridadException("Sesión no autenticada.");
        }
        return auth.getName().trim();
    }

    /**
     * Recupera el perfil completo del prospecto/cliente correspondiente al JWT activo.
     */
    public Prospecto obtenerProspectoAutenticado() {
        String usuario = obtenerUsuarioAutenticado();
        Prospecto prospecto = prospectoService.getProspecto(usuario);
        if (prospecto == null || prospecto.getNumeroCliente() == null || prospecto.getNumeroCliente().isBlank()) {
            throw new CodigoSeguridadException("No se encontró el perfil del cliente autenticado.");
        }
        return prospecto;
    }

    /**
     * Valida que el token de autorización corresponda al usuario del JWT, tipo y vigencia,
     * y lo marca como consumido de forma atómica.
     */
    public void exigirYConsumirAutorizacion(TipoTransaccionSeguridad tipo, String tokenAutorizacion) {
        String usuario = obtenerUsuarioAutenticado();
        if (tokenAutorizacion == null || tokenAutorizacion.trim().isEmpty()) {
            throw new CodigoSeguridadException("Se requiere autorización por código de seguridad enviado a tu correo.");
        }
        boolean consumido = codigoSeguridadService.consumirTokenAutorizacion(usuario, tipo, tokenAutorizacion.trim());
        if (!consumido) {
            throw new CodigoSeguridadException("Autorización por código de seguridad inválida, expirada o ya utilizada.");
        }
    }

    /**
     * Valida la vigencia del token de autorización sin consumirlo aún.
     */
    public void exigirAutorizacionVigente(TipoTransaccionSeguridad tipo, String tokenAutorizacion) {
        String usuario = obtenerUsuarioAutenticado();
        if (tokenAutorizacion == null || tokenAutorizacion.trim().isEmpty()) {
            throw new CodigoSeguridadException("Se requiere autorización por código de seguridad enviado a tu correo.");
        }
        boolean valido = codigoSeguridadService.validarTokenAutorizacion(usuario, tipo, tokenAutorizacion.trim());
        if (!valido) {
            throw new CodigoSeguridadException("Autorización por código de seguridad inválida, expirada o ya utilizada.");
        }
    }

    /**
     * Verifica que el numero_cliente solicitado coincida con el cliente dueño de la sesión JWT.
     */
    public void validarPertenenciaCliente(String numeroClienteSolicitado) {
        Prospecto prospecto = obtenerProspectoAutenticado();
        String clienteReal = prospecto.getNumeroCliente().trim();
        if (numeroClienteSolicitado == null || !clienteReal.equals(numeroClienteSolicitado.trim())) {
            throw new CodigoSeguridadException("No tienes permiso para operar o consultar información de otro cliente.");
        }
    }

    /**
     * Resuelve el tipo de cuenta STP según la longitud de la cuenta/CLABE.
     */
    public String resolverTipoCuenta(String clabe) {
        if (clabe == null) {
            return "40";
        }
        return switch (clabe.trim().length()) {
            case 16 -> "3";
            case 10 -> "10";
            default -> "40";
        };
    }

    /**
     * Normaliza espacios y limita a 40 caracteres el nombre del ordenante para STP.
     */
    public String resolverNombreOrdenante(Prospecto prospecto) {
        String base = (prospecto != null && prospecto.getNombreProspecto() != null && !prospecto.getNombreProspecto().isBlank())
                ? prospecto.getNombreProspecto()
                : "CAJA_RDAM";
        String limpio = base.replaceAll("\\s+", " ").trim();
        return limpio.length() > MAX_NOMBRE_ORDENANTE ? limpio.substring(0, MAX_NOMBRE_ORDENANTE) : limpio;
    }
}
