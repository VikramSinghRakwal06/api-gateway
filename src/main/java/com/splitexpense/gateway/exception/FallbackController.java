package com.splitexpense.gateway.exception;

import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.time.Instant;
import java.util.LinkedHashSet;

/**
 * Target of each route's {@code CircuitBreaker} filter {@code fallbackUri}.
 * Reached when a downstream service is unreachable, too slow, or the circuit
 * for it is open — the caller gets a clean 503 instead of a hung connection
 * or a raw connection-reset error.
 */
@RestController
public class FallbackController {

    @RequestMapping(
            path = "/fallback/{service}",
            method = {RequestMethod.GET, RequestMethod.POST, RequestMethod.PUT, RequestMethod.PATCH,
                    RequestMethod.DELETE})
    public Mono<ResponseEntity<ErrorResponse>> fallback(@PathVariable String service, ServerWebExchange exchange) {
        ErrorResponse body = new ErrorResponse(
                Instant.now(),
                HttpStatus.SERVICE_UNAVAILABLE.value(),
                HttpStatus.SERVICE_UNAVAILABLE.getReasonPhrase(),
                service + " is temporarily unavailable, please try again shortly",
                originalPath(exchange));
        return Mono.just(ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(body));
    }

    /**
     * The {@code forward:} fallback URI rewrites the exchange's request path to
     * {@code /fallback/{service}} before this handler runs, so the raw request
     * path would report our internal target rather than what the caller actually
     * requested. Spring Cloud Gateway stashes the pre-forward URL here.
     */
    private String originalPath(ServerWebExchange exchange) {
        LinkedHashSet<URI> originalUrls = exchange.getAttribute(ServerWebExchangeUtils.GATEWAY_ORIGINAL_REQUEST_URL_ATTR);
        if (originalUrls != null && !originalUrls.isEmpty()) {
            return originalUrls.iterator().next().getPath();
        }
        return exchange.getRequest().getPath().value();
    }
}
