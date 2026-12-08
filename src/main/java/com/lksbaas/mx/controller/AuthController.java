package com.lksbaas.mx.controller;

import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

import com.lksbaas.mx.exception.CodigoSeguridadException;
import com.lksbaas.mx.model.Prospecto;
import com.lksbaas.mx.model.security.ControlAccesoUsuario;
import com.lksbaas.mx.model.security.RespuestaCodigoSeguridadDTO;
import com.lksbaas.mx.model.security.RespuestaValidarCodigoDTO;
import com.lksbaas.mx.model.security.SolicitudCodigoSeguridadDTO;
import com.lksbaas.mx.model.security.SolicitudValidarCodigoDTO;
import com.lksbaas.mx.model.security.TipoTransaccionSeguridad;
import com.lksbaas.mx.service.ProspectoService;
import com.lksbaas.mx.service.security.ICodigoSeguridadService;
import com.lksbaas.mx.service.security.IControlAccesoService;
import com.lksbaas.mx.service.security.IDominioCorreoService;
import com.lksbaas.mx.util.JwtUtil;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.*;

import javax.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/auth")
public class AuthController {
    private static final String KEY_CODIGO = "codigo";
    private static final String KEY_MENSAJE = "mensaje";
    private static final String KEY_BLOQUEADO = "bloqueado";
    private static final String MSG_CUENTA_BLOQUEADA = "Tu cuenta se encuentra bloqueada por intentos fallidos de inicio de sesión. Contacta a soporte para reactivarla.";

    private final ProspectoService prospectoService;

    private final JwtUtil jwtUtil;

    private final ICodigoSeguridadService codigoSeguridadService;

    private final IControlAccesoService controlAccesoService;

    private final IDominioCorreoService dominioCorreoService;

    public AuthController(ProspectoService prospectoService,
                          JwtUtil jwtUtil,
                          ICodigoSeguridadService codigoSeguridadService,
                          IControlAccesoService controlAccesoService,
                          IDominioCorreoService dominioCorreoService) {
        this.prospectoService = prospectoService;
        this.jwtUtil = jwtUtil;
        this.codigoSeguridadService = codigoSeguridadService;
        this.controlAccesoService = controlAccesoService;
        this.dominioCorreoService = dominioCorreoService;
    }

    @PostMapping("/login")
    public ResponseEntity<Object> login(@RequestBody Map<String, String> req) {
        String numero = req.get("numero_telefono");
        String password = req.get("contrasena");

        if (numero == null || password == null || numero.isBlank() || password.isBlank()) {
            return ResponseEntity.badRequest().body(
                    Map.of(KEY_CODIGO, 1, KEY_MENSAJE, "Faltan datos"));
        }

        String numeroLimpio = numero.trim();
        HttpServletRequest httpReq = obtenerRequestActual();
        String ip = extraerIpOrigen(httpReq);
        String userAgent = extraerUserAgent(httpReq);

        if (controlAccesoService.estaBloqueado(numeroLimpio)) {
            controlAccesoService.registrarEventoAcceso(
                    numeroLimpio, null, "LOGIN_CUENTA_BLOQUEADA", false, null,
                    "Intento de inicio de sesión sobre cuenta bloqueada", ip, userAgent);
            return ResponseEntity.status(HttpStatus.LOCKED).body(
                    Map.of(KEY_CODIGO, 1, KEY_BLOQUEADO, true, KEY_MENSAJE, MSG_CUENTA_BLOQUEADA));
        }

        Prospecto p = prospectoService.getProspecto(numeroLimpio);

        if (p == null) {
            controlAccesoService.registrarEventoAcceso(
                    numeroLimpio, null, "LOGIN_USUARIO_NO_EXISTE", false, null,
                    "Intento de inicio de sesión con usuario inexistente", ip, userAgent);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                    Map.of(KEY_CODIGO, 1, KEY_MENSAJE, "Credenciales inválidas"));
        }

        if (!prospectoService.validarCredenciales(numeroLimpio, password)) {
            ControlAccesoUsuario estado = controlAccesoService.registrarIntentoFallido(
                    numeroLimpio, p.getCorreoElectronico(), "Contraseña incorrecta", ip, userAgent);
            if (estado != null && estado.isBloqueado()) {
                prospectoService.eliminarToken(numeroLimpio);
                return ResponseEntity.status(HttpStatus.LOCKED).body(Map.of(
                        KEY_CODIGO, 1,
                        KEY_BLOQUEADO, true,
                        KEY_MENSAJE, "Tu cuenta ha sido bloqueada por exceder el límite de intentos fallidos de inicio de sesión. Contacta a soporte para reactivarla."));
            }
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                    Map.of(KEY_CODIGO, 1, KEY_MENSAJE, "Credenciales inválidas"));
        }

        // Validar estado del prospecto
        Map<String, Object> validacion = prospectoService.validadEstado(p.getCveGeneralesSolicitud());
        int codigoValidacion = (int) validacion.get(KEY_CODIGO);
        if (codigoValidacion != 0) {
            return ResponseEntity.ok(validacion);
        }

        if (p.getCorreoElectronico() == null || p.getCorreoElectronico().trim().isEmpty()) {
            return ResponseEntity.ok(Map.of(
                    KEY_CODIGO, 1,
                    KEY_MENSAJE, "Tu cuenta no tiene un correo electrónico registrado, no es posible enviar el código de verificación."));
        }

        RespuestaCodigoSeguridadDTO otpResp;
        try {
            dominioCorreoService.validarCorreoPermitido(
                    p.getCorreoElectronico(), numeroLimpio, TipoTransaccionSeguridad.INICIO_SESION.name());
            otpResp = codigoSeguridadService.solicitarCodigo(
                    numeroLimpio, new SolicitudCodigoSeguridadDTO(TipoTransaccionSeguridad.INICIO_SESION.name()));
        } catch (CodigoSeguridadException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(
                    Map.of(KEY_CODIGO, 1, KEY_MENSAJE, e.getMessage()));
        }

        if (otpResp.getCodigo() == 429) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(Map.of(
                    KEY_CODIGO, 429,
                    KEY_MENSAJE, otpResp.getMensaje()));
        }

        controlAccesoService.registrarEventoAcceso(
                numeroLimpio, p.getCorreoElectronico(), "LOGIN_OTP_ENVIADO", true, 0,
                "Credenciales válidas, código 2FA enviado", ip, userAgent);

        Map<String, Object> infoOtp = new HashMap<>();
        infoOtp.put("tokenSolicitud", otpResp.getTokenSolicitud());
        infoOtp.put("destinatarioEnmascarado", otpResp.getDestinatarioEnmascarado());
        infoOtp.put("expiracionSegundos", otpResp.getExpiracionSegundos());

        Map<String, Object> response = new HashMap<>();
        response.put(KEY_CODIGO, 0);
        response.put("requiereOtp", true);
        response.put(KEY_MENSAJE, "Código de verificación enviado a tu correo registrado");
        response.put("info", infoOtp);

        return ResponseEntity.ok(response);
    }

    /**
     * Segundo factor del inicio de sesión: valida y consume el OTP enviado al correo
     * antes de generar y devolver el JWT de sesión.
     */
    @PostMapping("/login/verificar-otp")
    public ResponseEntity<Object> verificarLoginOtp(@RequestBody Map<String, String> req) {
        String numero = req.get("numero_telefono");
        String codigoSeguridad = req.get("codigoSeguridad");
        String tokenSolicitud = req.get("tokenSolicitud");

        if (numero == null || numero.isBlank()
                || codigoSeguridad == null || codigoSeguridad.isBlank()
                || tokenSolicitud == null || tokenSolicitud.isBlank()) {
            return ResponseEntity.badRequest().body(
                    Map.of(KEY_CODIGO, 1, "valido", false, KEY_MENSAJE, "Faltan datos para verificar el código"));
        }

        String numeroLimpio = numero.trim();
        HttpServletRequest httpReq = obtenerRequestActual();
        String ip = extraerIpOrigen(httpReq);
        String userAgent = extraerUserAgent(httpReq);

        if (controlAccesoService.estaBloqueado(numeroLimpio)) {
            controlAccesoService.registrarEventoAcceso(
                    numeroLimpio, null, "LOGIN_CUENTA_BLOQUEADA", false, null,
                    "Intento de verificación OTP sobre cuenta bloqueada", ip, userAgent);
            Map<String, Object> bloqueadoResp = new HashMap<>();
            bloqueadoResp.put(KEY_CODIGO, 2);
            bloqueadoResp.put("valido", false);
            bloqueadoResp.put(KEY_BLOQUEADO, true);
            bloqueadoResp.put("intentosRestantes", 0);
            bloqueadoResp.put(KEY_MENSAJE, MSG_CUENTA_BLOQUEADA);
            return ResponseEntity.ok(bloqueadoResp);
        }

        RespuestaValidarCodigoDTO res = codigoSeguridadService.validarCodigo(
                numeroLimpio,
                new SolicitudValidarCodigoDTO(
                        TipoTransaccionSeguridad.INICIO_SESION.name(),
                        codigoSeguridad.trim(),
                        tokenSolicitud.trim()));

        if (!res.isValido()) {
            Prospecto pExistente = prospectoService.getProspecto(numeroLimpio);
            if (pExistente != null) {
                ControlAccesoUsuario estado = controlAccesoService.registrarIntentoFallido(
                        numeroLimpio, pExistente.getCorreoElectronico(),
                        "Código OTP de inicio de sesión incorrecto", ip, userAgent);
                if (estado != null && estado.isBloqueado()) {
                    prospectoService.eliminarToken(numeroLimpio);
                    Map<String, Object> bloqueadoResp = new HashMap<>();
                    bloqueadoResp.put(KEY_CODIGO, 2);
                    bloqueadoResp.put("valido", false);
                    bloqueadoResp.put(KEY_BLOQUEADO, true);
                    bloqueadoResp.put("intentosRestantes", 0);
                    bloqueadoResp.put(KEY_MENSAJE, "Tu cuenta ha sido bloqueada por exceder el límite de intentos fallidos de inicio de sesión. Contacta a soporte para reactivarla.");
                    return ResponseEntity.ok(bloqueadoResp);
                }
            } else {
                controlAccesoService.registrarEventoAcceso(
                        numeroLimpio, null, "LOGIN_USUARIO_NO_EXISTE", false, null,
                        "Intento de verificación OTP con usuario inexistente", ip, userAgent);
            }
            Map<String, Object> fallo = new HashMap<>();
            fallo.put(KEY_CODIGO, res.getCodigo());
            fallo.put("valido", false);
            fallo.put(KEY_MENSAJE, res.getMensaje());
            fallo.put("intentosRestantes", res.getIntentosRestantes());
            return ResponseEntity.ok(fallo);
        }

        boolean consumido = codigoSeguridadService.consumirTokenAutorizacion(
                numeroLimpio, TipoTransaccionSeguridad.INICIO_SESION, res.getTokenAutorizacion());
        if (!consumido) {
            return ResponseEntity.ok(Map.of(
                    KEY_CODIGO, 1,
                    "valido", false,
                    KEY_MENSAJE, "El código de verificación ya fue utilizado o expiró."));
        }

        Prospecto p = prospectoService.getProspecto(numeroLimpio);
        if (p == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                    Map.of(KEY_CODIGO, 1, "valido", false, KEY_MENSAJE, "Usuario no encontrado"));
        }

        Map<String, Object> validacion = prospectoService.validadEstado(p.getCveGeneralesSolicitud());
        if ((int) validacion.get(KEY_CODIGO) != 0) {
            return ResponseEntity.ok(validacion);
        }

        try {
            dominioCorreoService.validarCorreoPermitido(
                    p.getCorreoElectronico(), numeroLimpio, TipoTransaccionSeguridad.INICIO_SESION.name());
        } catch (CodigoSeguridadException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(
                    Map.of(KEY_CODIGO, 1, "valido", false, KEY_MENSAJE, e.getMessage()));
        }

        String tokenActual = p.getTokenSesion();
        if (tokenActual != null && jwtUtil.tokenValido(tokenActual)) {
            prospectoService.eliminarToken(numeroLimpio);
        }

        prospectoService.actualizarInicioSesion(numeroLimpio);

        Map<String, Object> claims = construirClaimsUsuario(p);
        String newToken = jwtUtil.generateToken(claims, numeroLimpio);
        prospectoService.guardarToken(numeroLimpio, newToken);

        controlAccesoService.registrarLoginExitoso(numeroLimpio, p.getCorreoElectronico(), ip, userAgent);

        Map<String, Object> response = new HashMap<>();
        response.put(KEY_CODIGO, 0);
        response.put("valido", true);
        response.put(KEY_MENSAJE, "Inicio de sesión exitoso");
        response.put("info", Map.of(
                "usuario", claims,
                "token", newToken));

        return ResponseEntity.ok(response);
    }

    private HttpServletRequest obtenerRequestActual() {
        RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
        if (attrs instanceof ServletRequestAttributes servletAttrs) {
            return servletAttrs.getRequest();
        }
        return null;
    }

    private String extraerIpOrigen(HttpServletRequest req) {
        if (req == null) {
            return null;
        }
        String forwarded = req.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return req.getRemoteAddr();
    }

    private String extraerUserAgent(HttpServletRequest req) {
        if (req == null) {
            return null;
        }
        String ua = req.getHeader("User-Agent");
        if (ua == null || ua.isBlank()) {
            return null;
        }
        return ua.length() > 255 ? ua.substring(0, 255) : ua;
    }

    private Map<String, Object> construirClaimsUsuario(Prospecto p) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("prospecto_id", p.getProspectoId());
        claims.put("clave_prospecto", p.getClaveProspecto());
        claims.put("nombre_prospecto", p.getNombreProspecto());
        claims.put("correo_electronico", p.getCorreoElectronico());
        claims.put("numero_telefono", p.getNumeroTelefono());
        claims.put("domicilio", p.getDomicilio());
        claims.put("estatus_prospecto", p.getEstatusProspecto());
        claims.put("cveGenerales", p.getCveGenerales());
        claims.put("numero_cliente", p.getNumeroCliente());
        claims.put("clabe", p.getClabe());
        claims.put("clabe_estatus", p.getClabeEstatus());
        claims.put("tipo_debito", p.getTipoDebito());
        claims.put("clave_cliente", p.getClaveCliente());
        claims.put("solicitudId", p.getSolicitudId());
        claims.put("fechaSolicitud", p.getFechaSolicitud());
        claims.put("descripcionSolicitud", p.getDescripcionSolicitud());
        claims.put("observacionesSolicitud", p.getObservacionesSolicitud());
        claims.put("generalesIdSolicitud", p.getGeneralesIdSolicitud());
        claims.put("cveGeneralesSolicitud", p.getCveGeneralesSolicitud());
        claims.put("inicio_sesion", p.getInicioSesion());
        claims.put("comision_spei", p.getComisionSpei());
        claims.put("saldo_minimo", p.getSaldoMinimo());
        return claims;
    }

    @PostMapping("/logout")
    public ResponseEntity<Object> logout(HttpServletRequest request) {
        String authHeader = request.getHeader("Authorization");
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return ResponseEntity.badRequest().body("Token no proporcionado.");
        }

        String token = authHeader.substring(7);

        try {
            String username = jwtUtil.extractUsername(token);
            prospectoService.eliminarToken(username);
            return ResponseEntity.ok("Sesión cerrada correctamente.");
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Token inválido.");
        }
    }

}