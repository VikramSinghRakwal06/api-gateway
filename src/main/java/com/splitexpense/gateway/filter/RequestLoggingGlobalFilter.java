package com.splitexpense.gateway.filter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Logs one line per request: method, path, resulting status, and duration.
 *
 * <p>Deliberately never logs headers or the request/response body — the
 * Authorization header carries a live bearer token, and bodies can carry
 * payment/PII data neither of which belongs in application logs.
 */
@Component
public class RequestLoggingGlobalFilter implements GlobalFilter, Ordered {

    private static final Logger log = LoggerFactory.getLogger(RequestLoggingGlobalFilter.class);

    @Override
    public int getOrder() {
        return FilterOrder.REQUEST_LOGGING;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        long startNanos = System.nanoTime();
        ServerHttpRequest request = exchange.getRequest();
        String method = request.getMethod() != null ? request.getMethod().name() : "UNKNOWN";
        String path = request.getURI().getRawPath();

        return chain.filter(exchange)
                .doOnEach(signal -> {
                    if (signal.isOnComplete() || signal.isOnError()) {
                        String correlationId = signal.getContextView()
                                .getOrDefault(CorrelationIdGlobalFilter.CONTEXT_KEY, "-");
                        long durationMs = (System.nanoTime() - startNanos) / 1_000_000;
                        HttpStatusCode status = exchange.getResponse().getStatusCode();
                        log.info("method={} path={} status={} durationMs={} correlationId={}",
                                method, path, status != null ? status.value() : 0, durationMs, correlationId);
                    }
                });
    }
}
