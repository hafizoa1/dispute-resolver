package com.hafiz.disputeresolver.demo;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.LocalDate;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.hafiz.disputeresolver.dto.Rrn;
import com.hafiz.disputeresolver.moniepoint.MoniepointWebhookService;
import com.hafiz.disputeresolver.moniepoint.WebhookException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

// Demo-only: records a synthetic card payment by signing it here, server-side, and
// passing it through the real webhook path (same verification, same storage). The
// secret never leaves the server, so the simulator UI doesn't need it.
@Profile("demo")
@RestController
public class DemoCardPaymentController {

    // merchantReference = the card payment attempt (PAY-...); rrn/transactionDate are the
    // synthetic fields an RRN-based dispute notice is matched on (DR-03B).
    public record Request(@NotBlank String transactionReference, @NotNull @Positive Long amount,
            String transactionStatus, String merchantReference,
            @Pattern(regexp = Rrn.PATTERN, message = Rrn.MESSAGE) String rrn, LocalDate transactionDate) {
    }

    private static final String DEFAULT_STATUS = "APPROVED";

    public record Response(String webhookId) {
    }

    private final MoniepointWebhookService webhookService;
    private final JsonMapper jsonMapper;
    private final String secret;
    private final String businessId;

    public DemoCardPaymentController(MoniepointWebhookService webhookService, JsonMapper jsonMapper,
            @Value("${app.moniepoint.webhook-secret:}") String secret,
            @Value("${app.moniepoint.business-id:}") String businessId) {
        this.webhookService = webhookService;
        this.jsonMapper = jsonMapper;
        this.secret = secret;
        this.businessId = businessId;
    }

    @PostMapping("/api/demo/card-payments")
    @ResponseStatus(HttpStatus.CREATED)
    public Response create(@Valid @RequestBody Request request) throws GeneralSecurityException {
        if (secret.isBlank() || businessId.isBlank()) {
            throw new WebhookException(HttpStatus.SERVICE_UNAVAILABLE, "Moniepoint demo settings are not configured");
        }
        String webhookId = "demo-" + UUID.randomUUID();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("businessId", Long.parseLong(businessId));
        data.put("amount", request.amount());
        data.put("transactionReference", request.transactionReference());
        data.put("merchantReference", request.merchantReference());
        data.put("transactionStatus", Objects.requireNonNullElse(request.transactionStatus(), DEFAULT_STATUS));
        data.put("responseCode", "00");
        data.put("rrn", request.rrn());
        data.put("transactionDate", Objects.toString(request.transactionDate(), null));
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventId", webhookId);
        payload.put("eventType", "V1_POS_PURCHASE_TRANSACTION");
        payload.put("data", data);
        byte[] body = jsonMapper.writeValueAsBytes(payload);

        String timestamp = Long.toString(System.currentTimeMillis());
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        mac.update((webhookId + "__" + timestamp + "__").getBytes(StandardCharsets.UTF_8));
        String signature = Base64.getEncoder().encodeToString(mac.doFinal(body));

        webhookService.receive(webhookId, timestamp, signature, body);
        return new Response(webhookId);
    }
}
