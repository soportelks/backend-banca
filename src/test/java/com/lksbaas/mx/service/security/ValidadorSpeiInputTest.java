package com.lksbaas.mx.service.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ValidadorSpeiInputTest {

    private final ObjectMapper mapper = new ObjectMapper();

    private ObjectNode crearOrdenValida() {
        ObjectNode node = mapper.createObjectNode();
        node.put("cuentaBeneficiario", " 012028015499143465 ");
        node.put("institucionContraparte", "40012");
        node.put("nombreBeneficiario", "  Juan   Perez  Lopez ");
        node.put("conceptoPago", " Pago   servicios  mensuales ");
        node.put("referenciaNumerica", "123456");
        node.put("monto", "1500.50");
        return node;
    }

    @Test
    @DisplayName("Acepta orden valida y normaliza espacios, tipoCuentaBeneficiario y valores por defecto")
    void testOrdenValida() {
        ObjectNode node = crearOrdenValida();
        assertDoesNotThrow(() -> ValidadorSpeiInput.validarYNormalizarOrden(node));

        assertEquals("012028015499143465", node.get("cuentaBeneficiario").asText());
        assertEquals("40", node.get("tipoCuentaBeneficiario").asText());
        assertEquals("Juan Perez Lopez", node.get("nombreBeneficiario").asText());
        assertEquals("Pago servicios mensuales", node.get("conceptoPago").asText());
        assertEquals("ND", node.get("rfcCurpBeneficiario").asText());
        assertEquals("1", node.get("tipoPago").asText());
        assertEquals("CAJA_RDAM", node.get("empresa").asText());
        assertEquals("0.0", node.get("latitud").asText());
        assertEquals("0.0", node.get("longitud").asText());
    }

    @Test
    @DisplayName("Rechaza intentos de SQL Injection en nombreBeneficiario y conceptoPago sin reflejar el input")
    void testRechazaSqlInjection() {
        String[] payloads = {
                "' OR 1=1--",
                "Robert'); DROP TABLE spei.orden;--",
                "PAGO UNION SELECT password FROM users"
        };

        for (String payload : payloads) {
            ObjectNode nodeConcepto = crearOrdenValida();
            nodeConcepto.put("conceptoPago", payload);
            IllegalArgumentException ex1 = assertThrows(
                    IllegalArgumentException.class,
                    () -> ValidadorSpeiInput.validarYNormalizarOrden(nodeConcepto)
            );
            assertFalse(ex1.getMessage().contains(payload));

            ObjectNode nodeNombre = crearOrdenValida();
            nodeNombre.put("nombreBeneficiario", payload);
            IllegalArgumentException ex2 = assertThrows(
                    IllegalArgumentException.class,
                    () -> ValidadorSpeiInput.validarYNormalizarOrden(nodeNombre)
            );
            assertFalse(ex2.getMessage().contains(payload));
        }
    }

    @Test
    @DisplayName("Rechaza intentos de JS y XSS en campos de texto")
    void testRechazaXssJs() {
        String[] payloads = {
                "<script>alert(1)</script>",
                "javascript:alert(1)",
                "<img onerror=alert(1)>"
        };

        for (String payload : payloads) {
            ObjectNode node = crearOrdenValida();
            node.put("conceptoPago", payload);
            IllegalArgumentException ex = assertThrows(
                    IllegalArgumentException.class,
                    () -> ValidadorSpeiInput.validarYNormalizarOrden(node)
            );
            assertFalse(ex.getMessage().contains("<script"));
            assertFalse(ex.getMessage().contains("javascript:"));
        }
    }

    @Test
    @DisplayName("Rechaza montos invalidos, cuentas de longitud invalida y referencias con letras")
    void testRechazaFormatosInvalidos() {
        ObjectNode montoNegativo = crearOrdenValida();
        montoNegativo.put("monto", "-10.00");
        assertThrows(IllegalArgumentException.class, () -> ValidadorSpeiInput.validarYNormalizarOrden(montoNegativo));

        ObjectNode montoTresDecimales = crearOrdenValida();
        montoTresDecimales.put("monto", "10.123");
        assertThrows(IllegalArgumentException.class, () -> ValidadorSpeiInput.validarYNormalizarOrden(montoTresDecimales));

        ObjectNode montoCientifico = crearOrdenValida();
        montoCientifico.put("monto", "1e5");
        assertThrows(IllegalArgumentException.class, () -> ValidadorSpeiInput.validarYNormalizarOrden(montoCientifico));

        ObjectNode cuentaInvalida = crearOrdenValida();
        cuentaInvalida.put("cuentaBeneficiario", "123456789012");
        assertThrows(IllegalArgumentException.class, () -> ValidadorSpeiInput.validarYNormalizarOrden(cuentaInvalida));

        ObjectNode cuentaCeros = crearOrdenValida();
        cuentaCeros.put("cuentaBeneficiario", "000000000000000000");
        assertThrows(IllegalArgumentException.class, () -> ValidadorSpeiInput.validarYNormalizarOrden(cuentaCeros));

        ObjectNode refInvalida = crearOrdenValida();
        refInvalida.put("referenciaNumerica", "123AB");
        assertThrows(IllegalArgumentException.class, () -> ValidadorSpeiInput.validarYNormalizarOrden(refInvalida));

        ObjectNode refCero = crearOrdenValida();
        refCero.put("referenciaNumerica", "0");
        assertThrows(IllegalArgumentException.class, () -> ValidadorSpeiInput.validarYNormalizarOrden(refCero));

        ObjectNode latInvalida = crearOrdenValida();
        latInvalida.put("latitud", "<script>1</script>");
        assertThrows(IllegalArgumentException.class, () -> ValidadorSpeiInput.validarYNormalizarOrden(latInvalida));

        ObjectNode lonInvalida = crearOrdenValida();
        lonInvalida.put("longitud", "abc");
        assertThrows(IllegalArgumentException.class, () -> ValidadorSpeiInput.validarYNormalizarOrden(lonInvalida));

        ObjectNode coordValidas = crearOrdenValida();
        coordValidas.put("latitud", "32.5149469");
        coordValidas.put("longitud", "-117.0382471");
        assertDoesNotThrow(() -> ValidadorSpeiInput.validarYNormalizarOrden(coordValidas));
    }
}
