package com.lksbaas.mx.v2.infrastructure.security;

import com.lksbaas.mx.v2.application.service.BitacoraTrazabilidadService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Filtro de limitación de tasa (ventana deslizante) por IP y ruta crítica de autenticación v2.
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);
    private static final int MAX_ENTRIES_BEFORE_CLEANUP = 5000;

    private final int loginMaxRequests;
    private final int refreshMaxRequests;
    private final int enrolamientoMaxRequests;
    private final long windowMillis;
    private final BitacoraTrazabilidadService trazabilidadService;
    private final Map<String, Deque<Long>> requestWindows = new ConcurrentHashMap<>();

    public RateLimitFilter(
            int loginMaxRequests,
            int refreshMaxRequests,
            int enrolamientoMaxRequests,
            long windowSeconds) {
        this(loginMaxRequests, refreshMaxRequests, enrolamientoMaxRequests, windowSeconds, null);
    }

    @Autowired
    public RateLimitFilter(
            @Value("${security.ratelimit.login-max-requests:15}") int loginMaxRequests,
            @Value("${security.ratelimit.refresh-max-requests:30}") int refreshMaxRequests,
            @Value("${security.ratelimit.enrolamiento-max-requests:10}") int enrolamientoMaxRequests,
            @Value("${security.ratelimit.window-seconds:60}") long windowSeconds,
            @Autowired(required = false) BitacoraTrazabilidadService trazabilidadService) {
        this.loginMaxRequests = Math.max(1, loginMaxRequests);
        this.refreshMaxRequests = Math.max(1, refreshMaxRequests);
        this.enrolamientoMaxRequests = Math.max(1, enrolamientoMaxRequests);
        this.windowMillis = Math.max(1L, windowSeconds) * 1000L;
        this.trazabilidadService = trazabilidadService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }

        String path = request.getRequestURI();
        Integer maxLimit = resolveLimitForPath(path);
        if (maxLimit == null) {
            filterChain.doFilter(request, response);
            return;
        }

        String clientIp = extraerIp(request);
        String bucketKey = path + "|" + clientIp;
        long now = System.currentTimeMillis();

        if (!tryAcquire(bucketKey, maxLimit, now)) {
            long retryAfterSeconds = Math.max(1L, windowMillis / 1000L);
            log.debug("[RATE-LIMIT] Límite excedido para ruta={} ip={}", path, clientIp);
            if (trazabilidadService != null) {
                trazabilidadService.registrar(
                        "WARN", "RATE_LIMIT", "RATE_LIMIT_EXCEDIDO",
                        null, null, null, path, request.getMethod(), 429,
                        clientIp, request.getHeader("User-Agent"),
                        "Límite de solicitudes excedido", "Límite=" + maxLimit + " por ventana"
                );
            }
            response.setStatus(429);
            response.setHeader("Retry-After", String.valueOf(retryAfterSeconds));
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            response.getWriter().write(
                    "{\"status\":429,\"errorCode\":\"DEMASIADAS_SOLICITUDES\",\"message\":\"Demasiadas solicitudes. Intenta nuevamente más tarde.\"}");
            return;
        }

        filterChain.doFilter(request, response);
    }

    private Integer resolveLimitForPath(String path) {
        if (path == null) {
            return null;
        }
        if ("/api/v2/auth/login".equals(path)) {
            return loginMaxRequests;
        }
        if ("/api/v2/auth/refresh".equals(path)) {
            return refreshMaxRequests;
        }
        if ("/api/v2/auth/mfa/enrolar/verificar-correo".equals(path)
                || "/api/v2/auth/mfa/enrolar/confirmar".equals(path)
                || "/api/v2/auth/cambiar-contrasena".equals(path)
                || "/api/v2/mfa/autorizar-operacion".equals(path)) {
            return enrolamientoMaxRequests;
        }
        return null;
    }

    private boolean tryAcquire(String key, int maxRequests, long now) {
        if (requestWindows.size() > MAX_ENTRIES_BEFORE_CLEANUP) {
            cleanupExpired(now);
        }
        Deque<Long> timestamps = requestWindows.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (timestamps) {
            long cutoff = now - windowMillis;
            while (!timestamps.isEmpty() && timestamps.peekFirst() <= cutoff) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= maxRequests) {
                return false;
            }
            timestamps.addLast(now);
            return true;
        }
    }

    private void cleanupExpired(long now) {
        long cutoff = now - windowMillis;
        requestWindows.entrySet().removeIf(entry -> {
            Deque<Long> deque = entry.getValue();
            synchronized (deque) {
                while (!deque.isEmpty() && deque.peekFirst() <= cutoff) {
                    deque.pollFirst();
                }
                return deque.isEmpty();
            }
        });
    }

    private String extraerIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        String raw = (forwarded != null && !forwarded.isBlank())
                ? forwarded.split(",")[0].trim()
                : request.getRemoteAddr();
        if (raw == null || raw.isBlank()) {
            return "unknown";
        }
        String sanitized = raw.replaceAll("[^0-9a-fA-F.:]", "");
        if (sanitized.isEmpty()) {
            return "unknown";
        }
        return sanitized.length() > 64 ? sanitized.substring(0, 64) : sanitized;
    }
}
