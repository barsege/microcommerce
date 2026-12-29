package com.barsege.paymentservice.provider;

import com.barsege.paymentservice.dto.PaymentRequest;
import com.iyzipay.model.Payment;
import com.iyzipay.request.RetrievePaymentRequest;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;

class IyzicoPaymentProviderTest {
    private final IyzicoPaymentProvider provider = new IyzicoPaymentProvider(
            "key", "secret", "https://example.invalid", "test", "test", "01", "2030", "000");
    private final PaymentRequest request = new PaymentRequest(42L, "user", BigDecimal.TEN,
            "TRY", "IYZICO", null, null, null, null, null);

    @Test
    void shouldLookUpOriginalChargeAfterTimeout() {
        try (var sdk = mockStatic(Payment.class)) {
            sdk.when(() -> Payment.create(any(), any())).thenThrow(new RuntimeException("timeout"));
            sdk.when(() -> Payment.retrieve(any(), any())).thenAnswer(call -> {
                RetrievePaymentRequest lookup = call.getArgument(0);
                assertThat(lookup.getPaymentConversationId()).isEqualTo("42");
                var paid = new Payment();
                paid.setStatus("success");
                paid.setPaymentStatus("SUCCESS");
                paid.setFraudStatus(1);
                paid.setPaymentId("tx-42");
                paid.setBasketId("42");
                paid.setPaidPrice(BigDecimal.TEN);
                paid.setCurrency("TRY");
                return paid;
            });
            assertThat(provider.pay(request).transactionId()).isEqualTo("tx-42");
            sdk.verify(() -> Payment.create(any(), any()));
        }
    }

    @Test
    void inconclusiveLookupMustNotBecomeADeclineOrAnotherCharge() {
        try (var sdk = mockStatic(Payment.class)) {
            sdk.when(() -> Payment.create(any(), any())).thenThrow(new RuntimeException("timeout"));
            sdk.when(() -> Payment.retrieve(any(), any())).thenReturn(new Payment());
            assertThatThrownBy(() -> provider.pay(request)).isInstanceOf(IllegalStateException.class);
            sdk.verify(() -> Payment.create(any(), any()));
            sdk.verify(() -> Payment.retrieve(any(), any()));
        }
    }
}
