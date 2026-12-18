package com.lksbaas.mx.service.security;

import com.fasterxml.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Validador centralizado por listas blancas para órdenes SPEI individuales y masivas.
 * Bloquea entradas con caracteres o patrones asociados a SQL Injection y JS/XSS.
 */
public final class ValidadorSpeiInput {

    private static final Pattern PATRON_CONTROL = Pattern.compile("[\\u0000-\\u001F\\u007F]");
    private static final Pattern PATRON_PELIGROSO = Pattern.compile(
            "(?i)(<script|</|javascript:|vbscript:|on\\w+\\s*=|--|/\\*|\\*/|[;'\"<>\\\\]|\\b(SELECT|UNION|DROP|DELETE|INSERT|UPDATE|ALTER|EXEC|COPY)\\b)"
    );

    private static final Pattern PATRON_CUENTA_BENEFICIARIO = Pattern.compile("^\\d{10}$|^\\d{16}$|^\\d{18}$");
    private static final Pattern PATRON_CUENTA_REPETIDA = Pattern.compile("^(\\d)\\1+$");
    private static final Pattern PATRON_INSTITUCION = Pattern.compile("^\\d{4,5}$");
    private static final Pattern PATRON_TEXTO_SPEI = Pattern.compile("^[A-Za-z0-9ÁÉÍÓÚÜÑáéíóúüñ .,&-]{2,40}$");
    private static final Pattern PATRON_REFERENCIA = Pattern.compile("^\\d{1,7}$");
    private static final Pattern PATRON_SOLO_CEROS = Pattern.compile("^0+$");
    private static final Pattern PATRON_MONTO = Pattern.compile("^\\d{1,12}(\\.\\d{1,2})?$");
    private static final Pattern PATRON_RFC_CURP = Pattern.compile("^[A-Z0-9Ñ&]{2,18}$");
    private static final Pattern PATRON_EMPRESA = Pattern.compile("^[A-Za-z0-9_-]{2,20}$");
    private static final Pattern PATRON_IDEMPOTENCY = Pattern.compile("^[A-Za-z0-9_-]{1,100}$");
    private static final Pattern PATRON_COORDENADA = Pattern.compile("^-?\\d{1,3}(\\.\\d{1,10})?$");

    private ValidadorSpeiInput() {
    }

    public static void validarYNormalizarOrden(ObjectNode pagoNode) {
        if (pagoNode == null) {
            throw new IllegalArgumentException("Datos de la orden de pago no proporcionados.");
        }

        String cuenta = requerirTextoSeguro(pagoNode, "cuentaBeneficiario", "La cuenta destino es obligatoria.");
        if (!PATRON_CUENTA_BENEFICIARIO.matcher(cuenta).matches()
                || PATRON_CUENTA_REPETIDA.matcher(cuenta).matches()) {
            throw new IllegalArgumentException("La cuenta destino es inválida o debe tener 10, 16 o 18 dígitos válidos.");
        }
        pagoNode.put("cuentaBeneficiario", cuenta);
        pagoNode.put("tipoCuentaBeneficiario", resolverTipoCuenta(cuenta));

        String institucion = requerirTextoSeguro(
                pagoNode,
                "institucionContraparte",
                "La institución destino es obligatoria."
        );
        if (!PATRON_INSTITUCION.matcher(institucion).matches()) {
            throw new IllegalArgumentException("La clave de institución destino debe tener 4 o 5 dígitos.");
        }
        pagoNode.put("institucionContraparte", institucion);

        String nombreBeneficiario = normalizarEspacios(
                requerirTextoSeguro(pagoNode, "nombreBeneficiario", "El nombre del beneficiario es obligatorio.")
        );
        asegurarSinPatronesPeligrosos(nombreBeneficiario, "nombre del beneficiario");
        if (!PATRON_TEXTO_SPEI.matcher(nombreBeneficiario).matches()) {
            throw new IllegalArgumentException(
                    "El nombre del beneficiario debe tener entre 2 y 40 caracteres alfanuméricos permitidos."
            );
        }
        pagoNode.put("nombreBeneficiario", nombreBeneficiario);

        String conceptoPago = normalizarEspacios(
                requerirTextoSeguro(pagoNode, "conceptoPago", "El concepto de pago es obligatorio.")
        );
        asegurarSinPatronesPeligrosos(conceptoPago, "concepto de pago");
        if (!PATRON_TEXTO_SPEI.matcher(conceptoPago).matches()) {
            throw new IllegalArgumentException(
                    "El concepto de pago debe tener entre 2 y 40 caracteres alfanuméricos permitidos."
            );
        }
        pagoNode.put("conceptoPago", conceptoPago);

        String referencia = requerirTextoSeguro(pagoNode, "referenciaNumerica", "La referencia numérica es obligatoria.");
        if (!PATRON_REFERENCIA.matcher(referencia).matches() || PATRON_SOLO_CEROS.matcher(referencia).matches()) {
            throw new IllegalArgumentException("La referencia numérica debe contener entre 1 y 7 dígitos mayores a cero.");
        }
        pagoNode.put("referenciaNumerica", referencia);

        String montoTexto = requerirTextoSeguro(pagoNode, "monto", "El monto de la transferencia es obligatorio.");
        if (!PATRON_MONTO.matcher(montoTexto).matches()) {
            throw new IllegalArgumentException("El monto debe ser un número positivo con máximo 2 decimales.");
        }
        BigDecimal monto = new BigDecimal(montoTexto);
        if (monto.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("El monto de la transferencia debe ser mayor a cero.");
        }

        String rfcCurp = obtenerTextoOpcional(pagoNode, "rfcCurpBeneficiario");
        if (rfcCurp.isEmpty()) {
            pagoNode.put("rfcCurpBeneficiario", "ND");
        } else {
            String rfcUpper = rfcCurp.toUpperCase(Locale.ROOT);
            asegurarSinPatronesPeligrosos(rfcUpper, "RFC/CURP del beneficiario");
            if (!PATRON_RFC_CURP.matcher(rfcUpper).matches()) {
                throw new IllegalArgumentException("El RFC/CURP del beneficiario tiene un formato inválido.");
            }
            pagoNode.put("rfcCurpBeneficiario", rfcUpper);
        }

        String tipoPago = obtenerTextoOpcional(pagoNode, "tipoPago");
        if (tipoPago.isEmpty()) {
            pagoNode.put("tipoPago", "1");
        } else if (!"1".equals(tipoPago)) {
            throw new IllegalArgumentException("El tipo de pago permitido es únicamente SPEI ordinario (1).");
        }

        String empresa = obtenerTextoOpcional(pagoNode, "empresa");
        if (empresa.isEmpty()) {
            pagoNode.put("empresa", "CAJA_RDAM");
        } else {
            asegurarSinPatronesPeligrosos(empresa, "empresa");
            if (!PATRON_EMPRESA.matcher(empresa).matches()) {
                throw new IllegalArgumentException("El identificador de empresa tiene un formato inválido.");
            }
            pagoNode.put("empresa", empresa);
        }

        normalizarCoordenada(pagoNode, "latitud");
        normalizarCoordenada(pagoNode, "longitud");
    }

    private static void normalizarCoordenada(ObjectNode pagoNode, String campo) {
        String valor = obtenerTextoOpcional(pagoNode, campo);
        if (valor.isEmpty()) {
            pagoNode.put(campo, "0.0");
            return;
        }
        asegurarSinPatronesPeligrosos(valor, campo);
        if (!PATRON_COORDENADA.matcher(valor).matches()) {
            throw new IllegalArgumentException("El campo " + campo + " tiene un formato inválido.");
        }
        pagoNode.put(campo, valor);
    }

    public static void validarIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return;
        }
        String limpia = idempotencyKey.trim();
        asegurarSinPatronesPeligrosos(limpia, "clave de idempotencia");
        if (!PATRON_IDEMPOTENCY.matcher(limpia).matches()) {
            throw new IllegalArgumentException("La clave de idempotencia tiene un formato inválido.");
        }
    }

    private static String requerirTextoSeguro(ObjectNode node, String campo, String mensajeVacio) {
        String valor = obtenerTextoOpcional(node, campo);
        if (valor.isEmpty()) {
            throw new IllegalArgumentException(mensajeVacio);
        }
        asegurarSinPatronesPeligrosos(valor, campo);
        return valor;
    }

    private static String obtenerTextoOpcional(ObjectNode node, String campo) {
        if (node == null || !node.hasNonNull(campo)) {
            return "";
        }
        return node.get(campo).asText("").trim();
    }

    private static void asegurarSinPatronesPeligrosos(String valor, String etiquetaCampo) {
        if (PATRON_CONTROL.matcher(valor).find() || PATRON_PELIGROSO.matcher(valor).find()) {
            throw new IllegalArgumentException("El campo " + etiquetaCampo + " contiene caracteres o expresiones no permitidas.");
        }
    }

    private static String normalizarEspacios(String texto) {
        return texto.replaceAll("\\s+", " ").trim();
    }

    private static String resolverTipoCuenta(String cuenta) {
        return switch (cuenta.length()) {
            case 16 -> "3";
            case 10 -> "10";
            default -> "40";
        };
    }
}
