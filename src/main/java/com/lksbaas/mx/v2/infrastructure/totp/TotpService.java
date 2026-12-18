package com.lksbaas.mx.v2.infrastructure.totp;

import com.lksbaas.mx.v2.infrastructure.crypto.HashUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Optional;

/**
 * Implementación RFC 6238 (TOTP) compatible con Google Authenticator / Authy
 * con protección anti-replay por último paso temporal consumido.
 */
@Service
public class TotpService {

    private static final String BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final String HMAC_SHA1 = "HmacSHA1";
    private static final int SECRET_BYTES = 20;
    private static final int DIGITS = 6;
    private static final int PERIOD_SECONDS = 30;
    private static final int MODULO = 1_000_000;

    private final SecureRandom secureRandom = new SecureRandom();
    private final int totpWindow;

    public TotpService(@Value("${security.mfa.totp-window:1}") int totpWindow) {
        this.totpWindow = Math.max(0, Math.min(totpWindow, 2));
    }

    public String generateSecretBase32() {
        byte[] bytes = new byte[SECRET_BYTES];
        secureRandom.nextBytes(bytes);
        return encodeBase32(bytes);
    }

    public String buildOtpAuthUri(String issuer, String accountLabel, String secretBase32) {
        String safeIssuer = issuer != null && !issuer.isBlank() ? issuer.trim() : "RDAM-Banca";
        String safeAccount = accountLabel != null && !accountLabel.isBlank() ? accountLabel.trim() : "usuario";
        String label = urlEncode(safeIssuer) + ":" + urlEncode(safeAccount);
        return "otpauth://totp/" + label
                + "?secret=" + urlEncode(secretBase32)
                + "&issuer=" + urlEncode(safeIssuer)
                + "&algorithm=SHA1"
                + "&digits=" + DIGITS
                + "&period=" + PERIOD_SECONDS;
    }

    public Optional<Long> verifyAndGetMatchedStep(String secretBase32, String code, Long lastUsedStep) {
        return verifyAndGetMatchedStep(secretBase32, code, Instant.now().getEpochSecond(), lastUsedStep);
    }

    public Optional<Long> verifyAndGetMatchedStep(String secretBase32,
                                                  String code,
                                                  long epochSeconds,
                                                  Long lastUsedStep) {
        if (secretBase32 == null || secretBase32.isBlank() || code == null) {
            return Optional.empty();
        }
        String cleanCode = code.trim();
        if (!cleanCode.matches("^\\d{6}$")) {
            return Optional.empty();
        }

        long currentStep = Math.floorDiv(epochSeconds, PERIOD_SECONDS);
        for (int offset = -totpWindow; offset <= totpWindow; offset++) {
            long candidateStep = currentStep + offset;
            if (candidateStep < 0) {
                continue;
            }
            if (lastUsedStep != null && candidateStep <= lastUsedStep) {
                continue;
            }
            String expected = generateCodeAtStep(secretBase32, candidateStep);
            if (HashUtil.constantTimeEquals(expected, cleanCode)) {
                return Optional.of(candidateStep);
            }
        }
        return Optional.empty();
    }

    public String generateCodeAtStep(String secretBase32, long step) {
        byte[] key = decodeBase32(secretBase32);
        byte[] data = ByteBuffer.allocate(8).putLong(step).array();
        try {
            Mac mac = Mac.getInstance(HMAC_SHA1);
            mac.init(new SecretKeySpec(key, HMAC_SHA1));
            byte[] hmac = mac.doFinal(data);

            int offset = hmac[hmac.length - 1] & 0x0F;
            int binary = ((hmac[offset] & 0x7F) << 24)
                    | ((hmac[offset + 1] & 0xFF) << 16)
                    | ((hmac[offset + 2] & 0xFF) << 8)
                    | (hmac[offset + 3] & 0xFF);

            int otp = binary % MODULO;
            return String.format("%06d", otp);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Error calculando código TOTP", e);
        }
    }

    static String encodeBase32(byte[] data) {
        StringBuilder result = new StringBuilder((data.length * 8 + 4) / 5);
        int buffer = 0;
        int bitsLeft = 0;
        for (byte b : data) {
            buffer = (buffer << 8) | (b & 0xFF);
            bitsLeft += 8;
            while (bitsLeft >= 5) {
                int index = (buffer >> (bitsLeft - 5)) & 0x1F;
                bitsLeft -= 5;
                result.append(BASE32_ALPHABET.charAt(index));
            }
        }
        if (bitsLeft > 0) {
            int index = (buffer << (5 - bitsLeft)) & 0x1F;
            result.append(BASE32_ALPHABET.charAt(index));
        }
        return result.toString();
    }

    static byte[] decodeBase32(String base32) {
        String normalized = base32.trim().replace("=", "").replace(" ", "").toUpperCase();
        byte[] output = new byte[normalized.length() * 5 / 8];
        int buffer = 0;
        int bitsLeft = 0;
        int count = 0;

        for (int i = 0; i < normalized.length(); i++) {
            char ch = normalized.charAt(i);
            int val = BASE32_ALPHABET.indexOf(ch);
            if (val < 0) {
                throw new IllegalArgumentException("Secreto Base32 inválido");
            }
            buffer = (buffer << 5) | val;
            bitsLeft += 5;
            if (bitsLeft >= 8) {
                output[count++] = (byte) ((buffer >> (bitsLeft - 8)) & 0xFF);
                bitsLeft -= 8;
            }
        }
        return output;
    }

    private String urlEncode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
