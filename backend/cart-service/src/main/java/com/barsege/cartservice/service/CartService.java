package com.barsege.cartservice.service;

import com.barsege.cartservice.dto.request.AddCartItemRequest;
import com.barsege.cartservice.dto.response.CartResponse;
import com.barsege.cartservice.entity.Cart;
import com.barsege.cartservice.entity.CartItem;
import com.barsege.cartservice.mapper.CartMapper;
import com.barsege.cartservice.repository.CartRepository;
import com.barsege.cartservice.repository.AppliedPaymentRepository;
import com.barsege.cartservice.event.PaymentCompletedEvent;
import com.barsege.cartservice.config.CartMessagingConfig;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
@RequiredArgsConstructor
public class CartService {

    private final CartRepository cartRepository;
    private final AppliedPaymentRepository appliedPayments;

    @RabbitListener(queues = CartMessagingConfig.PAID_QUEUE)
    @Transactional
    public void applyPayment(PaymentCompletedEvent event) {
        // The receipt and cart changes commit together, including on concurrent redelivery.
        if (appliedPayments.markApplied(event.orderId(), event.userId()) == 0) {
            return;
        }
        cartRepository.findForUpdateByUserId(event.userId()).ifPresent(cart -> {
            for (var paid : event.items()) {
                if (paid.quantity() <= 0) {
                    throw new IllegalArgumentException("Invalid paid quantity");
                }
                var line = cart.getItems().stream()
                        .filter(item -> item.getProductId().equals(paid.productId()))
                        .filter(item -> paid.cartItemId() == null || paid.cartItemId().equals(item.getId()))
                        .findFirst();
                if (line.isEmpty()) continue;
                CartItem item = line.get();
                int remaining = item.getQuantity() - paid.quantity();
                if (remaining > 0) {
                    item.updateQuantity(remaining);
                } else {
                    cart.getItems().remove(item);
                }
            }
        });
    }

    @Transactional(readOnly = true)
    public boolean isPaymentApplied(String userId, Long orderId) {
        return appliedPayments.existsByOrderIdAndUserId(orderId, userId);
    }

    @Transactional
    public CartResponse addItem(String userId, AddCartItemRequest request) {
        Cart cart = cartRepository.findForUpdateByUserId(userId)
                .orElseGet(() -> Cart.builder()
                        .userId(userId)
                        .build());

        CartItem existingItem = cart.getItems()
                .stream()
                .filter(item -> item.getProductId().equals(request.productId()))
                .findFirst()
                .orElse(null);

        if (existingItem != null) {
            existingItem.updateQuantity(existingItem.getQuantity() + request.quantity());
        } else {
            CartItem newItem = CartItem.builder()
                    .productId(request.productId())
                    .productName(request.productName())
                    .unitPrice(request.unitPrice())
                    .quantity(request.quantity())
                    .totalPrice(request.unitPrice().multiply(BigDecimal.valueOf(request.quantity())))
                    .cart(cart)
                    .build();

            cart.getItems().add(newItem);
        }

        Cart savedCart = cartRepository.save(cart);
        return CartMapper.toResponse(savedCart);
    }

    public CartResponse getCart(String userId) {
        return cartRepository.findByUserId(userId)
                .map(CartMapper::toResponse)
                .orElseGet(() -> new CartResponse(null, userId, List.of(), BigDecimal.ZERO));
    }

    @Transactional
    public CartResponse updateItemQuantity(String userId, Long productId, Integer quantity) {
        Cart cart = cartRepository.findForUpdateByUserId(userId)
                .orElseThrow(() -> new IllegalArgumentException("Cart not found for user: " + userId));

        CartItem item = cart.getItems()
                .stream()
                .filter(cartItem -> cartItem.getProductId().equals(productId))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Cart item not found for product: " + productId));

        item.updateQuantity(quantity);
        Cart savedCart = cartRepository.save(cart);
        return CartMapper.toResponse(savedCart);
    }

    @Transactional
    public CartResponse removeItem(String userId, Long productId) {
        Cart cart = cartRepository.findForUpdateByUserId(userId)
                .orElseThrow(() -> new IllegalArgumentException("Cart not found for user: " + userId));

        cart.getItems().removeIf(item -> item.getProductId().equals(productId));

        Cart savedCart = cartRepository.save(cart);
        return CartMapper.toResponse(savedCart);
    }

    @Transactional
    public void clearCart(String userId) {
        Cart cart = cartRepository.findForUpdateByUserId(userId)
                .orElseThrow(() -> new IllegalArgumentException("Cart not found for user: " + userId));

        cart.getItems().clear();
        cartRepository.save(cart);
    }
}
