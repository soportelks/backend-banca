package com.lksbaas.mx.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.lksbaas.mx.exception.CodigoSeguridadException;
import com.lksbaas.mx.exception.ErrorOperacionException;
import com.lksbaas.mx.model.Prospecto;
import com.lksbaas.mx.service.security.IBitacoraCorreoService;
import com.lksbaas.mx.service.security.IDominioCorreoService;
import com.lksbaas.mx.service.security.SeguridadTransaccionalHelper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.HashMap;
import java.util.Map;

@Service
public class ComprobantesService {
    private static final String KEY_EMPRESA = "empresa";
    private static final String KEY_CLAVE_RASTREO = "claveRastreo";
    private static final String KEY_FECHA_OPERACION = "fechaOperacion";
    private static final String KEY_MENSAJE = "mensaje";
    private static final String KEY_BYTES_COMPROBANTE = "bytesComprobante";
    private static final String EMPRESA_DEFAULT = "CAJA_RDAM";
    private static final String MSG_SIN_PERMISO = "No tienes permiso para descargar el comprobante de esta operación.";
    private static final String MSG_NO_DISPONIBLE = "El comprobante PDF aún no está disponible para esta operación.";

    private static final Logger log = LoggerFactory.getLogger(ComprobantesService.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Value("${url-comprobante}")
    private String urlComprobante;

    @Value("${urlBanca}")
    private String urlBanca;

    private final ImplFirmaServices firma;

    private final IBitacoraCorreoService bitacoraCorreoService;

    private final IDominioCorreoService dominioCorreoService;

    private final JdbcTemplate jdbcTemplate;

    private final SeguridadTransaccionalHelper seguridadHelper;

    public ComprobantesService(ImplFirmaServices firma,
                               IBitacoraCorreoService bitacoraCorreoService,
                               IDominioCorreoService dominioCorreoService,
                               JdbcTemplate jdbcTemplate,
                               SeguridadTransaccionalHelper seguridadHelper) {
        this.firma = firma;
        this.bitacoraCorreoService = bitacoraCorreoService;
        this.dominioCorreoService = dominioCorreoService;
        this.jdbcTemplate = jdbcTemplate;
        this.seguridadHelper = seguridadHelper;
    }

    @Value("${stp.emulacion.enabled:false}")
    private boolean stpEmulacionEnabled;

    public String comprobantePagoSTP(ObjectNode datos) {
        if (datos == null || !datos.hasNonNull(KEY_CLAVE_RASTREO) || !datos.hasNonNull(KEY_FECHA_OPERACION)) {
            return construirMensajeJson("Faltan datos obligatorios");
        }

        String claveRastreo = datos.get(KEY_CLAVE_RASTREO).asText("").trim();
        String fechaTexto = datos.get(KEY_FECHA_OPERACION).asText("").trim();
        if (claveRastreo.isEmpty() || fechaTexto.isEmpty()) {
            return construirMensajeJson("Faltan datos obligatorios");
        }

        int fechaOperacion;
        try {
            fechaOperacion = Integer.parseInt(fechaTexto);
        } catch (NumberFormatException e) {
            return construirMensajeJson("La fecha de operación no es válida");
        }

        String empresa = datos.hasNonNull(KEY_EMPRESA) && !datos.get(KEY_EMPRESA).asText("").trim().isEmpty()
                ? datos.get(KEY_EMPRESA).asText().trim()
                : EMPRESA_DEFAULT;

        Prospecto prospecto = seguridadHelper.obtenerProspectoAutenticado();
        if (prospecto == null || prospecto.getClabe() == null || prospecto.getClabe().isBlank()) {
            throw new CodigoSeguridadException(MSG_SIN_PERMISO);
        }
        String clabeAutenticada = prospecto.getClabe().trim();

        String sql = """
                SELECT COUNT(1)
                FROM spei.orden
                WHERE TRIM(claverastreo) = ?
                  AND fechaoperacion = ?
                  AND (TRIM(cuentaordenante) = ? OR TRIM(cuentabeneficiario) = ?)
                """;
        Integer registros = jdbcTemplate.queryForObject(
                sql,
                Integer.class,
                claveRastreo,
                fechaOperacion,
                clabeAutenticada,
                clabeAutenticada);
        if (registros == null || registros <= 0) {
            throw new CodigoSeguridadException(MSG_SIN_PERMISO);
        }

        try {
            String cadena = "||" + empresa + "|" + claveRastreo + "||" + fechaOperacion + "||";
            String firmaDigital = firma.firmarDatos(cadena);

            ObjectNode json = JsonNodeFactory.instance.objectNode();
            json.put(KEY_EMPRESA, empresa);
            json.put(KEY_CLAVE_RASTREO, claveRastreo);
            json.put(KEY_FECHA_OPERACION, fechaOperacion);
            json.put("firma", firmaDigital);

            String respuestaStp = obtenerComprobantePago(json);
            return sanitizarRespuestaComprobante(respuestaStp);
        } catch (CodigoSeguridadException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error al procesar comprobante SPEI: {}", e.getMessage());
            return construirMensajeJson(MSG_NO_DISPONIBLE);
        }
    }

    private String sanitizarRespuestaComprobante(String respuestaRaw) {
        if (respuestaRaw != null && !respuestaRaw.isBlank()) {
            try {
                JsonNode node = MAPPER.readTree(respuestaRaw);
                if (node != null && node.isObject()) {
                    if (node.hasNonNull(KEY_BYTES_COMPROBANTE)
                            && !node.get(KEY_BYTES_COMPROBANTE).asText("").trim().isEmpty()) {
                        ObjectNode out = MAPPER.createObjectNode();
                        out.put(KEY_BYTES_COMPROBANTE, node.get(KEY_BYTES_COMPROBANTE).asText());
                        return MAPPER.writeValueAsString(out);
                    }
                    if (node.hasNonNull(KEY_MENSAJE) && !node.get(KEY_MENSAJE).asText("").trim().isEmpty()) {
                        return construirMensajeJson(node.get(KEY_MENSAJE).asText().trim());
                    }
                }
            } catch (Exception ignored) {
                // La respuesta no es JSON estructurado; se devuelve mensaje genérico seguro.
            }
        }
        return construirMensajeJson(MSG_NO_DISPONIBLE);
    }

    private String construirMensajeJson(String mensaje) {
        try {
            ObjectNode out = MAPPER.createObjectNode();
            out.put(KEY_MENSAJE, mensaje);
            return MAPPER.writeValueAsString(out);
        } catch (Exception e) {
            return "{\"mensaje\":\"El comprobante PDF aún no está disponible para esta operación.\"}";
        }
    }

    // Método para obtener el comprobante de pago

    private String resolverTipoAmbiente() {
        if (stpEmulacionEnabled) {
            return "SIMULADA";
        }
        boolean esProd = this.urlComprobante != null && this.urlComprobante.contains("prod");
        return esProd ? "PRODUCCIÓN" : "PRODUCCIÓN / DEMO";
    }

    public String obtenerComprobantePago(ObjectNode json) {
        String tipo = resolverTipoAmbiente();

        if (stpEmulacionEnabled) {
            String mockResp = "{\"mensaje\":\"Comprobante emulado en modo prueba STP\",\"estado\":\"EXITO\",\"folio\":\"MOCK-STP\"}";
            log.info(">>> [STP COMPROBANTE - {}] LO QUE SE MANDÓ:\n{}", tipo, json);
            log.info("<<< [STP COMPROBANTE - {}] LO QUE REGRESA STP:\n{}", tipo, mockResp);
            return mockResp;
        }
        if (urlComprobante == null || urlComprobante.trim().isEmpty()) {
            throw new ErrorOperacionException("URL de comprobante STP no configurada");
        }
        try {
            RestTemplate restTemplate = new RestTemplate();
            String endpointUrl = urlComprobante.trim();

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);

            HttpEntity<ObjectNode> request = new HttpEntity<>(json, headers);

            log.info(">>> [STP COMPROBANTE - {}] LO QUE SE MANDÓ:\n{}", tipo, json);

            // Realiza la solicitud POST y obtiene la respuesta
            ResponseEntity<String> response = restTemplate.exchange(endpointUrl, HttpMethod.POST, request,
                    String.class);
            String responseBody = response.getBody();

            log.info("<<< [STP COMPROBANTE - {}] LO QUE REGRESA STP:\n{}", tipo, responseBody);

            return responseBody; // Retorna el cuerpo de la respuesta como String

        } catch (org.springframework.web.client.HttpStatusCodeException e) {
            String errorBody = e.getResponseBodyAsString();
            log.error("<<< [STP COMPROBANTE - {} - ERROR HTTP {}] LO QUE REGRESA STP:\n{}", tipo, e.getRawStatusCode(), errorBody);
            return !errorBody.isBlank() ? errorBody : "Error al obtener comprobante STP: " + e.getMessage();
        } catch (Exception e) {
            log.error("<<< [STP COMPROBANTE - {} - ERROR] LO QUE REGRESA STP:\n{}", tipo, e.getMessage());
            return String.format("Error al obtener el comprobante: %s", e.getMessage());
        }
    }

    // Método para enviar el comprobante por correo electrónico
    public Map<String, String> enviarComprobantePorEmail(ObjectNode json) {
        String emailDestino = json != null && json.hasNonNull("emailUser")
                ? json.get("emailUser").asText().trim()
                : "";
        String usuario = resolverUsuarioContexto();
        if (dominioCorreoService != null) {
            dominioCorreoService.validarCorreoPermitido(emailDestino, usuario, "COMPROBANTE_SPEI");
        }
        try {
            RestTemplate restTemplate = new RestTemplate();
            String endpointUrl = urlBanca + "/api/auth/retiro";

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);

            HttpEntity<ObjectNode> request = new HttpEntity<>(json, headers);

            // Realiza la solicitud POST y obtiene la respuesta
            ResponseEntity<String> response = restTemplate.exchange(endpointUrl, HttpMethod.POST, request,
                    String.class);

            if (bitacoraCorreoService != null && !emailDestino.isBlank()) {
                bitacoraCorreoService.registrarResultado(
                        usuario, emailDestino, null, "COMPROBANTE_SPEI",
                        "Comprobante de transferencia SPEI", true, 1, null, null, false);
            }

            // Crea la respuesta con un mensaje de éxito
            Map<String, String> respuesta = new HashMap<>();
            respuesta.put("mensaje", "Enviado! " + response.getBody());

            return respuesta;

        } catch (Exception e) {
            if (bitacoraCorreoService != null && !emailDestino.isBlank()) {
                bitacoraCorreoService.registrarResultado(
                        usuario, emailDestino, null, "COMPROBANTE_SPEI",
                        "Comprobante de transferencia SPEI", false, 1, null, e.getMessage(), false);
            }
            // Si ocurre un error, se retorna un mensaje de error
            Map<String, String> errorResponse = new HashMap<>();
            errorResponse.put("mensaje", "Error al obtener el comprobante: " + e.getMessage());
            return errorResponse;
        }
    }

    private String resolverUsuarioContexto() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getName() != null && !"anonymousUser".equals(auth.getName())) {
            return auth.getName();
        }
        return null;
    }
}
