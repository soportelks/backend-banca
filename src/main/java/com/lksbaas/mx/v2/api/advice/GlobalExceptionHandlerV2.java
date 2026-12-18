package com.lksbaas.mx.v2.api.advice;

import com.lksbaas.mx.exception.CodigoSeguridadException;
import com.lksbaas.mx.v2.api.dto.ApiErrorResponseV2;
import com.lksbaas.mx.v2.application.service.BitacoraTrazabilidadService;
import com.lksbaas.mx.v2.domain.exception.ApiV2Exception;
import com.lksbaas.mx.v2.infrastructure.db.DatabaseResilienceService;
import com.lksbaas.mx.v2.infrastructure.security.SessionPrincipalDetails;
import com.lksbaas.mx.v2.infrastructure.stp.StpGatewayException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Manejador global centralizado de errores para los controladores /api/v2.
 * Persiste trazabilidad completa en PostgreSQL y evita filtrar trazas internas al cliente o consola.
 */
@RestControllerAdvice(basePackages = "com.lksbaas.mx.v2.api.controller")
public class GlobalExceptionHandlerV2 {

    private final BitacoraTrazabilidadService trazabilidadService;
    private final DatabaseResilienceService databaseResilienceService;

    public GlobalExceptionHandlerV2() {
        this(null, null);
    }

    public GlobalExceptionHandlerV2(BitacoraTrazabilidadService trazabilidadService) {
        this(trazabilidadService, null);
    }

    @Autowired
    public GlobalExceptionHandlerV2(
            @Autowired(required = false) BitacoraTrazabilidadService trazabilidadService,
            @Autowired(required = false) DatabaseResilienceService databaseResilienceService) {
        this.trazabilidadService = trazabilidadService;
        this.databaseResilienceService = databaseResilienceService;
    }

    @ExceptionHandler(ApiV2Exception.class)
    public ResponseEntity<ApiErrorResponseV2> handleApiV2Exception(ApiV2Exception ex,
                                                                   HttpServletRequest request) {
        registrarEnBd("WARN", "API_V2", ex.getErrorCode(), ex.getStatus().value(), request, ex.getMessage(), null);
        return build(ex.getStatus(), ex.getErrorCode(), ex.getMessage(), request, null);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponseV2> handleValidation(MethodArgumentNotValidException ex,
                                                               HttpServletRequest request) {
        Map<String, String> fields = new LinkedHashMap<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            fields.putIfAbsent(fieldError.getField(), fieldError.getDefaultMessage());
        }
        registrarEnBd("WARN", "VALIDACION", "VALIDACION_INVALIDA", 400, request,
                "Errores de validación en entrada DTO", fields.toString());
        return build(HttpStatus.BAD_REQUEST, "VALIDACION_INVALIDA",
                "Los datos enviados contienen errores de validación", request, fields);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiErrorResponseV2> handleIllegalArgument(IllegalArgumentException ex,
                                                                    HttpServletRequest request) {
        registrarEnBd("WARN", "VALIDACION", "SOLICITUD_INVALIDA", 400, request, ex.getMessage(), null);
        return build(HttpStatus.BAD_REQUEST, "SOLICITUD_INVALIDA", ex.getMessage(), request, null);
    }

    @ExceptionHandler(CodigoSeguridadException.class)
    public ResponseEntity<ApiErrorResponseV2> handleCodigoSeguridad(CodigoSeguridadException ex,
                                                                    HttpServletRequest request) {
        registrarEnBd("WARN", "MFA", "SEGURIDAD_RECHAZADA", 400, request, ex.getMessage(), null);
        return build(HttpStatus.BAD_REQUEST, "SEGURIDAD_RECHAZADA", ex.getMessage(), request, null);
    }

    @ExceptionHandler(StpGatewayException.class)
    public ResponseEntity<ApiErrorResponseV2> handleStp(StpGatewayException ex,
                                                        HttpServletRequest request) {
        if (trazabilidadService != null) {
            SessionPrincipalDetails principal = extraerPrincipal();
            trazabilidadService.registrarError(
                    "STP", "STP_NO_DISPONIBLE",
                    principal != null ? principal.numeroTelefono() : null,
                    principal != null ? principal.numeroCliente() : null,
                    principal != null ? principal.sessionId() : null,
                    request.getRequestURI(), request.getMethod(), 502,
                    extraerIp(request), request.getHeader("User-Agent"), ex);
        }
        return build(HttpStatus.BAD_GATEWAY, "STP_NO_DISPONIBLE",
                "No fue posible comunicarse con el servicio de transferencias en este momento", request, null);
    }

    @ExceptionHandler({
            CannotGetJdbcConnectionException.class,
            DataAccessResourceFailureException.class,
            TransientDataAccessException.class
    })
    public ResponseEntity<ApiErrorResponseV2> handleDatabaseUnavailable(Exception ex,
                                                                        HttpServletRequest request) {
        if (databaseResilienceService != null) {
            databaseResilienceService.marcarCaida(ex.getMessage());
        }
        return build(HttpStatus.SERVICE_UNAVAILABLE, "SERVICIO_BD_NO_DISPONIBLE",
                "Base de datos temporalmente no disponible. Reconectando automáticamente, intenta de nuevo en unos segundos.",
                request, null);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponseV2> handleUnexpected(Exception ex,
                                                               HttpServletRequest request) {
        if (trazabilidadService != null) {
            SessionPrincipalDetails principal = extraerPrincipal();
            trazabilidadService.registrarError(
                    "ERROR_INTERNO", "EXCEPCION_NO_CONTROLADA",
                    principal != null ? principal.numeroTelefono() : null,
                    principal != null ? principal.numeroCliente() : null,
                    principal != null ? principal.sessionId() : null,
                    request.getRequestURI(), request.getMethod(), 500,
                    extraerIp(request), request.getHeader("User-Agent"), ex);
        }
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "ERROR_INTERNO",
                "Ocurrió un error interno al procesar la solicitud", request, null);
    }

    private void registrarEnBd(String nivel,
                               String categoria,
                               String evento,
                               int status,
                               HttpServletRequest request,
                               String mensaje,
                               String detalle) {
        if (trazabilidadService == null) {
            return;
        }
        SessionPrincipalDetails principal = extraerPrincipal();
        trazabilidadService.registrar(
                nivel, categoria, evento,
                principal != null ? principal.numeroTelefono() : null,
                principal != null ? principal.numeroCliente() : null,
                principal != null ? principal.sessionId() : null,
                request.getRequestURI(), request.getMethod(), status,
                extraerIp(request), request.getHeader("User-Agent"),
                mensaje, detalle
        );
    }

    private SessionPrincipalDetails extraerPrincipal() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getDetails() instanceof SessionPrincipalDetails details) {
            return details;
        }
        return null;
    }

    private String extraerIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    private ResponseEntity<ApiErrorResponseV2> build(HttpStatus status,
                                                     String errorCode,
                                                     String message,
                                                     HttpServletRequest request,
                                                     Map<String, String> fieldErrors) {
        ApiErrorResponseV2 body = new ApiErrorResponseV2(
                Instant.now(),
                status.value(),
                errorCode,
                message,
                request.getRequestURI(),
                fieldErrors
        );
        return ResponseEntity.status(status).body(body);
    }
}
