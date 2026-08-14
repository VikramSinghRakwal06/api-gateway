package com.payflow.gateway.exception;

import java.time.Instant;

/**
 * Same shape used by auth-service, wallet-service, payment-service, and
 * notification-service, so clients get one consistent error format regardless
 * of whether the gateway or a downstream service produced the response.
 */
public record ErrorResponse(Instant timestamp, int status, String error, String message, String path) {
}
