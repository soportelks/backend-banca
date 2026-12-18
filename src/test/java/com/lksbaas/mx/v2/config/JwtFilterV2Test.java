package com.lksbaas.mx.v2.config;

import com.lksbaas.mx.config.JwtFilter;
import com.lksbaas.mx.service.security.IControlAccesoService;
import com.lksbaas.mx.util.JwtUtil;
import com.lksbaas.mx.v2.domain.entity.SesionUsuarioEntity;
import com.lksbaas.mx.v2.domain.repository.SesionUsuarioJpaRepository;
import com.lksbaas.mx.v2.infrastructure.crypto.HashUtil;
import com.lksbaas.mx.v2.infrastructure.db.DatabaseResilienceService;
import com.lksbaas.mx.v2.infrastructure.security.SessionPrincipalDetails;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JwtFilterV2Test {

    @Mock
    private IControlAccesoService controlAccesoService;
    @Mock
    private SesionUsuarioJpaRepository sesionRepository;
    @Mock
    private FilterChain filterChain;

    private JwtUtil jwtUtil;
    private JwtFilter jwtFilter;

    @BeforeEach
    void setUp() {
        jwtUtil = new JwtUtil();
        ReflectionTestUtils.setField(jwtUtil, "secretKey", "1k9J8hXyT2p5vYwL4ZgP7m8Wj9qJ0s7U");
        ReflectionTestUtils.setField(jwtUtil, "jwtExpirationInMs", 600000L);
        ReflectionTestUtils.setField(jwtUtil, "v2SecretKey",
                "LksBaasV2JwtSecretKey2026SuperSeguroConLongitudMinima64Caracteres01");
        ReflectionTestUtils.setField(jwtUtil, "v2AccessExpirationInMs", 600000L);

        jwtFilter = new JwtFilter(jwtUtil, controlAccesoService, sesionRepository);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Permite sesión v2 cuando coinciden jtiActual y X-Tab-Id, y rechaza otra pestaña")
    void validaTabIdYEstadoSesion() throws ServletException, IOException {
        String token = jwtUtil.generateV2AccessToken(
                "5511223344", "sess-1", "jti-1", "FULL", "CLI-15", 15);
        SesionUsuarioEntity sesion = crearSesion("sess-1", "jti-1", "tab-uno", "FULL");
        when(controlAccesoService.estaBloqueado("5511223344")).thenReturn(false);
        when(sesionRepository.findBySessionId("sess-1")).thenReturn(Optional.of(sesion));

        MockHttpServletRequest reqOk = new MockHttpServletRequest("POST", "/api/v2/mfa/autorizar-operacion");
        reqOk.addHeader("Authorization", "Bearer " + token);
        reqOk.addHeader("X-Tab-Id", "tab-uno");
        MockHttpServletResponse resOk = new MockHttpServletResponse();

        jwtFilter.doFilter(reqOk, resOk, filterChain);

        verify(filterChain, times(1)).doFilter(reqOk, resOk);
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        assertNotNull(auth);
        assertInstanceOf(SessionPrincipalDetails.class, auth.getDetails());

        SecurityContextHolder.clearContext();

        // Otra pestaña distinta debe ser rechazada con 401
        MockHttpServletRequest reqBadTab = new MockHttpServletRequest("POST", "/api/v2/mfa/autorizar-operacion");
        reqBadTab.addHeader("Authorization", "Bearer " + token);
        reqBadTab.addHeader("X-Tab-Id", "tab-atacante");
        MockHttpServletResponse resBadTab = new MockHttpServletResponse();

        jwtFilter.doFilter(reqBadTab, resBadTab, filterChain);

        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, resBadTab.getStatus());
        verify(controlAccesoService).registrarEventoAcceso(
                eq("5511223344"), isNull(), eq("SESION_TAB_RECHAZADA"), eq(false), isNull(), anyString(), any(), any());
        verify(filterChain, times(1)).doFilter(any(), any());
    }

    @Test
    @DisplayName("Rechaza rutas legadas /auth/** y tokens JWT v1 sin versión v2")
    void rechazaRutasYTokensV1() throws ServletException, IOException {
        MockHttpServletRequest reqLegacy = new MockHttpServletRequest("POST", "/auth/login");
        MockHttpServletResponse resLegacy = new MockHttpServletResponse();
        jwtFilter.doFilter(reqLegacy, resLegacy, filterChain);
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, resLegacy.getStatus());

        String tokenV1 = jwtUtil.generateToken(java.util.Map.of(), "5511223344");
        MockHttpServletRequest reqTokenV1 = new MockHttpServletRequest("GET", "/api/v2/auth/me");
        reqTokenV1.addHeader("Authorization", "Bearer " + tokenV1);
        reqTokenV1.addHeader("X-Tab-Id", "tab-uno");
        MockHttpServletResponse resTokenV1 = new MockHttpServletResponse();

        jwtFilter.doFilter(reqTokenV1, resTokenV1, filterChain);
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, resTokenV1.getStatus());
        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    @DisplayName("Scope PASSWORD_CHANGE_REQUIRED solo permite cambiar contraseña o cerrar sesión")
    void restringeScopeCambioContrasena() throws ServletException, IOException {
        String token = jwtUtil.generateV2AccessToken(
                "5511223344", "sess-2", "jti-2", JwtFilter.SCOPE_PASSWORD_CHANGE_REQUIRED, "CLI-15", 15);
        SesionUsuarioEntity sesion = crearSesion("sess-2", "jti-2", "tab-1", JwtFilter.SCOPE_PASSWORD_CHANGE_REQUIRED);
        when(controlAccesoService.estaBloqueado("5511223344")).thenReturn(false);
        when(sesionRepository.findBySessionId("sess-2")).thenReturn(Optional.of(sesion));

        MockHttpServletRequest reqBloqueada = new MockHttpServletRequest("POST", "/api/v2/mfa/autorizar-operacion");
        reqBloqueada.addHeader("Authorization", "Bearer " + token);
        reqBloqueada.addHeader("X-Tab-Id", "tab-1");
        MockHttpServletResponse resBloqueada = new MockHttpServletResponse();

        jwtFilter.doFilter(reqBloqueada, resBloqueada, filterChain);
        assertEquals(HttpServletResponse.SC_FORBIDDEN, resBloqueada.getStatus());
        verify(filterChain, never()).doFilter(any(), any());

        MockHttpServletRequest reqPermitida = new MockHttpServletRequest("POST", "/api/v2/auth/cambiar-contrasena");
        reqPermitida.addHeader("Authorization", "Bearer " + token);
        reqPermitida.addHeader("X-Tab-Id", "tab-1");
        MockHttpServletResponse resPermitida = new MockHttpServletResponse();

        jwtFilter.doFilter(reqPermitida, resPermitida, filterChain);
        verify(filterChain, times(1)).doFilter(reqPermitida, resPermitida);
    }

    @Test
    @DisplayName("Retorna errorCode SESION_REEMPLAZADA cuando otro login desplazó la sesión")
    void retornaErrorCodeSesionReemplazada() throws ServletException, IOException {
        String token = jwtUtil.generateV2AccessToken(
                "5511223344", "sess-old", "jti-old", "FULL", "CLI-15", 15);
        SesionUsuarioEntity sesion = crearSesion("sess-old", "jti-old", "tab-1", "FULL");
        sesion.setEstado("REEMPLAZADA");
        when(controlAccesoService.estaBloqueado("5511223344")).thenReturn(false);
        when(sesionRepository.findBySessionId("sess-old")).thenReturn(Optional.of(sesion));

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v2/auth/session-status");
        req.addHeader("Authorization", "Bearer " + token);
        req.addHeader("X-Tab-Id", "tab-1");
        MockHttpServletResponse res = new MockHttpServletResponse();

        jwtFilter.doFilter(req, res, filterChain);
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, res.getStatus());
        assertTrue(res.getContentAsString().contains("\"errorCode\":\"SESION_REEMPLAZADA\""));
        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    @DisplayName("Retorna 503 SERVICIO_BD_NO_DISPONIBLE sin cerrar sesion cuando cae la BD")
    void retorna503CuandoBdNoDisponible() throws ServletException, IOException {
        DatabaseResilienceService resilience = mock(DatabaseResilienceService.class);
        JwtFilter filterResiliente = new JwtFilter(jwtUtil, controlAccesoService, sesionRepository, null, resilience);
        String token = jwtUtil.generateV2AccessToken(
                "5511223344", "sess-ok", "jti-ok", "FULL", "CLI-15", 15);

        // 1. Fail-fast cuando el monitor ya marcó la BD como caída
        when(resilience.isDisponible()).thenReturn(false);
        MockHttpServletRequest req1 = new MockHttpServletRequest("GET", "/api/v2/auth/me");
        req1.addHeader("Authorization", "Bearer " + token);
        req1.addHeader("X-Tab-Id", "tab-1");
        MockHttpServletResponse res1 = new MockHttpServletResponse();

        filterResiliente.doFilter(req1, res1, filterChain);
        assertEquals(HttpServletResponse.SC_SERVICE_UNAVAILABLE, res1.getStatus());
        assertTrue(res1.getContentAsString().contains("\"errorCode\":\"SERVICIO_BD_NO_DISPONIBLE\""));
        verifyNoInteractions(sesionRepository);

        // 2. Excepción JDBC en tiempo real activa marcarCaida y devuelve 503
        when(resilience.isDisponible()).thenReturn(true);
        when(controlAccesoService.estaBloqueado("5511223344")).thenReturn(false);
        when(sesionRepository.findBySessionId("sess-ok"))
                .thenThrow(new CannotGetJdbcConnectionException("Timeout"));
        MockHttpServletRequest req2 = new MockHttpServletRequest("GET", "/api/v2/auth/me");
        req2.addHeader("Authorization", "Bearer " + token);
        req2.addHeader("X-Tab-Id", "tab-1");
        MockHttpServletResponse res2 = new MockHttpServletResponse();

        filterResiliente.doFilter(req2, res2, filterChain);
        assertEquals(HttpServletResponse.SC_SERVICE_UNAVAILABLE, res2.getStatus());
        assertTrue(res2.getContentAsString().contains("\"errorCode\":\"SERVICIO_BD_NO_DISPONIBLE\""));
        verify(resilience).marcarCaida(any());
        verify(filterChain, never()).doFilter(any(), any());
    }

    private SesionUsuarioEntity crearSesion(String sessionId, String jti, String tabId, String scope) {
        SesionUsuarioEntity s = new SesionUsuarioEntity();
        s.setSessionId(sessionId);
        s.setProspectoId(15);
        s.setNumeroCliente("CLI-15");
        s.setNumeroTelefono("5511223344");
        s.setJtiActual(jti);
        s.setTabIdHash(HashUtil.sha256Hex(tabId));
        s.setRefreshTokenHash(HashUtil.sha256Hex("refresh"));
        s.setScope(scope);
        s.setEstado("ACTIVA");
        s.setExpiraEn(LocalDateTime.now().plusHours(1));
        return s;
    }
}
