package com.payflow.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.reactive.server.WebTestClient;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Confirms each service's route is wired with the right path predicate by
 * reading it back from the gateway's own actuator endpoint, rather than
 * standing up all four downstream services just to prove requests get routed
 * to the right one.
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
        assertThat(body).contains("wallet-service").contains("/api/v1/wallets/**");
        assertThat(body).contains("payment-service").contains("/api/v1/payments/**");
        assertThat(body).contains("notification-service").contains("/api/v1/notifications/**");
    }
}
