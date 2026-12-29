package com.barsege.paymentservice.provider;

import com.barsege.paymentservice.entity.Payment;
import com.iyzipay.Options;
import com.iyzipay.model.Address;
import com.iyzipay.model.BasketItem;
import com.iyzipay.model.Buyer;
import com.iyzipay.model.CheckoutForm;
import com.iyzipay.model.CheckoutFormInitialize;
import com.iyzipay.request.CreateCheckoutFormInitializeRequest;
import com.iyzipay.request.RetrieveCheckoutFormRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.net.URI;
import java.util.List;

@Component
public class IyzicoPaymentProvider {
    private final Options options = new Options();
    private final String callback;
    private final boolean sandbox;

    public record Delivery(String firstName, String lastName, String email, String phone,
                           String city, String district, String postalCode, String street) {}
    public record Line(Long productId, String productName, BigDecimal totalPrice) {}
    public record Session(String token, String url, long seconds) {}
    public enum Outcome { PAID, DECLINED, UNCONFIRMED }
    public record Result(Outcome outcome, String transactionId) {}

    public IyzicoPaymentProvider(@Value("${iyzico.api-key}") String key,
                                 @Value("${iyzico.secret-key}") String secret,
                                 @Value("${iyzico.base-url}") String base,
                                 @Value("${iyzico.callback-url}") String callback) {
        options.setApiKey(key);
        options.setSecretKey(secret);
        options.setBaseUrl(base);
        this.callback = callback;
        sandbox = base.equals("https://sandbox-api.iyzipay.com");
    }

    public boolean sandbox() { return sandbox; }

    public boolean configured() {
        try {
            URI uri = URI.create(callback);
            return !options.getApiKey().isBlank() && !options.getSecretKey().isBlank()
                    && (sandbox || options.getBaseUrl().equals("https://api.iyzipay.com"))
                    && "https".equals(uri.getScheme()) && uri.getHost() != null
                    && uri.getUserInfo() == null && uri.getQuery() == null && uri.getFragment() == null
                    && uri.getPath().endsWith("/iyzico/callback");
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    public Session initialize(Payment payment, Delivery delivery, List<Line> lines, String identity, String ip) {
        if (!configured()) throw new IllegalStateException("Checkout configuration missing");
        String order = payment.getOrderId().toString();
        var request = new CreateCheckoutFormInitializeRequest();
        request.setLocale("tr");
        request.setConversationId(order);
        request.setBasketId(order);
        request.setPrice(payment.getAmount());
        request.setPaidPrice(payment.getAmount());
        request.setCurrency(payment.getCurrency().getCurrencyCode());
        request.setPaymentGroup("PRODUCT");
        request.setEnabledInstallments(List.of(1));
        request.setCallbackUrl(callback);

        String street = delivery.street() + ", " + delivery.district();
        var buyer = new Buyer();
        buyer.setId(payment.getUserId());
        buyer.setName(delivery.firstName());
        buyer.setSurname(delivery.lastName());
        buyer.setEmail(delivery.email());
        buyer.setGsmNumber("+90" + delivery.phone());
        buyer.setIdentityNumber(identity);
        buyer.setIp(ip);
        buyer.setRegistrationAddress(street);
        buyer.setCity(delivery.city());
        buyer.setCountry("Turkey");
        buyer.setZipCode(delivery.postalCode());
        request.setBuyer(buyer);

        var address = new Address();
        address.setContactName(delivery.firstName() + " " + delivery.lastName());
        address.setAddress(street);
        address.setCity(delivery.city());
        address.setCountry("Turkey");
        address.setZipCode(delivery.postalCode());
        request.setShippingAddress(address);
        request.setBillingAddress(address);
        request.setBasketItems(lines.stream().map(line -> {
            var item = new BasketItem();
            item.setId(line.productId().toString());
            item.setName(line.productName());
            item.setCategory1("Genel");
            item.setItemType("PHYSICAL");
            item.setPrice(line.totalPrice());
            return item;
        }).toList());

        var response = CheckoutFormInitialize.create(request, options);
        if (!"success".equals(response.getStatus()) || !order.equals(response.getConversationId())
                || response.getToken() == null || response.getToken().isBlank()
                || !response.verifySignature(options.getSecretKey())) {
            throw new IllegalStateException("Checkout could not be initialized");
        }
        URI page = URI.create(response.getPaymentPageUrl());
        String host = sandbox ? "sandbox-cpp.iyzipay.com" : "cpp.iyzipay.com";
        if (!"https".equals(page.getScheme()) || !host.equals(page.getHost()) || page.getUserInfo() != null) {
            throw new IllegalStateException("Unexpected checkout address");
        }
        Long ttl = response.getTokenExpireTime();
        return new Session(response.getToken(), page.toString(), ttl != null && ttl > 0 ? ttl : 1800);
    }

    public Result retrieve(Payment payment) {
        var request = new RetrieveCheckoutFormRequest();
        String order = payment.getOrderId().toString();
        request.setLocale("tr");
        request.setConversationId(order);
        request.setToken(payment.getCheckoutToken());
        var response = CheckoutForm.retrieve(request, options);
        var unknown = new Result(Outcome.UNCONFIRMED, null);
        if (!payment.getCheckoutToken().equals(response.getToken())
                || !order.equals(response.getConversationId()) || !order.equals(response.getBasketId())
                || !payment.getCurrency().getCurrencyCode().equals(response.getCurrency())
                || response.getPrice() == null || payment.getAmount().compareTo(response.getPrice()) != 0
                || !response.verifySignature(options.getSecretKey())) return unknown;
        if ("FAILURE".equals(response.getPaymentStatus())) return new Result(Outcome.DECLINED, null);
        if ("success".equals(response.getStatus()) && "SUCCESS".equals(response.getPaymentStatus())
                && Integer.valueOf(1).equals(response.getFraudStatus())
                && response.getPaymentId() != null && !response.getPaymentId().isBlank()
                && response.getPaidPrice() != null && payment.getAmount().compareTo(response.getPaidPrice()) == 0) {
            return new Result(Outcome.PAID, response.getPaymentId());
        }
        return unknown;
    }
}
