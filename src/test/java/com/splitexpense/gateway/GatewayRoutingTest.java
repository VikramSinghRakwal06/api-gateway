package com.splitexpense.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.reactive.server.WebTestClient;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Confirms each route is wired with the right path predicate by reading it back from the
 * gateway's own actuator endpoint, rather than standing up all four downstream services
 * just to prove requests get routed to the right one.
 *
 * <p>Five routes across four services: expense-service backs two distinct route ids
 * ({@code expense-service} and {@code settlement-service}), since expenses and
 * settlements are separate path prefixes on the same service rather than one prefix
 * covering both.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
class GatewayRoutingTest {

    @Autowired
    private WebTestClient webTestClient;

    @Test
    void everyServiceHasARouteWithItsOwnPathPredicate() {
        String body = webTestClient.get().uri("/actuator/gateway/routes")
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .returnResult()
                .getResponseBody();

        assertThat(body).contains("auth-service").contains("/api/v1/auth/**");
        assertThat(body).contains("group-service").contains("/api/v1/groups/**");
        assertThat(body).contains("expense-service").contains("/api/v1/expenses/**");
        assertThat(body).contains("settlement-service").contains("/api/v1/settlements/**");
        assertThat(body).contains("notification-service").contains("/api/v1/notifications/**");
    }
}
