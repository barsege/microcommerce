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
    return <LoadingState text="Checking login..." />;
  }

  if (!isAuthenticated) {
    return (
      <section>
        <div className="content-panel auth-required">
          <h1>Lütfen giriş yapın</h1>
          <p className="muted">Sepetinizi görüntülemek için Keycloak ile giriş yapmanız gerekir.</p>
          <button className="primary-button" type="button" onClick={login}>
            Login
          </button>
        </div>
      </section>
    );
  }

  return (
    <section>
      <div className="page-heading">
        <div>
          <p className="eyebrow">Alışveriş</p>
          <h1>Sepetim</h1>
        </div>
        <button className="secondary-button" type="button" disabled={busy || loading} onClick={loadCart}>
          Yenile
        </button>
      </div>

      {loading && <LoadingState text="Loading cart..." />}
      <ErrorState message={error} />
      {pendingId && <div className="state-box" role="status">#{pendingId} numaralı siparişinizin sonucu bekleniyor. Ödeme onaylandığında sepetiniz güncellenecek.</div>}
      {notice && <div className="state-box success-box" role="status">{notice}</div>}

      {!loading && (
        <div className="content-panel">
          {items.length === 0 ? (
            <p className="muted">Sepetiniz boş.</p>
          ) : (
            <>
              <div className="table-list">
                {items.map((item) => (
                  <div className="cart-row" key={item.productId}>
                    <div>
                      <strong>{item.productName}</strong>
                      <p className="muted">{formatCurrency(item.unitPrice)} / adet</p>
                    </div>
                    <input
                      aria-label={`Quantity for ${item.productName}`}
                      min="1"
                      type="number"
                      value={item.quantity}
                      disabled={busy}
                      onChange={(event) => handleQuantityChange(item.productId, event.target.value)}
                    />
                    <strong>{formatCurrency(item.totalPrice)}</strong>
                    <button className="ghost-button" type="button" disabled={busy} onClick={() => handleRemove(item.productId)}>
                      Kaldır
                    </button>
                  </div>
                ))}
              </div>

              <div className="summary-row">
                <strong>Toplam {formatCurrency(cart.totalAmount)}</strong>
                <div className="actions">
                  <button className="secondary-button" type="button" disabled={busy} onClick={handleClearCart}>
                    Sepeti temizle
                  </button>
                  {!busy && <Link className="primary-button" to="/checkout">
                    {pendingId ? "Ödemeyi kontrol et" : "Teslimat ve ödeme"}
                  </Link>}
                </div>
              </div>
            </>
          )}
        </div>
      )}

    </section>
  );
}

export default CartPage;
