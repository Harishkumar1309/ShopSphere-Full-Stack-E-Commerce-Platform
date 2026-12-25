import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { describe, expect, it } from "vitest";
import { formatCurrency, formatDate, formatDateTime } from "../utils/formatters";
import { resolveApiBaseUrl } from "../utils/apiBaseUrl";
import { safeGetItem, safeGetJson, safeRemoveItem, safeSetItem } from "../utils/storage";

const srcDir = resolve(process.cwd(), "src");
const read = (relativePath) => readFileSync(resolve(srcDir, relativePath), "utf-8");

describe("FE-013 centralized formatters", () => {
  it("formats INR values consistently with safe fallbacks", () => {
    expect(formatCurrency(17999)).toBe("₹17,999");
    expect(formatCurrency(17999.5)).toBe("₹17,999.5");
    expect(formatCurrency(0)).toBe("₹0");
    expect(formatCurrency(1234567)).toBe("₹12,34,567");
    expect(formatCurrency(null)).toBe("—");
    expect(formatCurrency(undefined)).toBe("—");
    expect(formatCurrency("not-a-number")).toBe("—");
    expect(formatCurrency(NaN)).toBe("—");
  });

  it("formats date-only values without UTC day-shift and handles invalid values", () => {
    const formatted = formatDate("2025-01-01");
    expect(formatted).toContain("2025");
    expect(formatted).toContain("Jan");
    expect(formatted).toContain("1");
    expect(formatted).not.toContain("31");
    expect(formatDate(null)).toBe("Not specified");
    expect(formatDate("invalid-date")).toBe("Not specified");

    const ts = formatDateTime("2025-01-15T10:30:00Z");
    expect(ts).toContain("2025");
    expect(ts).not.toBe("Invalid Date");
    expect(formatDateTime(undefined)).toBe("Not specified");
  });

  it("removes duplicated inline currency formatters from storefront and admin components", () => {
    const components = [
      "components/Home.jsx",
      "components/Product.jsx",
      "components/Cart.jsx",
      "components/CheckoutPopup.jsx",
      "components/CustomerOrders.jsx",
      "components/AdminDashboard.jsx",
      "components/AdminProducts.jsx",
      "components/AdminOrders.jsx",
      "components/AdminCustomers.jsx",
    ];
    for (const file of components) {
      const source = read(file);
      expect(source, file).not.toContain("new Intl.NumberFormat");
      expect(source, file).toContain("formatCurrency");
    }
  });
});

describe("FE-014 production-safe API base URL", () => {
  it("uses explicit env override or defaults to /api in dev and prod", () => {
    expect(resolveApiBaseUrl({ envBaseUrl: "", isProd: true })).toBe("/api");
    expect(resolveApiBaseUrl({ envBaseUrl: undefined, isProd: true, location: { protocol: "https:", hostname: "shop.example.com" } })).toBe("/api");
    expect(resolveApiBaseUrl({ envBaseUrl: "https://api.example.com/api/", isProd: true })).toBe("https://api.example.com/api");
    expect(resolveApiBaseUrl({ envBaseUrl: "", isProd: false, location: { protocol: "http:", hostname: "localhost" } })).toBe("/api");
    expect(resolveApiBaseUrl({ envBaseUrl: "http://localhost:9090/api", isProd: false })).toBe("http://localhost:9090/api");

    const axiosSrc = read("axios.jsx");
    expect(axiosSrc).toContain("withCredentials: true");
    expect(axiosSrc).toContain("withXSRFToken: true");
    expect(axiosSrc).not.toContain(":8080/api");
  });
});

describe("FE-012 safe localStorage helpers", () => {
  it("handles missing storage, invalid JSON, and quota failures without throwing", () => {
    expect(safeGetItem("missing", "fallback")).toBe("fallback");
    expect(safeSetItem("key", "value")).toBe(false);
    expect(safeRemoveItem("key")).toBe(false);
    expect(safeGetJson("bad", [])).toEqual([]);
  });
});

describe("FE-011, FE-012, and FE-016 UI & accessibility contracts", () => {
  it("uses a shared accessible NotificationProvider for cart and logout feedback", () => {
    const main = read("main.jsx");
    const notificationCtx = read("Context/NotificationContext.jsx");
    const home = read("components/Home.jsx");
    const product = read("components/Product.jsx");
    const navbar = read("components/Navbar.jsx");
    const adminLayout = read("components/AdminLayout.jsx");

    expect(main).toContain("NotificationProvider");
    expect(notificationCtx).toContain('role={toast.type === "error" ? "alert" : "status"}');
    expect(notificationCtx).toContain('aria-label="Dismiss notification"');
    expect(home).toContain("notify(");
    expect(product).toContain("notify(");
    expect(navbar).toContain("notify(");
    expect(adminLayout).toContain("notify(");
  });

  it("wires accessible combobox/listbox search, mobile collapse close, /api/categories, and URL-synced category filter", () => {
    const navbar = read("components/Navbar.jsx");
    const home = read("components/Home.jsx");
    const app = read("App.jsx");

    expect(navbar).toContain('role="combobox"');
    expect(navbar).toContain('role="listbox"');
    expect(navbar).toContain('role="option"');
    expect(navbar).toContain("aria-activedescendant");
    expect(navbar).toContain('"ArrowDown"');
    expect(navbar).toContain('"ArrowUp"');
    expect(navbar).toContain('"Escape"');
    expect(navbar).toContain("mousedown");
    expect(navbar).toContain("closeMobileMenu");
    expect(navbar).toContain('axios.get("/categories")');
    expect(navbar).toContain("safeGetItem");
    expect(navbar).toContain("safeSetItem");
    expect(navbar).not.toContain("DEFAULT_CATEGORIES");

    expect(home).toContain("useSearchParams");
    expect(home).toContain('searchParams.get("category")');
    expect(app).not.toContain("selectedCategory");
  });

  it("delivers FE-016 polish across orders, profile, cart, dashboard, and admin headings", () => {
    const orders = read("components/CustomerOrders.jsx");
    const profile = read("components/CustomerProfile.jsx");
    const cart = read("components/Cart.jsx");
    const dashboard = read("components/AdminDashboard.jsx");
    const adminLayout = read("components/AdminLayout.jsx");
    const appCss = read("App.css");

    expect(orders).toContain("Continue shopping");
    expect(orders).toContain("order.deliveryLine1");
    expect(orders).toContain("order.deliveryPostalCode");
    expect(profile).toContain("confirmPassword");
    expect(profile).toContain("New password and confirmation do not match.");
    expect(cart).toContain("View my orders");
    expect(dashboard).toContain("admin-metric-card--wide");
    expect(appCss).toContain(".admin-metric-card--wide");
    expect(adminLayout).toContain("getAdminHeading");
    expect(adminLayout).toContain("<h1>{heading.title}</h1>");
  });
});
