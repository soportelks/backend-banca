package com.lksbaas.mx.config;

import com.lksbaas.mx.service.security.IControlAccesoService;
import com.lksbaas.mx.util.JwtUtil;
import com.lksbaas.mx.v2.application.service.BitacoraTrazabilidadService;
import com.lksbaas.mx.v2.domain.entity.SesionUsuarioEntity;
import com.lksbaas.mx.v2.domain.repository.SesionUsuarioJpaRepository;
import com.lksbaas.mx.v2.infrastructure.crypto.HashUtil;
import com.lksbaas.mx.v2.infrastructure.db.DatabaseResilienceService;
import com.lksbaas.mx.v2.infrastructure.security.SessionPrincipalDetails;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Date;
import java.util.Optional;

@Component
public class JwtFilter extends OncePerRequestFilter {

    public static final String HEADER_TAB_ID = "X-Tab-Id";
    public static final String SCOPE_PASSWORD_CHANGE_REQUIRED = "PASSWORD_CHANGE_REQUIRED";
    private static final String TXT_APPLICATION_JSON = "application/json";
    private static final String ERROR_BD_NO_DISPONIBLE = "SERVICIO_BD_NO_DISPONIBLE";
    private static final String MSG_BD_NO_DISPONIBLE =
            "Base de datos temporalmente no disponible. Reconectando automáticamente, intenta de nuevo en unos segundos.";
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(JwtFilter.class);

    private final JwtUtil jwtUtil;
    private final IControlAccesoService controlAccesoService;
    private final SesionUsuarioJpaRepository sesionUsuarioJpaRepository;
    private final BitacoraTrazabilidadService trazabilidadService;
    private final DatabaseResilienceService databaseResilienceService;

    public JwtFilter(JwtUtil jwtUtil,
                     IControlAccesoService controlAccesoService,
                     SesionUsuarioJpaRepository sesionUsuarioJpaRepository) {
        this(jwtUtil, controlAccesoService, sesionUsuarioJpaRepository, null, null);
    }

    public JwtFilter(JwtUtil jwtUtil,
                     IControlAccesoService controlAccesoService,
                     SesionUsuarioJpaRepository sesionUsuarioJpaRepository,
                     BitacoraTrazabilidadService trazabilidadService) {
        this(jwtUtil, controlAccesoService, sesionUsuarioJpaRepository, trazabilidadService, null);
    }

    @Autowired
    public JwtFilter(JwtUtil jwtUtil,
                     IControlAccesoService controlAccesoService,
                     @Autowired(required = false) SesionUsuarioJpaRepository sesionUsuarioJpaRepository,
                     @Autowired(required = false) BitacoraTrazabilidadService trazabilidadService,
                     @Autowired(required = false) DatabaseResilienceService databaseResilienceService) {
        this.jwtUtil = jwtUtil;
        this.controlAccesoService = controlAccesoService;
        this.sesionUsuarioJpaRepository = sesionUsuarioJpaRepository;
        this.trazabilidadService = trazabilidadService;
        this.databaseResilienceService = databaseResilienceService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        String path = request.getRequestURI();

        if (esRutaPublica(path)) {
            filterChain.doFilter(request, response);
            return;
        }

        String authHeader = request.getHeader("Authorization");
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            responderError(response, HttpServletResponse.SC_UNAUTHORIZED, "TOKEN_REQUERIDO", "Token requerido.");
            return;
        }

        String token = authHeader.substring(7);
        AuthFailure failure;
        try {
            failure = autenticar(token, request, path);
        } catch (io.jsonwebtoken.ExpiredJwtException e) {
            failure = new AuthFailure(HttpServletResponse.SC_UNAUTHORIZED, "TOKEN_EXPIRADO",
                    "Sesión expirada. Inicia sesión nuevamente.");
        } catch (Exception e) {
            log.debug("Fallo de autenticacion JWT: {}", e.getClass().getSimpleName());
            failure = new AuthFailure(HttpServletResponse.SC_UNAUTHORIZED, "AUTH_ERROR", "Error de autenticación");
        }

        if (failure != null) {
            registrarRechazoJwt(request, failure);
            responderError(response, failure.status(), failure.errorCode(), failure.message());
            return;
        }

        filterChain.doFilter(request, response);
    }

    private boolean esRutaPublica(String path) {
        if (path == null) {
            return false;
        }
        return "/api/v2/auth/login".equals(path)
                || "/api/v2/auth/refresh".equals(path)
                || path.startsWith("/api/v2/auth/mfa/enrolar")
                || "/api/v2/health".equals(path)
                || "/error".equals(path);
    }

    private AuthFailure autenticar(String token, HttpServletRequest request, String path) {
        Claims claims = jwtUtil.parseV2Claims(token);
        if (claims == null || claims.getExpiration() == null || claims.getExpiration().before(new Date())) {
            return new AuthFailure(HttpServletResponse.SC_UNAUTHORIZED, "TOKEN_INVALIDO", "Token inválido o expirado.");
        }

        if (!jwtUtil.isV2Token(claims)) {
            return new AuthFailure(HttpServletResponse.SC_UNAUTHORIZED, "TOKEN_VERSION_NO_SOPORTADA",
                    "Versión de token no soportada.");
        }

        String numero = claims.getSubject();
        if (numero == null || numero.isBlank()) {
            return new AuthFailure(HttpServletResponse.SC_UNAUTHORIZED, "TOKEN_INVALIDO", "Token inválido.");
        }

        if (databaseResilienceService != null && !databaseResilienceService.isDisponible()) {
            return new AuthFailure(HttpServletResponse.SC_SERVICE_UNAVAILABLE, ERROR_BD_NO_DISPONIBLE,
                    MSG_BD_NO_DISPONIBLE);
        }

        try {
            if (controlAccesoService != null && controlAccesoService.estaBloqueado(numero)) {
                return new AuthFailure(HttpServletResponse.SC_UNAUTHORIZED, "CUENTA_BLOQUEADA",
                        "Tu cuenta fue suspendida temporalmente, contacta con soporte.");
            }

            return autenticarV2(claims, numero, request, path);
        } catch (DataAccessException e) {
            if (databaseResilienceService != null) {
                databaseResilienceService.marcarCaida(e.getMessage());
            }
            return new AuthFailure(HttpServletResponse.SC_SERVICE_UNAVAILABLE, ERROR_BD_NO_DISPONIBLE,
                    MSG_BD_NO_DISPONIBLE);
        }
    }

    private AuthFailure autenticarV2(Claims claims,
                                     String numero,
                                     HttpServletRequest request,
                                     String path) {
        if (sesionUsuarioJpaRepository == null) {
            return new AuthFailure(HttpServletResponse.SC_UNAUTHORIZED, "AUTH_NO_DISPONIBLE",
                    "Repositorio de sesiones no disponible.");
        }

        String sessionId = claims.get(JwtUtil.CLAIM_SESSION_ID, String.class);
        String jti = claims.get(JwtUtil.CLAIM_JTI, String.class);
        String scope = claims.get(JwtUtil.CLAIM_SCOPE, String.class);
        String numeroCliente = claims.get(JwtUtil.CLAIM_NUMERO_CLIENTE, String.class);
        Integer prospectoId = claims.get(JwtUtil.CLAIM_PROSPECTO_ID, Integer.class);

        if (sessionId == null || jti == null || prospectoId == null) {
            return new AuthFailure(HttpServletResponse.SC_UNAUTHORIZED, "TOKEN_INCOMPLETO",
                    "Token de sesión incompleto.");
        }

        Optional<SesionUsuarioEntity> sesionOpt = sesionUsuarioJpaRepository.findBySessionId(sessionId);
        if (sesionOpt.isEmpty()) {
            return new AuthFailure(HttpServletResponse.SC_UNAUTHORIZED, "SESION_INEXISTENTE",
                    "Sesión expirada o inexistente.");
        }

        SesionUsuarioEntity sesion = sesionOpt.get();
        if ("REEMPLAZADA".equals(sesion.getEstado())) {
            return new AuthFailure(HttpServletResponse.SC_UNAUTHORIZED, "SESION_REEMPLAZADA",
                    "Se detectó un inicio de sesión activo en otro dispositivo o pestaña. Esta sesión se cerrará.");
        }

        if (!"ACTIVA".equals(sesion.getEstado())
                || sesion.getExpiraEn() == null
                || !sesion.getExpiraEn().isAfter(LocalDateTime.now())) {
            return new AuthFailure(HttpServletResponse.SC_UNAUTHORIZED, "SESION_REVOCADA",
                    "Sesión expirada o revocada.");
        }

        if (!HashUtil.constantTimeEquals(jti, sesion.getJtiActual())) {
            return new AuthFailure(HttpServletResponse.SC_UNAUTHORIZED, "TOKEN_REEMPLAZADO",
                    "Token reemplazado por renovación de sesión.");
        }

        String tabId = request.getHeader(HEADER_TAB_ID);
        if (tabId == null || tabId.isBlank()) {
            registrarEventoTabRechazada(numero, request, "Encabezado X-Tab-Id ausente");
            return new AuthFailure(HttpServletResponse.SC_UNAUTHORIZED, "TAB_ID_REQUERIDO",
                    "Encabezado X-Tab-Id requerido para sesión activa.");
        }
        String tabHash = HashUtil.sha256Hex(tabId.trim());
        if (!HashUtil.constantTimeEquals(tabHash, sesion.getTabIdHash())) {
            registrarEventoTabRechazada(numero, request, "X-Tab-Id no coincide con la sesión");
            return new AuthFailure(HttpServletResponse.SC_UNAUTHORIZED, "TAB_NO_AUTORIZADA",
                    "La sesión no corresponde a la pestaña autorizada.");
        }

        if (SCOPE_PASSWORD_CHANGE_REQUIRED.equals(scope) && !esRutaPermitidaCambioContrasena(path)) {
            return new AuthFailure(HttpServletResponse.SC_FORBIDDEN, "PASSWORD_CHANGE_REQUIRED",
                    "Debes actualizar tu contraseña temporal antes de operar.");
        }

        SessionPrincipalDetails details = new SessionPrincipalDetails(
                prospectoId,
                numeroCliente != null ? numeroCliente : sesion.getNumeroCliente(),
                numero,
                sessionId,
                jti,
                scope != null ? scope : sesion.getScope()
        );

        UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                numero, null, Collections.emptyList());
        authentication.setDetails(details);
        SecurityContextHolder.getContext().setAuthentication(authentication);
        return null;
    }

    private void registrarRechazoJwt(HttpServletRequest request, AuthFailure failure) {
        if (trazabilidadService != null
                && !"TOKEN_REQUERIDO".equals(failure.errorCode())
                && !ERROR_BD_NO_DISPONIBLE.equals(failure.errorCode())) {
            trazabilidadService.registrar(
                    "WARN",
                    "SESION",
                    failure.errorCode(),
                    null,
                    null,
                    null,
                    request.getRequestURI(),
                    request.getMethod(),
                    failure.status(),
                    extraerIp(request),
                    request.getHeader("User-Agent"),
                    failure.message(),
                    null
            );
        }
    }

    private void registrarEventoTabRechazada(String numero, HttpServletRequest request, String detalle) {
        if (controlAccesoService != null) {
            controlAccesoService.registrarEventoAcceso(
                    numero,
                    null,
                    "SESION_TAB_RECHAZADA",
                    false,
                    null,
                    detalle,
                    extraerIp(request),
                    request.getHeader("User-Agent")
            );
        }
    }

    private String extraerIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    private boolean esRutaPermitidaCambioContrasena(String path) {
        return "/api/v2/auth/cambiar-contrasena".equals(path)
                || "/api/v2/auth/logout".equals(path)
                || "/api/v2/auth/me".equals(path)
                || "/api/v2/auth/session-status".equals(path);
    }

    private void responderError(HttpServletResponse response,
                                int status,
                                String errorCode,
                                String mensaje) throws IOException {
        response.setStatus(status);
        response.setContentType(TXT_APPLICATION_JSON);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(
                "{\"codigo\":" + status + ",\"errorCode\":\"" + errorCode + "\",\"mensaje\":\"" + mensaje + "\"}");
    }

    private record AuthFailure(int status, String errorCode, String message) {
    }
}
