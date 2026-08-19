package com.splitexpense.gateway.filter;

import tools.jackson.databind.ObjectMapper;
import com.splitexpense.gateway.config.GatewaySecurityProperties;
import com.splitexpense.gateway.exception.ErrorResponse;
import com.splitexpense.gateway.security.JwtValidator;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jws;
import lombok.RequiredArgsConstructor;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

/**
 * Validates the shared SplitExpense JWT at the edge before a request reaches any
 * downstream service.
 *
 * <h2>Flow</h2>
 * <ol>
 *   <li>Requests matching a configured public path (login, register, refresh,
 *       health, docs) pass through untouched — no header required.</li>
 *   <li>Every other request must carry {@code Authorization: Bearer <token>}.
 *       A missing or malformed header short-circuits with 401.</li>
 *   <li>The token's signature and expiry are verified against the shared
 *       {@code splitexpense.jwt.secret}. An invalid or expired token short-circuits
 *       with 401 — the request never reaches the route.</li>
 *   <li>On success, the resolved user id ({@code uid} claim) is stashed as an
 *       exchange attribute (used later for rate-limit keying), and the
 *       <em>original, unmodified</em> Authorization header is forwarded so the
 *       downstream service can independently re-verify it.</li>
 * </ol>
 *
 * <h2>Defence in depth</h2>
 * This is a fast-fail edge check, not a substitute for service-level auth. A
 * downstream service must never assume a request already passed authentication
 * just because it arrived through the gateway — the gateway could be
 * bypassed by a misconfigured network path, skipped in a test environment, or
 * simply have a bug. Every SplitExpense service validates the token again itself.
 */
@Component
@RequiredArgsConstructor
public class JwtAuthenticationGlobalFilter implements GlobalFilter, Ordered {

    /** Exchange attribute holding the authenticated user's id, when present. */
    public static final String USER_ID_ATTRIBUTE = "splitexpense.userId";

    private static final AntPathMatcher PATH_MATCHER = new AntPathMatcher();
    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtValidator jwtValidator;
    private final GatewaySecurityProperties securityProperties;
    private final ObjectMapper objectMapper;

    @Override
    public int getOrder() {
        return FilterOrder.JWT_AUTHENTICATION;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String path = exchange.getRequest().getURI().getPath();
        if (isPublicPath(path)) {
            return chain.filter(exchange);
        }

        String authHeader = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (authHeader == null || !authHeader.startsWith(BEARER_PREFIX)) {
            return reject(exchange, "Missing or malformed Authorization header");
        }

        String token = authHeader.substring(BEARER_PREFIX.length());
        Jws<Claims> claims;
        try {
            claims = jwtValidator.validate(token);
        } catch (JwtException | IllegalArgumentException e) {
            return reject(exchange, "Invalid or expired token");
        }

        String userId = claims.getPayload().get(JwtValidator.CLAIM_USER_ID, String.class);
        if (userId != null) {
            exchange.getAttributes().put(USER_ID_ATTRIBUTE, userId);
        }

        return chain.filter(exchange);
    }

    private boolean isPublicPath(String path) {
        return securityProperties.publicPaths().stream()
                .anyMatch(pattern -> PATH_MATCHER.match(pattern, path));
    }

    private Mono<Void> reject(ServerWebExchange exchange, String message) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.UNAUTHORIZED);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);

        ErrorResponse body = new ErrorResponse(
                Instant.now(),
                HttpStatus.UNAUTHORIZED.value(),
                HttpStatus.UNAUTHORIZED.getReasonPhrase(),
                message,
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
