import { Link } from "react-router-dom";
import { formatCurrency } from "../utils/formatters.js";
import ProductImage from "./ProductImage.jsx";

function ProductCard({ product }) {
  const detailUrl = `/products/${product.id}`;
  const available = (product.availableStock ?? product.stock) > 0;

  return (
    <article className="product-card">
      <ProductImage product={product} className="product-image" />
      <div className="product-card-body">
        <p className="eyebrow">{product.category || "Genel"}</p>
        <h3><Link to={detailUrl} className="product-card-link">{product.name}</Link></h3>
        {product.description && <p className="muted line-clamp">{product.description}</p>}
        <div className="card-footer">
          <strong>{formatCurrency(product.price)}</strong>
          <span className={available ? "stock-label" : "stock-label sold-out"}>
            {available ? "Stokta" : "Tükendi"}
          </span>
        </div>
      </div>
    </article>
  );
}

export default ProductCard;
