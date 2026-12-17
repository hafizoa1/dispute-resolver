package com.hafiz.disputeresolver.demo;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

// The demo-only cleanup the browser test runs use. Records are created through the same
// demo endpoints the simulator uses, against the test database (never the demo one).
@ActiveProfiles("demo")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=${DB_URL}",
        "spring.datasource.username=${DB_USERNAME:dispute_resolver}",
        "spring.datasource.password=${DB_PASSWORD:dispute_resolver}",
        "app.moniepoint.webhook-secret=cleanup-synthetic-secret",
        "app.moniepoint.business-id=123"
})
class DemoTestDataIntegrationTests {

    private static Path uploadDir;

    @DynamicPropertySource
    static void uploads(DynamicPropertyRegistry registry) throws IOException {
        uploadDir = Files.createTempDirectory("cleanup-test-uploads");
        registry.add("app.evidence.upload-dir", uploadDir::toString);
    }

    private final HttpClient client = HttpClient.newHttpClient();
    private final JsonMapper mapper = JsonMapper.builder().build();
    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void removesEverythingTheLabelledRunCreatedAndNothingElse() throws Exception {
        String runLabel = newRunLabel();
        UUID labelled = seedSale("ORD-DEMO-" + runLabel + "-1A2B3C4D", "DSP-DEMO-" + runLabel + "-1A2B3C4D",
                "MP-DEMO-" + runLabel + "-1A2B3C4D", "PAY-DEMO-" + runLabel + "-1A2B3C4D");
        upload(labelled);
        approve(labelled);
        String otherRun = newRunLabel();
        UUID otherRunDispute = seedSale("ORD-DEMO-" + otherRun + "-X", "DSP-DEMO-" + otherRun + "-X",
                "MP-DEMO-" + otherRun + "-X", "PAY-DEMO-" + otherRun + "-X");
        String manual = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        UUID handMade = seedSale("ORD-DEMO-" + manual, "DSP-DEMO-" + manual, "MP-DEMO-" + manual, "PAY-DEMO-" + manual);

        HttpResponse<String> response = delete(runLabel);

        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        JsonNode removed = mapper.readTree(response.body());
        assertThat(removed.get("disputes").asInt()).isEqualTo(1);
        assertThat(removed.get("evidence").asInt()).isEqualTo(1);
        assertThat(removed.get("approvals").asInt()).isEqualTo(1);
        assertThat(removed.get("tillOrders").asInt()).isEqualTo(1);
        assertThat(removed.get("payments").asInt()).isEqualTo(1);

        assertThat(count("SELECT count(*) FROM disputes WHERE id = ?", labelled)).isZero();
        assertThat(count("SELECT count(*) FROM till_orders WHERE order_number LIKE ?", "%" + runLabel + "%")).isZero();
        assertThat(count("SELECT count(*) FROM moniepoint_purchase_events WHERE transaction_reference LIKE ?",
                "%" + runLabel + "%")).isZero();
        assertThat(Files.exists(uploadDir.resolve(labelled.toString()))).isFalse();

        assertThat(count("SELECT count(*) FROM disputes WHERE id = ?", otherRunDispute)).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM disputes WHERE id = ?", handMade)).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM till_orders WHERE order_number = ?", "ORD-DEMO-" + manual)).isEqualTo(1);

        delete(otherRun);
    }

    @Test
    void theBareMarkerSweepsEveryRunButNotHandMadeData() throws Exception {
        String runLabel = newRunLabel();
        UUID labelled = seedSale("ORD-" + runLabel, "DSP-" + runLabel, "MP-" + runLabel, "PAY-" + runLabel);
        String manual = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        UUID handMade = seedSale("ORD-DEMO-" + manual, "DSP-DEMO-" + manual, "MP-DEMO-" + manual, "PAY-DEMO-" + manual);

        assertThat(delete("E2ERUN").statusCode()).isEqualTo(200);

        assertThat(count("SELECT count(*) FROM disputes WHERE id = ?", labelled)).isZero();
        assertThat(count("SELECT count(*) FROM disputes WHERE id = ?", handMade)).isEqualTo(1);
    }

    @Test
    void anythingButARunLabelIsRefused() throws Exception {
        for (String label : new String[] {"", "%", "ORD", "E2ERUN%", "E2ERUN123", "DSP-DEMO-1A2B3C4D"}) {
            assertThat(delete(label).statusCode()).as(label).isEqualTo(400);
        }
    }

    // ---- helpers --------------------------------------------------------------------------

    private String newRunLabel() {
        return "E2ERUN" + ThreadLocalRandom.current().nextLong(10_000_000_000_000L, 99_999_999_999_999L);
    }

    private UUID seedSale(String orderNumber, String caseId, String providerReference, String paymentAttempt)
            throws Exception {
        expect(201, post("/api/till-orders", """
                {"orderNumber": "%s", "totalMinor": 3000000, "cardAmountMinor": 2000000, "cashAmountMinor": 1000000,
                 "currency": "NGN", "cardPaymentReference": "%s", "closedAt": "2026-12-17T12:00:00Z"}
                """.formatted(orderNumber, paymentAttempt)));
        expect(201, post("/api/demo/card-payments", """
                {"transactionReference": "%s", "amount": 2000000, "merchantReference": "%s"}
                """.formatted(providerReference, paymentAttempt)));
        HttpResponse<String> dispute = expect(201, post("/api/disputes", """
                {"amountMinor": 2000000, "currency": "NGN", "description": "Synthetic cleanup notice",
                 "providerDisputeReference": "%s"}
                """.formatted(caseId)));
        return UUID.fromString(mapper.readTree(dispute.body()).get("id").asString());
    }

    private void upload(UUID disputeId) throws Exception {
        String boundary = "cleanup-" + UUID.randomUUID();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"bill.txt\"\r\n"
                + "Content-Type: text/plain\r\n\r\nSynthetic bill\r\n--" + boundary + "--\r\n")
                .getBytes(StandardCharsets.UTF_8));
        expect(201, send(HttpRequest.newBuilder(uri("/api/disputes/" + disputeId + "/evidence"))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .build()));
        assertThat(Files.exists(uploadDir.resolve(disputeId.toString()))).isTrue();
    }

    private void approve(UUID disputeId) throws Exception {
        expect(200, send(HttpRequest.newBuilder(uri("/api/disputes/" + disputeId + "/defence"))
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString("{\"defenceText\": \"Synthetic defence.\"}"))
                .build()));
        HttpResponse<String> preview = expect(200, post("/api/disputes/" + disputeId + "/defence/preview",
                "{\"evidenceIds\": []}"));
        String fingerprint = mapper.readTree(preview.body()).get("fingerprint").asString();
        expect(201, post("/api/disputes/" + disputeId + "/defence/approve",
                "{\"evidenceIds\": [], \"fingerprint\": \"" + fingerprint + "\"}"));
    }

    private int count(String sql, Object argument) {
        return Objects.requireNonNullElse(jdbc.queryForObject(sql, Integer.class, argument), 0);
    }

    private HttpResponse<String> delete(String runLabel) throws Exception {
        String query = java.net.URLEncoder.encode(runLabel, StandardCharsets.UTF_8);
        return send(HttpRequest.newBuilder(uri("/api/demo/test-data?runLabel=" + query)).DELETE().build());
    }

    private HttpResponse<String> post(String path, String json) throws Exception {
        return send(HttpRequest.newBuilder(uri(path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build());
    }

    private HttpResponse<String> expect(int status, HttpResponse<String> response) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        return response;
    }

    private HttpResponse<String> send(HttpRequest request) throws Exception {
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }
}
