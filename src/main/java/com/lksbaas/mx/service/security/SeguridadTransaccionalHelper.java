package com.lksbaas.mx.service.security;

import com.lksbaas.mx.exception.CodigoSeguridadException;
import com.lksbaas.mx.model.Prospecto;
import com.lksbaas.mx.model.security.TipoTransaccionSeguridad;
import com.lksbaas.mx.service.ProspectoService;
import com.lksbaas.mx.v2.application.service.AutorizacionOperacionTotpService;
import com.lksbaas.mx.v2.infrastructure.security.SessionPrincipalDetails;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Componente auxiliar centralizado para resolver al cliente autenticado en el JWT,
 * validar pertenencia de cuentas/operaciones y exigir tokens TOTP / OTP de un solo uso.
 */
@Component
public class SeguridadTransaccionalHelper {

    private static final int MAX_NOMBRE_ORDENANTE = 40;
    private static final String MSG_TOKEN_REQUERIDO = "Se requiere autorización con código de Google Authenticator.";
    private static final String MSG_TOKEN_INVALIDO = "Autorización por código de seguridad inválida, expirada o ya utilizada.";

    private final ProspectoService prospectoService;
    private final ICodigoSeguridadService codigoSeguridadService;
    private final AutorizacionOperacionTotpService autorizacionTotpService;

    public SeguridadTransaccionalHelper(ProspectoService prospectoService,
                                        ICodigoSeguridadService codigoSeguridadService,
                                        AutorizacionOperacionTotpService autorizacionTotpService) {
        this.prospectoService = prospectoService;
        this.codigoSeguridadService = codigoSeguridadService;
        this.autorizacionTotpService = autorizacionTotpService;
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

    private SessionPrincipalDetails obtenerPrincipalV2() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getDetails() instanceof SessionPrincipalDetails details) {
            return details;
        }
        return null;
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
     * Valida que el token de autorización corresponda al usuario del JWT, sesión, tipo,
     * vigencia y payload canónico exacto, y lo marca como consumido de forma atómica.
     */
    public void exigirYConsumirAutorizacion(TipoTransaccionSeguridad tipo,
                                            String tokenAutorizacion,
                                            String payloadCanonica) {
        String usuario = obtenerUsuarioAutenticado();
        if (tokenAutorizacion == null || tokenAutorizacion.trim().isEmpty()) {
            throw new CodigoSeguridadException(MSG_TOKEN_REQUERIDO);
        }
        String tokenLimpio = tokenAutorizacion.trim();
        SessionPrincipalDetails principalV2 = obtenerPrincipalV2();
        boolean consumido = principalV2 != null
                ? autorizacionTotpService.consumirAutorizacion(principalV2, tokenLimpio, tipo.name(), payloadCanonica)
                : codigoSeguridadService.consumirTokenAutorizacion(usuario, tipo, tokenLimpio);
        if (!consumido) {
            throw new CodigoSeguridadException(MSG_TOKEN_INVALIDO);
        }
    }

    /**
     * Valida la vigencia y el payload canónico exacto del token de autorización sin consumirlo aún.
     */
    public void exigirAutorizacionVigente(TipoTransaccionSeguridad tipo,
                                          String tokenAutorizacion,
                                          String payloadCanonica) {
        String usuario = obtenerUsuarioAutenticado();
        if (tokenAutorizacion == null || tokenAutorizacion.trim().isEmpty()) {
            throw new CodigoSeguridadException(MSG_TOKEN_REQUERIDO);
        }
        String tokenLimpio = tokenAutorizacion.trim();
        SessionPrincipalDetails principalV2 = obtenerPrincipalV2();
        boolean valido = principalV2 != null
                ? autorizacionTotpService.validarAutorizacionVigente(principalV2, tokenLimpio, tipo.name(), payloadCanonica)
                : codigoSeguridadService.validarTokenAutorizacion(usuario, tipo, tokenLimpio);
        if (!valido) {
            throw new CodigoSeguridadException(MSG_TOKEN_INVALIDO);
        }
    }

    public static String construirPayloadSpeiIndividual(String numeroCliente,
                                                        String cuentaBeneficiario,
                                                        BigDecimal monto,
                                                        String conceptoPago) {
        String cliente = numeroCliente != null ? numeroCliente.trim() : "";
        String cuenta = cuentaBeneficiario != null ? cuentaBeneficiario.trim() : "";
        String montoFmt = monto != null
                ? monto.setScale(2, RoundingMode.HALF_UP).toPlainString()
                : "0.00";
        String concepto = conceptoPago != null ? conceptoPago.replaceAll("\\s+", " ").trim() : "";
        return "SPEI|" + cliente + "|" + cuenta + "|" + montoFmt + "|" + concepto;
    }

    public static String construirPayloadDispersionMasiva(String numeroCliente,
                                                          int cantidadOrdenes,
                                                          BigDecimal sumaTotal,
                                                          List<String> cuentasYMontos) {
        String cliente = numeroCliente != null ? numeroCliente.trim() : "";
        String totalFmt = sumaTotal != null
                ? sumaTotal.setScale(2, RoundingMode.HALF_UP).toPlainString()
                : "0.00";
        String detalle = cuentasYMontos != null ? String.join(";", cuentasYMontos) : "";
        return "DISPERSION_MASIVA|" + cliente + "|" + cantidadOrdenes + "|" + totalFmt + "|" + detalle;
    }

    public static String construirPayloadTraspaso(String cveClienteOrigen,
                                                  String tipoCuentaOrigen,
                                                  String cveClienteDestino,
                                                  String tipoCuentaDestino,
                                                  BigDecimal monto) {
        String origen = cveClienteOrigen != null ? cveClienteOrigen.trim() : "";
        String tipoOrig = tipoCuentaOrigen != null ? tipoCuentaOrigen.trim() : "";
        String destino = cveClienteDestino != null ? cveClienteDestino.trim() : "";
        String tipoDest = tipoCuentaDestino != null ? tipoCuentaDestino.trim() : "";
        String montoFmt = monto != null
                ? monto.setScale(2, RoundingMode.HALF_UP).toPlainString()
                : "0.00";
        return "TRASPASO|" + origen + "|" + tipoOrig + "|" + destino + "|" + tipoDest + "|" + montoFmt;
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
