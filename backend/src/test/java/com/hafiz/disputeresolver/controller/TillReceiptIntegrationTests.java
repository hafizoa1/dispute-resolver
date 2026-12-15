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
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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

// DR-03: find the original till receipt from a disputed card payment. The three records
// are created separately - till order, signed card-payment webhook, then the dispute
// notice through the existing intake - and the dispute carries the card payment's
// reference only: no order number, no uploaded bill. Every link is resolved by an
// explicitly recorded reference, never by amount or date.
//
// Webhook IDs use "dr03-"/"demo-" prefixes (MoniepointWebhookIntegrationTests clears
// "test-%") and till orders a "DR03-" prefix, all cleared around every test.
//
// Runs under the "demo" profile, since the till-order seed endpoint only exists there.
// The datasource is pointed back at the usual DB_* test database so the demo profile's
// own database (compose.demo.yml) is never touched by tests.
@ActiveProfiles("demo")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=${DB_URL:jdbc:postgresql://localhost:5432/disputes}",
        "spring.datasource.username=${DB_USERNAME:dispute_resolver}",
        "spring.datasource.password=${DB_PASSWORD:dispute_resolver}",
        "app.moniepoint.webhook-secret=" + TillReceiptIntegrationTests.SECRET,
        "app.moniepoint.business-id=123"
})
class TillReceiptIntegrationTests {

    static final String SECRET = "dr03-synthetic-secret";
    private static final long BUSINESS_ID = 123;
    private static final long OTHER_BUSINESS_ID = 999;
    private static final String CARD_REF = "TEST-CARD-017";
    private static final String ORDER_NUMBER = "DR03-017";

    private static Path tempUploadDir;

    @DynamicPropertySource
    static void overrideUploadDir(DynamicPropertyRegistry registry) throws IOException {
        tempUploadDir = Files.createTempDirectory("till-receipt-test-");
        registry.add("app.evidence.upload-dir", () -> tempUploadDir.toString());
    }

    @AfterAll
    static void deleteTempUploadDir() throws IOException {
        try (var paths = Files.walk(tempUploadDir)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            });
        }
    }

    private final HttpClient client = HttpClient.newHttpClient();
    private final JsonMapper mapper = JsonMapper.builder().build();
    @Autowired private JdbcTemplate jdbc;
    @Value("${local.server.port}") private int port;

    @BeforeEach
    @AfterEach
    void clearDr03Rows() {
        jdbc.update("DELETE FROM till_orders WHERE order_number LIKE 'DR03-%'");
        jdbc.update("DELETE FROM moniepoint_purchase_events WHERE webhook_id LIKE 'dr03-%' OR webhook_id LIKE 'demo-%'");
    }

    // ---- Demo profile: status and server-side signed card payment ----------------------

    @Test
    void demoStatusConfirmsDemoMode() throws Exception {
        JsonNode status = getJson("/api/demo/status");

        assertThat(status.get("demoMode").asBoolean()).isTrue();
        assertThat(status.get("businessId").asString()).isEqualTo("123");
    }

    @Test
    void demoCardPaymentIsSignedServerSideAndFeedsTheLookup() throws Exception {
        seedDr03TillOrder();
        HttpResponse<String> payment = postJson("/api/demo/card-payments",
                "{\"transactionReference\": \"" + CARD_REF + "\", \"amount\": 2000000}");
        assertThat(payment.statusCode()).as(payment.body()).isEqualTo(201);
        String webhookId = mapper.readTree(payment.body()).get("webhookId").asString();
        assertThat(webhookId).startsWith("demo-");
        UUID disputeId = createServiceNotReceivedDispute(CARD_REF);

        JsonNode case_ = getJson("/api/disputes/" + disputeId + "/case");

        assertThat(case_.get("paymentEvents")).hasSize(1);
        assertThat(case_.get("paymentEvents").get(0).get("webhookId").asString()).isEqualTo(webhookId);
        assertThat(case_.get("paymentEvents").get(0).get("transactionStatus").asString()).isEqualTo("APPROVED");
        assertThat(case_.get("tillReceipt").get("status").asString()).isEqualTo("MATCHED");
    }

    // ---- Lookup: dispute -> card payment -> till receipt -------------------------------

    @Test
    void disputedCardPaymentResolvesToTheOriginalTillReceipt() throws Exception {
        seedDr03TillOrder();
        seedApprovedCardPayment("dr03-card-017", CARD_REF, 2_000_000);
        UUID disputeId = createServiceNotReceivedDispute(CARD_REF);

        JsonNode till = getJson("/api/disputes/" + disputeId + "/case").get("tillReceipt");

        assertThat(till.get("status").asString()).isEqualTo("MATCHED");
        assertThat(till.get("reason").isNull()).isTrue();
        assertThat(till.get("cardTransactionReference").asString()).isEqualTo(CARD_REF);
        // The disputed card amount and the receipt total are reported separately.
        assertThat(till.get("disputedCardAmountMinor").asLong()).isEqualTo(2_000_000);
        assertThat(till.get("disputedCurrency").asString()).isEqualTo("NGN");
        JsonNode receipt = till.get("receipt");
        assertThat(receipt.get("orderNumber").asString()).isEqualTo(ORDER_NUMBER);
        assertThat(receipt.get("totalMinor").asLong()).isEqualTo(3_000_000);
        assertThat(receipt.get("currency").asString()).isEqualTo("NGN");
        assertThat(receipt.get("cardAmountMinor").asLong()).isEqualTo(2_000_000);
        assertThat(receipt.get("cashAmountMinor").asLong()).isEqualTo(1_000_000);
        assertThat(receipt.get("cardTransactionReference").asString()).isEqualTo(CARD_REF);

        // Nothing was uploaded with the dispute - the receipt came from the till record.
        assertThat(getJson("/api/disputes/" + disputeId + "/evidence")).isEmpty();

        JsonNode review = getJson("/api/disputes/" + disputeId + "/review");
        assertThat(review.get("tillReceipt").get("status").asString()).isEqualTo("MATCHED");
        String draftText = review.get("draftText").asString();
        assertThat(draftText).contains("TILL RECEIPT")
                .contains("order " + ORDER_NUMBER)
                .contains("Disputed card amount: 2000000 NGN")
                .contains("Receipt total: 3000000 NGN")
                .contains("do not show that the meal or service was provided");
    }

    @Test
    void noCardPaymentRecordedForTheDisputeNeedsReview() throws Exception {
        seedDr03TillOrder();
        UUID disputeId = createServiceNotReceivedDispute(CARD_REF);

        JsonNode till = getJson("/api/disputes/" + disputeId + "/case").get("tillReceipt");

        assertThat(till.get("status").asString()).isEqualTo("NEEDS_REVIEW");
        assertThat(till.get("reason").asString()).contains("No card payment");
        assertThat(till.get("receipt").isNull()).isTrue();
    }

    @Test
    void tillOrderWithoutTheCardReferenceIsNotMatchedByAmountOrDate() throws Exception {
        // Same business, same amounts, closed today - but its card tender never recorded
        // which card payment it was. Amount and date alone must not link it.
        createTillOrder("DR03-018", 3_000_000, null);
        seedApprovedCardPayment("dr03-card-018", CARD_REF, 2_000_000);
        UUID disputeId = createServiceNotReceivedDispute(CARD_REF);

        JsonNode till = getJson("/api/disputes/" + disputeId + "/case").get("tillReceipt");

        assertThat(till.get("status").asString()).isEqualTo("NEEDS_REVIEW");
        assertThat(till.get("reason").asString()).contains("No till receipt");
        assertThat(till.get("receipt").isNull()).isTrue();
    }

    @Test
    void twoTillReceiptsRecordingTheSameCardPaymentNeedReview() throws Exception {
        createTillOrder("DR03-019A", 3_000_000, CARD_REF);
        createTillOrder("DR03-019B", 2_500_000, CARD_REF);
        seedApprovedCardPayment("dr03-card-019", CARD_REF, 2_000_000);
        UUID disputeId = createServiceNotReceivedDispute(CARD_REF);

        JsonNode till = getJson("/api/disputes/" + disputeId + "/case").get("tillReceipt");

        assertThat(till.get("status").asString()).isEqualTo("NEEDS_REVIEW");
        assertThat(till.get("reason").asString()).contains("2 till receipts");
        assertThat(till.get("receipt").isNull()).isTrue();
    }

    @Test
    void conflictingCardPaymentEventsNeedReview() throws Exception {
        seedDr03TillOrder();
        seedApprovedCardPayment("dr03-card-020a", CARD_REF, 2_000_000);
        seedApprovedCardPayment("dr03-card-020b", CARD_REF, 2_500_000);
        UUID disputeId = createServiceNotReceivedDispute(CARD_REF);

        JsonNode till = getJson("/api/disputes/" + disputeId + "/case").get("tillReceipt");

        assertThat(till.get("status").asString()).isEqualTo("NEEDS_REVIEW");
        assertThat(till.get("reason").asString()).contains("disagree");
        assertThat(till.get("receipt").isNull()).isTrue();
    }

    @Test
    void cardPaymentThatWasNotApprovedNeedsReview() throws Exception {
        seedDr03TillOrder();
        assertThat(sendSignedPurchase("dr03-card-021", CARD_REF, 2_000_000, "DECLINED").statusCode())
                .isEqualTo(204);
        UUID disputeId = createServiceNotReceivedDispute(CARD_REF);

        JsonNode till = getJson("/api/disputes/" + disputeId + "/case").get("tillReceipt");

        assertThat(till.get("status").asString()).isEqualTo("NEEDS_REVIEW");
        assertThat(till.get("reason").asString()).contains("APPROVED");
        assertThat(till.get("receipt").isNull()).isTrue();
    }

    @Test
    void tillReceiptBelongingToAnotherBusinessIsNotMatched() throws Exception {
        insertTillOrderDirectly(OTHER_BUSINESS_ID, "DR03-022", 3_000_000, CARD_REF);
        seedApprovedCardPayment("dr03-card-022", CARD_REF, 2_000_000);
        UUID disputeId = createServiceNotReceivedDispute(CARD_REF);

        JsonNode till = getJson("/api/disputes/" + disputeId + "/case").get("tillReceipt");

        assertThat(till.get("status").asString()).isEqualTo("NEEDS_REVIEW");
        assertThat(till.get("reason").asString()).contains("No till receipt");
        assertThat(till.get("receipt").isNull()).isTrue();
    }

    @Test
    void cardPaymentBelongingToAnotherBusinessIsNotUsed() throws Exception {
        seedDr03TillOrder();
        insertPurchaseEventDirectly("dr03-card-023", OTHER_BUSINESS_ID, CARD_REF, 2_000_000, "APPROVED");
        UUID disputeId = createServiceNotReceivedDispute(CARD_REF);

        JsonNode till = getJson("/api/disputes/" + disputeId + "/case").get("tillReceipt");

        assertThat(till.get("status").asString()).isEqualTo("NEEDS_REVIEW");
        assertThat(till.get("reason").asString()).contains("No card payment");
        assertThat(till.get("receipt").isNull()).isTrue();
    }

    // ---- Till order seeding validation --------------------------------------------------

    @Test
    void tillOrderWhosePaymentsDoNotAddUpToTheTotalIsRejected() throws Exception {
        HttpResponse<String> response = postJson("/api/till-orders",
                tillOrderJson("DR03-030", 3_000_000, 2_000_000, 500_000, CARD_REF));
        assertThat(response.statusCode()).isEqualTo(400);
    }

    @Test
    void cardReferenceWithoutAnyCardPaymentIsRejected() throws Exception {
        HttpResponse<String> response = postJson("/api/till-orders",
                tillOrderJson("DR03-031", 1_000_000, 0, 1_000_000, CARD_REF));
        assertThat(response.statusCode()).isEqualTo(400);
    }

    @Test
    void duplicateOrderNumberIsRejected() throws Exception {
        seedDr03TillOrder();
        HttpResponse<String> response = postJson("/api/till-orders",
                tillOrderJson(ORDER_NUMBER, 3_000_000, 2_000_000, 1_000_000, CARD_REF));
        assertThat(response.statusCode()).isEqualTo(409);
    }

    // ---- Approval: server-side block for unsupported "meal not received" defences -------

    @Test
    void approvingWithOnlyTheMatchedReceiptAndPaymentSavesNoApproval() throws Exception {
        UUID disputeId = seedFullDr03Case();
        saveDefence(disputeId, "The customer was served; the till receipt shows the order was paid.");

        JsonNode preview = preview(disputeId, List.of());
        assertThat(preview.get("tillReceipt").get("status").asString()).isEqualTo("MATCHED");
        assertThat(preview.get("approvalBlockers")).isNotEmpty();
        String fingerprint = preview.get("fingerprint").asString();

        HttpResponse<String> response = postJson("/api/disputes/" + disputeId + "/defence/approve",
                approveJson(List.of(), fingerprint));

        assertThat(response.statusCode()).isEqualTo(422);
        assertThat(mapper.readTree(response.body()).get("blockers")).isNotEmpty();
        assertThat(approvalCount(disputeId)).isZero();
    }

    @Test
    void uploadedBillWithoutADeliveryDeclarationIsStillBlocked() throws Exception {
        UUID disputeId = seedFullDr03Case();
        saveDefence(disputeId, "The bill shows the customer paid for the meal.");
        UUID billId = uploadEvidence(disputeId, "bill.txt", "Bill DR03-017 - paid card 20,000 + cash 10,000.");
        saveObservation(disputeId, billId, "This is the bill for the disputed order.", CARD_REF, null);

        String fingerprint = preview(disputeId, List.of(billId)).get("fingerprint").asString();
        HttpResponse<String> response = postJson("/api/disputes/" + disputeId + "/defence/approve",
                approveJson(List.of(billId), fingerprint));

        assertThat(response.statusCode()).isEqualTo(422);
        assertThat(approvalCount(disputeId)).isZero();
    }

    @Test
    void deliveryDeclarationForADifferentReferenceIsStillBlocked() throws Exception {
        UUID disputeId = seedFullDr03Case();
        saveDefence(disputeId, "We served the meal.");
        UUID recordId = uploadEvidence(disputeId, "order-record.txt", "Table 4 served 19:40.");
        saveObservation(disputeId, recordId, "Kitchen record shows the meal was served.", "TEST-CARD-999", true);

        String fingerprint = preview(disputeId, List.of(recordId)).get("fingerprint").asString();
        HttpResponse<String> response = postJson("/api/disputes/" + disputeId + "/defence/approve",
                approveJson(List.of(recordId), fingerprint));

        assertThat(response.statusCode()).isEqualTo(422);
        assertThat(approvalCount(disputeId)).isZero();
    }

    @Test
    void declaredDeliveryEvidenceAllowsApprovalAndFreezesTheReceipt() throws Exception {
        UUID disputeId = seedFullDr03Case();
        saveDefence(disputeId, "We served the meal; see the kitchen record.");
        UUID recordId = uploadEvidence(disputeId, "order-record.txt", "Table 4 seated 19:40, mains served 20:02.");
        saveObservation(disputeId, recordId, "Kitchen record shows mains served at 20:02.", CARD_REF, true);

        JsonNode preview = preview(disputeId, List.of(recordId));
        assertThat(preview.get("approvalBlockers")).isEmpty();

        HttpResponse<String> response = postJson("/api/disputes/" + disputeId + "/defence/approve",
                approveJson(List.of(recordId), preview.get("fingerprint").asString()));

        assertThat(response.statusCode()).isEqualTo(201);
        JsonNode snapshot = mapper.readTree(response.body()).get("snapshot");
        assertThat(snapshot.get("tillReceipt").get("receipt").get("orderNumber").asString()).isEqualTo(ORDER_NUMBER);
        assertThat(snapshot.get("evidence").get(0).get("showsServiceDelivered").asBoolean()).isTrue();
        assertThat(approvalCount(disputeId)).isEqualTo(1);
    }

    @Test
    void stalePreviewIsStillRejectedWith409BeforeTheDeliveryRule() throws Exception {
        UUID disputeId = seedFullDr03Case();
        saveDefence(disputeId, "Original defence.");
        String staleFingerprint = preview(disputeId, List.of()).get("fingerprint").asString();
        saveDefence(disputeId, "Revised defence.");

        HttpResponse<String> response = postJson("/api/disputes/" + disputeId + "/defence/approve",
                approveJson(List.of(), staleFingerprint));

        assertThat(response.statusCode()).isEqualTo(409);
        assertThat(approvalCount(disputeId)).isZero();
    }

    @Test
    void unrelatedDisputeTypeIsNotHeldToTheDeliveryRule() throws Exception {
        seedDr03TillOrder();
        seedApprovedCardPayment("dr03-card-040", CARD_REF, 2_000_000);
        UUID disputeId = createDispute(CARD_REF, "OTHER", "charged twice");
        saveDefence(disputeId, "Only one charge was taken; see the till receipt.");

        JsonNode preview = preview(disputeId, List.of());
        assertThat(preview.get("approvalBlockers")).isEmpty();

        HttpResponse<String> response = postJson("/api/disputes/" + disputeId + "/defence/approve",
                approveJson(List.of(), preview.get("fingerprint").asString()));

        assertThat(response.statusCode()).isEqualTo(201);
        assertThat(approvalCount(disputeId)).isEqualTo(1);
    }

    // ---- Fixtures -----------------------------------------------------------------------

    private UUID seedFullDr03Case() throws Exception {
        seedDr03TillOrder();
        seedApprovedCardPayment("dr03-card-017", CARD_REF, 2_000_000);
        return createServiceNotReceivedDispute(CARD_REF);
    }

    // Till order DR03-017: NGN 30,000 total, paid NGN 20,000 card + NGN 10,000 cash.
    private void seedDr03TillOrder() throws Exception {
        createTillOrder(ORDER_NUMBER, 3_000_000, CARD_REF);
    }

    // Always NGN 20,000 by card; the rest of totalMinor in cash.
    private void createTillOrder(String orderNumber, long totalMinor, String cardReference) throws Exception {
        HttpResponse<String> response = postJson("/api/till-orders",
                tillOrderJson(orderNumber, totalMinor, 2_000_000, totalMinor - 2_000_000, cardReference));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    }

    private void seedApprovedCardPayment(String webhookId, String reference, long amount) throws Exception {
        HttpResponse<String> response = sendSignedPurchase(webhookId, reference, amount, "APPROVED");
        assertThat(response.statusCode()).as(response.body()).isEqualTo(204);
    }

    // The synthetic dispute notice, through the existing intake: card payment reference
    // only - no order number, no attached bill.
    private UUID createServiceNotReceivedDispute(String cardReference) throws Exception {
        return createDispute(cardReference, "SERVICE_NOT_RECEIVED", "meal not received");
    }

    private UUID createDispute(String cardReference, String reasonCode, String customerClaim) throws Exception {
        String json = """
                {"transactionReference": "%s", "amountMinor": 2000000, "currency": "NGN",
                 "description": "Synthetic dispute notice TEST-DISPUTE-017",
                 "providerDisputeReference": "TEST-DISPUTE-017",
                 "customerClaim": "%s", "reasonCode": "%s"}
                """.formatted(cardReference, customerClaim, reasonCode);
        HttpResponse<String> response = postJson("/api/disputes", json);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        JsonNode body = mapper.readTree(response.body());
        assertThat(body.get("reasonCode").asString()).isEqualTo(reasonCode);
        return UUID.fromString(body.get("id").asString());
    }

    private String tillOrderJson(String orderNumber, long totalMinor, long cardAmountMinor, long cashAmountMinor,
            String cardReference) {
        return """
                {"orderNumber": "%s", "totalMinor": %d, "cardAmountMinor": %d, "cashAmountMinor": %d,
                 "currency": "NGN", "cardTransactionReference": %s, "closedAt": "%s"}
                """.formatted(orderNumber, totalMinor, cardAmountMinor, cashAmountMinor,
                cardReference == null ? "null" : "\"" + cardReference + "\"", Instant.now());
    }

    private HttpResponse<String> sendSignedPurchase(String webhookId, String reference, long amount, String status)
            throws Exception {
        String body = """
                {"eventId":"%s","eventType":"V1_POS_PURCHASE_TRANSACTION",
                 "data":{"businessId":%d,"amount":%d,"transactionReference":"%s",
                         "merchantReference":null,"transactionStatus":"%s","responseCode":"00"}}
                """.formatted(webhookId, BUSINESS_ID, amount, reference, status);
        String timestamp = Long.toString(System.currentTimeMillis());
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        mac.update((webhookId + "__" + timestamp + "__").getBytes(StandardCharsets.UTF_8));
        String signature = Base64.getEncoder().encodeToString(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
        HttpRequest request = HttpRequest.newBuilder(uri("/api/webhooks/moniepoint"))
                .header("Content-Type", "application/json")
                .header("moniepoint-webhook-id", webhookId)
                .header("moniepoint-webhook-timestamp", timestamp)
                .header("moniepoint-webhook-signature", signature)
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        return send(request);
    }

    // Other-business rows can't come through our own endpoints (both are scoped to the
    // configured business), so they are written directly.
    private void insertPurchaseEventDirectly(String webhookId, long businessId, String reference, long amount,
            String status) {
        jdbc.update("""
                INSERT INTO moniepoint_purchase_events
                    (id, webhook_id, provider_event_id, business_id, transaction_reference,
                     merchant_reference, amount_raw, transaction_status, response_code,
                     raw_payload, payload_sha256, received_at)
                VALUES (?, ?, ?, ?, ?, NULL, ?, ?, '00', '{}', 'sha', ?)
                """, UUID.randomUUID(), webhookId, webhookId, businessId, reference, amount, status,
                Timestamp.from(Instant.now()));
    }

    private void insertTillOrderDirectly(long businessId, String orderNumber, long totalMinor, String cardReference) {
        jdbc.update("""
                INSERT INTO till_orders (id, business_id, order_number, total_minor, card_amount_minor,
                                         cash_amount_minor, currency, card_transaction_reference, closed_at,
                                         created_at)
                VALUES (?, ?, ?, ?, 2000000, ?, 'NGN', ?, ?, ?)
                """, UUID.randomUUID(), businessId, orderNumber, totalMinor, totalMinor - 2_000_000, cardReference,
                Timestamp.from(Instant.now()), Timestamp.from(Instant.now()));
    }

    private void saveDefence(UUID disputeId, String defenceText) throws Exception {
        HttpResponse<String> response = putJson("/api/disputes/" + disputeId + "/defence",
                "{\"defenceText\": \"" + defenceText + "\"}");
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    }

    private void saveObservation(UUID disputeId, UUID evidenceId, String text, String reference,
            Boolean showsServiceDelivered) throws Exception {
        String json = """
                {"observationText": "%s", "documentedTransactionReference": "%s", "showsServiceDelivered": %s}
                """.formatted(text, reference, showsServiceDelivered);
        HttpResponse<String> response = putJson(
                "/api/disputes/" + disputeId + "/evidence/" + evidenceId + "/observation", json);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    }

    private UUID uploadEvidence(UUID disputeId, String fileName, String content) throws Exception {
        String boundary = "dr03-boundary-" + UUID.randomUUID();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"" + fileName
                + "\"\r\nContent-Type: text/plain\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(content.getBytes(StandardCharsets.UTF_8));
        out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        HttpRequest request = HttpRequest.newBuilder(uri("/api/disputes/" + disputeId + "/evidence"))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(out.toByteArray()))
                .build();
        HttpResponse<String> response = send(request);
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
