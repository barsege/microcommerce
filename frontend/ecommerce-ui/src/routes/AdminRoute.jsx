import { Link } from "react-router-dom";
import LoadingState from "../components/LoadingState.jsx";
import { useAuth } from "../context/AuthContext.jsx";

function AdminRoute({ children }) {
  const { isAdmin, isAuthenticated, isLoading, login } = useAuth();

  if (isLoading) {
    return <LoadingState text="Yetkiler kontrol ediliyor…" />;
  }

  if (!isAuthenticated) {
    return (
      <section className="shopping-page">
        <div className="content-panel shopping-empty">
          <h1>Ürün yönetimi</h1>
          <p>Yönetim panelini açmak için giriş yapın.</p>
          <button className="primary-button" type="button" onClick={login}>
            Giriş yap
          </button>
        </div>
      </section>
    );
  }

  if (!isAdmin) {
    return (
      <section className="shopping-page">
        <div className="content-panel shopping-empty">
          <h1>Ürün yönetimi</h1>
          <p>Bu sayfaya yalnızca yöneticiler erişebilir.</p>
          <Link className="secondary-button" to="/products">
            Ana sayfaya dön
          </Link>
        </div>
      </section>
    );
  }

  return children;
}

export default AdminRoute;
