import { useEffect, useState } from "react";
import { Link, useParams } from "react-router-dom";
import ErrorState from "../components/ErrorState.jsx";
import LoadingState from "../components/LoadingState.jsx";
import ProductImage from "../components/ProductImage.jsx";
import { addCartItem } from "../api/cartApi.js";
import { getProductById } from "../api/productApi.js";
import { useAuth } from "../context/AuthContext.jsx";
import { formatCurrency } from "../utils/formatters.js";

function ProductDetailPage() {
  const { id } = useParams();
  const { forgotPassword, isAdmin, isAuthenticated, isLoading: authLoading, login } = useAuth();
  const [product, setProduct] = useState(null);
  const [quantity, setQuantity] = useState(1);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const [showLoginPrompt, setShowLoginPrompt] = useState(false);
  const [message, setMessage] = useState("");

  useEffect(() => {
    async function loadProduct() {
      setLoading(true);
      setError("");

      try {
        setProduct(await getProductById(id));
      } catch (err) {
        setError(err.message);
      } finally {
        setLoading(false);
      }
    }

    loadProduct();
  }, [id]);

  async function handleAddToCart() {
    if (!isAuthenticated) {
      setError("Sepete ürün eklemek için giriş yapmalısınız.");
      setShowLoginPrompt(true);
      setMessage("");
      return;
    }

    setSaving(true);
    setError("");
    setShowLoginPrompt(false);
    setMessage("");

    try {
      await addCartItem(product, Number(quantity));
      setMessage("Ürün sepete eklendi.");
    } catch (err) {
      setError(err.message);
    } finally {
      setSaving(false);
    }
  }

  if (loading) {
    return <LoadingState text="Ürün yükleniyor…" />;
  }

  if (!product) {
    return <ErrorState message={error || "Ürün bulunamadı."} />;
  }

  const available = product.availableStock ?? product.stock;
  const validQuantity = Number.isInteger(Number(quantity)) && Number(quantity) >= 1 && Number(quantity) <= available;

  return (
    <section>
      <Link className="text-link" to="/products">← Tüm ürünler</Link>
      <div className="detail-layout">
        <ProductImage product={product} className="detail-image" eager />
        <div className="detail-panel">
          <p className="eyebrow">{product.category || "Genel"}</p>
          <h1>{product.name}</h1>
          {product.description && <p className="muted">{product.description}</p>}
          <div className="detail-meta">
            <strong>{formatCurrency(product.price)}</strong>
            <span>{available > 0 ? `Stokta ${available} adet` : "Tükendi"}</span>
          </div>

          {available > 0 && <div className="inline-form">
            <label htmlFor="quantity">Adet</label>
            <input
              id="quantity"
              min="1"
              max={available}
              type="number"
              value={quantity}
              onChange={(event) => setQuantity(event.target.value)}
            />
            <button className="primary-button" type="button" onClick={handleAddToCart} disabled={saving || !validQuantity}>
              {saving ? "Ekleniyor…" : "Sepete ekle"}
            </button>
          </div>}

          <ErrorState message={error} />
          {!authLoading && showLoginPrompt && (
            <div className="login-prompt-actions">
              <button className="primary-button" type="button" onClick={login}>
                Giriş yap ve devam et
              </button>
              <button className="link-button" type="button" onClick={forgotPassword}>
                Şifremi unuttum
              </button>
            </div>
          )}
          {message && <div role="status" className="state-box success-box">{message} <Link to="/cart">Sepete git →</Link></div>}
          {isAdmin && (
            <div className="admin-actions">
              <strong>Ürünü Yönet</strong>
              <p><Link to="/admin">Fiyat ve stok yönetimine git</Link></p>
            </div>
          )}
        </div>
      </div>
    </section>
  );
}

export default ProductDetailPage;
