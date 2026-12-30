import { apiClient } from "./apiClient.js";

export function createOrderFromCart(cart, quote, delivery) {
  return apiClient("/api/orders", {
    method: "POST",
    body: JSON.stringify({
      delivery,
      items: (quote ?? cart).items.map((item) => ({
        cartItemId: cart.items.find(line => line.productId === item.productId)?.id,
        productId: item.productId,
        productName: item.productName,
        unitPrice: item.unitPrice,
        quantity: item.quantity
      }))
    })
  });
}

export function getOrdersByUser(signal) {
  return apiClient("/api/orders", { signal });
}

export function getOrder(orderId) {
  return apiClient(`/api/orders/${orderId}`);
}
