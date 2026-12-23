package com.reglementation.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "eureka.client.enabled=false")
@AutoConfigureWebTestClient
class GatewaySecurityTest {

    @Autowired
    WebTestClient client;

    @Test
    void appel_sans_jeton_refuse_avec_401() {
        client.post().uri("/arbitrage/feuilles").exchange().expectStatus().isUnauthorized();
    }

    @Test
    void sante_accessible_sans_jeton() {
        client.get().uri("/actuator/health").exchange().expectStatus().isOk();
    }
}
