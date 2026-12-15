package com.hafiz.disputeresolver.demo;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import com.hafiz.disputeresolver.till.TillOrderController;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

// Normal profile (no "demo"): the synthetic seed tools must not exist at all - no beans,
// and requests to their paths create nothing. Their presence under "demo" is covered by
// TillReceiptIntegrationTests, which uses both.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.moniepoint.webhook-secret=gating-test-secret", "app.moniepoint.business-id=123"
})
class DemoProfileGatingTests {

    private final HttpClient client = HttpClient.newHttpClient();
    @Autowired private ApplicationContext context;
    @Autowired private JdbcTemplate jdbc;
    @Value("${local.server.port}") private int port;

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM till_orders WHERE order_number = 'GATING-1'");
        jdbc.update("DELETE FROM moniepoint_purchase_events WHERE transaction_reference = 'GATING-CARD-1'");
    }

    @Test
    void seedToolsAreNotRegisteredOutsideTheDemoProfile() {
        assertThat(context.getBeanNamesForType(TillOrderController.class)).isEmpty();
        assertThat(context.getBeanNamesForType(DemoCardPaymentController.class)).isEmpty();
        assertThat(context.getBeanNamesForType(DemoStatusController.class)).isEmpty();
    }

    @Test
    void demoStatusIsNotFoundOutsideTheDemoProfile() throws Exception {
        HttpResponse<String> status = client.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/demo/status")).GET().build(),
                HttpResponse.BodyHandlers.ofString());

        assertThat(status.statusCode()).isEqualTo(404);
    }

    @Test
    void seedRequestsCreateNothingOutsideTheDemoProfile() throws Exception {
        HttpResponse<String> tillOrder = post("/api/till-orders", """
                {"orderNumber":"GATING-1","totalMinor":3000000,"cardAmountMinor":2000000,
                 "cashAmountMinor":1000000,"currency":"NGN","cardTransactionReference":"GATING-CARD-1"}
                """);
        HttpResponse<String> payment = post("/api/demo/card-payments",
                "{\"transactionReference\":\"GATING-CARD-1\",\"amount\":2000000}");

        assertThat(tillOrder.statusCode()).isBetween(400, 499);
        assertThat(payment.statusCode()).isBetween(400, 499);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM till_orders WHERE order_number = 'GATING-1'",
                Long.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM moniepoint_purchase_events WHERE transaction_reference = 'GATING-CARD-1'",
                Long.class)).isZero();
    }

    private HttpResponse<String> post(String path, String json) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(json)).build(),
                HttpResponse.BodyHandlers.ofString());
    }
}
