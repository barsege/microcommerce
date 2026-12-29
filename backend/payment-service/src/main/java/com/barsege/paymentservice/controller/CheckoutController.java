package com.barsege.paymentservice.controller;

import com.barsege.paymentservice.provider.IyzicoPaymentProvider;
import com.barsege.paymentservice.repository.PaymentRepository;
import com.barsege.paymentservice.service.CheckoutService;
import com.barsege.paymentservice.service.PaymentNotification;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.net.URI;

@RestController
@RequiredArgsConstructor
@Slf4j
public class CheckoutController {
    private final CheckoutService checkout;
    private final PaymentNotification notifications;
    private final PaymentRepository payments;
    private final IyzicoPaymentProvider provider;

    @Value("${payment.return-url}") private URI returnUrl;
    @Value("${payment.provider}") private String mode;

    public record Configuration(boolean enabled, boolean sandbox, boolean mock) {}
    public record Start(String identityNumber) {}

    @GetMapping("/api/payments/config")
    public Configuration config() {
        boolean mock = "mock".equals(mode);
        return new Configuration(mock || ("iyzico".equals(mode) && provider.configured()), provider.sandbox(), mock);
    }

    @PostMapping("/api/payments/{id}/checkout")
    public CheckoutService.Page start(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt,
                                      @RequestBody Start body, HttpServletRequest request) {
        var page = checkout.start(id, jwt, body.identityNumber(), request.getRemoteAddr());
        if ("FAILED".equals(page.state())) notifications.sendPending(id);
        return page;
    }

    @PostMapping("/iyzico/callback")
    public ResponseEntity<Void> callback(@RequestParam String token) {
        Long orderId = checkout.callback(token);
        notifications.sendPending(orderId);
        return ResponseEntity.status(HttpStatus.SEE_OTHER).location(returnUrl).build();
    }

    @Scheduled(fixedDelay = 60000)
    public void reconcile() {
        for (Long id : payments.findOutstandingOrders()) {
            try {
                checkout.checkExpired(id);
                notifications.sendPending(id);
            } catch (RuntimeException ex) {
                log.warn("Checkout reconciliation deferred for order {}", id);
            }
        }
    }
}
