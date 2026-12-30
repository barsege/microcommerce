import { apiClient } from "./apiClient.js";

export function getProducts(page = 0, size = 10, sort) {
  const query = new URLSearchParams({ page, size });
  if (sort) query.set("sort", sort);
  return apiClient(`/api/products?${query}`, { skipAuth: true });
}

export function getProductById(id) {
  return apiClient(`/api/products/${id}`, { skipAuth: true });
}

export function createProduct(product) {
  return apiClient("/api/products", { method: "POST", body: JSON.stringify(product) });
}

export function updateProduct(id, changes) {
  return apiClient(`/api/products/${id}`, { method: "PATCH", body: JSON.stringify(changes) });
}
