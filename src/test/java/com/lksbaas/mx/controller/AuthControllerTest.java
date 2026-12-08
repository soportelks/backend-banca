package com.lksbaas.mx.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lksbaas.mx.exception.CodigoSeguridadException;
import com.lksbaas.mx.model.Prospecto;
import com.lksbaas.mx.model.security.ControlAccesoUsuario;
import com.lksbaas.mx.model.security.RespuestaCodigoSeguridadDTO;
import com.lksbaas.mx.model.security.RespuestaValidarCodigoDTO;
import com.lksbaas.mx.model.security.TipoTransaccionSeguridad;
import com.lksbaas.mx.service.ProspectoService;
import com.lksbaas.mx.service.security.ICodigoSeguridadService;
import com.lksbaas.mx.service.security.IControlAccesoService;
import com.lksbaas.mx.service.security.IDominioCorreoService;
import com.lksbaas.mx.util.JwtUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class AuthControllerTest {

    private MockMvc mockMvc;

    @Mock
    private ProspectoService prospectoService;

    @Mock
    private JwtUtil jwtUtil;

    @Mock
    private ICodigoSeguridadService codigoSeguridadService;

    @Mock
    private IControlAccesoService controlAccesoService;

    @Mock
    private IDominioCorreoService dominioCorreoService;

    @InjectMocks
    private AuthController authController;

    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(authController).build();
    }

    @Test
    @DisplayName("login con parametros faltantes retorna 400")
    void testLogin_FaltanDatos() throws Exception {
        Map<String, String> req = Map.of("numero_telefono", "5512345678");

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value(1));
    }

    @Test
    @DisplayName("login con credenciales invalidas retorna 401")
    void testLogin_CredencialesInvalidas() throws Exception {
        when(prospectoService.getProspecto("5512345678")).thenReturn(null);

        Map<String, String> req = Map.of("numero_telefono", "5512345678", "contrasena", "badpass");

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.codigo").value(1));
    }

    @Test
    @DisplayName("login paso 1 solicita OTP sin emitir JWT hasta validar correo")
    void testLogin_SolicitaOtpSinJwt() throws Exception {
        Prospecto p = new Prospecto();
        p.setNumeroTelefono("5512345678");
        p.setCorreoElectronico("cliente@banca.com");
        p.setClaveCliente("CLI01");

        when(prospectoService.getProspecto("5512345678")).thenReturn(p);
        when(prospectoService.validarCredenciales("5512345678", "goodpass")).thenReturn(true);
        when(prospectoService.validadEstado(any())).thenReturn(Map.of("codigo", 0));
        when(codigoSeguridadService.solicitarCodigo(eq("5512345678"), any()))
                .thenReturn(RespuestaCodigoSeguridadDTO.exito("Enviado", "c***e@banca.com", "INICIO_SESION", 120, "sol-1"));

        Map<String, String> req = Map.of("numero_telefono", "5512345678", "contrasena", "goodpass");

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.codigo").value(0))
                .andExpect(jsonPath("$.requiereOtp").value(true))
                .andExpect(jsonPath("$.info.tokenSolicitud").value("sol-1"))
                .andExpect(jsonPath("$.info.token").doesNotExist());

        verify(jwtUtil, never()).generateToken(any(), anyString());
    }

    @Test
    @DisplayName("verificarLoginOtp con codigo incorrecto retorna 200 con valido=false y sin JWT")
    void testVerificarLoginOtp_Invalido() throws Exception {
        when(codigoSeguridadService.validarCodigo(eq("5512345678"), any()))
                .thenReturn(RespuestaValidarCodigoDTO.fallo(1, "Código incorrecto", 2));

        Map<String, String> req = Map.of(
                "numero_telefono", "5512345678",
                "codigoSeguridad", "000000",
                "tokenSolicitud", "sol-1"
        );

        mockMvc.perform(post("/auth/login/verificar-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valido").value(false))
                .andExpect(jsonPath("$.intentosRestantes").value(2));

        verify(jwtUtil, never()).generateToken(any(), anyString());
    }

    @Test
    @DisplayName("verificarLoginOtp valido consume el token y devuelve JWT")
    void testVerificarLoginOtp_Exito() throws Exception {
        Prospecto p = new Prospecto();
        p.setNumeroTelefono("5512345678");
        p.setClaveCliente("CLI01");

        when(codigoSeguridadService.validarCodigo(eq("5512345678"), any()))
                .thenReturn(RespuestaValidarCodigoDTO.exito("OK", "aut-1", 3));
        when(codigoSeguridadService.consumirTokenAutorizacion("5512345678", TipoTransaccionSeguridad.INICIO_SESION, "aut-1"))
                .thenReturn(true);
        when(prospectoService.getProspecto("5512345678")).thenReturn(p);
        when(prospectoService.validadEstado(any())).thenReturn(Map.of("codigo", 0));
        when(jwtUtil.generateToken(any(), anyString())).thenReturn("mock-jwt-token");

        Map<String, String> req = Map.of(
                "numero_telefono", "5512345678",
                "codigoSeguridad", "123456",
                "tokenSolicitud", "sol-1"
        );

        mockMvc.perform(post("/auth/login/verificar-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.codigo").value(0))
                .andExpect(jsonPath("$.valido").value(true))
                .andExpect(jsonPath("$.info.token").value("mock-jwt-token"));

        verify(prospectoService).guardarToken("5512345678", "mock-jwt-token");
        verify(controlAccesoService).registrarLoginExitoso(eq("5512345678"), any(), any(), any());
    }

    @Test
    @DisplayName("login sobre cuenta bloqueada retorna 423 sin validar contraseña ni enviar OTP")
    void testLogin_CuentaBloqueada() throws Exception {
        when(controlAccesoService.estaBloqueado("5512345678")).thenReturn(true);

        Map<String, String> req = Map.of("numero_telefono", "5512345678", "contrasena", "goodpass");

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req)))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.bloqueado").value(true));

        verify(prospectoService, never()).getProspecto(anyString());
        verify(codigoSeguridadService, never()).solicitarCodigo(anyString(), any());
    }

    @Test
    @DisplayName("login tras exceder 3 intentos fallidos bloquea la cuenta y revoca token")
    void testLogin_BloqueaAlCuartoIntentoFallido() throws Exception {
        Prospecto p = new Prospecto();
        p.setNumeroTelefono("5512345678");
        p.setCorreoElectronico("cliente@gmail.com");

        ControlAccesoUsuario bloqueada = new ControlAccesoUsuario();
        bloqueada.setIdentificadorUsuario("5512345678");
        bloqueada.setActivo(false);
        bloqueada.setIntentosFallidos(4);

        when(prospectoService.getProspecto("5512345678")).thenReturn(p);
        when(prospectoService.validarCredenciales("5512345678", "badpass")).thenReturn(false);
        when(controlAccesoService.registrarIntentoFallido(
                eq("5512345678"), eq("cliente@gmail.com"), anyString(), any(), any()))
                .thenReturn(bloqueada);

        Map<String, String> req = Map.of("numero_telefono", "5512345678", "contrasena", "badpass");

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req)))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.bloqueado").value(true));

        verify(prospectoService).eliminarToken("5512345678");
        verify(codigoSeguridadService, never()).solicitarCodigo(anyString(), any());
    }

    @Test
    @DisplayName("login con dominio de correo no autorizado retorna 403 y no envia OTP")
    void testLogin_DominioNoPermitido() throws Exception {
        Prospecto p = new Prospecto();
        p.setNumeroTelefono("5512345678");
        p.setCorreoElectronico("atacante@fldubai.com");

        when(prospectoService.getProspecto("5512345678")).thenReturn(p);
        when(prospectoService.validarCredenciales("5512345678", "goodpass")).thenReturn(true);
        when(prospectoService.validadEstado(any())).thenReturn(Map.of("codigo", 0));
        doThrow(new CodigoSeguridadException("Dominio no autorizado"))
                .when(dominioCorreoService)
                .validarCorreoPermitido("atacante@fldubai.com", "5512345678", "INICIO_SESION");

        Map<String, String> req = Map.of("numero_telefono", "5512345678", "contrasena", "goodpass");

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value(1));

        verify(codigoSeguridadService, never()).solicitarCodigo(anyString(), any());
    }

    @Test
    @DisplayName("verificarLoginOtp con bloqueo por intentos fallidos marca bloqueado=true y limpia token")
    void testVerificarLoginOtp_BloqueaAlSuperarIntentos() throws Exception {
        Prospecto p = new Prospecto();
        p.setNumeroTelefono("5512345678");
        p.setCorreoElectronico("cliente@gmail.com");

        ControlAccesoUsuario bloqueada = new ControlAccesoUsuario();
        bloqueada.setIdentificadorUsuario("5512345678");
        bloqueada.setActivo(false);
        bloqueada.setIntentosFallidos(4);

        when(codigoSeguridadService.validarCodigo(eq("5512345678"), any()))
                .thenReturn(RespuestaValidarCodigoDTO.fallo(1, "Código incorrecto", 0));
        when(prospectoService.getProspecto("5512345678")).thenReturn(p);
        when(controlAccesoService.registrarIntentoFallido(
                eq("5512345678"), eq("cliente@gmail.com"), anyString(), any(), any()))
                .thenReturn(bloqueada);

        Map<String, String> req = Map.of(
                "numero_telefono", "5512345678",
                "codigoSeguridad", "000000",
                "tokenSolicitud", "sol-1"
        );

        mockMvc.perform(post("/auth/login/verificar-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valido").value(false))
                .andExpect(jsonPath("$.bloqueado").value(true));

        verify(prospectoService).eliminarToken("5512345678");
        verify(jwtUtil, never()).generateToken(any(), anyString());
    }
}
