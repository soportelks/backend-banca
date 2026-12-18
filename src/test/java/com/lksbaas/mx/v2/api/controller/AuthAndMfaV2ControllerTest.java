package com.lksbaas.mx.v2.api.controller;

import com.lksbaas.mx.v2.api.advice.GlobalExceptionHandlerV2;
import com.lksbaas.mx.v2.api.dto.AutorizarOperacionTotpResponse;
import com.lksbaas.mx.v2.api.dto.LoginV2Response;
import com.lksbaas.mx.v2.api.dto.PerfilUsuarioV2Response;
import com.lksbaas.mx.v2.application.service.AuthV2Service;
import com.lksbaas.mx.v2.application.service.AutorizacionOperacionTotpService;
import com.lksbaas.mx.v2.domain.exception.ApiV2Exception;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class AuthAndMfaV2ControllerTest {

    @Mock
    private AuthV2Service authV2Service;
    @Mock
    private AutorizacionOperacionTotpService autorizacionService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(
                        new AuthV2Controller(authV2Service),
                        new MfaOperacionesV2Controller(autorizacionService)
                )
                .setControllerAdvice(new GlobalExceptionHandlerV2())
                .build();
    }

    @Test
    @DisplayName("Login v2 valida DTOs y devuelve 400 estructurado sin filtrar trazas internas")
    void loginValidaEntradaDto() throws Exception {
        mockMvc.perform(post("/api/v2/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"numeroTelefono\":\"abc\",\"contrasena\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDACION_INVALIDA"))
                .andExpect(jsonPath("$.fieldErrors.numeroTelefono").exists())
                .andExpect(jsonPath("$.fieldErrors.contrasena").exists());
    }

    @Test
    @DisplayName("Login v2 retorna estado controlado y autorizar-operacion delega correctamente")
    void flujosExitososYErroresControlados() throws Exception {
        when(authV2Service.login(any(), any(), any(), any()))
                .thenReturn(new LoginV2Response(
                        AuthV2Service.ESTADO_AUTENTICADO, "OK", "jwt-v2", "ref-v2", 600L,
                        "sess-1", "FULL", null, null, false, "CLI-10", "Usuario Demo"
                ));

        mockMvc.perform(post("/api/v2/auth/login")
                        .header("X-Tab-Id", "tab-demo")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"numeroTelefono\":\"5512345678\",\"contrasena\":\"Clave123\",\"codigoTotp\":\"123456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("AUTENTICADO"))
                .andExpect(jsonPath("$.accessToken").value("jwt-v2"))
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(
                        containsString("rdam_rt=ref-v2"),
                        containsString("HttpOnly"),
                        containsString("SameSite=Strict"))));

        when(autorizacionService.autorizarOperacion(any(), any()))
                .thenReturn(new AutorizarOperacionTotpResponse(
                        "tok-op-1", "TRANSFERENCIA_SPEI", "CLI-10", "sess-1", 120L));

        mockMvc.perform(post("/api/v2/mfa/autorizar-operacion")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tipoOperacion\":\"TRANSFERENCIA_SPEI\",\"codigoTotp\":\"123456\",\"payloadCanonica\":\"SPEI|CLI-10|100\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenAutorizacion").value("tok-op-1"));

        when(authV2Service.refresh(any(), any(), any(), any()))
                .thenThrow(new ApiV2Exception(HttpStatus.UNAUTHORIZED, "SESION_REVOCADA_REUSO", "Sesión revocada"));

        mockMvc.perform(post("/api/v2/auth/refresh")
                        .cookie(new Cookie("rdam_rt", "refresh-token-largo-123456"))
                        .header("X-Tab-Id", "tab-demo")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("SESION_REVOCADA_REUSO"))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));

        when(authV2Service.obtenerPerfil(any()))
                .thenReturn(new PerfilUsuarioV2Response(
                        10, "CLI-10", "Usuario Demo", "da***@empresa.com",
                        "646180606500000330", false, true));

        mockMvc.perform(get("/api/v2/auth/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.numeroCliente").value("CLI-10"))
                .andExpect(jsonPath("$.totpActivo").value(true));

        mockMvc.perform(post("/api/v2/auth/logout"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));
    }
}
