package com.lksbaas.mx.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lksbaas.mx.exception.CodigoSeguridadException;
import com.lksbaas.mx.model.Prospecto;
import com.lksbaas.mx.model.Request;
import com.lksbaas.mx.model.RequestParam;
import com.lksbaas.mx.service.IDinamicoService;
import com.lksbaas.mx.service.impl.*;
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
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class TesoreriaControllerTest {

    private MockMvc mockMvc;

    @Mock
    private ImplPagosServices pagosServices;

    @Mock
    private ImplPagosMasivosServices pagosServicesMasivos;

    @Mock
    private ComprobantesService comprobantesService;

    @Mock
    private ImplTraspasosServices traspasos;

    @Mock
    private ImplSaldoServices saldo;

    @Mock
    private ImplComicionesServices comiciones;

    @Mock
    private IDinamicoService service;

    @Mock
    private SeguridadTransaccionalHelper seguridadHelper;

    @InjectMocks
    private TesoreriaController tesoreriaController;

    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(tesoreriaController).build();
    }

    @Test
    @DisplayName("spsMovHistoricoCliente delega en servicio")
    void testSpsMovHistoricoCliente() throws Exception {
        when(service.execQueryDinamico(any(Request.class), nullable(String.class)))
                .thenReturn("{\"resultado\":\"ok\"}");

        Request req = new Request();
        mockMvc.perform(post("/tesoreria/get-mov-historico-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(content().string("{\"resultado\":\"ok\"}"));

        mockMvc.perform(post("/api/tesoreria/get-mov-historico-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(content().string("{\"resultado\":\"ok\"}"));
    }

    @Test
    @DisplayName("spsMovHistoricoCliente bloquea IDOR cuando numero_cliente no pertenece al JWT")
    void testSpsMovHistoricoCliente_IdorBloqueado() throws Exception {
        doThrow(new CodigoSeguridadException("No tienes permiso para operar o consultar información de otro cliente."))
                .when(seguridadHelper).validarPertenenciaCliente("99999");

        Request req = new Request();
        req.setDatos(Map.of("numero_cliente", "99999"));

        mockMvc.perform(post("/tesoreria/get-mov-historico-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value(1));
    }

    @Test
    @DisplayName("obtenerComisionesPorNumeroCliente delega en comiciones service")
    void testObtenerComisionesPorNumeroCliente() throws Exception {
        Map<String, String> req = Map.of("numero_cliente", "12345");
        when(comiciones.obtenerComisionesPorNumeroCliente("12345"))
                .thenReturn(Map.of("codigo", 0, "mensaje", "ok"));

        mockMvc.perform(post("/tesoreria/comiciones-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req)))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("endpoints transaccionales retornan 403 ante CodigoSeguridadException")
    void testTransaccionalesRetornan403SinAutorizacion() throws Exception {
        when(pagosServices.registrarSPEI(any())).thenThrow(new CodigoSeguridadException("Se requiere OTP"));
        when(pagosServicesMasivos.registrarSPEI(any())).thenThrow(new CodigoSeguridadException("Se requiere OTP"));
        when(traspasos.procesarMovimientoTraspaso(any())).thenThrow(new CodigoSeguridadException("Se requiere OTP"));

        String body = "{}";
        mockMvc.perform(post("/tesoreria/registrar-spei").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/tesoreria/registrar-spei-masivos").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/tesoreria/enviar-movimientos-traspaso").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("get-mov-historico-cliente elimina clave_t_mov y conserva solo campos necesarios")
    void testGetMovHistoricoCliente_Sanitizado() throws Exception {
        String rawResponse = """
                {
                  "codigo": "0",
                  "mensaje": "Datos del mes actual obtenidos correctamente",
                  "info": [
                    {
                      "fecha": "2026-12-11",
                      "monto": 3448.82,
                      "orden": true,
                      "estatus": true,
                      "operacion": "-",
                      "clave_t_mov": "02",
                      "descripcion": "RETIRO",
                      "movimiento_id": 53460
                    }
                  ]
                }
                """;
        when(service.execQueryDinamico(any(Request.class), nullable(String.class))).thenReturn(rawResponse);

        mockMvc.perform(post("/tesoreria/get-mov-historico-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new Request())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.codigo").value("0"))
                .andExpect(jsonPath("$.mensaje").value("Datos del mes actual obtenidos correctamente"))
                .andExpect(jsonPath("$.info[0].movimiento_id").value(53460))
                .andExpect(jsonPath("$.info[0].fecha").value("2026-12-11"))
                .andExpect(jsonPath("$.info[0].descripcion").value("RETIRO"))
                .andExpect(jsonPath("$.info[0].monto").value(3448.82))
                .andExpect(jsonPath("$.info[0].operacion").value("-"))
                .andExpect(jsonPath("$.info[0].estatus").value(true))
                .andExpect(jsonPath("$.info[0].orden").value(true))
                .andExpect(jsonPath("$.info[0].clave_t_mov").doesNotExist());
    }

    @Test
    @DisplayName("get-info-movimiento propio expone solo los 10 campos del recibo y filtra campos internos")
    void testGetInfoMovimiento_PropioSanitizado() throws Exception {
        Prospecto prospecto = new Prospecto();
        prospecto.setNumeroCliente("10");
        prospecto.setClabe("646180606500000385");
        when(seguridadHelper.obtenerProspectoAutenticado()).thenReturn(prospecto);

        String rawResponse = """
                {
                  "codigo": "0",
                  "mensaje": "Datos obtenidos correctamente",
                  "info": [
                    {
                      "id": 6827,
                      "idorden": 6827,
                      "idpoliza": 53846,
                      "idmovimiento": 53460,
                      "movimiento_id": 53460,
                      "cliente_id": 10,
                      "fecha_hora": "2026-12-11T13:14:30.272",
                      "monto": 3448.82,
                      "usuario_id": "c1bdaf6d-ac86-482f-b3cb-f2e5082a2b56",
                      "cve_poliza": "P-01-000053846",
                      "claverastreo": "646RDAMC2026121152930000",
                      "conceptopago": "TRANSFERENCIA SPEI",
                      "cuentabeneficiario": "012028015159662419",
                      "cuentaordenante": "646180606500000385",
                      "empresa": "CAJA_RDAM",
                      "fechaoperacion": 20261211,
                      "firma": "CARGA_MASIVA_SQL",
                      "nombrebeneficiario": "NAVARRO CASTAÑEDA ADRIANA",
                      "nombreordenante": "Prueba",
                      "rfccurpbeneficiario": "ND",
                      "longitud": "0.0",
                      "latitud": "0.0"
                    }
                  ]
                }
                """;
        when(service.execQueryDinamico1Param(any(RequestParam.class), nullable(String.class)))
                .thenReturn(rawResponse);

        RequestParam req = new RequestParam();
        req.setDatos(Map.of("idorden", 53460));

        mockMvc.perform(post("/tesoreria/get-info-movimiento")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info[0].monto").value(3448.82))
                .andExpect(jsonPath("$.info[0].fecha_hora").value("2026-12-11T13:14:30.272"))
                .andExpect(jsonPath("$.info[0].claverastreo").value("646RDAMC2026121152930000"))
                .andExpect(jsonPath("$.info[0].conceptopago").value("TRANSFERENCIA SPEI"))
                .andExpect(jsonPath("$.info[0].nombreordenante").value("Prueba"))
                .andExpect(jsonPath("$.info[0].cuentaordenante").value("646180606500000385"))
                .andExpect(jsonPath("$.info[0].nombrebeneficiario").value("NAVARRO CASTAÑEDA ADRIANA"))
                .andExpect(jsonPath("$.info[0].cuentabeneficiario").value("012028015159662419"))
                .andExpect(jsonPath("$.info[0].empresa").value("CAJA_RDAM"))
                .andExpect(jsonPath("$.info[0].fechaoperacion").value(20261211))
                .andExpect(jsonPath("$.info[0].usuario_id").doesNotExist())
                .andExpect(jsonPath("$.info[0].cliente_id").doesNotExist())
                .andExpect(jsonPath("$.info[0].firma").doesNotExist())
                .andExpect(jsonPath("$.info[0].idpoliza").doesNotExist())
                .andExpect(jsonPath("$.info[0].cve_poliza").doesNotExist())
                .andExpect(jsonPath("$.info[0].rfccurpbeneficiario").doesNotExist())
                .andExpect(jsonPath("$.info[0].longitud").doesNotExist())
                .andExpect(jsonPath("$.info[0].latitud").doesNotExist());
    }

    @Test
    @DisplayName("get-info-movimiento bloquea IDOR con 403 cuando las cuentas no pertenecen al cliente")
    void testGetInfoMovimiento_IdorBloqueado() throws Exception {
        Prospecto prospecto = new Prospecto();
        prospecto.setNumeroCliente("10");
        prospecto.setClabe("646180606500000385");
        when(seguridadHelper.obtenerProspectoAutenticado()).thenReturn(prospecto);

        String rawOtroCliente = """
                {
                  "codigo": "0",
                  "mensaje": "Datos obtenidos correctamente",
                  "info": [
                    {
                      "monto": 5000.00,
                      "cuentaordenante": "646180606500009999",
                      "cuentabeneficiario": "012028015159660000"
                    }
                  ]
                }
                """;
        when(service.execQueryDinamico1Param(any(RequestParam.class), nullable(String.class)))
                .thenReturn(rawOtroCliente);

        RequestParam req = new RequestParam();
        req.setDatos(Map.of("idorden", 99999));

        mockMvc.perform(post("/tesoreria/get-info-movimiento")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value(1));
    }

    @Test
    @DisplayName("comiciones-cliente elimina id e idcliente y conserva estatus, saldo_minimo y comision_spei")
    void testObtenerComisiones_Sanitizado() throws Exception {
        Map<String, Object> fila = new java.util.HashMap<>();
        fila.put("id", 7);
        fila.put("idcliente", 10);
        fila.put("estatus", true);
        fila.put("saldo_minimo", "100.00");
        fila.put("comision_spei", "5.00");
        fila.put("fecha", "2026-12-01");
        fila.put("monto_base", "0.00");
        fila.put("porcentaje", "0.00");

        when(comiciones.obtenerComisionesPorNumeroCliente("12345"))
                .thenReturn(Map.of("codigo", 0, "mensaje", "ok", "info", java.util.List.of(fila)));

        mockMvc.perform(post("/tesoreria/comiciones-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("numero_cliente", "12345"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info[0].estatus").value(true))
                .andExpect(jsonPath("$.info[0].saldo_minimo").value("100.00"))
                .andExpect(jsonPath("$.info[0].comision_spei").value("5.00"))
                .andExpect(jsonPath("$.info[0].id").doesNotExist())
                .andExpect(jsonPath("$.info[0].idcliente").doesNotExist());
    }

    @Test
    @DisplayName("comprobante-pagos retorna 200 OK con bytesComprobante en JSON")
    void testComprobantePago_Ok() throws Exception {
        when(comprobantesService.comprobantePagoSTP(any()))
                .thenReturn("{\"bytesComprobante\":\"JVBERi0xLjQ=\"}");

        mockMvc.perform(post("/tesoreria/comprobante-pagos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"empresa\":\"CAJA_RDAM\",\"claveRastreo\":\"646RDAM123\",\"fechaOperacion\":20261217}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bytesComprobante").value("JVBERi0xLjQ="));
    }

    @Test
    @DisplayName("comprobante-pagos retorna 403 Forbidden ante CodigoSeguridadException")
    void testComprobantePago_Idor403() throws Exception {
        when(comprobantesService.comprobantePagoSTP(any()))
                .thenThrow(new CodigoSeguridadException("No tienes permiso para descargar el comprobante de esta operación."));

        mockMvc.perform(post("/tesoreria/comprobante-pagos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"empresa\":\"CAJA_RDAM\",\"claveRastreo\":\"646RDAM999\",\"fechaOperacion\":20261217}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("1"));
    }

    @Test
    @DisplayName("registrar-spei y registrar-spei-masivos retornan 400 Bad Request ante IllegalArgumentException")
    void testTransaccionalesRetornan400AnteInputInvalido() throws Exception {
        when(pagosServices.registrarSPEI(any()))
                .thenThrow(new IllegalArgumentException("El concepto de pago contiene caracteres no permitidos."));
        when(pagosServicesMasivos.registrarSPEI(any()))
                .thenThrow(new IllegalArgumentException("La cuenta destino debe tener 10, 16 o 18 dígitos."));

        mockMvc.perform(post("/tesoreria/registrar-spei")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("1"))
                .andExpect(jsonPath("$.mensaje").value("El concepto de pago contiene caracteres no permitidos."));

        mockMvc.perform(post("/tesoreria/registrar-spei-masivos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("1"))
                .andExpect(jsonPath("$.mensaje").value("La cuenta destino debe tener 10, 16 o 18 dígitos."));
    }
}
