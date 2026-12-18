package com.lksbaas.mx.util;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

@Component
public class JwtUtil {

    public static final String CLAIM_VERSION = "ver";
    public static final String VERSION_V2 = "v2";
    public static final String CLAIM_SESSION_ID = "sid";
    public static final String CLAIM_JTI = "jti";
    public static final String CLAIM_SCOPE = "scope";
    public static final String CLAIM_NUMERO_CLIENTE = "numeroCliente";
    public static final String CLAIM_PROSPECTO_ID = "prospectoId";

    @Value("${encryption.secret-key}")
    private String secretKey;

    @Value("${jwt.expiration}")
    private long jwtExpirationInMs;

    @Value("${security.jwt.secret:LksBaasV2JwtSecretKey2026SuperSeguroConLongitudMinima64Caracteres01}")
    private String v2SecretKey = "LksBaasV2JwtSecretKey2026SuperSeguroConLongitudMinima64Caracteres01";

    @Value("${security.jwt.previous-secret:}")
    private String v2PreviousSecretKey = "";

    @Value("${security.jwt.access-expiration-ms:600000}")
    private long v2AccessExpirationInMs = 600000L;

    public String generateToken(Map<String, Object> claims, String subject) {
        return Jwts.builder()
                .claims(claims != null ? claims : new HashMap<>())
                .subject(subject)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + jwtExpirationInMs))
                .signWith(resolveSigningKey(secretKey))
                .compact();
    }

    public String generateV2AccessToken(String subject,
                                        String sessionId,
                                        String jti,
                                        String scope,
                                        String numeroCliente,
                                        Integer prospectoId) {
        Map<String, Object> claims = new HashMap<>();
        claims.put(CLAIM_VERSION, VERSION_V2);
        claims.put(CLAIM_SESSION_ID, sessionId);
        claims.put(CLAIM_JTI, jti);
        claims.put(CLAIM_SCOPE, scope);
        if (numeroCliente != null) {
            claims.put(CLAIM_NUMERO_CLIENTE, numeroCliente);
        }
        if (prospectoId != null) {
            claims.put(CLAIM_PROSPECTO_ID, prospectoId);
        }

        return Jwts.builder()
                .claims(claims)
                .subject(subject)
                .id(jti)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + v2AccessExpirationInMs))
                .signWith(resolveSigningKey(effectiveV2Secret()))
                .compact();
    }

    public String extractUsername(String token) {
        return getClaims(token).getSubject();
    }

    public Claims getClaims(String token) {
        return parseWithFallbackKeys(token);
    }

    public Claims parseV2Claims(String token) {
        try {
            return Jwts.parser()
                    .verifyWith(resolveSigningKey(effectiveV2Secret()))
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
        } catch (JwtException | IllegalArgumentException ex) {
            if (v2PreviousSecretKey != null && !v2PreviousSecretKey.isBlank()) {
                return Jwts.parser()
                        .verifyWith(resolveSigningKey(v2PreviousSecretKey))
                        .build()
                        .parseSignedClaims(token)
                        .getPayload();
            }
            throw ex;
        }
    }

    public boolean isV2Token(Claims claims) {
        if (claims == null) {
            return false;
        }
        return VERSION_V2.equals(claims.get(CLAIM_VERSION, String.class))
                || claims.get(CLAIM_SESSION_ID, String.class) != null;
    }

    public long getV2AccessExpirationSeconds() {
        return Math.max(1L, v2AccessExpirationInMs / 1000L);
    }

    public boolean isTokenExpired(String token) {
        Date expiration = getClaims(token).getExpiration();
        return expiration.before(new Date());
    }

    public boolean validateToken(String token, String numeroTelefono) {
        final String username = extractUsername(token);
        return (username.equals(numeroTelefono) && !isTokenExpired(token));
    }

    public boolean tokenValido(String token) {
        try {
            return !isTokenExpired(token);
        } catch (Exception e) {
            return false;
        }
    }

    private Claims parseWithFallbackKeys(String token) {
        if (secretKey != null && !secretKey.isBlank()) {
            try {
                return Jwts.parser()
                        .verifyWith(resolveSigningKey(secretKey))
                        .build()
                        .parseSignedClaims(token)
                        .getPayload();
            } catch (JwtException | IllegalArgumentException ex) {
                if (effectiveV2Secret() != null) {
                    return parseV2Claims(token);
                }
                throw ex;
            }
        }
        return parseV2Claims(token);
    }

    private String effectiveV2Secret() {
        return (v2SecretKey != null && !v2SecretKey.isBlank()) ? v2SecretKey : secretKey;
    }

    private SecretKey resolveSigningKey(String rawSecret) {
        if (rawSecret == null || rawSecret.isBlank()) {
            throw new IllegalStateException("La clave secreta JWT no está configurada");
        }
        byte[] keyBytes = rawSecret.getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < 32) {
            try {
                keyBytes = MessageDigest.getInstance("SHA-256").digest(keyBytes);
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException("SHA-256 no disponible", e);
            }
        }
        return Keys.hmacShaKeyFor(keyBytes);
    }
}
