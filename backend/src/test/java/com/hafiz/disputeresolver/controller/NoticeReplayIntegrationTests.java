package com.hafiz.disputeresolver.controller;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

// M05B: one case per provider case ID. Synthetic notices through the real create endpoint,
// real database, no mocks. Every test uses fresh IDs, so the suite can be re-run.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class NoticeReplayIntegrationTests {

    private final HttpClient client = HttpClient.newHttpClient();
    private final JsonMapper mapper = JsonMapper.builder().build();
    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void replayedNoticeReturnsTheExistingCase() throws Exception {
        String notice = notice(newCaseId(), newPaymentReference(), 2000000);

        HttpResponse<String> first = post(notice);
        HttpResponse<String> replay = post(notice);

        assertThat(first.statusCode()).isEqualTo(201);
        assertThat(replay.statusCode()).as(replay.body()).isEqualTo(200);
        assertThat(idOf(replay)).isEqualTo(idOf(first));
        assertThat(mapper.readTree(replay.body()).get("noticeConflict").isNull()).isTrue();
    }

    @Test
    void identicalNoticesArrivingTogetherCreateOneCase() throws Exception {
        String caseId = newCaseId();
        String notice = notice(caseId, newPaymentReference(), 2000000);
        int requests = 8;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(requests);
        try {
            List<Future<HttpResponse<String>>> futures = new ArrayList<>();
            for (int i = 0; i < requests; i++) {
                Callable<HttpResponse<String>> call = () -> {
                    start.await();
                    return post(notice);
                };
                futures.add(pool.submit(call));
            }
            start.countDown();

            List<HttpResponse<String>> responses = new ArrayList<>();
            for (Future<HttpResponse<String>> future : futures) {
                responses.add(future.get());
            }
            Map<Integer, Long> statuses = responses.stream()
                    .collect(Collectors.groupingBy(HttpResponse::statusCode, Collectors.counting()));
            assertThat(statuses).containsExactlyInAnyOrderEntriesOf(Map.of(201, 1L, 200, (long) requests - 1));
            assertThat(responses.stream().map(this::idOf).distinct()).hasSize(1);
        } finally {
            pool.shutdownNow();
        }
        assertThat(casesWith(caseId)).isEqualTo(1);
    }

    @Test
    void sameCaseIdWithDifferentDetailsIsFlaggedNotOverwritten() throws Exception {
        String caseId = newCaseId();
        String paymentReference = newPaymentReference();
        UUID id = idOf(post(notice(caseId, paymentReference, 2000000)));

        HttpResponse<String> conflicting = post(notice(caseId, paymentReference, 2500000));

        assertThat(conflicting.statusCode()).as(conflicting.body()).isEqualTo(409);
        JsonNode problem = mapper.readTree(conflicting.body());
        assertThat(problem.get("title").asString()).isEqualTo("Conflicting notice");
        assertThat(problem.get("disputeId").asString()).isEqualTo(id.toString());
        assertThat(problem.get("differences").toString()).contains("amountMinor: case has 2000000, this notice has 2500000");

        JsonNode dispute = get(id);
        assertThat(dispute.get("amountMinor").asLong()).isEqualTo(2000000);
        assertThat(dispute.get("noticeConflict").asString()).contains("amountMinor");
        assertThat(dispute.get("noticeConflictAt").isNull()).isFalse();
        assertThat(casesWith(caseId)).isEqualTo(1);
    }

    @Test
    void descriptionAloneIsNotAMaterialDifference() throws Exception {
        String caseId = newCaseId();
        String paymentReference = newPaymentReference();
        UUID id = idOf(post(notice(caseId, paymentReference, 2000000)));

        HttpResponse<String> replay = post(notice(caseId, paymentReference, 2000000)
                .replace("Synthetic notice", "Synthetic notice, resent"));

        assertThat(replay.statusCode()).isEqualTo(200);
        assertThat(idOf(replay)).isEqualTo(id);
    }

    @Test
    void differentCaseIdsOnTheSamePaymentStaySeparate() throws Exception {
        String paymentReference = newPaymentReference();

        HttpResponse<String> first = post(notice(newCaseId(), paymentReference, 2000000));
        HttpResponse<String> second = post(notice(newCaseId(), paymentReference, 2000000));

        assertThat(first.statusCode()).isEqualTo(201);
        assertThat(second.statusCode()).isEqualTo(201);
        assertThat(idOf(second)).isNotEqualTo(idOf(first));
    }

    @Test
    void noticesWithoutACaseIdAreNeverMatchedByPaymentOrAmount() throws Exception {
        String paymentReference = newPaymentReference();
        String notice = """
                {"transactionReference": "%s", "rrn": "000000654321", "originalTransactionDate": "2026-12-16",
                 "amountMinor": 2000000, "currency": "NGN", "description": "Synthetic notice"}
                """.formatted(paymentReference);

        HttpResponse<String> first = post(notice);
        HttpResponse<String> second = post(notice);

        assertThat(first.statusCode()).isEqualTo(201);
        assertThat(second.statusCode()).isEqualTo(201);
        assertThat(idOf(second)).isNotEqualTo(idOf(first));
    }

    @Test
    void aCorrectionCannotTakeAnotherCasesProviderCaseId() throws Exception {
        String takenCaseId = newCaseId();
        UUID owner = idOf(post(notice(takenCaseId, newPaymentReference(), 2000000)));
        UUID other = idOf(post(notice(newCaseId(), newPaymentReference(), 2000000)));

        HttpResponse<String> response = send(HttpRequest.newBuilder(uri("/api/disputes/" + other))
                .header("Content-Type", "application/json")
                .method("PATCH", body("{\"providerDisputeReference\": \"" + takenCaseId + "\"}"))
                .build());

        assertThat(response.statusCode()).as(response.body()).isEqualTo(409);
        assertThat(mapper.readTree(response.body()).get("disputeId").asString()).isEqualTo(owner.toString());
        assertThat(get(other).get("providerDisputeReference").asString()).isNotEqualTo(takenCaseId);
    }

    private String notice(String caseId, String paymentReference, long amountMinor) {
        return """
                {"transactionReference": "%s", "amountMinor": %d, "currency": "NGN",
                 "description": "Synthetic notice", "providerDisputeReference": "%s",
                 "customerClaim": "meal not received", "reasonCode": "SERVICE_NOT_RECEIVED",
                 "responseDueAt": "2026-12-30T12:00:00Z"}
                """.formatted(paymentReference, amountMinor, caseId);
    }

    private String newCaseId() {
        return "TEST-NOTICE-" + UUID.randomUUID();
    }

    private String newPaymentReference() {
        return "notice-test-ref-" + UUID.randomUUID();
    }

    private int casesWith(String caseId) {
        Integer count = jdbc.queryForObject(
                "SELECT count(*) FROM disputes WHERE provider_dispute_reference = ?", Integer.class, caseId);
        return Objects.requireNonNullElse(count, 0);
    }

    private HttpResponse<String> post(String json) throws Exception {
        return send(HttpRequest.newBuilder(uri("/api/disputes"))
                .header("Content-Type", "application/json")
                .POST(body(json))
                .build());
    }

    private JsonNode get(UUID id) throws Exception {
        HttpResponse<String> response = send(HttpRequest.newBuilder(uri("/api/disputes/" + id)).GET().build());
        assertThat(response.statusCode()).isEqualTo(200);
        return mapper.readTree(response.body());
    }

    private UUID idOf(HttpResponse<String> response) {
        return UUID.fromString(mapper.readTree(response.body()).get("id").asString());
    }

    private HttpResponse<String> send(HttpRequest request) throws Exception {
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest.BodyPublisher body(String json) {
        return HttpRequest.BodyPublishers.ofByteArray(json.getBytes(StandardCharsets.UTF_8));
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }
}
