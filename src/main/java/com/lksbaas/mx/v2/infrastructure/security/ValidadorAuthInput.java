package com.lksbaas.mx.v2.infrastructure.security;

import java.util.Set;
import java.util.regex.Pattern;

/**
 * Validaciones estrictas por lista blanca para entradas de autenticación v2.
 */
public final class ValidadorAuthInput {

    public static final int MAX_PASSWORD_LENGTH = 64;
    private static final Pattern PATRON_TELEFONO_10 = Pattern.compile("^[1-9]\\d{9}$");
    private static final Pattern PATRON_DIGITOS_REPETIDOS = Pattern.compile("^(\\d)\\1{9}$");
    private static final Pattern PATRON_CONTROL = Pattern.compile("[\\u0000-\\u001F\\u007F]");
    private static final Pattern PATRON_TAB_ID = Pattern.compile("^[A-Za-z0-9._-]{1,128}$");

    private static final Set<String> SECUENCIAS_INVALIDAS = Set.of(
            "0123456789",
            "1234567890",
            "9876543210",
            "0987654321"
    );

    private ValidadorAuthInput() {
    }

    public static String validarTelefonoEstricto(String telefonoRaw) {
        if (telefonoRaw == null) {
            throw new IllegalArgumentException("Ingresa un número de teléfono válido de 10 dígitos.");
        }
        String telefono = telefonoRaw.trim();
        if (!PATRON_TELEFONO_10.matcher(telefono).matches()
                || PATRON_DIGITOS_REPETIDOS.matcher(telefono).matches()
                || SECUENCIAS_INVALIDAS.contains(telefono)) {
            throw new IllegalArgumentException("Ingresa un número de teléfono válido de 10 dígitos.");
        }
        return telefono;
    }

    public static void validarContrasenaEntrada(String contrasena) {
        if (contrasena == null || contrasena.isEmpty() || contrasena.length() > MAX_PASSWORD_LENGTH) {
            throw new IllegalArgumentException(
                    "La contraseña debe tener entre 1 y " + MAX_PASSWORD_LENGTH + " caracteres.");
        }
        if (PATRON_CONTROL.matcher(contrasena).find()) {
            throw new IllegalArgumentException("La contraseña contiene caracteres no permitidos.");
        }
    }

    public static String validarTabId(String tabId) {
        if (tabId == null || !PATRON_TAB_ID.matcher(tabId.trim()).matches()) {
            throw new IllegalArgumentException("El identificador de pestaña tiene un formato inválido.");
        }
        return tabId.trim();
    }
}
