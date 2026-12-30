package com.barsege.paymentservice.provider;

import com.barsege.paymentservice.entity.Payment;
import com.iyzipay.model.CheckoutForm;
import com.iyzipay.model.CheckoutFormInitialize;
import com.iyzipay.request.CreateCheckoutFormInitializeRequest;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Currency;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;

class IyzicoPaymentProviderTest {
    private final IyzicoPaymentProvider provider = new IyzicoPaymentProvider(
            "key", "secret", "https://sandbox-api.iyzipay.com", "https://example.invalid/iyzico/callback");
    private final Payment payment = Payment.builder().orderId(42L).userId("tester")
            .amount(BigDecimal.TEN).currency(Currency.getInstance("TRY")).checkoutToken("test").build();

    @Test
    void initializesHostedCheckoutWithOrderAddressAndVerifiedPrice() {
        try (var sdk = mockStatic(CheckoutFormInitialize.class)) {
            sdk.when(() -> CheckoutFormInitialize.create(any(), any())).thenAnswer(call -> {
                CreateCheckoutFormInitializeRequest req = call.getArgument(0);
                assertThat(req.getPrice()).isEqualByComparingTo("10");
                assertThat(req.getShippingAddress().getAddress()).contains("Çankaya");
                assertThat(req.getBuyer().getGsmNumber()).isEqualTo("+905000000000");
                var form = new CheckoutFormInitialize();
                form.setStatus("success");
                form.setToken("test");
                form.setConversationId("42");
                form.setSignature(form.generateSignature("secret", List.of("42", "test")));
                form.setPaymentPageUrl("https://sandbox-cpp.iyzipay.com?token=test");
                return form;
            });
            var address = new IyzicoPaymentProvider.Delivery("Ada", "Test", "ada@example.org", "5000000000",
                    "Ankara", "Çankaya", "06000", "Test Sokak No 1");
            var result = provider.initialize(payment, address,
                    List.of(new IyzicoPaymentProvider.Line(1L, "Kitap", BigDecimal.TEN)), "11111111111", "127.0.0.1");
            assertThat(result.token()).isEqualTo("test");
        }
    }

    @Test
    void requiresMatchingSignedPaymentBeforeMarkingPaid() {
        try (var sdk = mockStatic(CheckoutForm.class)) {
            var form = new CheckoutForm();
            form.setStatus("success");
            form.setPaymentStatus("SUCCESS");
            form.setPaymentId("txn");
            form.setBasketId("42");
            form.setToken("test");
            form.setConversationId("42");
            form.setCurrency("TRY");
            form.setPrice(BigDecimal.TEN);
            form.setPaidPrice(BigDecimal.TEN);
            form.setFraudStatus(1);
            sdk.when(() -> CheckoutForm.retrieve(any(), any())).thenReturn(form);
            form.setSignature(form.generateSignature("secret", List.of("SUCCESS", "txn", "TRY", "42", "42", 10, 10, "test")));
            assertThat(provider.retrieve(payment).outcome()).isEqualTo(IyzicoPaymentProvider.Outcome.PAID);
            payment.setAmount(BigDecimal.ONE);
            assertThat(provider.retrieve(payment).outcome()).isEqualTo(IyzicoPaymentProvider.Outcome.UNCONFIRMED);
            payment.setAmount(BigDecimal.TEN);
            form.setSignature("invalid");
            assertThat(provider.retrieve(payment).outcome()).isEqualTo(IyzicoPaymentProvider.Outcome.UNCONFIRMED);
        }
    }
}
