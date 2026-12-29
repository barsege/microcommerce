import { useEffect, useState } from "react";
import ProductCard from "../components/ProductCard.jsx";
import LoadingState from "../components/LoadingState.jsx";
import ErrorState from "../components/ErrorState.jsx";
import { getProducts } from "../api/productApi.js";

const PAGE_SIZE = 10;

function ProductListPage() {
  const [products, setProducts] = useState([]);
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [totalProducts, setTotalProducts] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  useEffect(() => {
    let active = true;
    async function loadProducts() {
      setLoading(true);
      setError("");

      try {
        const data = await getProducts(page, PAGE_SIZE);
        if (!active) return;
        setProducts(data.content || []);
        setTotalPages(data.totalPages || 0);
        setTotalProducts(data.totalElements || 0);
      } catch (err) {
        if (active) setError(err.message);
      } finally {
        if (active) setLoading(false);
      }
    }

    loadProducts();
    return () => { active = false; };
  }, [page]);

  return (
    <div className="storefront">
      <section className="storefront-hero" aria-labelledby="storefront-title">
        <div className="hero-copy">
          <h1 id="storefront-title">Günlük hayatın<br />güzel detayları</h1>
          <p>Ev, çalışma masası ve yanına almak isteyeceğin parçalar.</p>
          <a className="primary-button hero-action" href="#urunler">Ürünleri keşfet <span aria-hidden="true">↓</span></a>
        </div>
        <img className="hero-photo" src="/images/storefront-hero.jpg" alt="Seramik kupa, kumaş çanta ve defterler" fetchPriority="high" width="1536" height="1024" />
      </section>

      <section id="urunler" aria-labelledby="catalog-title">
      <div className="page-heading catalog-heading">
        <h2 id="catalog-title">Tüm ürünler</h2>
        {!loading && !error && <span className="muted">{totalProducts} ürün</span>}
      </div>
      {loading && <LoadingState text="Ürünler yükleniyor…" />}
      <ErrorState message={error} />

      {!loading && !error && (
        <>
          {products.length === 0 && <p className="content-panel muted">Henüz ürün eklenmedi.</p>}
          <div className="product-grid">
            {products.map((product) => (
              <ProductCard key={product.id} product={product} />
            ))}
          </div>

          {totalPages > 1 && <nav className="pagination" aria-label="Ürün sayfaları">
            <button
              type="button"
              className="secondary-button"
              disabled={page === 0}
              onClick={() => setPage((current) => current - 1)}
            >
              Önceki
            </button>
            <span>{page + 1} / {totalPages}</span>
            <button
              type="button"
              className="secondary-button"
              disabled={totalPages === 0 || page + 1 >= totalPages}
              onClick={() => setPage((current) => current + 1)}
            >
              Sonraki
            </button>
          </nav>}
        </>
      )}
      </section>
    </div>
  );
}

export default ProductListPage;
