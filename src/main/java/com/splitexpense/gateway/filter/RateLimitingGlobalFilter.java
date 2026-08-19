package com.splitexpense.gateway.filter;

import tools.jackson.databind.ObjectMapper;
import com.splitexpense.gateway.config.RateLimitingProperties;
import com.splitexpense.gateway.exception.ErrorResponse;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

/**
 * Applies the built-in {@link RedisRateLimiter} — replenishRate/burstCapacity
 * from {@code splitexpense.gateway.rate-limiting.*} — to every request, keyed by
 * {@link com.splitexpense.gateway.config.RateLimiterKeyResolver}.
 *
 * <p>{@link RedisRateLimiter#isAllowed(String, String)} only serves a routeId it
 * already has a {@link RedisRateLimiter.Config} for; normally that's populated
 * when a route declares a YAML {@code RequestRateLimiter} filter. This filter
 * applies one shared limit gateway-wide instead, so a single {@code Config} is
 * registered up front, in the constructor, under {@link #RATE_LIMITER_ID} — the
 * same fixed id every {@code isAllowed} call below uses.
 *
 * <p>Implemented as a {@link GlobalFilter} calling the rate limiter bean
 * directly, rather than a YAML-declared {@code RequestRateLimiter} filter, for
 * one reason: {@link RateLimitingProperties#enabled()} gives a single boolean to
 * flip rate limiting off entirely for local dev (already the default on the
 * {@code dev} profile) without touching Redis or route definitions — a YAML
 * filter list can't be toggled that cleanly.
 */
@Component
public class RateLimitingGlobalFilter implements GlobalFilter, Ordered {

    private static final String RATE_LIMITER_ID = "splitexpense-gateway";

    private final RedisRateLimiter redisRateLimiter;
    private final KeyResolver keyResolver;
    private final RateLimitingProperties rateLimitingProperties;
    private final ObjectMapper objectMapper;

    public RateLimitingGlobalFilter(RedisRateLimiter redisRateLimiter, KeyResolver keyResolver,
            RateLimitingProperties rateLimitingProperties, ObjectMapper objectMapper) {
        this.redisRateLimiter = redisRateLimiter;
        this.keyResolver = keyResolver;
        this.rateLimitingProperties = rateLimitingProperties;
        this.objectMapper = objectMapper;

        RedisRateLimiter.Config config = new RedisRateLimiter.Config()
                .setReplenishRate(rateLimitingProperties.replenishRate())
                .setBurstCapacity(rateLimitingProperties.burstCapacity());
        redisRateLimiter.getConfig().put(RATE_LIMITER_ID, config);
    }

    @Override
    public int getOrder() {
        return FilterOrder.RATE_LIMITING;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        if (!rateLimitingProperties.enabled()) {
            return chain.filter(exchange);
        }

        return keyResolver.resolve(exchange)
                .flatMap(key -> redisRateLimiter.isAllowed(RATE_LIMITER_ID, key))
                .flatMap(response -> {
                    response.getHeaders().forEach((name, value) ->
                            exchange.getResponse().getHeaders().add(name, value));
                    return response.isAllowed() ? chain.filter(exchange) : tooManyRequests(exchange);
                });
    }

    private Mono<Void> tooManyRequests(ServerWebExchange exchange) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);

        ErrorResponse body = new ErrorResponse(
                Instant.now(),
                HttpStatus.TOO_MANY_REQUESTS.value(),
                HttpStatus.TOO_MANY_REQUESTS.getReasonPhrase(),
                "Rate limit exceeded, try again shortly",
                exchange.getRequest().getURI().getPath());

        DataBuffer buffer = response.bufferFactory().wrap(writeBytes(body));
        return response.writeWith(Mono.just(buffer));
    }

    private byte[] writeBytes(ErrorResponse body) {
        try {
            return objectMapper.writeValueAsBytes(body);
        } catch (Exception e) {
            return ("{\"message\":\"" + body.message() + "\"}").getBytes(StandardCharsets.UTF_8);
        }
    }
}
