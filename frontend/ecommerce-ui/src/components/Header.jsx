import { NavLink } from "react-router-dom";
import { useAuth } from "../context/AuthContext.jsx";

function Header() {
  const { goToAccount, isAdmin, isAuthenticated, isLoading, login, logout, register, username } = useAuth();

  return (
    <header className="site-header">
      <NavLink to="/products" className="brand">
        <span className="brand-icon" aria-hidden="true">M</span>MicroCommerce
      </NavLink>
      <nav className="main-nav" aria-label="Mağaza">
        <NavLink to="/products">Ürünler</NavLink>
        <NavLink to="/cart">Sepet</NavLink>
        <NavLink to="/orders">Siparişler</NavLink>
        {isAuthenticated && isAdmin && <NavLink to="/admin">Yönetim</NavLink>}
      </nav>
      {!isLoading && !isAuthenticated && (
        <div className="user-actions">
          <button className="ghost-button" type="button" onClick={register}>
            Kayıt ol
          </button>
          <button className="primary-button" type="button" onClick={login}>
            Giriş yap
          </button>
        </div>
      )}
      {!isLoading && isAuthenticated && (
        <div className="user-actions">
          <span className="username">{username || "Kullanıcı"}</span>
          <button className="ghost-button" type="button" onClick={goToAccount}>
            Hesabım
          </button>
          <button className="ghost-button" type="button" onClick={logout}>
            Çıkış yap
          </button>
        </div>
      )}
      {isLoading && (
        <button className="ghost-button" type="button" disabled>
          Oturum kontrol ediliyor…
        </button>
      )}
    </header>
  );
}

export default Header;
