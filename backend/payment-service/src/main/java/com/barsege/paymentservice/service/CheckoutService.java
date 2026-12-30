package com.barsege.paymentservice.service;

import com.barsege.paymentservice.entity.Payment;
import com.barsege.paymentservice.entity.PaymentStatus;
import com.barsege.paymentservice.provider.IyzicoPaymentProvider;
import com.barsege.paymentservice.provider.IyzicoPaymentProvider.*;
import com.barsege.paymentservice.repository.PaymentRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;

@Service
@Slf4j
public class CheckoutService {
    private final PaymentRepository payments;
    private final IyzicoPaymentProvider iyzico;
    private final RestClient orders;

    public record OrderLines(List<Line> items) {}
    public record Page(String state, String url) {}

    public CheckoutService(PaymentRepository payments, IyzicoPaymentProvider iyzico,
                           RestClient.Builder builder, @Value("${payment.order-url}") String orderUrl) {
        this.payments = payments;
        this.iyzico = iyzico;
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(5000);
        orders = builder.baseUrl(orderUrl).requestFactory(factory).build();
    }

    @Transactional
    public Page start(Long id, Jwt jwt, String identity, String ip) {
        var payment = payments.findForUpdateByOrderId(id).orElse(null);
        if (payment == null) return new Page("WAITING", null);
        if (!payment.getUserId().equals(jwt.getSubject())) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if (payment.getStatus() != PaymentStatus.PENDING || payment.getCheckoutExpiresAt() == null) {
            return new Page(payment.getStatus().name(), null);
        }
        if (payment.getCheckoutExpiresAt().isBefore(LocalDateTime.now())) return new Page("EXPIRED", null);
        if (payment.getCheckoutUrl() != null) return new Page("READY", payment.getCheckoutUrl());
        if (!iyzico.configured()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        if (identity == null || !identity.matches("[0-9]{11}")) return new Page("IDENTITY_REQUIRED", null);

        var delivery = orders.get().uri("/api/orders/{id}/delivery", id)
                .headers(h -> h.setBearerAuth(jwt.getTokenValue())).retrieve().body(Delivery.class);
        var lines = orders.get().uri("/api/orders/{id}", id)
                .headers(h -> h.setBearerAuth(jwt.getTokenValue())).retrieve().body(OrderLines.class);
        try {
            var session = iyzico.initialize(payment, delivery, lines.items(), identity, ip);
            payment.setCheckoutToken(session.token());
            payment.setCheckoutUrl(session.url());
            payment.setCheckoutExpiresAt(LocalDateTime.now().plusSeconds(session.seconds()));
            return new Page("READY", session.url());
        } catch (RuntimeException ex) {
            // No page has been handed to the customer, so there is no charge to verify.
            log.warn("Could not open checkout for order {} ({})", id, ex.getClass().getSimpleName());
            finish(payment, false, null, "Ödeme sayfası açılamadı.");
            return new Page("FAILED", null);
        }
    }

    @Transactional
    public Long callback(String token) {
        var payment = payments.findForUpdateByCheckoutToken(token)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (payment.getStatus() == PaymentStatus.PENDING || payment.getStatus() == PaymentStatus.UNKNOWN) {
            reconcile(payment);
        }
        return payment.getOrderId();
    }

    @Transactional
    public void checkExpired(Long orderId) {
        var payment = payments.findForUpdateByOrderId(orderId).orElseThrow();
        if (payment.getCheckoutExpiresAt() == null || payment.getCheckoutExpiresAt().isAfter(LocalDateTime.now())) return;
        if (payment.getCheckoutToken() == null) {
            finish(payment, false, null, "Ödeme başlatma süresi doldu.");
        } else {
            reconcile(payment);
        }
    }

    private void reconcile(Payment payment) {
        Result result;
        try {
            result = iyzico.retrieve(payment);
        } catch (RuntimeException ex) {
            log.warn("Checkout verification unavailable for order {}", payment.getOrderId());
            result = new Result(Outcome.UNCONFIRMED, null);
        }
        switch (result.outcome()) {
            case PAID -> finish(payment, true, result.transactionId(), null);
            case DECLINED -> finish(payment, false, null, "Ödeme reddedildi.");
            case UNCONFIRMED -> {
                payment.setStatus(PaymentStatus.UNKNOWN);
                payment.setCheckoutUrl(null);
                payment.setCheckoutExpiresAt(payment.getCreatedAt().isAfter(LocalDateTime.now().minusHours(2))
                        ? LocalDateTime.now().plusMinutes(5) : null);
            }
        }
    }

    private void finish(Payment payment, boolean paid, String transaction, String reason) {
        payment.setStatus(paid ? PaymentStatus.SUCCESS : PaymentStatus.FAILED);
        payment.setProviderTransactionId(transaction);
        payment.setFailureReason(reason);
        payment.setCompletedAt(LocalDateTime.now());
        payment.setCheckoutExpiresAt(null);
        payment.setCheckoutUrl(null);
        payment.setNotificationPending(true);
    }
}
