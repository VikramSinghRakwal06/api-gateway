package com.splitexpense.gateway.filter;

import com.splitexpense.gateway.config.GatewaySecurityProperties;
import com.splitexpense.gateway.security.JwtValidator;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class JwtAuthenticationGlobalFilterTest {

    private static final String SECRET = "dev-secret-change-me-this-must-be-at-least-32-bytes-long";
    private static final SecretKey SIGNING_KEY = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));

    private JwtAuthenticationGlobalFilter filter;

    @BeforeEach
    void setUp() {
        GatewaySecurityProperties securityProperties =
                new GatewaySecurityProperties(List.of("/api/v1/auth/login"));
        filter = new JwtAuthenticationGlobalFilter(new JwtValidator(SECRET), securityProperties, JsonMapper.builder().build());
    }

    @Test
    void validTokenPassesThrough() {
        String token = token(Duration.ofMinutes(5));
        MockServerWebExchange exchange = exchangeFor("/api/v1/groups/me", token);
        AtomicBoolean chainInvoked = new AtomicBoolean(false);

        StepVerifier.create(filter.filter(exchange, recordingChain(chainInvoked))).verifyComplete();

        assertThat(chainInvoked).isTrue();
        assertThat(exchange.getResponse().getStatusCode()).isNull();
        assertThat((String) exchange.getAttribute(JwtAuthenticationGlobalFilter.USER_ID_ATTRIBUTE)).isEqualTo("u-123");
    }

    @Test
    void missingTokenReturns401() {
        MockServerHttpRequest request = MockServerHttpRequest.get("/api/v1/groups/me").build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);
        AtomicBoolean chainInvoked = new AtomicBoolean(false);

        StepVerifier.create(filter.filter(exchange, recordingChain(chainInvoked))).verifyComplete();

        assertThat(chainInvoked).isFalse();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void expiredTokenReturns401() {
        String token = token(Duration.ofMinutes(-5));
        MockServerWebExchange exchange = exchangeFor("/api/v1/groups/me", token);
        AtomicBoolean chainInvoked = new AtomicBoolean(false);

        StepVerifier.create(filter.filter(exchange, recordingChain(chainInvoked))).verifyComplete();

        assertThat(chainInvoked).isFalse();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void publicPathBypassesValidation() {
        MockServerHttpRequest request = MockServerHttpRequest.post("/api/v1/auth/login").build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);
        AtomicBoolean chainInvoked = new AtomicBoolean(false);

        StepVerifier.create(filter.filter(exchange, recordingChain(chainInvoked))).verifyComplete();

        assertThat(chainInvoked).isTrue();
        assertThat(exchange.getResponse().getStatusCode()).isNull();
    }

    private MockServerWebExchange exchangeFor(String path, String token) {
        MockServerHttpRequest request = MockServerHttpRequest.get(path)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .build();
        return MockServerWebExchange.from(request);
    }

    private GatewayFilterChain recordingChain(AtomicBoolean invoked) {
        return exchange -> {
            invoked.set(true);
            return Mono.empty();
        };
    }

    private String token(Duration ttlFromNow) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject("user@example.com")
                .claim("uid", "u-123")
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(ttlFromNow)))
                .signWith(SIGNING_KEY)
                .compact();
    }
}
