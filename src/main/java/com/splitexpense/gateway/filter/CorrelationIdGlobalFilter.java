package com.splitexpense.gateway.filter;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.UUID;

/**
 * Attaches a correlation id to every request: reuses {@value #HEADER_NAME} if
 * the caller (or an upstream hop) already set one, otherwise mints a fresh
 * UUID. The id is forwarded to the downstream service, echoed back on the
 * response so the caller can log it too, and written into the Reactor
 * {@link reactor.util.context.Context} so {@link RequestLoggingGlobalFilter}
 * can include it without threading it through method signatures.
 *
 * <p>Runs before every other gateway filter ({@link FilterOrder#CORRELATION_ID})
 * so the id is available to both the JWT filter's error responses and the
 * request logging filter.
 */
@Component
public class CorrelationIdGlobalFilter implements GlobalFilter, Ordered {

    public static final String HEADER_NAME = "X-Correlation-Id";
    public static final String CONTEXT_KEY = "correlationId";

    @Override
    public int getOrder() {
        return FilterOrder.CORRELATION_ID;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String incoming = exchange.getRequest().getHeaders().getFirst(HEADER_NAME);
        String correlationId = (incoming == null || incoming.isBlank())
                ? UUID.randomUUID().toString()
                : incoming;

        exchange.getResponse().getHeaders().set(HEADER_NAME, correlationId);

        ServerWebExchange mutatedExchange = exchange.mutate()
                .request(builder -> builder.headers(headers -> headers.set(HEADER_NAME, correlationId)))
                .build();

        return chain.filter(mutatedExchange)
                .contextWrite(ctx -> ctx.put(CONTEXT_KEY, correlationId));
    }
}
