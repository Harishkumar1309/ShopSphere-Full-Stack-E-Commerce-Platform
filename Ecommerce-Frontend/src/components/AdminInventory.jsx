import { useCallback, useContext, useEffect, useMemo, useRef, useState } from "react";
import API from "../axios";
import AppContext from "../Context/Context";
import { extractApiError } from "../utils/apiError";
import { fetchAllPages } from "../utils/pagination";

const AdminInventory = () => {
  const { refreshData } = useContext(AppContext);
  const [products, setProducts] = useState([]);
  const [viewMode, setViewMode] = useState("all");
  const [thresholdInput, setThresholdInput] = useState("5");
  const [debouncedThreshold, setDebouncedThreshold] = useState(5);
  const [searchInput, setSearchInput] = useState("");
  const [debouncedSearch, setDebouncedSearch] = useState("");
  const [drafts, setDrafts] = useState({});
  const [isLoading, setIsLoading] = useState(true);
  const [savingId, setSavingId] = useState(null);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  const abortRef = useRef(null);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setDebouncedSearch(searchInput.trim().toLowerCase());
    }, 250);
    return () => window.clearTimeout(timer);
  }, [searchInput]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      const trimmed = thresholdInput.trim();
      if (trimmed === "") {
        setError("Enter a low-stock threshold between 0 and 1000.");
        return;
      }
      const parsed = Number(trimmed);
      if (!Number.isInteger(parsed) || parsed < 0 || parsed > 1000) {
        setError("Low-stock threshold must be a whole number between 0 and 1000.");
        return;
      }
      setError("");
      setDebouncedThreshold(parsed);
    }, 300);
    return () => window.clearTimeout(timer);
  }, [thresholdInput]);

  const loadInventory = useCallback(async () => {
    abortRef.current?.abort();
    const controller = new AbortController();
    abortRef.current = controller;
    setIsLoading(true);
    setError("");
    try {
      const items = viewMode === "low"
        ? (await API.get("/admin/inventory", {
            params: { lowStockThreshold: debouncedThreshold },
            signal: controller.signal,
          })).data
        : await fetchAllPages(API, "/products", { size: 100, signal: controller.signal });
      if (!controller.signal.aborted) {
        const sorted = viewMode === "low"
          ? items
          : [...items].sort((a, b) => a.stockQuantity - b.stockQuantity);
        setProducts(sorted);
        setDrafts(Object.fromEntries(sorted.map((product) => [
          product.id,
          { stockQuantity: String(product.stockQuantity), productAvailable: product.productAvailable },
        ])));
      }
    } catch (requestError) {
      if (requestError.code !== "ERR_CANCELED" && !controller.signal.aborted) {
        setError(extractApiError(requestError, "Inventory could not be loaded."));
      }
    } finally {
      if (!controller.signal.aborted) {
        setIsLoading(false);
      }
    }
  }, [debouncedThreshold, viewMode]);

  useEffect(() => {
    void loadInventory();
    return () => abortRef.current?.abort();
  }, [loadInventory]);

  const visibleProducts = useMemo(() => {
    if (!debouncedSearch) {
      return products;
    }
    return products.filter((product) =>
      [product.name, product.brand, product.model, product.category]
        .filter(Boolean)
        .some((field) => String(field).toLowerCase().includes(debouncedSearch))
    );
  }, [debouncedSearch, products]);

  const updateStock = async (productId) => {
    const draft = drafts[productId];
    const rawQty = String(draft?.stockQuantity ?? "").trim();
    if (rawQty === "" || !/^\d+$/.test(rawQty)) {
      setError("Enter a valid non-negative whole number for stock quantity before saving.");
      setMessage("");
      return;
    }
    const parsedQty = Number(rawQty);

    setSavingId(productId);
    setError("");
    setMessage("");
    try {
      const response = await API.put(`/admin/inventory/${productId}`, {
        stockQuantity: parsedQty,
        productAvailable: Boolean(draft.productAvailable),
      });
      setProducts((current) => {
        const updated = current.map((product) => (product.id === productId ? response.data : product));
        return viewMode === "low"
          ? updated.filter((product) => product.stockQuantity <= debouncedThreshold)
          : updated;
      });
      setDrafts((current) => ({
        ...current,
        [productId]: {
          stockQuantity: String(response.data.stockQuantity),
          productAvailable: response.data.productAvailable,
        },
      }));
      await refreshData();
      setMessage("Inventory updated.");
    } catch (requestError) {
      setError(extractApiError(requestError, "Inventory could not be updated."));
    } finally {
      setSavingId(null);
    }
  };

  return (
    <section>
      <header className="admin-section-heading">
        <div>
          <p className="form-eyebrow">Operations</p>
          <h2>Inventory</h2>
          <p>Review stock levels across your catalog or filter down to low-stock items.</p>
        </div>
        <div className="d-flex flex-wrap gap-2 align-items-end">
          <div className="btn-group" role="group" aria-label="Inventory view filter">
            <button
              type="button"
              className={`btn btn-sm ${viewMode === "all" ? "btn-primary" : "btn-outline-primary"}`}
              aria-pressed={viewMode === "all"}
              onClick={() => setViewMode("all")}
            >
              All products
            </button>
            <button
              type="button"
              className={`btn btn-sm ${viewMode === "low" ? "btn-primary" : "btn-outline-primary"}`}
              aria-pressed={viewMode === "low"}
              onClick={() => setViewMode("low")}
            >
              Low stock only
            </button>
          </div>
          {viewMode === "low" && (
            <label className="threshold-control">
              Low-stock threshold
              <input
                className="form-control"
                type="number"
                min="0"
                max="1000"
                step="1"
                value={thresholdInput}
                onChange={(event) => setThresholdInput(event.target.value)}
              />
            </label>
          )}
          <label className="threshold-control">
            Search catalog
            <input
              className="form-control"
              type="search"
              placeholder="Name, model…"
              value={searchInput}
              onChange={(event) => setSearchInput(event.target.value)}
            />
          </label>
        </div>
      </header>
      {message && <p className="notice notice-success" role="status">{message}</p>}
      {error && <p className="notice notice-error" role="alert">{error}</p>}
      <section className="admin-panel">
        {isLoading ? (
          <p className="status-panel" role="status">Loading inventory…</p>
        ) : (
          <div className="admin-table-wrap">
            <table className="admin-table">
              <thead>
                <tr><th>Product</th><th>Current stock</th><th>New quantity</th><th>Store availability</th><th /></tr>
              </thead>
              <tbody>
                {visibleProducts.map((product) => (
                  <tr key={product.id}>
                    <td>
                      <span className="admin-cell-stack">
                        <strong>{product.name}</strong>
                        <small>{product.category} · {product.model}</small>
                      </span>
                    </td>
                    <td><span className={product.stockQuantity <= 2 ? "inventory-critical" : ""}>{product.stockQuantity}</span></td>
                    <td>
                      <label className="visually-hidden" htmlFor={`stock-${product.id}`}>New stock for {product.name}</label>
                      <input
                        id={`stock-${product.id}`}
                        className="form-control inventory-quantity-input"
                        type="number"
                        min="0"
                        step="1"
                        value={drafts[product.id]?.stockQuantity ?? ""}
                        onChange={(event) =>
                          setDrafts((current) => ({
                            ...current,
                            [product.id]: { ...current[product.id], stockQuantity: event.target.value },
                          }))
                        }
                      />
                    </td>
                    <td>
                      <label className="inventory-availability">
                        <input
                          type="checkbox"
                          checked={drafts[product.id]?.productAvailable ?? false}
                          onChange={(event) =>
                            setDrafts((current) => ({
                              ...current,
                              [product.id]: { ...current[product.id], productAvailable: event.target.checked },
                            }))
                          }
                        />
                        Available
                      </label>
                    </td>
                    <td>
                      <button
                        className="btn btn-sm btn-primary"
                        type="button"
                        disabled={savingId === product.id}
                        onClick={() => void updateStock(product.id)}
                      >
                        {savingId === product.id ? "Saving…" : "Save"}
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
            {visibleProducts.length === 0 && (
              <p className="admin-empty">
                {debouncedSearch
                  ? "No products match your search."
                  : viewMode === "low"
                    ? `No products are at or below ${debouncedThreshold} units.`
                    : "No products found."}
              </p>
            )}
          </div>
        )}
      </section>
    </section>
  );
};

export default AdminInventory;
