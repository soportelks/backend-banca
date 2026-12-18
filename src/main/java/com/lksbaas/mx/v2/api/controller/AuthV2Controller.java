package com.lksbaas.mx.v2.api.controller;

import com.lksbaas.mx.config.JwtFilter;
import com.lksbaas.mx.v2.api.dto.CambiarContrasenaRequest;
import com.lksbaas.mx.v2.api.dto.ConfirmarEnrolamientoTotpRequest;
import com.lksbaas.mx.v2.api.dto.EnrolamientoTotpQrResponse;
import com.lksbaas.mx.v2.api.dto.LoginV2Request;
import com.lksbaas.mx.v2.api.dto.LoginV2Response;
import com.lksbaas.mx.v2.api.dto.PerfilUsuarioV2Response;
import com.lksbaas.mx.v2.api.dto.RefreshTokenRequest;
import com.lksbaas.mx.v2.api.dto.VerificarCorreoEnrolamientoRequest;
import com.lksbaas.mx.v2.application.service.AuthV2Service;
import com.lksbaas.mx.v2.domain.exception.ApiV2Exception;
import com.lksbaas.mx.v2.infrastructure.security.SessionPrincipalDetails;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.Map;

/**
 * Controlador REST versionado /api/v2/auth para autenticación segura con Google Authenticator,
 * verificación previa de correo para enrolamiento, rotación de refresh tokens en cookie HttpOnly
 * y cambio de contraseña.
 */
@RestController
@RequestMapping("/api/v2/auth")
public class AuthV2Controller {

    private final AuthV2Service authV2Service;
    private final String refreshCookieName;
    private final boolean refreshCookieSecure;
    private final String refreshCookieSameSite;
    private final String refreshCookiePath;
    private final long refreshExpirationMs;

    public AuthV2Controller(AuthV2Service authV2Service) {
        this(authV2Service, "rdam_rt", false, "Strict", "/api/v2/auth", 86400000L);
    }

    @Autowired
    public AuthV2Controller(
            AuthV2Service authV2Service,
            @Value("${security.cookie.refresh-name:rdam_rt}") String refreshCookieName,
            @Value("${security.cookie.secure:false}") boolean refreshCookieSecure,
            @Value("${security.cookie.same-site:Strict}") String refreshCookieSameSite,
            @Value("${security.cookie.path:/api/v2/auth}") String refreshCookiePath,
            @Value("${security.jwt.refresh-expiration-ms:86400000}") long refreshExpirationMs) {
        this.authV2Service = authV2Service;
        this.refreshCookieName = (refreshCookieName != null && !refreshCookieName.isBlank())
                ? refreshCookieName.trim() : "rdam_rt";
        this.refreshCookieSecure = refreshCookieSecure;
        this.refreshCookieSameSite = (refreshCookieSameSite != null && !refreshCookieSameSite.isBlank())
                ? refreshCookieSameSite.trim() : "Strict";
        this.refreshCookiePath = (refreshCookiePath != null && !refreshCookiePath.isBlank())
                ? refreshCookiePath.trim() : "/api/v2/auth";
        this.refreshExpirationMs = Math.max(60000L, refreshExpirationMs);
    }

    @PostMapping("/login")
    public ResponseEntity<LoginV2Response> login(
            @Valid @RequestBody LoginV2Request request,
            @RequestHeader(value = JwtFilter.HEADER_TAB_ID, required = false) String tabId,
            HttpServletRequest servletRequest,
            HttpServletResponse servletResponse) {
        LoginV2Response response = authV2Service.login(
                request,
                tabId,
                extraerIp(servletRequest),
                servletRequest.getHeader("User-Agent")
        );
        return construirRespuestaConCookie(response, servletResponse);
    }

    @PostMapping("/mfa/enrolar/verificar-correo")
    public ResponseEntity<EnrolamientoTotpQrResponse> verificarCorreoEnrolamiento(
            @Valid @RequestBody VerificarCorreoEnrolamientoRequest request,
            HttpServletRequest servletRequest) {
        EnrolamientoTotpQrResponse response = authV2Service.verificarCorreoParaEnrolamiento(
                request,
                extraerIp(servletRequest),
                servletRequest.getHeader("User-Agent")
        );
        return ResponseEntity.ok(response);
    }

    @PostMapping("/mfa/enrolar/confirmar")
    public ResponseEntity<LoginV2Response> confirmarEnrolamientoTotp(
            @Valid @RequestBody ConfirmarEnrolamientoTotpRequest request,
            @RequestHeader(value = JwtFilter.HEADER_TAB_ID, required = false) String tabId,
            HttpServletRequest servletRequest,
            HttpServletResponse servletResponse) {
        LoginV2Response response = authV2Service.confirmarEnrolamientoTotp(
                request,
                tabId,
                extraerIp(servletRequest),
                servletRequest.getHeader("User-Agent")
        );
        return construirRespuestaConCookie(response, servletResponse);
    }

    @PostMapping("/refresh")
    public ResponseEntity<LoginV2Response> refresh(
            @Valid @RequestBody(required = false) RefreshTokenRequest request,
            @RequestHeader(value = JwtFilter.HEADER_TAB_ID, required = false) String tabId,
            HttpServletRequest servletRequest,
            HttpServletResponse servletResponse) {
        String tokenCookie = extraerCookieRefresh(servletRequest);
        String tokenBody = request != null ? request.refreshToken() : null;
        String tokenEfectivo = (tokenCookie != null && !tokenCookie.isBlank()) ? tokenCookie : tokenBody;

        if (tokenEfectivo == null || tokenEfectivo.isBlank()) {
            limpiarCookieRefresh(servletResponse);
            throw new ApiV2Exception(HttpStatus.UNAUTHORIZED, "REFRESH_REQUERIDO",
                    "No se encontró una sesión activa para renovar");
        }

        RefreshTokenRequest requestEfectivo = new RefreshTokenRequest(
                tokenEfectivo,
                request != null ? request.tabId() : null
        );
        try {
            LoginV2Response response = authV2Service.refresh(
                    requestEfectivo,
                    tabId,
                    extraerIp(servletRequest),
                    servletRequest.getHeader("User-Agent")
            );
            return construirRespuestaConCookie(response, servletResponse);
        } catch (ApiV2Exception ex) {
            limpiarCookieRefresh(servletResponse);
            throw ex;
        }
    }

    @PostMapping("/cambiar-contrasena")
    public ResponseEntity<Map<String, Object>> cambiarContrasena(
            @Valid @RequestBody CambiarContrasenaRequest request,
            Authentication authentication,
            HttpServletResponse servletResponse) {
        SessionPrincipalDetails principal = extraerPrincipal(authentication);
        authV2Service.cambiarContrasena(principal, request);
        limpiarCookieRefresh(servletResponse);
        return ResponseEntity.ok(Map.of(
                "codigo", 0,
                "mensaje", "Contraseña actualizada exitosamente. Inicia sesión nuevamente."
        ));
    }

    @GetMapping("/me")
    public ResponseEntity<PerfilUsuarioV2Response> me(Authentication authentication) {
        return ResponseEntity.ok(authV2Service.obtenerPerfil(extraerPrincipal(authentication)));
    }

    @GetMapping("/session-status")
    public ResponseEntity<Map<String, Object>> sessionStatus(Authentication authentication) {
        SessionPrincipalDetails principal = extraerPrincipal(authentication);
        return ResponseEntity.ok(Map.of(
                "activa", true,
                "sessionId", principal != null && principal.sessionId() != null ? principal.sessionId() : ""
        ));
    }

    @PostMapping("/logout")
    public ResponseEntity<Map<String, Object>> logout(
            Authentication authentication,
            HttpServletResponse servletResponse) {
        SessionPrincipalDetails principal = extraerPrincipal(authentication);
        authV2Service.logout(principal);
        limpiarCookieRefresh(servletResponse);
        return ResponseEntity.ok(Map.of(
                "codigo", 0,
                "mensaje", "Sesión cerrada correctamente"
        ));
    }

    private ResponseEntity<LoginV2Response> construirRespuestaConCookie(
            LoginV2Response response,
            HttpServletResponse servletResponse) {
        if (response != null && response.refreshToken() != null && !response.refreshToken().isBlank()) {
            ResponseCookie cookie = ResponseCookie.from(refreshCookieName, response.refreshToken())
                    .httpOnly(true)
                    .secure(refreshCookieSecure)
                    .sameSite(refreshCookieSameSite)
                    .path(refreshCookiePath)
                    .maxAge(Duration.ofMillis(refreshExpirationMs))
                    .build();
            servletResponse.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
            return ResponseEntity.ok(response.sinRefreshTokenEnBody());
        }
        return ResponseEntity.ok(response);
    }

    private void limpiarCookieRefresh(HttpServletResponse servletResponse) {
        ResponseCookie expired = ResponseCookie.from(refreshCookieName, "")
                .httpOnly(true)
                .secure(refreshCookieSecure)
                .sameSite(refreshCookieSameSite)
                .path(refreshCookiePath)
                .maxAge(Duration.ZERO)
                .build();
        servletResponse.addHeader(HttpHeaders.SET_COOKIE, expired.toString());
    }

    private String extraerCookieRefresh(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (refreshCookieName.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }

    private SessionPrincipalDetails extraerPrincipal(Authentication authentication) {
        if (authentication != null && authentication.getDetails() instanceof SessionPrincipalDetails details) {
            return details;
        }
        return null;
    }

    private String extraerIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
