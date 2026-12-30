const demoImagePositions = {
  kupa: "0% 0%",
  canta: "100% 0%",
  defter: "0% 100%",
  mum: "100% 100%"
};

export default function ProductImage({ product, className, eager = false }) {
  const demoFile = "/images/demo-products.jpg#";
  const demoPosition = product.imageUrl?.startsWith(demoFile)
    ? demoImagePositions[product.imageUrl.slice(demoFile.length)]
    : null;

  if (demoPosition) {
    return (
      <span
        className={`${className} demo-product-image`}
        style={{ backgroundPosition: demoPosition }}
        role="img"
        aria-label={product.name}
      />
    );
  }

  return (
    <span className={className}>
      {product.imageUrl
        ? <img src={product.imageUrl} alt={product.name} loading={eager ? "eager" : "lazy"} />
        : <span>{product.category || "Ürün"}</span>}
    </span>
  );
}
