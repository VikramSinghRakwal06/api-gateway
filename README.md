# SplitExpense — api-gateway

The single public entry point for the SplitExpense platform. Routes requests to the
five backend services and validates JWTs at the edge before anything reaches them.
Holds no database and no state of its own.

- **Java 21**, **Spring Boot 4.1.0** (Spring Cloud Gateway 2025.1.2, WebFlux/Netty —
  reactive, not the servlet stack)
- **Redis**, used only for the request-rate-limiter token buckets
- **Port 8080**

---

## Routing table

| Service              | Path prefix                | Default URI             | Env var                    |
|-----------------------|-----------------------------|--------------------------|------------------------------|
| auth-service           | `/api/v1/auth/**`           | `http://localhost:8081` | `AUTH_SERVICE_URL`           |
| group-service           | `/api/v1/groups/**`         | `http://localhost:8082` | `GROUP_SERVICE_URL`          |
| expense-service         | `/api/v1/expenses/**`       | `http://localhost:8083` | `EXPENSE_SERVICE_URL`        |
| expense-service (settlements) | `/api/v1/settlements/**` | `http://localhost:8083` | `EXPENSE_SERVICE_URL`  |
| notification-service    | `/api/v1/notifications/**`  | `http://localhost:8084` | `NOTIFICATION_SERVICE_URL`   |

Settlements are a separate route from expenses even though both resolve to
expense-service — they're a distinct path prefix, not a sub-resource of expenses, so
each gets its own route id and circuit breaker.

No path is rewritten — each downstream service already exposes the exact path shown
above, so the gateway forwards requests unchanged. Each route also carries a 2s connect
/ 5s response timeout and a Resilience4j circuit breaker that falls back to a clean 503
JSON body (`FallbackController`) if the service is unreachable, too slow, or its breaker
is open:

```json
{
  "timestamp": "2026-08-18T09:12:03.441Z",
  "status": 503,
  "error": "Service Unavailable",
  "message": "expense-service is temporarily unavailable, please try again shortly",
  "path": "/api/v1/expenses/me"
}
```

The breaker uses a 20-call sliding window, trips at a 50% failure rate, and probes again
after 10s (5 trial calls in half-open state) — configured under `resilience4j.circuitbreaker`
in `application.yml`, one instance per route id (`authServiceCircuitBreaker`,
`groupServiceCircuitBreaker`, `expenseServiceCircuitBreaker`,
`notificationServiceCircuitBreaker`).

## Running it

```bash
./mvnw spring-boot:run
```

The `dev` profile is active by default (see `application-dev.yml`) and every setting
falls back to a working local value — including the JWT secret and disabled rate
limiting — so the gateway starts with no environment variables set and no Redis running.
Point `AUTH_SERVICE_URL` etc. at wherever the other services are actually listening if
that's not `localhost`.

- Routes: <http://localhost:8080/actuator/gateway/routes>
- Health: <http://localhost:8080/actuator/health>

### Tests

```bash
./mvnw test
```

### Docker

```bash
docker build -t splitexpense/api-gateway:latest .

docker run --rm -p 8080:8080 \
  -e AUTH_SERVICE_URL=http://auth-service:8081 \
  -e GROUP_SERVICE_URL=http://group-service:8082 \
  -e EXPENSE_SERVICE_URL=http://expense-service:8083 \
  -e NOTIFICATION_SERVICE_URL=http://notification-service:8084 \
  -e JWT_SECRET="$(openssl rand -base64 48)" \
  -e REDIS_HOST=redis \
  splitexpense/api-gateway:latest
```

## Environment variables

| Variable                | Default (dev)                                                  | Purpose                                                        |
|--------------------------|------------------------------------------------------------------|-------------------------------------------------------------------|
| `AUTH_SERVICE_URL`         | `http://localhost:8081`                                          | auth-service base URL                                             |
| `GROUP_SERVICE_URL`         | `http://localhost:8082`                                          | group-service base URL                                            |
| `EXPENSE_SERVICE_URL`       | `http://localhost:8083`                                          | expense-service base URL (both expenses and settlements routes)   |
| `NOTIFICATION_SERVICE_URL`  | `http://localhost:8084`                                          | notification-service base URL                                     |
| `JWT_SECRET`                | `dev-secret-change-me-this-must-be-at-least-32-bytes-long`       | HMAC key shared with every other SplitExpense service — must match |
| `ALLOWED_ORIGINS`           | `http://localhost:3000`                                          | CORS allowed origin(s), comma-separated                           |
| `REDIS_HOST`                | `localhost`                                                       | Redis host backing the rate limiter                               |
| `REDIS_PORT`                | `6379`                                                            | Redis port                                                        |
| `RATE_LIMITING_ENABLED`     | `false` on `dev`, `true` otherwise                                | Kill switch for the Redis rate limiter (20 req/s replenish, burst 40) |
| `LOG_LEVEL`                 | `DEBUG` on `dev`, `INFO` on `prod`                                | `com.splitexpense.gateway` package log level                      |
| `SPRING_PROFILES_ACTIVE`    | *(none — `dev` fallbacks apply either way)*                       | `dev` or `prod`                                                   |

`JWT_SECRET` in particular must be byte-for-byte identical to the value used by
auth-service, group-service, expense-service, and notification-service — it's one
shared HMAC-SHA key, not five independent ones.

Public paths — reachable with no `Authorization` header at all — are fixed in
`application.yml` under `splitexpense.gateway.security.public-paths`: registration,
login, refresh, health checks, and the OpenAPI/Swagger endpoints. Everything else
requires a valid access token.

## Why JWT is validated twice

The gateway checks a token's signature and expiry on every request to a protected path
and rejects bad ones with 401 before they ever reach a downstream service
(`JwtAuthenticationGlobalFilter`). Every downstream service then validates the same
token again, independently, using the same shared secret.

That's deliberate, not redundant. A service must never assume a request already passed
authentication just because it arrived through the gateway: the gateway could be
bypassed by a misconfigured network path (an internal call that skips it), a test or
staging environment that talks to a service directly, or simply a bug in the gateway
itself. The gateway's check exists to fail fast and keep obviously-bad traffic off the
internal network — it is not a trust boundary the rest of the platform gets to lean on.
