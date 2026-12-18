package com.lksbaas.mx.v2.api.dto;

import java.time.Instant;
import java.util.Map;

/**
 * Respuesta de error uniforme para /api/v2 sin exposición de trazas internas ni SQL.
 */
public record ApiErrorResponseV2(
        Instant timestamp,
        int status,
        String errorCode,
        String message,
        String path,
        Map<String, String> fieldErrors
) {
}
