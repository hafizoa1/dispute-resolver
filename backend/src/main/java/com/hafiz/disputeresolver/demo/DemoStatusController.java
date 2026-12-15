package com.hafiz.disputeresolver.demo;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

// Lets the simulator UI ask "is demo mode on?". Only exists under the "demo" profile,
// so outside it this path is a 404 and the simulator stays disabled.
@Profile("demo")
@RestController
public class DemoStatusController {

    public record Status(boolean demoMode, String businessId) {
    }

    private final String businessId;

    public DemoStatusController(@Value("${app.moniepoint.business-id:}") String businessId) {
        this.businessId = businessId;
    }

    @GetMapping("/api/demo/status")
    public Status status() {
        return new Status(true, businessId);
    }
}
