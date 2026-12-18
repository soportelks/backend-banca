package com.lksbaas.mx.v2.domain.exception;

import org.springframework.http.HttpStatus;

/**
 * Excepción controlada para el dominio /api/v2 con código HTTP y código de error estable.
 */
public class ApiV2Exception extends RuntimeException {

    private final HttpStatus status;
    private final String errorCode;

    public ApiV2Exception(HttpStatus status, String errorCode, String message) {
        super(message);
        this.status = status;
        this.errorCode = errorCode;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getErrorCode() {
        return errorCode;
    }
}
