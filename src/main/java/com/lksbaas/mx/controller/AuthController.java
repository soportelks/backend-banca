package com.lksbaas.mx.controller;

import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

import com.lksbaas.mx.model.Prospecto;
import com.lksbaas.mx.model.security.RespuestaCodigoSeguridadDTO;
import com.lksbaas.mx.model.security.RespuestaValidarCodigoDTO;
import com.lksbaas.mx.model.security.SolicitudCodigoSeguridadDTO;
import com.lksbaas.mx.model.security.SolicitudValidarCodigoDTO;
import com.lksbaas.mx.model.security.TipoTransaccionSeguridad;
import com.lksbaas.mx.service.ProspectoService;
import com.lksbaas.mx.service.security.ICodigoSeguridadService;
import com.lksbaas.mx.util.JwtUtil;

import java.util.*;

import javax.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/auth")
public class AuthController {
    private static final String KEY_CODIGO = "codigo";
    private static final String KEY_MENSAJE = "mensaje";

    private final ProspectoService prospectoService;

    private final JwtUtil jwtUtil;

    private final ICodigoSeguridadService codigoSeguridadService;

    public AuthController(ProspectoService prospectoService,
                          JwtUtil jwtUtil,
                          ICodigoSeguridadService codigoSeguridadService) {
        this.prospectoService = prospectoService;
        this.jwtUtil = jwtUtil;
        this.codigoSeguridadService = codigoSeguridadService;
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
        Prospecto p = prospectoService.getProspecto(numeroLimpio);

        if (p == null || !prospectoService.validarCredenciales(numeroLimpio, password)) {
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

        RespuestaCodigoSeguridadDTO otpResp = codigoSeguridadService.solicitarCodigo(
                numeroLimpio, new SolicitudCodigoSeguridadDTO(TipoTransaccionSeguridad.INICIO_SESION.name()));

        if (otpResp.getCodigo() == 429) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(Map.of(
                    KEY_CODIGO, 429,
                    KEY_MENSAJE, otpResp.getMensaje()));
        }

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
        RespuestaValidarCodigoDTO res = codigoSeguridadService.validarCodigo(
                numeroLimpio,
                new SolicitudValidarCodigoDTO(
                        TipoTransaccionSeguridad.INICIO_SESION.name(),
                        codigoSeguridad.trim(),
                        tokenSolicitud.trim()));

        if (!res.isValido()) {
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

        String tokenActual = p.getTokenSesion();
        if (tokenActual != null && jwtUtil.tokenValido(tokenActual)) {
            prospectoService.eliminarToken(numeroLimpio);
        }

        prospectoService.actualizarInicioSesion(numeroLimpio);

        Map<String, Object> claims = construirClaimsUsuario(p);
        String newToken = jwtUtil.generateToken(claims, numeroLimpio);
        prospectoService.guardarToken(numeroLimpio, newToken);

        Map<String, Object> response = new HashMap<>();
        response.put(KEY_CODIGO, 0);
        response.put("valido", true);
        response.put(KEY_MENSAJE, "Inicio de sesión exitoso");
        response.put("info", Map.of(
                "usuario", claims,
                "token", newToken));

        return ResponseEntity.ok(response);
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