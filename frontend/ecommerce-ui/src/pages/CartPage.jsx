import { useEffect, useState } from "react";
import ErrorState from "../components/ErrorState.jsx";
import LoadingState from "../components/LoadingState.jsx";
import { clearCart, getCart, isPaymentApplied, removeCartItem, updateCartItem } from "../api/cartApi.js";
import { Link } from "react-router-dom";
import { getOrder } from "../api/orderApi.js";
import { useAuth } from "../context/AuthContext.jsx";
import { formatCurrency } from "../utils/formatters.js";

function CartPage() {
  const { isAuthenticated, isLoading, login } = useAuth();
  const [cart, setCart] = useState(null);
  const [pendingId, setPendingId] = useState(null);
  const [notice, setNotice] = useState("");
  const [refresh, setRefresh] = useState(0);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  async function loadCart() {
    setRefresh(value => value + 1);
    setLoading(true);
    setError("");

    try {
      const current = await getCart();
      setCart(current);
      setPendingId(sessionStorage.getItem(`pendingOrder:${current.userId}`));
    } catch (err) {
      setCart({ items: [], totalAmount: 0 });
      setError(err.message);
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    if (isAuthenticated) {
      loadCart();
    } else if (!isLoading) {
      setLoading(false);
    }
  }, [isAuthenticated, isLoading]);

  const userId = cart?.userId;
  useEffect(() => {
    if (!isAuthenticated || !pendingId || !userId || loading) return;
    let cancelled = false;
    let timer;
    let attempts = 0;
    async function checkOrder() {
      try {
        const order = await getOrder(pendingId);
        const failed = ["STOCK_RESERVATION_FAILED", "PAYMENT_FAILED", "CANCELLED"].includes(order.status);
        if (failed || (order.status === "PAID" && await isPaymentApplied(pendingId))) {
          const updated = await getCart();
          if (cancelled) return;
          setCart(updated);
          setPendingId(null);
          sessionStorage.removeItem(`pendingOrder:${userId}`);
          if (failed) {
            setError(order.stockFailureReason || "Sipariş tamamlanamadı. Ürünleriniz sepetinizde kaldı.");
          } else {
            setNotice(`#${pendingId} numaralı siparişinizin ödemesi alındı. Satın aldığınız ürünler sepetten çıkarıldı.`);
          }
          return;
        }
      } catch {
        // A temporary connection error does not establish the payment outcome.
      }
      if (cancelled) return;
      if (++attempts < 30) {
        timer = setTimeout(checkOrder, 1500);
      } else {
        setError("Sonuç henüz doğrulanamadı. Tekrar kontrol etmek için sepeti yenileyin.");
      }
    }
    checkOrder();
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [pendingId, userId, isAuthenticated, loading, refresh]);

  async function handleQuantityChange(productId, quantity) {
    setBusy(true);
    setError("");

    try {
      const updatedCart = await updateCartItem(productId, Number(quantity));
      setCart(updatedCart);
    } catch (err) {
      setError(err.message);
    } finally {
      setBusy(false);
    }
  }

  async function handleRemove(productId) {
    setBusy(true);
    setError("");

    try {
      setCart(await removeCartItem(productId));
    } catch (err) {
      setError(err.message);
    } finally {
      setBusy(false);
    }
  }

  async function handleClearCart() {
    setBusy(true);
    setError("");

    try {
      await clearCart();
      setCart({ ...cart, items: [], totalAmount: 0 });
    } catch (err) {
      setError(err.message);
    } finally {
      setBusy(false);
    }
  }

  const items = cart?.items || [];

  if (isLoading) {
    return <LoadingState text="Oturum kontrol ediliyor…" />;
  }

  if (!isAuthenticated) {
    return (
      <section className="shopping-page">
        <div className="content-panel shopping-empty">
          <h1>Sepetim</h1>
          <p>Sepetinizi görmek için giriş yapın.</p>
          <button className="primary-button" type="button" onClick={login}>
            Giriş yap
          </button>
        </div>
      </section>
    );
  }

  return (
    <section className="shopping-page">
      <Link className="shopping-back" to="/products">← Alışverişe devam et</Link>
      <div className="shopping-heading">
        <h1>Sepetim</h1>
        <button className="secondary-button" type="button" disabled={busy || loading} onClick={loadCart}>
          Yenile
        </button>
      </div>

      {loading && <LoadingState text="Sepet yükleniyor…" />}
      <ErrorState message={error} />
      {pendingId && <div className="state-box" role="status">#{pendingId} numaralı siparişinizin sonucu bekleniyor. Ödeme onaylandığında sepetiniz güncellenecek.</div>}
      {notice && <div className="state-box success-box" role="status">{notice}</div>}

      {!loading && items.length === 0 && !error && (
        <div className="content-panel shopping-empty">
          <h2>Sepetiniz boş</h2>
          <Link className="primary-button" to="/products">Ürünleri keşfet</Link>
          {notice && <Link className="shopping-back" to="/orders">Siparişlerime git →</Link>}
        </div>
      )}

      {!loading && items.length > 0 && (
        <div className="shopping-layout">
          <section className="content-panel shopping-card" aria-labelledby="cart-items-title">
            <div className="shopping-card-heading">
              <h2 id="cart-items-title">Sepetinizdeki ürünler</h2>
              <button className="ghost-button small" type="button" disabled={busy} onClick={handleClearCart}>
                Sepeti temizle
              </button>
            </div>
            <ul className="shopping-lines cart-lines">
              {items.map((item) => (
                <li className="cart-row" key={item.productId}>
                  <div className="cart-product">
                    <Link to={`/products/${item.productId}`}>{item.productName}</Link>
                    <span className="shopping-secondary">{formatCurrency(item.unitPrice)} / adet</span>
                  </div>
                  <label className="cart-quantity">
                    Adet
                    <input
                      aria-label={`${item.productName} adedi`}
                      min="1"
                      type="number"
                      value={item.quantity}
                      disabled={busy}
                      onChange={(event) => handleQuantityChange(item.productId, event.target.value)}
                    />
                  </label>
                  <strong className="line-amount">{formatCurrency(item.totalPrice)}</strong>
                  <button className="ghost-button small" type="button" disabled={busy}
                    aria-label={`${item.productName} ürününü kaldır`} onClick={() => handleRemove(item.productId)}>
                    Kaldır
                  </button>
                </li>
              ))}
            </ul>
          </section>
          <aside className="content-panel shopping-card shopping-summary" aria-labelledby="cart-summary-title">
            <h2 id="cart-summary-title">Sepet özeti</h2>
            <div className="summary-total">
              <span>Toplam</span>
              <strong>{formatCurrency(cart.totalAmount)}</strong>
            </div>
            {busy ? (
              <button className="primary-button summary-action" type="button" disabled>Sepet güncelleniyor…</button>
            ) : (
              <Link className="primary-button summary-action" to="/checkout">
                {pendingId ? "Ödemeyi kontrol et" : "Teslimat ve ödeme"} <span aria-hidden="true">→</span>
              </Link>
            )}
          </aside>
        </div>
      )}

    </section>
  );
}

export default CartPage;
