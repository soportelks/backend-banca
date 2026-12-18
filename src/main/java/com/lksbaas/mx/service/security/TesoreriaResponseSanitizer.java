package com.lksbaas.mx.service.security;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.lksbaas.mx.exception.CodigoSeguridadException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Proyecta únicamente los campos estrictamente necesarios hacia el frontend
 * (principio de mínima exposición de datos, OWASP API3:2023) y valida pertenencia
 * anti-IDOR en respuestas de tesorería.
 */
public final class TesoreriaResponseSanitizer {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String KEY_CODIGO = "codigo";
    private static final String KEY_MENSAJE = "mensaje";
    private static final String KEY_INFO = "info";

    private static final List<String> CAMPOS_MOV_HISTORICO = List.of(
            "movimiento_id",
            "fecha",
            "descripcion",
            "monto",
            "operacion",
            "estatus",
            "orden"
    );

    private static final List<String> CAMPOS_INFO_MOVIMIENTO = List.of(
            "monto",
            "fecha_hora",
            "claverastreo",
            "conceptopago",
            "nombreordenante",
            "cuentaordenante",
            "nombrebeneficiario",
            "cuentabeneficiario",
            "empresa",
            "fechaoperacion"
    );

    private static final List<String> CAMPOS_COMISIONES = List.of(
            "estatus",
            "saldo_minimo",
            "comision_spei"
    );

    private TesoreriaResponseSanitizer() {
    }

    public static String sanitizarMovimientosHistoricos(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            return rawJson;
        }
        try {
            JsonNode root = MAPPER.readTree(rawJson);
            if (!root.isObject() || !root.has(KEY_INFO) || !root.get(KEY_INFO).isArray()) {
                return rawJson;
            }
            ObjectNode sanitized = crearEnvolventeBase(root);
            ArrayNode items = MAPPER.createArrayNode();
            for (JsonNode item : root.get(KEY_INFO)) {
                if (item.isObject()) {
                    items.add(proyectarCampos(item, CAMPOS_MOV_HISTORICO));
                }
            }
            sanitized.set(KEY_INFO, items);
            return MAPPER.writeValueAsString(sanitized);
        } catch (JsonProcessingException e) {
            return rawJson;
        }
    }

    public static String sanitizarYValidarInfoMovimiento(String rawJson, String clabeAutenticada) {
        if (rawJson == null || rawJson.isBlank()) {
            return rawJson;
        }
        JsonNode root;
        try {
            root = MAPPER.readTree(rawJson);
        } catch (JsonProcessingException e) {
            return rawJson;
        }

        if (!root.isObject() || !root.has(KEY_INFO)) {
            return rawJson;
        }

        JsonNode infoNode = root.get(KEY_INFO);
        ObjectNode sanitized = crearEnvolventeBase(root);

        if (infoNode.isArray()) {
            ArrayNode items = MAPPER.createArrayNode();
            for (JsonNode item : infoNode) {
                if (item.isObject()) {
                    validarPertenenciaClabe(item, clabeAutenticada);
                    items.add(proyectarCampos(item, CAMPOS_INFO_MOVIMIENTO));
                }
            }
            sanitized.set(KEY_INFO, items);
        } else if (infoNode.isObject()) {
            validarPertenenciaClabe(infoNode, clabeAutenticada);
            sanitized.set(KEY_INFO, proyectarCampos(infoNode, CAMPOS_INFO_MOVIMIENTO));
        } else {
            return rawJson;
        }

        try {
            return MAPPER.writeValueAsString(sanitized);
        } catch (JsonProcessingException e) {
            return rawJson;
        }
    }

    public static Map<String, Object> sanitizarComisionesCliente(Map<String, Object> resultado) {
        if (resultado == null || !(resultado.get(KEY_INFO) instanceof List<?> lista)) {
            return resultado;
        }

        Map<String, Object> sanitized = new LinkedHashMap<>();
        if (resultado.containsKey(KEY_CODIGO)) {
            sanitized.put(KEY_CODIGO, resultado.get(KEY_CODIGO));
        }
        if (resultado.containsKey(KEY_MENSAJE)) {
            sanitized.put(KEY_MENSAJE, resultado.get(KEY_MENSAJE));
        }

        List<Map<String, Object>> infoSanitizada = new ArrayList<>(lista.size());
        for (Object elem : lista) {
            if (elem instanceof Map<?, ?> mapElem) {
                Map<String, Object> proyectado = new LinkedHashMap<>();
                for (String campo : CAMPOS_COMISIONES) {
                    if (mapElem.containsKey(campo)) {
                        proyectado.put(campo, mapElem.get(campo));
                    }
                }
                infoSanitizada.add(proyectado);
            }
        }
        sanitized.put(KEY_INFO, infoSanitizada);
        return sanitized;
    }

    private static ObjectNode crearEnvolventeBase(JsonNode root) {
        ObjectNode sanitized = MAPPER.createObjectNode();
        if (root.has(KEY_CODIGO)) {
            sanitized.set(KEY_CODIGO, root.get(KEY_CODIGO));
        }
        if (root.has(KEY_MENSAJE)) {
            sanitized.set(KEY_MENSAJE, root.get(KEY_MENSAJE));
        }
        return sanitized;
    }

    private static ObjectNode proyectarCampos(JsonNode origen, List<String> camposPermitidos) {
        ObjectNode destino = MAPPER.createObjectNode();
        for (String campo : camposPermitidos) {
            if (origen.has(campo)) {
                destino.set(campo, origen.get(campo));
            }
        }
        return destino;
    }

    private static void validarPertenenciaClabe(JsonNode item, String clabeAutenticada) {
        if (clabeAutenticada == null || clabeAutenticada.isBlank()) {
            throw new CodigoSeguridadException("No tienes permiso para consultar el detalle de este movimiento.");
        }
        String clabeObjetivo = clabeAutenticada.trim();
        String cuentaOrdenante = obtenerTexto(item, "cuentaordenante");
        String cuentaBeneficiario = obtenerTexto(item, "cuentabeneficiario");
        if (!clabeObjetivo.equals(cuentaOrdenante) && !clabeObjetivo.equals(cuentaBeneficiario)) {
            throw new CodigoSeguridadException("No tienes permiso para consultar el detalle de este movimiento.");
        }
    }

    private static String obtenerTexto(JsonNode node, String campo) {
        if (!node.hasNonNull(campo)) {
            return "";
        }
        return node.get(campo).asText("").trim();
    }
}
