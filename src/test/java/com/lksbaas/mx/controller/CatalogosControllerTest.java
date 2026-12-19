package com.lksbaas.mx.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lksbaas.mx.model.Request;
import com.lksbaas.mx.service.IDinamicoService;
import com.lksbaas.mx.service.impl.CatalogoInstitucionesService;
import com.lksbaas.mx.service.impl.ImplUtilsServices;
import com.lksbaas.mx.v2.api.dto.InstitucionSpeiDto;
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

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class CatalogosControllerTest {

    private MockMvc mockMvc;

    @Mock
    private IDinamicoService serviceCatalogo;

    @Mock
    private ImplUtilsServices utilsServices;

    @Mock
    private CatalogoInstitucionesService catalogoInstitucionesService;

    @InjectMocks
    private CatalogosController controller;

    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    @DisplayName("getFechaOperacion retorna 200 y maneja excepcion 500")
    void testFechaOperacion() throws Exception {
        when(utilsServices.obtenerFechaOperacion()).thenReturn(Map.of("fecha", "2026-11-08"));
        mockMvc.perform(get("/catalogo/fecha-operacion"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/catalogo/fecha-operacion"))
                .andExpect(status().isOk());

        when(utilsServices.obtenerFechaOperacion()).thenThrow(new RuntimeException("Error"));
        mockMvc.perform(get("/catalogo/fecha-operacion"))
                .andExpect(status().isInternalServerError());
    }

    @Test
    @DisplayName("getUltimaClaveRastreo retorna 200 y maneja excepcion 500")
    void testUltimaClaveRastreo() throws Exception {
        when(utilsServices.generarUltimaClaveRastreo()).thenReturn(Map.of("clave", "CR123"));
        mockMvc.perform(get("/catalogo/ultima-clave-rastreo"))
                .andExpect(status().isOk());

        when(utilsServices.generarUltimaClaveRastreo()).thenThrow(new RuntimeException("Error"));
        mockMvc.perform(get("/catalogo/ultima-clave-rastreo"))
                .andExpect(status().isInternalServerError());
    }

    @Test
    @DisplayName("spsGeneralesCategoria y spsProductosServicios retornan resultado dinamico")
    void testConsultasDinamicas() throws Exception {
        when(serviceCatalogo.execQueryDinamico(any(), any())).thenReturn("{\"codigo\":0}");

        Request request = new Request();
        mockMvc.perform(post("/catalogo/get-generales-categoria")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(request)))
                .andExpect(status().isOk());

        mockMvc.perform(post("/catalogo/get-productos-servicios")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(request)))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("getInstitucionesSpei retorna 200 con lista de instituciones y maneja error 500")
    void testInstitucionesSpei() throws Exception {
        when(catalogoInstitucionesService.listarInstituciones())
                .thenReturn(List.of(new InstitucionSpeiDto(40012, "BBVA MEXICO", "012")));

        mockMvc.perform(get("/catalogo/instituciones"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.codigo").value(0))
                .andExpect(jsonPath("$.info[0].clave").value(40012))
                .andExpect(jsonPath("$.info[0].participante").value("BBVA MEXICO"))
                .andExpect(jsonPath("$.info[0].inicioClabe").value("012"));

        when(catalogoInstitucionesService.listarInstituciones())
                .thenThrow(new RuntimeException("DB error"));

        mockMvc.perform(get("/catalogo/instituciones"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.codigo").value(1));
    }
}

