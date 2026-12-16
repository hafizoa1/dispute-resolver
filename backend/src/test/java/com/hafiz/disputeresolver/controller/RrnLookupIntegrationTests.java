package com.hafiz.disputeresolver.controller;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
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

// DR-03B: a synthetic dispute notice that identifies the card payment by RRN + original
// transaction date only (no order ID, merchantReference or provider transactionReference).
// Step 1: exactly one APPROVED card payment in this business with that RRN/date.
// Step 2: that payment's merchantReference -> the till order that recorded it at checkout.
//
// Records are created the way the demo does it: till order seed, server-signed card
// payment through the real webhook path, then the notice through the normal intake.
// Each test uses fresh references, so tests never collide with each other or reruns.
@ActiveProfiles("demo")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=${DB_URL}",
        "spring.datasource.username=${DB_USERNAME:dispute_resolver}",
        "spring.datasource.password=${DB_PASSWORD:dispute_resolver}",
        "app.moniepoint.webhook-secret=dr03b-synthetic-secret",
        "app.moniepoint.business-id=123"
})
class RrnLookupIntegrationTests {

    private static final long OTHER_BUSINESS_ID = 999;
    private static final long CARD = 2_000_000;  // NGN 20,000
    private static final long CASH = 1_000_000;  // NGN 10,000
    private static final LocalDate TODAY = LocalDate.now(ZoneOffset.UTC);

    private static Path tempUploadDir;

    @DynamicPropertySource
    static void overrideUploadDir(DynamicPropertyRegistry registry) throws IOException {
        tempUploadDir = Files.createTempDirectory("rrn-lookup-test-");
        registry.add("app.evidence.upload-dir", () -> tempUploadDir.toString());
    }

    @AfterAll
    static void deleteTempUploadDir() throws IOException {
        try (var paths = Files.walk(tempUploadDir)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
        }
    }

    private final HttpClient client = HttpClient.newHttpClient();
    private final JsonMapper mapper = JsonMapper.builder().build();
    @Autowired private JdbcTemplate jdbc;
    @Value("${local.server.port}") private int port;

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM till_orders WHERE order_number LIKE 'ORD-T%'");
        jdbc.update("DELETE FROM moniepoint_purchase_events WHERE transaction_reference LIKE 'MP-T%'");
    }

    // A sale's identifiers, all distinct, fresh per test.
    private record Sale(String orderNumber, String paymentAttempt, String providerReference, String rrn) {
    }

    private static Sale freshSale() {
        String id = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        // Leading zeros on purpose: the RRN must survive as text.
        String rrn = String.format("000000%06d", ThreadLocalRandom.current().nextInt(1_000_000));
        return new Sale("ORD-T" + id, "PAY-T" + id, "MP-T" + id, rrn);
    }

    // ---- Step 1 + 2 succeed -------------------------------------------------------------

    @Test
    void uniqueRrnAndDateWithCheckoutLinkFindsTheReceipt() throws Exception {
        Sale sale = freshSale();
        seedSale(sale);
        // Another NGN 30,000 sale at the same moment: same amounts, same date, different RRN.
        Sale lookalike = freshSale();
        seedSale(lookalike);
        UUID disputeId = createRrnNotice(sale.rrn(), TODAY);

        JsonNode till = caseOf(disputeId).get("tillReceipt");

        assertThat(till.get("status").asString()).isEqualTo("MATCHED");
        assertThat(till.get("matchMethod").asString()).isEqualTo("RRN_AND_DATE");
        assertThat(till.get("disputedCardAmountMinor").asLong()).isEqualTo(CARD);
        JsonNode payment = till.get("matchedPayment");
        assertThat(payment.get("transactionReference").asString()).isEqualTo(sale.providerReference());
        assertThat(payment.get("merchantReference").asString()).isEqualTo(sale.paymentAttempt());
        assertThat(payment.get("rrn").asString()).isEqualTo(sale.rrn());
        assertThat(payment.get("transactionDate").asString()).isEqualTo(TODAY.toString());
        JsonNode receipt = till.get("receipt");
        assertThat(receipt.get("orderNumber").asString()).isEqualTo(sale.orderNumber());
        assertThat(receipt.get("cardPaymentReference").asString()).isEqualTo(sale.paymentAttempt());
        assertThat(receipt.get("totalMinor").asLong()).isEqualTo(CARD + CASH);
        assertThat(receipt.get("cardAmountMinor").asLong()).isEqualTo(CARD);
        assertThat(receipt.get("cashAmountMinor").asLong()).isEqualTo(CASH);

        String draftText = getJson("/api/disputes/" + disputeId + "/review").get("draftText").asString();
        assertThat(draftText).contains("Matched by RRN and transaction date")
                .contains("order " + sale.orderNumber())
                .doesNotContain(lookalike.orderNumber());
    }

    @Test
    void repeatDeliveriesOfOnePaymentAreNotAmbiguous() throws Exception {
        Sale sale = freshSale();
        seedTillOrder(sale.orderNumber(), sale.paymentAttempt());
        sendPayment(sale, sale.rrn(), TODAY, "PENDING");
        sendPayment(sale, sale.rrn(), TODAY, "APPROVED");
        sendPayment(sale, sale.rrn(), TODAY, "APPROVED");
        UUID disputeId = createRrnNotice(sale.rrn(), TODAY);

        JsonNode till = caseOf(disputeId).get("tillReceipt");

        assertThat(till.get("status").asString()).isEqualTo("MATCHED");
        assertThat(till.get("receipt").get("orderNumber").asString()).isEqualTo(sale.orderNumber());
    }

    // ---- Approval -----------------------------------------------------------------------

    @Test
    void matchedReceiptAloneCannotApproveAServiceNotReceivedRebuttal() throws Exception {
        Sale sale = freshSale();
        seedSale(sale);
        UUID disputeId = createRrnNotice(sale.rrn(), TODAY);
        saveDefence(disputeId, "The customer was served; the till receipt shows the order was paid.");

        JsonNode preview = preview(disputeId, List.of());
        assertThat(preview.get("tillReceipt").get("status").asString()).isEqualTo("MATCHED");
        assertThat(preview.get("approvalBlockers")).isNotEmpty();

        HttpResponse<String> response = postJson("/api/disputes/" + disputeId + "/defence/approve",
                approveJson(List.of(), preview.get("fingerprint").asString()));

        assertThat(response.statusCode()).isEqualTo(422);
        assertThat(approvalCount(disputeId)).isZero();
    }

    @Test
    void deliveryEvidenceDocumentingTheRrnAllowsApproval() throws Exception {
        Sale sale = freshSale();
        seedSale(sale);
        UUID disputeId = createRrnNotice(sale.rrn(), TODAY);
        saveDefence(disputeId, "We served the meal; see the kitchen record.");
        UUID recordId = uploadEvidence(disputeId, "kitchen-record.txt", "Table 4, mains served 20:02.");
        saveObservation(disputeId, recordId, "Kitchen record shows mains served at 20:02.", sale.rrn());

        JsonNode preview = preview(disputeId, List.of(recordId));
        assertThat(preview.get("approvalBlockers")).isEmpty();

        HttpResponse<String> response = postJson("/api/disputes/" + disputeId + "/defence/approve",
                approveJson(List.of(recordId), preview.get("fingerprint").asString()));

        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        assertThat(approvalCount(disputeId)).isEqualTo(1);
    }

    // ---- Needs review: never a guess ----------------------------------------------------

    @Test
    void noticeWithoutRrnNeedsReviewEvenWithALookalikeSale() throws Exception {
        seedSale(freshSale());
        UUID disputeId = createNotice(null, TODAY);

        JsonNode till = caseOf(disputeId).get("tillReceipt");

        assertNeedsReview(till, "no RRN");
    }

    @Test
    void noticeWithoutTransactionDateNeedsReview() throws Exception {
        Sale sale = freshSale();
        seedSale(sale);
        UUID disputeId = createNotice(sale.rrn(), null);

        assertNeedsReview(caseOf(disputeId).get("tillReceipt"), "no original transaction date");
    }

    @Test
    void sameRrnOnADifferentDateIsNotMatched() throws Exception {
        Sale sale = freshSale();
        seedSale(sale);
        UUID disputeId = createRrnNotice(sale.rrn(), TODAY.minusDays(1));

        assertNeedsReview(caseOf(disputeId).get("tillReceipt"), "No APPROVED card payment");
    }

    @Test
    void twoApprovedPaymentsWithTheSameRrnAndDateNeedReview() throws Exception {
        Sale first = freshSale();
        seedSale(first);
        Sale second = freshSale();
        seedTillOrder(second.orderNumber(), second.paymentAttempt());
        sendPayment(second, first.rrn(), TODAY, "APPROVED");
        UUID disputeId = createRrnNotice(first.rrn(), TODAY);

        assertNeedsReview(caseOf(disputeId).get("tillReceipt"), "2 approved card payments");
    }

    @Test
    void onePaymentReportedWithConflictingAttemptReferencesNeedsReview() throws Exception {
        Sale sale = freshSale();
        Sale otherAttempt = new Sale(sale.orderNumber() + "-B", "PAY-TCONFLICT" + sale.rrn().substring(6),
                sale.providerReference(), sale.rrn());
        seedTillOrder(sale.orderNumber(), sale.paymentAttempt());
        seedTillOrder(otherAttempt.orderNumber(), otherAttempt.paymentAttempt());
        // The same provider payment (same MP reference) delivered twice, naming different attempts.
        sendPayment(sale, sale.rrn(), TODAY, "APPROVED");
        sendPayment(otherAttempt, sale.rrn(), TODAY, "APPROVED");
        UUID disputeId = createRrnNotice(sale.rrn(), TODAY);

        assertNeedsReview(caseOf(disputeId).get("tillReceipt"), "different card payment attempt references");
    }

    @Test
    void paymentWithoutACardPaymentAttemptReferenceNeedsReview() throws Exception {
        Sale sale = freshSale();
        seedTillOrder(sale.orderNumber(), sale.paymentAttempt());
        sendPayment(new Sale(sale.orderNumber(), null, sale.providerReference(), sale.rrn()), sale.rrn(), TODAY,
                "APPROVED");
        UUID disputeId = createRrnNotice(sale.rrn(), TODAY);

        assertNeedsReview(caseOf(disputeId).get("tillReceipt"), "carries no card payment attempt reference");
    }

    @Test
    void paymentWhoseAttemptIsNotLinkedToAnyOrderNeedsReview() throws Exception {
        Sale sale = freshSale();
        // Same sale on the till, but the card payment attempt was never recorded on it.
        seedTillOrder(sale.orderNumber(), null);
        sendPayment(sale, sale.rrn(), TODAY, "APPROVED");
        UUID disputeId = createRrnNotice(sale.rrn(), TODAY);

        assertNeedsReview(caseOf(disputeId).get("tillReceipt"), "No till order in this business is linked");
    }

    // ---- Business scoping ---------------------------------------------------------------

    @Test
    void sameReferencesUnderAnotherBusinessAreNeverMatched() throws Exception {
        Sale sale = freshSale();
        insertPaymentDirectly(OTHER_BUSINESS_ID, sale);
        insertTillOrderDirectly(OTHER_BUSINESS_ID, sale);
        UUID disputeId = createRrnNotice(sale.rrn(), TODAY);

        assertNeedsReview(caseOf(disputeId).get("tillReceipt"), "No APPROVED card payment");
    }

    @Test
    void orderLinkedOnlyInAnotherBusinessIsNeverShown() throws Exception {
        Sale sale = freshSale();
        sendPayment(sale, sale.rrn(), TODAY, "APPROVED");
        insertTillOrderDirectly(OTHER_BUSINESS_ID, sale);
        UUID disputeId = createRrnNotice(sale.rrn(), TODAY);

        assertNeedsReview(caseOf(disputeId).get("tillReceipt"), "No till order in this business is linked");
    }

    // ---- Input rules --------------------------------------------------------------------

    @Test
    void rrnSentAsANumberIsRejected() throws Exception {
        HttpResponse<String> notice = postJson("/api/disputes", """
                {"amountMinor": 2000000, "currency": "NGN", "description": "RRN as a number",
                 "rrn": 123456, "originalTransactionDate": "%s"}
                """.formatted(TODAY));
        HttpResponse<String> payment = postJson("/api/demo/card-payments", """
                {"transactionReference": "MP-TNUMBER", "amount": 2000000, "rrn": 123456}
                """);

        assertThat(notice.statusCode()).isEqualTo(400);
        assertThat(payment.statusCode()).isEqualTo(400);
    }

    @Test
    void cashOnlyOrderCannotCarryACardPaymentAttempt() throws Exception {
        HttpResponse<String> response = postJson("/api/till-orders", """
                {"orderNumber": "ORD-TCASH", "totalMinor": 1000000, "cardAmountMinor": 0,
                 "cashAmountMinor": 1000000, "currency": "NGN", "cardPaymentReference": "PAY-TCASH"}
                """);

        assertThat(response.statusCode()).isEqualTo(400);
    }

    @Test
    void oneCardPaymentAttemptCanOnlyBeLinkedToOneOrder() throws Exception {
        Sale sale = freshSale();
        seedTillOrder(sale.orderNumber(), sale.paymentAttempt());

        HttpResponse<String> response = postJson("/api/till-orders",
                tillOrderJson(sale.orderNumber() + "-2", sale.paymentAttempt()));

        assertThat(response.statusCode()).isEqualTo(409);
    }

    @Test
    void noticeWithATransactionReferenceKeepsTheDr03Path() throws Exception {
        Sale sale = freshSale();
        seedSale(sale);
        HttpResponse<String> response = postJson("/api/disputes", """
                {"transactionReference": "%s", "amountMinor": 2000000, "currency": "NGN",
                 "description": "DR-03 style notice", "rrn": "%s", "originalTransactionDate": "%s"}
                """.formatted(sale.providerReference(), sale.rrn(), TODAY));
        UUID disputeId = UUID.fromString(mapper.readTree(response.body()).get("id").asString());

        JsonNode till = caseOf(disputeId).get("tillReceipt");

        assertThat(till.get("matchMethod").asString()).isEqualTo("TRANSACTION_REFERENCE");
        // The order recorded the payment attempt, not the provider reference, so DR-03 can't link it.
        assertThat(till.get("status").asString()).isEqualTo("NEEDS_REVIEW");
    }

    // ---- Fixtures -----------------------------------------------------------------------

    private void seedSale(Sale sale) throws Exception {
        seedTillOrder(sale.orderNumber(), sale.paymentAttempt());
        sendPayment(sale, sale.rrn(), TODAY, "APPROVED");
    }

    private void seedTillOrder(String orderNumber, String paymentAttempt) throws Exception {
        HttpResponse<String> response = postJson("/api/till-orders", tillOrderJson(orderNumber, paymentAttempt));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    }

    private String tillOrderJson(String orderNumber, String paymentAttempt) {
        return """
                {"orderNumber": "%s", "totalMinor": %d, "cardAmountMinor": %d, "cashAmountMinor": %d,
                 "currency": "NGN", "cardPaymentReference": %s, "closedAt": "%s"}
                """.formatted(orderNumber, CARD + CASH, CARD, CASH, jsonText(paymentAttempt), Instant.now());
    }

    private void sendPayment(Sale sale, String rrn, LocalDate date, String status) throws Exception {
        HttpResponse<String> response = postJson("/api/demo/card-payments", """
                {"transactionReference": "%s", "amount": %d, "transactionStatus": "%s",
                 "merchantReference": %s, "rrn": "%s", "transactionDate": "%s"}
                """.formatted(sale.providerReference(), CARD, status, jsonText(sale.paymentAttempt()), rrn, date));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    }

    private UUID createRrnNotice(String rrn, LocalDate date) throws Exception {
        return createNotice(rrn, date);
    }

    // The synthetic notice: dispute ID, RRN, original date, amount, claim - nothing else.
    private UUID createNotice(String rrn, LocalDate date) throws Exception {
        HttpResponse<String> response = postJson("/api/disputes", """
                {"amountMinor": %d, "currency": "NGN", "description": "Synthetic RRN notice",
                 "providerDisputeReference": "DSP-T%s", "customerClaim": "service not received",
                 "reasonCode": "SERVICE_NOT_RECEIVED", "rrn": %s, "originalTransactionDate": %s}
                """.formatted(CARD, UUID.randomUUID().toString().substring(0, 8), jsonText(rrn),
                jsonText(date)));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        JsonNode body = mapper.readTree(response.body());
        assertThat(body.get("transactionReference").isNull()).isTrue();
        return UUID.fromString(body.get("id").asString());
    }

    private void insertPaymentDirectly(long businessId, Sale sale) {
        jdbc.update("""
                INSERT INTO moniepoint_purchase_events
                    (id, webhook_id, provider_event_id, business_id, transaction_reference, merchant_reference,
                     amount_raw, transaction_status, response_code, rrn, transaction_date,
                     raw_payload, payload_sha256, received_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'APPROVED', '00', ?, ?, '{}', 'sha', ?)
                """, UUID.randomUUID(), "dr03b-" + UUID.randomUUID(), "dr03b", businessId, sale.providerReference(),
                sale.paymentAttempt(), CARD, sale.rrn(), Date.valueOf(TODAY), Timestamp.from(Instant.now()));
    }

    private void insertTillOrderDirectly(long businessId, Sale sale) {
        jdbc.update("""
                INSERT INTO till_orders (id, business_id, order_number, total_minor, card_amount_minor,
                                         cash_amount_minor, currency, card_payment_reference, closed_at, created_at)
                VALUES (?, ?, ?, ?, ?, ?, 'NGN', ?, ?, ?)
                """, UUID.randomUUID(), businessId, sale.orderNumber(), CARD + CASH, CARD, CASH,
                sale.paymentAttempt(), Timestamp.from(Instant.now()), Timestamp.from(Instant.now()));
    }

    private void assertNeedsReview(JsonNode till, String reasonFragment) {
        assertThat(till.get("status").asString()).isEqualTo("NEEDS_REVIEW");
        assertThat(till.get("reason").asString()).contains(reasonFragment);
        assertThat(till.get("receipt").isNull()).isTrue();
        assertThat(till.get("matchedPayment").isNull()).isTrue();
    }

    private void saveDefence(UUID disputeId, String text) throws Exception {
        HttpResponse<String> response = putJson("/api/disputes/" + disputeId + "/defence",
                "{\"defenceText\": \"" + text + "\"}");
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    }

    private void saveObservation(UUID disputeId, UUID evidenceId, String text, String reference) throws Exception {
        HttpResponse<String> response = putJson(
                "/api/disputes/" + disputeId + "/evidence/" + evidenceId + "/observation", """
                {"observationText": "%s", "documentedTransactionReference": "%s", "showsServiceDelivered": true}
                """.formatted(text, reference));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    }

    private UUID uploadEvidence(UUID disputeId, String fileName, String content) throws Exception {
        String boundary = "dr03b-" + UUID.randomUUID();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"" + fileName
                + "\"\r\nContent-Type: text/plain\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(content.getBytes(StandardCharsets.UTF_8));
        out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        HttpResponse<String> response = send(HttpRequest.newBuilder(uri("/api/disputes/" + disputeId + "/evidence"))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(out.toByteArray())).build());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        return UUID.fromString(mapper.readTree(response.body()).get("id").asString());
    }

    private JsonNode preview(UUID disputeId, List<UUID> evidenceIds) throws Exception {
        HttpResponse<String> response = postJson("/api/disputes/" + disputeId + "/defence/preview",
                "{\"evidenceIds\": " + idArray(evidenceIds) + "}");
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return mapper.readTree(response.body());
    }

    private String approveJson(List<UUID> evidenceIds, String fingerprint) {
        return "{\"evidenceIds\": " + idArray(evidenceIds) + ", \"fingerprint\": \"" + fingerprint + "\"}";
    }

    private long approvalCount(UUID disputeId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM defence_approvals WHERE dispute_id = ?", Long.class,
                disputeId);
    }

    private String idArray(List<UUID> ids) {
        return "[" + ids.stream().map(id -> "\"" + id + "\"").collect(Collectors.joining(",")) + "]";
    }

    private static String jsonText(Object value) {
        if (value == null) {
            return "null";
        }
        return "\"" + value + "\"";
    }

    private JsonNode caseOf(UUID disputeId) throws Exception {
        return getJson("/api/disputes/" + disputeId + "/case");
    }

    private JsonNode getJson(String path) throws Exception {
        HttpResponse<String> response = send(HttpRequest.newBuilder(uri(path)).GET().build());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return mapper.readTree(response.body());
    }

    private HttpResponse<String> postJson(String path, String json) throws Exception {
        return send(HttpRequest.newBuilder(uri(path)).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8)).build());
    }

    private HttpResponse<String> putJson(String path, String json) throws Exception {
        return send(HttpRequest.newBuilder(uri(path)).header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8)).build());
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private HttpResponse<String> send(HttpRequest request) throws Exception {
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
