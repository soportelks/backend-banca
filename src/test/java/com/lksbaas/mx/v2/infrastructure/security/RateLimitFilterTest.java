package com.lksbaas.mx.v2.infrastructure.security;

import com.lksbaas.mx.v2.application.service.BitacoraTrazabilidadService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RateLimitFilterTest {

    @Test
    @DisplayName("Permite solicitudes dentro del umbral, bloquea con 429 y registra en bitácora de BD")
    void debeLimitarPeticionesExcesivasDeLogin() throws ServletException, IOException {
        BitacoraTrazabilidadService trazabilidad = mock(BitacoraTrazabilidadService.class);
        RateLimitFilter filter = new RateLimitFilter(2, 5, 3, 60, trazabilidad);
        FilterChain chain = mock(FilterChain.class);

        for (int i = 0; i < 2; i++) {
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/v2/auth/login");
            req.setRemoteAddr("192.168.1.50");
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(req, res, chain);
            assertEquals(200, res.getStatus());
        }

        MockHttpServletRequest reqBloqueada = new MockHttpServletRequest("POST", "/api/v2/auth/login");
        reqBloqueada.setRemoteAddr("192.168.1.50");
        MockHttpServletResponse resBloqueada = new MockHttpServletResponse();
        filter.doFilter(reqBloqueada, resBloqueada, chain);

        assertEquals(429, resBloqueada.getStatus());
        assertNotNull(resBloqueada.getHeader("Retry-After"));
        assertTrue(resBloqueada.getContentAsString().contains("DEMASIADAS_SOLICITUDES"));
        verify(trazabilidad).registrar(
                eq("WARN"), eq("RATE_LIMIT"), eq("RATE_LIMIT_EXCEDIDO"),
                isNull(), isNull(), isNull(), eq("/api/v2/auth/login"), eq("POST"), eq(429),
                eq("192.168.1.50"), isNull(), anyString(), anyString());
        verify(chain, times(2)).doFilter(any(), any());
    }
}
