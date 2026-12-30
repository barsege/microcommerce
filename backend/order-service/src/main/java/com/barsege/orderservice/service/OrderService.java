package com.barsege.orderservice.service;

import com.barsege.orderservice.dto.request.CreateOrderItemRequest;
import com.barsege.orderservice.dto.request.CreateOrderRequest;
import com.barsege.orderservice.dto.response.OrderResponse;
import com.barsege.orderservice.entity.Order;
import com.barsege.orderservice.entity.DeliveryAddress;
import com.barsege.orderservice.entity.OrderItem;
import com.barsege.orderservice.event.OrderCreatedEvent;
import com.barsege.orderservice.event.OrderCreatedItemEvent;
import com.barsege.orderservice.mapper.OrderMapper;
import com.barsege.orderservice.exception.PriceChangedException;
import java.util.stream.Collectors;
import com.barsege.orderservice.messaging.OrderEventPublisher;
import com.barsege.orderservice.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Currency;
import java.util.List;

@Service
@RequiredArgsConstructor
public class OrderService {

    private final OrderRepository orderRepository;
    private final OrderEventPublisher orderEventPublisher;
    private final ProductCatalog catalog;

    @Transactional
    public OrderResponse createOrder(CreateOrderRequest request) {
        return createOrder(request.userId(), request);
    }

    public OrderResponse createOrder(String userId, CreateOrderRequest request) {
        Order order = Order.builder()
                .userId(userId)
                .delivery(request.delivery())
                .build();

        var ids = request.items().stream().map(CreateOrderItemRequest::productId).collect(Collectors.toSet());
        var prices = catalog.prices(ids);
        List<OrderItem> orderItems = request.items().stream()
                .map(item -> createOrderItem(item, order, prices.get(item.productId())))
                .toList();

        BigDecimal totalAmount = orderItems.stream()
                .map(OrderItem::getTotalPrice)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // The submitted price is only the customer's last confirmed quote.
        if (request.items().stream().anyMatch(item ->
                prices.get(item.productId()).price().compareTo(item.unitPrice()) != 0)) {
            throw new PriceChangedException(totalAmount, orderItems.stream().map(OrderMapper::toItemResponse).toList());
        }

        order.setItems(orderItems);
        order.setTotalAmount(totalAmount);
        order.setCurrency(Currency.getInstance("TRY"));

        Order savedOrder = orderRepository.save(order);
        
        OrderCreatedEvent event = new OrderCreatedEvent(
                savedOrder.getId(),
                savedOrder.getUserId(),
                savedOrder.getCurrency().getCurrencyCode(),
                savedOrder.getTotalAmount(),
                savedOrder.getItems()
                        .stream()
                        .map(item -> new OrderCreatedItemEvent(
                                item.getProductId(),
                                item.getProductName(),
                                item.getUnitPrice(),
                                item.getQuantity(),
                                item.getCartItemId()
                        ))
                        .toList()
        );

        orderEventPublisher.publishOrderCreated(event);

        return OrderMapper.toResponse(savedOrder);
    }

    public DeliveryAddress getDelivery(Long orderId, String userId) {
        return orderRepository.findById(orderId)
                .filter(order -> userId.equals(order.getUserId()))
                .map(Order::getDelivery)
                .orElseThrow(() -> new IllegalArgumentException("Delivery not found"));
    }

    public OrderResponse getOrderById(Long orderId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new IllegalArgumentException("Order not found: " + orderId));

        return OrderMapper.toResponse(order);
    }

    public OrderResponse getOrderById(Long orderId, String userId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new IllegalArgumentException("Order not found: " + orderId));

        if (!order.getUserId().equals(userId)) {
            throw new IllegalArgumentException("Order not found: " + orderId);
        }

        return OrderMapper.toResponse(order);
    }

    public List<OrderResponse> getOrdersByUserId(String userId) {
        return orderRepository.findByUserId(userId)
                .stream()
                .map(OrderMapper::toResponse)
                .toList();
    }

    private OrderItem createOrderItem(CreateOrderItemRequest itemRequest, Order order, ProductCatalog.ProductPrice product) {
        if (product == null) {
            throw new IllegalArgumentException("Ürün satışta değil. Sepetten çıkarın. Ürün no " + itemRequest.productId());
        }
        BigDecimal totalPrice = product.price()
                .multiply(BigDecimal.valueOf(itemRequest.quantity()));

        return OrderItem.builder()
                .productId(itemRequest.productId())
                .cartItemId(itemRequest.cartItemId())
                .productName(product.name())
                .unitPrice(product.price())
                .quantity(itemRequest.quantity())
                .totalPrice(totalPrice)
                .order(order)
                .build();
    }
}
