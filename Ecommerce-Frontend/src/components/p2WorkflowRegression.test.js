import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { describe, expect, it } from "vitest";
import { extractApiError } from "../utils/apiError";
import {
  getCartStorageKey,
  reconcileCartWithCatalog,
  sanitizeCartItems,
} from "../utils/cartState";
import {
  MAX_IMAGE_BYTES,
  validateProductImage,
} from "../utils/productImageValidation";

const srcDir = resolve(process.cwd(), "src");
const read = (relativePath) => readFileSync(resolve(srcDir, relativePath), "utf-8");

describe("P2 cart isolation and reconciliation", () => {
  it("isolates storage keys per account and guest", () => {
    expect(getCartStorageKey(null)).toBe("cart:guest");
    expect(getCartStorageKey({ id: 7 })).toBe("cart:user:7");
    expect(getCartStorageKey({ id: 9 })).toBe("cart:user:9");
  });

  it("sanitizes invalid cart entries", () => {
    expect(
      sanitizeCartItems([
        { id: "1", quantity: "2", price: 100 },
        { id: "bad", quantity: 1 },
        { id: 2, quantity: 0 },
        null,
      ])
    ).toEqual([{ id: 1, quantity: 2, price: 100 }]);
  });

  it("prunes deleted products, refreshes prices, and clamps quantities to stock", () => {
    const staleCart = [
      { id: 1, name: "Phone", price: 1, quantity: 5, stockQuantity: 10, productAvailable: true },
      { id: 2, name: "Deleted Item", price: 500, quantity: 1, stockQuantity: 5, productAvailable: true },
    ];
    const catalog = [
      { id: 1, name: "Phone", price: 17999, stockQuantity: 2, productAvailable: true },
    ];
    const { nextCart, notice } = reconcileCartWithCatalog(staleCart, catalog);
    expect(nextCart).toHaveLength(1);
    expect(nextCart[0].price).toBe(17999);
    expect(nextCart[0].quantity).toBe(2);
    expect(notice).toContain("1 unavailable item was removed");
    expect(notice).toContain("adjusted to match current stock");
  });
});

describe("P2 API error and image validation helpers", () => {
  it("extracts ProblemDetail messages without returning [object Object]", () => {
    expect(
      extractApiError({
        response: { data: { detail: "Not enough stock.", status: 409 } },
      })
    ).toBe("Not enough stock.");
    expect(
      extractApiError({
        response: { data: { fieldErrors: { enabled: "must not be null" }, detail: "Invalid." } },
      })
    ).toBe("must not be null");
    expect(
      extractApiError({ response: { data: { status: 500, error: "Error" } } }, "Fallback")
    ).toBe("Fallback");
  });

  it("validates allowed product image MIME types and 5 MB size cap", () => {
    expect(validateProductImage({ type: "image/jpeg", size: 1000 })).toBe("");
    expect(validateProductImage({ type: "image/jpg", size: 1000 })).toBe("");
    expect(validateProductImage({ type: "image/png", size: 1000 })).toBe("");
    expect(validateProductImage({ type: "image/svg+xml", size: 1000 })).toContain("JPEG, PNG, GIF, or WEBP");
    expect(validateProductImage({ type: "image/png", size: MAX_IMAGE_BYTES + 1 })).toContain("5 MB");
    expect(validateProductImage(null)).toContain("Choose a product image");
  });
});

describe("P2 frontend workflow contracts", () => {
  it("stops guest /api/auth/me polling and isolates cart on logout", () => {
    const authCtx = read("Context/AuthContext.jsx");
    const appCtx = read("Context/Context.jsx");
    expect(authCtx).toMatch(/if\s*\(!user\)\s*\{\s*return undefined;/);
    expect(appCtx).toContain("safeRemoveItem(`cart:user:${previousUserId}`)");
    expect(appCtx).toContain("reconcileCartWithCatalog");
  });

  it("supports silent polling and abort cleanup in CustomerOrders", () => {
    const orders = read("components/CustomerOrders.jsx");
    expect(orders).toContain("silent = false");
    expect(orders).toContain("inFlightRef");
    expect(orders).toContain("AbortController");
    expect(orders).toContain("controllerRef.current?.abort()");
  });

  it("fixes profile sync, stale edit ID, country maxLength, and double-submit guards", () => {
    const profile = read("components/CustomerProfile.jsx");
    expect(profile).toContain("await refreshUser()");
    expect(profile).toContain('field === "country" ? 80 : 100');
    expect(profile).toContain("if (editingAddressId === id)");
    expect(profile).toContain("isSavingProfile");
    expect(profile).toContain("isSavingPassword");
    expect(profile).toContain("isSavingAddress");
    expect(profile).toContain("ConfirmDialog");
  });

  it("defaults AdminInventory to all products with debounced search and safe integer validation", () => {
    const inv = read("components/AdminInventory.jsx");
    expect(inv).toContain('useState("all")');
    expect(inv).toContain("Low stock only");
    expect(inv).toContain("/^\\d+$/");
    expect(inv).toContain("AbortController");
    expect(inv).toContain("await refreshData()");
  });

  it("uses ConfirmDialog, shared validation, and hides Add-to-cart for admins", () => {
    const home = read("components/Home.jsx");
    const product = read("components/Product.jsx");
    const cart = read("components/Cart.jsx");
    const checkoutPopup = read("components/CheckoutPopup.jsx");
    const addProduct = read("components/AddProduct.jsx");
    const updateProduct = read("components/UpdateProduct.jsx");
    const adminProducts = read("components/AdminProducts.jsx");
    const adminCategories = read("components/AdminCategories.jsx");
    const adminOrders = read("components/AdminOrders.jsx");
    const adminCustomers = read("components/AdminCustomers.jsx");

    expect(home).toContain('user?.role === "ADMIN"');
    expect(product).toContain('user?.role !== "ADMIN"');
    expect(cart).toContain("hasUnavailableItems");
    expect(checkoutPopup).toContain("addressError");
    expect(addProduct).toContain("validateProductImage");
    expect(addProduct).toContain('to="/admin/products"');
    expect(updateProduct).toContain("validateProductImage");
    expect(updateProduct).toContain("buildProductSpecifications");
    expect(updateProduct).toContain('to="/admin/products"');

    for (const file of [product, adminProducts, adminCategories, adminOrders, adminCustomers]) {
      expect(file).toContain("ConfirmDialog");
    }
    expect(adminProducts).not.toContain("window.confirm");
    expect(adminOrders).toContain("Delivery address:");
    expect(adminCustomers).toContain("formatCurrency(order.total)");
  });
});
