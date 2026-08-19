package com.splitexpense.gateway.filter;

/**
 * Explicit execution order for global filters (lower runs first). Kept in one
 * place so the ordering documented in each filter's Javadoc can't drift out of
 * sync with the actual values.
 */
public final class FilterOrder {

    public static final int CORRELATION_ID = -30;
    public static final int REQUEST_LOGGING = -20;
    public static final int JWT_AUTHENTICATION = -10;
    /**
     * Runs after JWT auth so the authenticated user id (when resolved) is
     * available for keying, but still executes for public paths (e.g.
     * {@code /api/v1/auth/login}) so unauthenticated brute-forcing is throttled
     * by IP too.
     */
    public static final int RATE_LIMITING = 0;

    private FilterOrder() {
    }
}
