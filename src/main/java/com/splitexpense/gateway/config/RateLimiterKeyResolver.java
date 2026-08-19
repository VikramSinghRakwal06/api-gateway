package com.splitexpense.gateway.config;

import com.splitexpense.gateway.filter.JwtAuthenticationGlobalFilter;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.InetSocketAddress;

/**
 * Rate-limit bucket key: the authenticated user id when the JWT filter
 * resolved one (see {@link JwtAuthenticationGlobalFilter#USER_ID_ATTRIBUTE}),
 * otherwise the caller's IP. This applies the limit per-caller rather than
 * globally, and still throttles unauthenticated traffic (e.g. brute-forcing
 * {@code /api/v1/auth/login}) by IP.
 */
@Component
public class RateLimiterKeyResolver implements KeyResolver {

    @Override
    public Mono<String> resolve(ServerWebExchange exchange) {
        String userId = exchange.getAttribute(JwtAuthenticationGlobalFilter.USER_ID_ATTRIBUTE);
        if (userId != null) {
            return Mono.just("user:" + userId);
        }
        return Mono.just("ip:" + clientIp(exchange));
    }

    private String clientIp(ServerWebExchange exchange) {
        InetSocketAddress remoteAddress = exchange.getRequest().getRemoteAddress();
        if (remoteAddress == null || remoteAddress.getAddress() == null) {
            return "unknown";
        }
        return remoteAddress.getAddress().getHostAddress();
    }
}
