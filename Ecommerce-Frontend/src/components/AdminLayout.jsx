import { NavLink, Outlet, useLocation, useNavigate } from "react-router-dom";
import { useAuth } from "../Context/useAuth";
import { useNotifications } from "../Context/useNotifications";

const navigation = [
  { to: "/admin", label: "Dashboard", icon: "bi-grid-1x2", end: true },
  { to: "/admin/products", label: "Products", icon: "bi-box-seam" },
  { to: "/admin/categories", label: "Categories", icon: "bi-tags" },
  { to: "/admin/orders", label: "Orders", icon: "bi-receipt" },
  { to: "/admin/customers", label: "Customers", icon: "bi-people" },
  { to: "/admin/inventory", label: "Inventory", icon: "bi-clipboard-data" },
];

const getAdminHeading = (pathname) => {
  if (pathname === "/admin" || pathname === "/admin/") {
    return { section: "Overview", title: "Dashboard" };
  }
  if (pathname.startsWith("/admin/products/new")) {
    return { section: "Catalog", title: "Add product" };
  }
  if (/^\/admin\/products\/[^/]+\/edit/.test(pathname)) {
    return { section: "Catalog", title: "Edit product" };
  }
  if (pathname.startsWith("/admin/products")) {
    return { section: "Catalog", title: "Products" };
  }
  if (pathname.startsWith("/admin/categories")) {
    return { section: "Catalog", title: "Categories" };
  }
  if (pathname.startsWith("/admin/orders")) {
    return { section: "Fulfillment", title: "Orders" };
  }
  if (pathname.startsWith("/admin/customers")) {
    return { section: "Accounts", title: "Customers" };
  }
  if (pathname.startsWith("/admin/inventory")) {
    return { section: "Operations", title: "Inventory" };
  }
  return { section: "Store management", title: "ShopSphere Admin" };
};

const AdminLayout = () => {
  const { user, logout } = useAuth();
  const { notify } = useNotifications();
  const navigate = useNavigate();
  const location = useLocation();
  const heading = getAdminHeading(location.pathname);

  const handleLogout = async () => {
    try {
      await logout();
      notify("You have been signed out.", { type: "info" });
      navigate("/login", { replace: true });
    } catch (error) {
      console.error("Could not sign out:", error);
      notify("Sign out could not be completed. Please try again.", { type: "error" });
    }
  };

  return (
    <div className="admin-shell">
      <aside className="admin-sidebar" aria-label="Admin navigation">
        <NavLink className="admin-brand" to="/admin">
          <span className="admin-brand-mark"><i className="bi bi-bag-check-fill" aria-hidden="true" /></span>
          <span>ShopSphere<small>ADMIN CONSOLE</small></span>
        </NavLink>
        <p className="admin-nav-label">WORKSPACE</p>
        <nav className="admin-nav">
          {navigation.map((item) => (
            <NavLink
              key={item.to}
              to={item.to}
              end={item.end}
              className={({ isActive }) => `admin-nav-link${isActive ? " active" : ""}`}
            >
              <i className={`bi ${item.icon}`} aria-hidden="true" />
              {item.label}
            </NavLink>
          ))}
        </nav>
        <div className="admin-sidebar-footer">
          <span className="admin-avatar" aria-hidden="true">
            {(user?.fullName || "A").slice(0, 1).toUpperCase()}
          </span>
          <span className="admin-user-copy">
            <strong>{user?.fullName || "Administrator"}</strong>
            <small>{user?.email}</small>
          </span>
          <button type="button" className="admin-signout" onClick={() => void handleLogout()} aria-label="Sign out">
            <i className="bi bi-box-arrow-right" aria-hidden="true" />
          </button>
        </div>
      </aside>
      <main className="admin-main">
        <header className="admin-topbar">
          <div>
            <span className="admin-topbar-label">{heading.section}</span>
            <h1>{heading.title}</h1>
          </div>
          <div className="admin-topbar-actions">
            <NavLink className="btn btn-outline-primary" to="/">View storefront</NavLink>
            <button
              type="button"
              className="btn btn-outline-danger admin-topbar-signout"
              onClick={() => void handleLogout()}
              aria-label="Sign out"
            >
              <i className="bi bi-box-arrow-right" aria-hidden="true" />
              <span>Sign out</span>
            </button>
          </div>
        </header>
        <div className="admin-page-content">
          <Outlet />
        </div>
      </main>
    </div>
  );
};

export default AdminLayout;
