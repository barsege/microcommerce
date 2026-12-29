import { useEffect, useRef, useState } from "react";
import ErrorState from "../components/ErrorState.jsx";
import LoadingState from "../components/LoadingState.jsx";
import { getOrdersByUser } from "../api/orderApi.js";
import { useAuth } from "../context/AuthContext.jsx";
import { formatCurrency } from "../utils/formatters.js";

const refreshIntervalMs = 5000;
const pendingStatuses = new Set(["CREATED", "STOCK_RESERVED", "PAYMENT_PENDING"]);
const statusLabels = {
  CREATED: "Sipariş alındı",
  STOCK_RESERVED: "Stok ayrıldı",
  PAYMENT_PENDING: "Ödeme bekleniyor",
  STOCK_RESERVATION_FAILED: "Stok ayrılamadı",
  PAID: "Ödendi",
  PAYMENT_FAILED: "Ödeme başarısız",
  CANCELLED: "İptal edildi"
};

function OrderList() {
  const [orders, setOrders] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const refresh = useRef(null);

  useEffect(() => {
    const controller = new AbortController();
    let timer;
    let inFlight = false;
    let hasPendingOrders = false;

    async function loadOrders() {
      if (inFlight || controller.signal.aborted) return;
      clearTimeout(timer);
      inFlight = true;
      try {
        const result = await getOrdersByUser(controller.signal);
        if (controller.signal.aborted) return;
        hasPendingOrders = result.some(order => pendingStatuses.has(order.status));
        setOrders(result);
        setError("");
      } catch (err) {
        if (!controller.signal.aborted) setError(err.message);
      } finally {
        inFlight = false;
        if (!controller.signal.aborted) {
          setLoading(false);
          if (hasPendingOrders && !document.hidden) {
            timer = setTimeout(loadOrders, refreshIntervalMs);
          }
        }
      }
    }

    function onVisibilityChange() {
      if (document.hidden) clearTimeout(timer);
      else loadOrders();
    }
    refresh.current = loadOrders;
    document.addEventListener("visibilitychange", onVisibilityChange);
    loadOrders();
    return () => {
      controller.abort();
      clearTimeout(timer);
      document.removeEventListener("visibilitychange", onVisibilityChange);
    };
  }, []);

  return (
    <section>
      <div className="page-heading">
        <div>
          <h1>Siparişlerim</h1>
        </div>
        <button className="secondary-button" type="button" onClick={() => refresh.current?.()} disabled={loading}>
          Yenile
        </button>
      </div>

      {loading && <LoadingState text="Siparişler yükleniyor…" />}
      <ErrorState message={error} />

      {orders && (
        <div className="orders-list">
          {orders.length === 0 && <div className="content-panel muted">Henüz siparişiniz yok.</div>}
          {orders.map((order) => (
            <article className="content-panel" key={order.orderId}>
              <div className="order-header">
                <div>
                  <p className="eyebrow">Sipariş #{order.orderId}</p>
                  <h2 aria-live="polite">{statusLabels[order.status] ?? order.status}</h2>
                  {order.status === "STOCK_RESERVATION_FAILED" && (
                    <>
                      <p>{order.stockFailureReason || "Sepetteki ürünlerden biri için yeterli stok yok."}</p>
                      <p className="muted">Ödeme başlatılmadı.</p>
                    </>
                  )}
                </div>
                <strong>{formatCurrency(order.totalAmount)}</strong>
              </div>
              <div className="table-list compact">
                {order.items.map((item) => (
                  <div className="order-item" key={item.id}>
                    <span>{item.productName}</span>
                    <span>{item.quantity} x {formatCurrency(item.unitPrice)}</span>
                    <strong>{formatCurrency(item.totalPrice)}</strong>
                  </div>
                ))}
              </div>
            </article>
          ))}
        </div>
      )}
    </section>
  );
}

export default function OrdersPage() {
  const { isAuthenticated, isLoading, login, username } = useAuth();
  if (isLoading) return <LoadingState text="Oturum kontrol ediliyor…" />;

  if (!isAuthenticated) {
    return (
      <section>
        <div className="content-panel auth-required">
          <h1>Lütfen giriş yapın</h1>
          <p className="muted">Siparişlerinizi görüntülemek için Keycloak ile giriş yapmanız gerekir.</p>
          <button className="primary-button" type="button" onClick={login}>Giriş yap</button>
        </div>
      </section>
    );
  }

  return <OrderList key={username} />;
}
