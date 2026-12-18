package com.lksbaas.mx.v2.infrastructure.stp;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Collections;
import java.util.Map;

/**
 * Implementación HTTP real hacia STP mediante RestClient con URLs externas y timeouts configurables.
 */
@Component
@ConditionalOnProperty(name = "stp.emulacion.enabled", havingValue = "false", matchIfMissing = true)
public class HttpStpGatewayClient implements StpGatewayClient {

    private static final ParameterizedTypeReference<Map<String, Object>> MAP_TYPE = new ParameterizedTypeReference<>() {
    };

    private final RestClient restClient;
    private final String urlPagos;
    private final String urlSaldos;
    private final String urlComprobante;

    public HttpStpGatewayClient(
            @Value("${url-pagos}") String urlPagos,
            @Value("${url-saldos}") String urlSaldos,
            @Value("${url-comprobante}") String urlComprobante,
            @Value("${stp.connect-timeout-ms:5000}") int connectTimeoutMs,
            @Value("${stp.read-timeout-ms:15000}") int readTimeoutMs) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeoutMs);
        factory.setReadTimeout(readTimeoutMs);

        this.restClient = RestClient.builder()
                .requestFactory(factory)
                .build();
        this.urlPagos = urlPagos;
        this.urlSaldos = urlSaldos;
        this.urlComprobante = urlComprobante;
    }

    @Override
    public Map<String, Object> registrarOrden(Map<String, Object> payload) {
        return postJson(urlPagos, payload, "registrar orden en STP");
    }

    @Override
    public Map<String, Object> consultarSaldo(Map<String, Object> payload) {
        return postJson(urlSaldos, payload, "consultar saldo en STP");
    }

    @Override
    public Map<String, Object> consultarComprobante(Map<String, Object> payload) {
        return postJson(urlComprobante, payload, "consultar comprobante en STP");
    }

    private Map<String, Object> postJson(String targetUrl, Map<String, Object> payload, String accion) {
        if (targetUrl == null || targetUrl.isBlank()) {
            throw new StpGatewayException("URL de STP no configurada para " + accion);
        }
        try {
            Map<String, Object> body = restClient.post()
                    .uri(targetUrl)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload != null ? payload : Collections.emptyMap())
                    .retrieve()
                    .body(MAP_TYPE);
            return body != null ? body : Collections.emptyMap();
        } catch (RestClientException ex) {
            throw new StpGatewayException("No fue posible " + accion + ": " + ex.getMessage(), ex);
        }
    }
}
