import { useEffect, useState } from "react";
import { createProduct, getProducts, updateProduct } from "../api/productApi.js";

function PriceInput({ value }) {
  return <input name="price" type="number" min="0.01" max="9999999999.99" step="0.01" defaultValue={value} required />;
}

function StockInput({ value }) {
  return <input name="stock" type="number" min="0" max="2147483647" step="1" defaultValue={value} required />;
}

function CreateProductForm({ onCreated }) {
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
    <form onSubmit={submit} className="content-panel">
      <h2>Ürün ekle</h2>
      <fieldset disabled={busy} className="admin-fields">
        <label>Ürün adı<input name="name" maxLength={255} required /></label>
        <label>Kategori<input name="category" maxLength={255} /></label>
        <label>Fiyat (TL)<PriceInput /></label>
        <label>Toplam stok<StockInput /></label>
        <label>Açıklama<textarea name="description" maxLength={1000} rows={2} /></label>
        <label>Görsel adresi<input name="imageUrl" type="url" maxLength={255} /></label>
        <button type="submit">{busy ? "Ekleniyor…" : "Ürünü ekle"}</button>
      </fieldset>
      {error && <p role="alert" className="state-box error-box">{error}</p>}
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
    <form onSubmit={submit} className="admin-product">
      <h3>{product.name}</h3>
      <p className="muted">Satılabilir {product.availableStock} · Ayrılmış {product.reservedStock}</p>
      <fieldset key={`${product.price}/${product.stock}`} disabled={busy} className="admin-fields">
        <label>Fiyat (TL)<PriceInput value={product.price} /></label>
        <label>Toplam stok<StockInput value={product.stock} /></label>
        <button type="submit">{busy ? "Kaydediliyor…" : "Kaydet"}</button>
      </fieldset>
      {error && <p role="alert" className="state-box error-box">{error}</p>}
      {message && <p role="status" className="state-box success-box">{message}</p>}
    </form>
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
    <section className="admin-page">
      <h1>Ürün yönetimi</h1>
      <CreateProductForm onCreated={handleCreated} />
      {created && <p role="status" className="state-box success-box">{created}</p>}
      <div className="content-panel">
        <div className="admin-list-heading">
          <h2>Fiyat ve stok</h2>
          <button type="button" className="secondary-button small" onClick={refresh}>Listeyi yenile</button>
        </div>
        <p className="muted">Toplam stok, bekleyen siparişlere ayrılmış adetleri de içerir.</p>
        {error && <p role="alert" className="state-box error-box">{error}</p>}
        {!catalog && !error && <p role="status">Ürünler yükleniyor…</p>}
        {catalog?.empty && <p>Henüz ürün yok.</p>}
        {catalog?.content.map(product =>
          <ProductEditor key={product.id} product={product} onSaved={handleSaved} />
        )}
        {catalog?.totalPages > 1 && (
          <nav className="pagination" aria-label="Ürün sayfaları">
            <button type="button" disabled={catalog.first} onClick={() => setPage(page - 1)}>Önceki</button>
            <span>{page + 1} / {catalog.totalPages}</span>
            <button type="button" disabled={catalog.last} onClick={() => setPage(page + 1)}>Sonraki</button>
          </nav>
        )}
      </div>
    </section>
  );
}

export default AdminPage;
