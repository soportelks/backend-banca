package com.lksbaas.mx.v2.api.controller;

import com.lksbaas.mx.v2.api.dto.AutorizarOperacionTotpRequest;
import com.lksbaas.mx.v2.api.dto.AutorizarOperacionTotpResponse;
import com.lksbaas.mx.v2.application.service.AutorizacionOperacionTotpService;
import com.lksbaas.mx.v2.infrastructure.security.SessionPrincipalDetails;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints v2 para autorización transaccional vinculada al cliente, sesión y operación exacta.
 */
@RestController
@RequestMapping("/api/v2/mfa")
public class MfaOperacionesV2Controller {

    private final AutorizacionOperacionTotpService autorizacionService;

    public MfaOperacionesV2Controller(AutorizacionOperacionTotpService autorizacionService) {
        this.autorizacionService = autorizacionService;
    }

    @PostMapping("/autorizar-operacion")
    public ResponseEntity<AutorizarOperacionTotpResponse> autorizarOperacion(
            @Valid @RequestBody AutorizarOperacionTotpRequest request,
            Authentication authentication) {
        SessionPrincipalDetails principal = (authentication != null
                && authentication.getDetails() instanceof SessionPrincipalDetails details)
                ? details
                : null;
        return ResponseEntity.ok(autorizacionService.autorizarOperacion(principal, request));
    }
}
