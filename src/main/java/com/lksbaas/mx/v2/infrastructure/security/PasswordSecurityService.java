package com.lksbaas.mx.v2.infrastructure.security;

import com.lksbaas.mx.util.AESUtil;
import com.lksbaas.mx.v2.domain.entity.ProspectoEntity;
import com.lksbaas.mx.v2.domain.repository.ProspectoJpaRepository;
import com.lksbaas.mx.v2.infrastructure.crypto.HashUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.regex.Pattern;

/**
 * Verificación híbrida de contraseñas (BCrypt v2 con fallback transparente desde AES heredado)
 * y detección de contraseña temporal/por defecto para forzar cambio al usuario.
 */
@Service
public class PasswordSecurityService {

    public static final String ALGO_BCRYPT = "BCRYPT";
    public static final int MAX_PASSWORD_LENGTH = 64;
    private static final Pattern PASSWORD_POLICY = Pattern.compile(
            "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z0-9\\s])[^\\s\\u0000-\\u001F\\u007F]{8,64}$"
    );
    private static final Pattern PATRON_CONTROL = Pattern.compile("[\\u0000-\\u001F\\u007F]");
    // Hash BCrypt constante para igualar tiempos cuando el usuario no existe (anti-enumeración)
    private static final String DUMMY_BCRYPT_HASH =
            "$2a$10$7EqJtq98hPqEX7fNZaFWoOHiH3V4H4j6V4M9z8kR3Y2P1Q6X5W9eC";

    private final PasswordEncoder passwordEncoder;
    private final AESUtil aesUtil;
    private final String defaultResetValue;

    public PasswordSecurityService(
            PasswordEncoder passwordEncoder,
            AESUtil aesUtil,
            @Value("${security.password.default-reset-value:}") String defaultResetValue) {
        this.passwordEncoder = passwordEncoder;
        this.aesUtil = aesUtil;
        this.defaultResetValue = defaultResetValue != null ? defaultResetValue : "";
    }

    public PasswordCheckResult verifyPassword(ProspectoEntity prospecto, String plainPassword) {
        if (prospecto == null || plainPassword == null || plainPassword.isBlank()
                || plainPassword.length() > MAX_PASSWORD_LENGTH
                || PATRON_CONTROL.matcher(plainPassword).find()) {
            return PasswordCheckResult.invalid();
        }

        boolean valid = false;
        boolean migratedFromLegacy = false;

        String bcryptHash = prospecto.getContrasenaHash();
        boolean hasBcrypt = bcryptHash != null && !bcryptHash.isBlank();
        if (hasBcrypt) {
            valid = passwordEncoder.matches(plainPassword, bcryptHash);
        } else {
            if (prospecto.getContrasenaLegacy() != null && !prospecto.getContrasenaLegacy().isBlank()) {
                try {
                    String legacyPlain = aesUtil.descifrar(prospecto.getContrasenaLegacy());
                    if (HashUtil.constantTimeEquals(legacyPlain, plainPassword)) {
                        valid = true;
                        migratedFromLegacy = true;
                    }
                } catch (Exception ignored) {
                    valid = false;
                }
            }

            if (!valid
                    && Boolean.TRUE.equals(prospecto.getRequiereCambioContrasena())
                    && !defaultResetValue.isBlank()
                    && HashUtil.constantTimeEquals(defaultResetValue, plainPassword)) {
                valid = true;
                migratedFromLegacy = true;
            }
        }

        if (!valid) {
            return PasswordCheckResult.invalid();
        }

        boolean matchesDefaultReset = !defaultResetValue.isBlank()
                && HashUtil.constantTimeEquals(defaultResetValue, plainPassword);
        boolean requiresChange = Boolean.TRUE.equals(prospecto.getRequiereCambioContrasena())
                || matchesDefaultReset;

        return new PasswordCheckResult(true, migratedFromLegacy, requiresChange);
    }

    public void upgradePasswordIfNeeded(ProspectoEntity prospecto,
                                        String plainPassword,
                                        PasswordCheckResult checkResult,
                                        ProspectoJpaRepository prospectoRepository) {
        if (!checkResult.valid()) {
            return;
        }
        boolean dirty = false;
        if (checkResult.needsBcryptMigration()) {
            prospecto.setContrasenaHash(passwordEncoder.encode(plainPassword));
            prospecto.setContrasenaAlgoritmo(ALGO_BCRYPT);
            dirty = true;
        }
        if (checkResult.requiresPasswordChange() && !Boolean.TRUE.equals(prospecto.getRequiereCambioContrasena())) {
            prospecto.setRequiereCambioContrasena(true);
            dirty = true;
        }
        if (dirty) {
            prospectoRepository.save(prospecto);
        }
    }

    public void verifyDummyTiming(String plainPassword) {
        String candidate = (plainPassword != null && !plainPassword.isEmpty() && plainPassword.length() <= MAX_PASSWORD_LENGTH)
                ? plainPassword
                : "DummyTimingCheck#2026";
        passwordEncoder.matches(candidate, DUMMY_BCRYPT_HASH);
    }

    public String validateAndEncodeNewPassword(String newPlainPassword) {
        if (newPlainPassword == null || !PASSWORD_POLICY.matcher(newPlainPassword).matches()) {
            throw new IllegalArgumentException(
                    "La nueva contraseña debe tener entre 8 y 64 caracteres, sin espacios, e incluir mayúscula, minúscula, número y símbolo especial");
        }
        if (!defaultResetValue.isBlank() && HashUtil.constantTimeEquals(defaultResetValue, newPlainPassword)) {
            throw new IllegalArgumentException("No puedes reutilizar la contraseña temporal por defecto");
        }
        return passwordEncoder.encode(newPlainPassword);
    }

    public void applyPasswordChange(ProspectoEntity prospecto,
                                    String encodedNewPassword,
                                    ProspectoJpaRepository prospectoRepository) {
        prospecto.setContrasenaHash(encodedNewPassword);
        prospecto.setContrasenaAlgoritmo(ALGO_BCRYPT);
        prospecto.setRequiereCambioContrasena(false);
        prospecto.setFechaCambioContrasena(LocalDateTime.now());
        prospectoRepository.save(prospecto);
    }

    public record PasswordCheckResult(boolean valid, boolean needsBcryptMigration, boolean requiresPasswordChange) {
        public static PasswordCheckResult invalid() {
            return new PasswordCheckResult(false, false, false);
        }
    }
}
