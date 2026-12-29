import { useEffect, useRef, useState } from "react";
import { Link } from "react-router-dom";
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

const failedStatuses = new Set(["STOCK_RESERVATION_FAILED", "PAYMENT_FAILED", "CANCELLED"]);

function OrderCard({ order }) {
  const stateStyle = order.status === "PAID" ? "paid" : failedStatuses.has(order.status) ? "failed" : "pending";

  return (
    <article className="content-panel order-card">
      <div className="order-card-heading">
        <h2>Sipariş #{order.orderId}</h2>
        <span className={`order-status ${stateStyle}`} role="status">
          {statusLabels[order.status] ?? order.status}
        </span>
      </div>
      <div className="shopping-card order-card-body">
        {order.status === "STOCK_RESERVATION_FAILED" && (
          <div className="payment-alert">
            {order.stockFailureReason || "Sepetteki ürünlerden biri için yeterli stok yok."} Ödeme başlatılmadı.
          </div>
        )}
        <ul className="shopping-lines order-lines">
          {order.items.map((item) => (
            <li className="order-item" key={item.id}>
              <div>
                <strong>{item.productName}</strong>
                <span className="shopping-secondary">{item.quantity} adet × {formatCurrency(item.unitPrice)}</span>
              </div>
              <strong className="line-amount">{formatCurrency(item.totalPrice)}</strong>
            </li>
          ))}
        </ul>
        <div className="summary-total">
          <span>Sipariş toplamı</span>
          <strong>{formatCurrency(order.totalAmount)}</strong>
        </div>
      </div>
    </article>
  );
}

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
    <section className="shopping-page">
      <Link className="shopping-back" to="/products">← Mağazaya dön</Link>
      <div className="shopping-heading">
        <h1>Siparişlerim</h1>
        <button className="secondary-button" type="button" onClick={() => refresh.current?.()} disabled={loading}>
          Yenile
        </button>
      </div>

      {loading && <LoadingState text="Siparişler yükleniyor…" />}
      <ErrorState message={error} />

      {orders && (
        <div className="orders-list">
          {orders.length === 0 && <div className="content-panel shopping-empty">
            <h2>Henüz siparişiniz yok</h2>
            <Link className="primary-button" to="/products">Ürünleri keşfet</Link>
          </div>}
          {orders.map(order => <OrderCard key={order.orderId} order={order} />)}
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
      <section className="shopping-page">
        <div className="content-panel shopping-empty">
          <h1>Siparişlerim</h1>
          <p>Siparişlerinizi görmek için giriş yapın.</p>
          <button className="primary-button" type="button" onClick={login}>Giriş yap</button>
        </div>
      </section>
    );
  }

  return <OrderList key={username} />;
}
