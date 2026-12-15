package com.hafiz.disputeresolver.controller;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

// Wrong-type values in the URL. A malformed ID gets the same 404 as an unknown ID; a
// malformed query value is a readable 400. Spring's internal "Failed to convert" wording
// must never reach the caller.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "app.moniepoint.business-id=123")
class MalformedInputIntegrationTests {

    private final HttpClient client = HttpClient.newHttpClient();
    private final JsonMapper mapper = JsonMapper.builder().build();
    @Value("${local.server.port}") private int port;

    @Test
    void malformedDisputeIdIsNotFoundLikeAnUnknownOne() throws Exception {
        HttpResponse<String> malformed = get("/api/disputes/g/case");
        HttpResponse<String> unknown = get("/api/disputes/" + UUID.randomUUID() + "/case");

        assertThat(malformed.statusCode()).isEqualTo(404);
        assertThat(title(malformed)).isEqualTo("Dispute not found").isEqualTo(title(unknown));
        assertThat(detail(malformed)).isEqualTo("Dispute not found: g");
        assertThat(malformed.body()).doesNotContain("Failed to convert");
    }

    @Test
    void malformedEvidenceIdIsEvidenceNotFound() throws Exception {
        HttpResponse<String> response = get("/api/disputes/" + UUID.randomUUID() + "/evidence/g/file");

        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(title(response)).isEqualTo("Evidence not found");
        assertThat(detail(response)).isEqualTo("Evidence not found: g");
    }

    @Test
    void malformedApprovalIdIsApprovalNotFound() throws Exception {
        HttpResponse<String> response = get("/api/disputes/" + UUID.randomUUID() + "/defence/approvals/g");

        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(title(response)).isEqualTo("Defence approval not found");
        assertThat(detail(response)).isEqualTo("Defence approval not found: g");
    }

    @Test
    void malformedQueryValueIsAReadableBadRequest() throws Exception {
        HttpResponse<String> response = get("/api/disputes?status=FOO");

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(title(response)).isEqualTo("Invalid value");
        assertThat(detail(response)).isEqualTo("'FOO' is not a valid status.");
        assertThat(response.body()).doesNotContain("Failed to convert");
    }

    private HttpResponse<String> get(String path) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private String title(HttpResponse<String> response) {
        return problem(response).get("title").asString();
    }

    private String detail(HttpResponse<String> response) {
        return problem(response).get("detail").asString();
    }

    private JsonNode problem(HttpResponse<String> response) {
        return mapper.readTree(response.body());
    }
}
