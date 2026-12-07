package com.lksbaas.mx.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lksbaas.mx.exception.CodigoSeguridadException;
import com.lksbaas.mx.model.Prospecto;
import com.lksbaas.mx.model.RequestParam;
import com.lksbaas.mx.service.IDinamicoService;
import com.lksbaas.mx.service.ProspectoService;
import com.lksbaas.mx.service.security.SeguridadTransaccionalHelper;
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
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class ClientesControllerTest {

    private MockMvc mockMvc;

    @Mock
    private ProspectoService prospectoService;

    @Mock
    private IDinamicoService dinamicoService;

    @Mock
    private SeguridadTransaccionalHelper seguridadHelper;

    @InjectMocks
    private ClientesController controller;

    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    @DisplayName("update-contacto usa exclusivamente el prospectoId del JWT autenticado")
    void testCambiarContrasena() throws Exception {
        Prospecto autenticado = new Prospecto();
        autenticado.setProspectoId(7);

        when(seguridadHelper.obtenerProspectoAutenticado()).thenReturn(autenticado);
        when(prospectoService.cambiarContrasena(7, "nuevaPass", "actualPass"))
                .thenReturn(Map.of("codigo", 0, "mensaje", "contraseña actualizada correctamente"));

        Map<String, Object> body = Map.of(
                "prospecto_id", 999,
                "contrasena", "nuevaPass",
                "contrasenaActual", "actualPass"
        );

        mockMvc.perform(post("/onboarding/update-contacto")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.codigo").value(0));

        verify(prospectoService).cambiarContrasena(7, "nuevaPass", "actualPass");
    }

    @Test
    @DisplayName("update-contacto sin sesión retorna 403")
    void testCambiarContrasena_SinSesion() throws Exception {
        when(seguridadHelper.obtenerProspectoAutenticado())
                .thenThrow(new CodigoSeguridadException("Sesión no autenticada."));

        mockMvc.perform(post("/onboarding/update-contacto")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("contrasena", "nuevaPass"))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("check-sesion delega en IDinamicoService y endpoints de registro/recuperacion eliminados retornan 404")
    void testCheckSesionYEndpointsEliminados() throws Exception {
        when(dinamicoService.execQueryDinamico1Param(any(RequestParam.class), nullable(String.class)))
                .thenReturn("{\"status\":\"ok\"}");

        mockMvc.perform(post("/onboarding/check-sesion")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new RequestParam())))
                .andExpect(status().isOk());

        String emptyJson = "{}";
        mockMvc.perform(post("/onboarding/get-prospectos").contentType(MediaType.APPLICATION_JSON).content(emptyJson))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/onboarding/crud-prospectos").contentType(MediaType.APPLICATION_JSON).content(emptyJson))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/onboarding/restaurar-contacto").contentType(MediaType.APPLICATION_JSON).content(emptyJson))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/onboarding/descifrar-contrasena").contentType(MediaType.APPLICATION_JSON).content(emptyJson))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/onboarding/cifrar-contrasena").contentType(MediaType.APPLICATION_JSON).content(emptyJson))
                .andExpect(status().isNotFound());
    }
}
