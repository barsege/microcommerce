import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { createProduct, getProducts, updateProduct } from "../api/productApi.js";
import ProductImage from "../components/ProductImage.jsx";
import { formatCurrency } from "../utils/formatters.js";

function PriceInput({ value }) {
  return <input name="price" type="number" min="0.01" max="9999999999.99" step="0.01" defaultValue={value} required />;
}

function StockInput({ value }) {
  return <input name="stock" type="number" min="0" max="2147483647" step="1" defaultValue={value} required />;
}

function CreateProductForm({ onCreated, created }) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  async function submit(event) {
    event.preventDefault();
    const form = event.currentTarget;
    const fields = new FormData(form);
    setBusy(true);
    setError("");
    try {
      const product = await createProduct({
        name: fields.get("name").trim(),
        description: fields.get("description").trim(),
        category: fields.get("category").trim(),
        imageUrl: fields.get("imageUrl").trim(),
        price: Number(fields.get("price")),
        stock: Number(fields.get("stock"))
      });
      form.reset();
      onCreated(product);
    } catch (err) {
      setError(err.message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <form onSubmit={submit} className="content-panel shopping-card admin-create" aria-labelledby="admin-create-title">
      <h2 id="admin-create-title">Ürün ekle</h2>
      <fieldset disabled={busy} className="admin-fields">
        <label className="admin-wide">Ürün adı<input name="name" maxLength={255} required /></label>
        <label className="admin-wide">Kategori<input name="category" maxLength={255} /></label>
        <label>Fiyat (TL)<PriceInput /></label>
        <label>Toplam stok<StockInput /></label>
        <label className="admin-wide">Açıklama<textarea name="description" maxLength={1000} rows={3} /></label>
        <label className="admin-wide">Görsel adresi<input name="imageUrl" type="url" maxLength={255} placeholder="https://" /></label>
        <button className="primary-button admin-wide" type="submit">{busy ? "Ekleniyor…" : "Ürünü ekle"}</button>
      </fieldset>
      {error && <p role="alert" className="state-box error-box">{error}</p>}
      {created && !error && <p role="status" className="state-box success-box">{created}</p>}
    </form>
  );
}

function ProductEditor({ product, onSaved }) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");

  async function submit(event) {
    event.preventDefault();
    const fields = new FormData(event.currentTarget);
    const price = Number(fields.get("price"));
    const stock = Number(fields.get("stock"));
    const changes = {};
    if (price !== product.price) changes.price = price;
    if (stock !== product.stock) {
      changes.stock = stock;
      changes.expectedStock = product.stock;
    }
    setError("");
    setMessage("");
    if (!Object.keys(changes).length) {
      setMessage("Değişiklik yok.");
      return;
    }
    setBusy(true);
    try {
      onSaved(await updateProduct(product.id, changes));
      setMessage("Değişiklikler kaydedildi.");
    } catch (err) {
      setError(err.message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <details className="admin-product">
      <summary className="admin-product-summary">
        <span className="admin-product-identity">
          <span aria-hidden="true" className="admin-thumb">
            <ProductImage product={product} className="admin-product-image" />
          </span>
          <span>
            <strong>{product.name}</strong>
            <span className="shopping-secondary">{product.category || "Genel"}</span>
          </span>
        </span>
        <span className="admin-product-current">
          <strong>{formatCurrency(product.price)}</strong>
          <span className="shopping-secondary">Satılabilir {product.availableStock} adet</span>
        </span>
        <span className="admin-edit-label">
          <span className="admin-edit-closed">Düzenle</span>
          <span className="admin-edit-open">Kapat</span>
          <span className="admin-toggle-arrow" aria-hidden="true">⌄</span>
        </span>
      </summary>
      <form onSubmit={submit} className="admin-product-editor" aria-label={`${product.name} fiyat ve stok güncellemesi`}>
        <p className="shopping-secondary">Toplam {product.stock} adet · Siparişlere ayrılan {product.reservedStock} adet</p>
        <fieldset key={`${product.price}/${product.stock}`} disabled={busy} className="admin-fields">
          <label>Fiyat (TL)<PriceInput value={product.price} /></label>
          <label>Toplam stok<StockInput value={product.stock} /></label>
          <button className="primary-button" type="submit">{busy ? "Kaydediliyor…" : "Kaydet"}</button>
        </fieldset>
        {error && <p role="alert" className="state-box error-box">{error}</p>}
        {message && <p role="status" className="state-box success-box">{message}</p>}
      </form>
    </details>
  );
}

function AdminPage() {
  const [page, setPage] = useState(0);
  const [revision, setRevision] = useState(0);
  const [catalog, setCatalog] = useState(null);
  const [error, setError] = useState("");
  const [created, setCreated] = useState("");

  useEffect(() => {
    let current = true;
    setCatalog(null);
    setError("");
    getProducts(page, 10, "id,desc")
      .then(result => { if (current) setCatalog(result); })
      .catch(err => { if (current) setError(err.message); });
    return () => { current = false; };
  }, [page, revision]);

  function refresh() {
    setRevision(value => value + 1);
  }

  function handleCreated(product) {
    setCreated(`${product.name} eklendi.`);
    setPage(0);
    refresh();
  }

  function handleSaved(updated) {
    setCatalog(current => current && ({
      ...current,
      content: current.content.map(product => product.id === updated.id ? updated : product)
    }));
  }

  return (
    <section className="shopping-page admin-page">
      <Link className="shopping-back" to="/products">← Mağazaya dön</Link>
      <div className="shopping-heading"><h1>Ürün yönetimi</h1></div>
      <div className="admin-layout">
        <CreateProductForm onCreated={handleCreated} created={created} />
        <section className="content-panel shopping-card admin-catalog" aria-labelledby="admin-catalog-title">
          <div className="shopping-card-heading">
            <h2 id="admin-catalog-title">Fiyat ve stok</h2>
            <button type="button" className="secondary-button small" onClick={refresh}>Listeyi yenile</button>
          </div>
          <p className="shopping-secondary">Toplam stok, bekleyen siparişlere ayrılan adetleri de içerir.</p>
          {error && <p role="alert" className="state-box error-box">{error}</p>}
          {!catalog && !error && <p role="status">Ürünler yükleniyor…</p>}
          {catalog?.empty && <p>Henüz ürün yok.</p>}
          {catalog?.content.length > 0 && <div className="admin-products">
            {catalog.content.map(product => <ProductEditor key={product.id} product={product} onSaved={handleSaved} />)}
          </div>}
          {catalog?.totalPages > 1 && (
            <nav className="pagination" aria-label="Ürün sayfaları">
              <button type="button" className="secondary-button" disabled={catalog.first} onClick={() => setPage(page - 1)}>Önceki</button>
              <span>{page + 1} / {catalog.totalPages}</span>
              <button type="button" className="secondary-button" disabled={catalog.last} onClick={() => setPage(page + 1)}>Sonraki</button>
            </nav>
          )}
        </section>
      </div>
    </section>
  );
}

export default AdminPage;
