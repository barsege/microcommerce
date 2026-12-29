export function formatCurrency(value) {
  const numberValue = Number(value || 0);
  return new Intl.NumberFormat("tr-TR", {
    style: "currency",
    currency: "TRY"
  }).format(numberValue);
}
