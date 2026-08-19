package com.splitexpense.gateway.exception;

import tools.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.webflux.error.ErrorWebExceptionHandler;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.ConnectException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.concurrent.TimeoutException;

/**
 * Single place every failure funnels through, producing the same
 * {@code {timestamp, status, error, message, path}} shape the downstream
 * services return, so a client never has to branch on which hop failed.
 *
 * <p>{@code @Order(-2)} beats Boot's default {@code DefaultErrorWebExceptionHandler}
 * (registered at {@code -1}), so this handler runs first.
 *
 * <ul>
 *   <li>No route matched the request &rarr; {@link ResponseStatusException} 404,
 *       passed through as-is.</li>
 *   <li>Downstream connection refused/unreachable &rarr; 503.</li>
 *   <li>Downstream didn't respond within the configured timeout &rarr; 504.</li>
 *   <li>Anything else &rarr; 500, with the full stack trace logged server-side
 *       only — the response body never contains it.</li>
 * </ul>
 */
@Component
@Order(-2)
public class GlobalErrorWebExceptionHandler implements ErrorWebExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalErrorWebExceptionHandler.class);

    private final ObjectMapper objectMapper;

    public GlobalErrorWebExceptionHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable ex) {
        ServerHttpResponse response = exchange.getResponse();
        if (response.isCommitted()) {
            return Mono.error(ex);
        }

        HttpStatus status = resolveStatus(ex);
        String message = resolveMessage(status);

        if (status == HttpStatus.INTERNAL_SERVER_ERROR) {
            log.error("Unhandled error handling {} {}", exchange.getRequest().getMethod(),
                    exchange.getRequest().getURI(), ex);
        } else {
            log.warn("{} handling {} {}: {}", status.value(), exchange.getRequest().getMethod(),
                    exchange.getRequest().getURI(), ex.toString());
        }

        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);

        ErrorResponse body = new ErrorResponse(
                Instant.now(), status.value(), status.getReasonPhrase(), message,
                exchange.getRequest().getURI().getPath());

        DataBuffer buffer = response.bufferFactory().wrap(writeBytes(body));
        return response.writeWith(Mono.just(buffer));
    }

    private HttpStatus resolveStatus(Throwable ex) {
        if (ex instanceof ResponseStatusException rse) {
            HttpStatus resolved = HttpStatus.resolve(rse.getStatusCode().value());
            return resolved != null ? resolved : HttpStatus.INTERNAL_SERVER_ERROR;
        }
        if (hasCause(ex, ConnectException.class)) {
            return HttpStatus.SERVICE_UNAVAILABLE;
        }
        if (hasCause(ex, TimeoutException.class)) {
            return HttpStatus.GATEWAY_TIMEOUT;
        }
        return HttpStatus.INTERNAL_SERVER_ERROR;
    }

    private String resolveMessage(HttpStatus status) {
        return switch (status) {
            case NOT_FOUND -> "No matching route for this request";
            case SERVICE_UNAVAILABLE -> "Downstream service is unreachable";
            case GATEWAY_TIMEOUT -> "Downstream service did not respond in time";
            default -> "An unexpected error occurred";
        };
    }

    private boolean hasCause(Throwable ex, Class<? extends Throwable> type) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (type.isInstance(cause)) {
                return true;
            }
        }
        return false;
    }

    private byte[] writeBytes(ErrorResponse body) {
        try {
            return objectMapper.writeValueAsBytes(body);
        } catch (Exception e) {
            return "{}".getBytes(StandardCharsets.UTF_8);
        }
    }
}
