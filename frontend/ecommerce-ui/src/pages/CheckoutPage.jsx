import { useEffect, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import { useAuth } from "../context/AuthContext.jsx";
import { apiClient } from "../api/apiClient.js";
import { getCart } from "../api/cartApi.js";
import { createOrderFromCart, getOrder } from "../api/orderApi.js";
import { formatCurrency } from "../utils/formatters.js";
import LoadingState from "../components/LoadingState.jsx";
import ErrorState from "../components/ErrorState.jsx";

const fields = [
  ["firstName", "Ad", "given-name", 60],
  ["lastName", "Soyad", "family-name", 60],
  ["email", "E-posta", "email", 120, "email"],
  ["phone", "Cep telefonu", "tel-national", 10, "tel", "5[0-9]{9}", "5XXXXXXXXX"],
  ["city", "İl", "address-level1", 64],
  ["district", "İlçe", "address-level2", 64],
  ["postalCode", "Posta kodu", "postal-code", 5, "text", "[0-9]{5}"]
];

function CheckoutLayout({ children }) {
  return (
    <section className="shopping-page checkout">
      <Link to="/cart" className="shopping-back">← Sepete dön</Link>
      <div className="shopping-heading"><h1>Teslimat ve ödeme</h1></div>
      {children}
    </section>
  );
}

export default function CheckoutPage() {
  const { isAuthenticated, isLoading, login } = useAuth();
  const navigate = useNavigate();
  const [cart, setCart] = useState(null);
  const [config, setConfig] = useState(null);
  const [quote, setQuote] = useState(null);
  const [pending, setPending] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [identityNeeded, setIdentityNeeded] = useState(false);

  useEffect(() => {
    if (!isAuthenticated) return;
    let active = true;
    async function load() {
      try {
        const [current, settings] = await Promise.all([getCart(), apiClient("/api/payments/config")]);
        const id = sessionStorage.getItem(`pendingOrder:${current.userId}`);
        const order = id ? await getOrder(id) : null;
        if (!active) return;
        setCart(current);
        setConfig(settings);
        setPending(order);
      } catch {
        if (active) setError("Ödeme bilgileri yüklenemedi. Lütfen sepetinize dönüp tekrar deneyin.");
      }
    }
    load();
    return () => { active = false; };
  }, [isAuthenticated]);

  async function submit(event) {
    event.preventDefault();
    if (busy || !config.enabled) return;
    const form = new FormData(event.currentTarget);
    const identityNumber = form.get("identityNumber");
    form.delete("identityNumber");
    const delivery = Object.fromEntries([...form].map(([key, value]) => [key, value.trim()]));
    if (!pending && (Object.values(delivery).some(value => !value) || delivery.street.length < 10)) {
      setError("Tüm alanları doldurun. Açık adres en az 10 karakter olmalıdır.");
      return;
    }
    setBusy(true);
    setError("");
    try {
      const order = pending ?? await createOrderFromCart(cart, quote, delivery);
      sessionStorage.setItem(`pendingOrder:${cart.userId}`, String(order.orderId));
      setPending(order);
      setQuote(null);
      if (config.mock) return navigate("/cart", { replace: true });

      for (let attempt = 0; attempt < 20; attempt++) {
        const current = await getOrder(order.orderId);
        if (["PAID", "STOCK_RESERVATION_FAILED", "PAYMENT_FAILED", "CANCELLED"].includes(current.status)) {
          return navigate("/cart", { replace: true });
        }
        const page = await apiClient(`/api/payments/${order.orderId}/checkout`, {
          method: "POST", body: JSON.stringify({ identityNumber })
        });
        if (page.state === "READY") {
          window.location.assign(page.url);
          return;
        }
        if (page.state === "IDENTITY_REQUIRED") {
          setIdentityNeeded(true);
          setError("Ödeme formu için kimlik numaranızı yeniden girin.");
          return;
        }
        if (page.state !== "WAITING") return navigate("/cart", { replace: true });
        await new Promise(resolve => setTimeout(resolve, 1000));
      }
      setError("Stok kontrolü devam ediyor. Aynı siparişle tekrar deneyebilirsiniz.");
    } catch (err) {
      if (err.data?.code === "PRICE_CHANGED") {
        setQuote(err.data);
      } else {
        setError(err.status === 400 ? "Teslimat bilgilerinizi kontrol edin." :
          "Ödeme sayfası açılamadı. Lütfen tekrar deneyin.");
      }
    } finally {
      setBusy(false);
    }
  }

  if (isLoading) return <CheckoutLayout><LoadingState text="Oturum kontrol ediliyor…" /></CheckoutLayout>;

  if (!isAuthenticated) return (
    <CheckoutLayout>
      <div className="content-panel shopping-empty">
        <p>Ödemeye devam etmek için giriş yapın.</p>
        <button type="button" className="primary-button" onClick={login}>Giriş yap</button>
      </div>
    </CheckoutLayout>
  );

  if (!cart) return (
    <CheckoutLayout>
      {error ? <ErrorState message={error} /> : <LoadingState text="Sepetiniz hazırlanıyor…" />}
    </CheckoutLayout>
  );

  const summary = pending ?? quote ?? cart;
  if (!summary.items.length) return (
    <CheckoutLayout>
      <div className="content-panel shopping-empty">
        <h2>Sepetiniz boş</h2>
        <Link to="/products" className="primary-button">Ürünleri keşfet</Link>
      </div>
    </CheckoutLayout>
  );

  return (
    <CheckoutLayout>
      <form className="shopping-layout" onSubmit={submit}>
        <div className="checkout-details">
          {!pending && <fieldset disabled={busy} className="content-panel shopping-card delivery-card">
            <legend>Teslimat adresi</legend>
            <div className="address-fields">
              {fields.map(([name, label, autoComplete, maxLength, type, pattern, placeholder]) =>
                <label key={name}>{label}
                  <input required name={name} type={type || "text"} maxLength={maxLength} autoComplete={autoComplete}
                    pattern={pattern} inputMode={pattern ? "numeric" : undefined} placeholder={placeholder}
                    title={name === "phone" ? "Başında sıfır olmadan 10 rakam girin" : undefined} />
                </label>)}
              <label>Ülke<input value="Türkiye" readOnly /></label>
              <label className="wide">Açık adres
                <textarea required rows={3} name="street" autoComplete="street-address" minLength={10}
                  maxLength={400} placeholder="Mahalle, cadde veya sokak, bina ve daire numarası" />
              </label>
            </div>
            <p className="shopping-secondary">Fatura için de bu adres kullanılacak.</p>
          </fieldset>}
          <div className="content-panel shopping-card pay-panel">
            <h2>{config.mock ? "Deneme ödemesi" : "iyzico ile ödeme"}</h2>
            {pending && <p>#{pending.orderId} numaralı siparişinize devam ediyorsunuz.</p>}
            <p className="shopping-secondary">{config.mock ? "Yerel test modu açık. Gerçek ücret alınmaz." :
              "Kart bilgilerinizi iyzico’nun ödeme sayfasında gireceksiniz. Ödeme sonrası mağazaya döneceksiniz."}</p>
            {config.sandbox && !config.mock && <p className="payment-mode">Test ortamı · Yalnızca test bilgileri kullanın.</p>}
            {!config.mock && config.enabled && (!pending || identityNeeded) && <label>T.C. kimlik numarası
              <input name="identityNumber" required inputMode="numeric" pattern="[0-9]{11}" maxLength={11}
                autoComplete="off" placeholder="11 haneli numara" />
              <small className="shopping-secondary">iyzico ödeme formunu açmak için kullanılır. Mağazada kaydedilmez.</small>
            </label>}
          </div>
        </div>
        <aside className="content-panel shopping-card shopping-summary" aria-labelledby="checkout-summary-title">
          <h2 id="checkout-summary-title">Sipariş özeti</h2>
          <ul className="shopping-lines checkout-lines">
            {summary.items.map(item => <li className="checkout-line" key={item.productId}>
              <div>{item.productName}<small className="shopping-secondary">{item.quantity} adet × {formatCurrency(item.unitPrice)}</small></div>
              <strong className="line-amount">{formatCurrency(item.totalPrice)}</strong>
            </li>)}
          </ul>
          {quote && <p className="payment-alert" role="alert">Fiyat değişti. Önceki toplam {formatCurrency(cart.totalAmount)}. Lütfen yeni tutarı onaylayın.</p>}
          <div className="summary-total"><span>Toplam</span><strong>{formatCurrency(summary.totalAmount)}</strong></div>
          {!config.enabled && <p className="payment-alert" role="alert">Ödeme hizmeti henüz yapılandırılmadı. Sipariş oluşturulmadı.</p>}
          {error && <p className="payment-alert" role="alert">{error}</p>}
          <button type="submit" className="primary-button summary-action" disabled={busy || !config.enabled}>
            {busy ? "Sipariş kontrol ediliyor…" : quote ? "Yeni tutarı onayla ve devam et" :
              config.mock ? "Test siparişini tamamla" : "iyzico ile ödemeye geç →"}
          </button>
        </aside>
      </form>
    </CheckoutLayout>
  );
}
