package com.lksbaas.mx.controller;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.lksbaas.mx.exception.CodigoSeguridadException;
import com.lksbaas.mx.model.Prospecto;
import com.lksbaas.mx.service.impl.IMplEmailOtpService;
import com.lksbaas.mx.service.security.SeguridadTransaccionalHelper;

@RestController
@RequestMapping("/otp")
public class OtpController {
    private static final String KEY_EMAIL = "email";

    private final IMplEmailOtpService emailOtpService;
    private final SeguridadTransaccionalHelper seguridadHelper;

    public OtpController(IMplEmailOtpService emailOtpService,
                         SeguridadTransaccionalHelper seguridadHelper) {
        this.emailOtpService = emailOtpService;
        this.seguridadHelper = seguridadHelper;
    }

    @PostMapping("/send")
    public ResponseEntity<Map<String, String>> sendOtp(@RequestBody Map<String, String> request) {
        try {
            Prospecto prospecto = seguridadHelper.obtenerProspectoAutenticado();
            String correo = prospecto.getCorreoElectronico() != null
                    ? prospecto.getCorreoElectronico().trim()
                    : "";

            if (correo.isBlank()) {
                return ResponseEntity.badRequest().body(Map.of("mensaje", "El cliente no tiene correo registrado"));
            }

            emailOtpService.sendOtp(correo);
            return ResponseEntity.ok(Map.of(KEY_EMAIL, correo));
        } catch (CodigoSeguridadException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("mensaje", e.getMessage()));
        }
    }

    @PostMapping("/verify")
    public ResponseEntity<Boolean> verifyOtp(@RequestBody Map<String, Object> request) {
        try {
            Prospecto prospecto = seguridadHelper.obtenerProspectoAutenticado();
            String correo = prospecto.getCorreoElectronico() != null
                    ? prospecto.getCorreoElectronico().trim()
                    : "";
            Object codeObj = request != null ? request.get("code") : null;

            if (correo.isBlank() || codeObj == null || codeObj.toString().isBlank()) {
                return ResponseEntity.badRequest().body(false);
            }

            int code;
            try {
                code = Integer.parseInt(codeObj.toString().trim());
            } catch (NumberFormatException e) {
                return ResponseEntity.badRequest().body(false);
            }

            boolean isValid = emailOtpService.verifyOtp(correo, code);
            return ResponseEntity.ok(isValid);
        } catch (CodigoSeguridadException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(false);
        }
    }
}
