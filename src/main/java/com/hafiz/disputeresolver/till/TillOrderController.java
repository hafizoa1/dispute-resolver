package com.hafiz.disputeresolver.till;

import java.net.URI;

import com.hafiz.disputeresolver.dto.CreateTillOrderRequest;
import com.hafiz.disputeresolver.dto.TillOrderResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// Local synthetic seed for till records (DR-03) - not a POS integration. Only exists
// under the "demo" profile; the till receipt lookup itself (TillOrderService) is always on.
@Profile("demo")
@RestController
@RequestMapping("/api/till-orders")
@RequiredArgsConstructor
public class TillOrderController {

    private final TillOrderService tillOrderService;

    @PostMapping
    public ResponseEntity<TillOrderResponse> create(@Valid @RequestBody CreateTillOrderRequest request) {
        TillOrderResponse order = tillOrderService.create(request);
        return ResponseEntity.created(URI.create("/api/till-orders/" + order.id())).body(order);
    }
}
