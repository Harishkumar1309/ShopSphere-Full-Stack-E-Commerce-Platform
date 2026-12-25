import { useCallback, useContext, useEffect, useState } from "react";
import { Link } from "react-router-dom";
import API from "../axios";
import AppContext from "../Context/Context";
import ConfirmDialog from "./ConfirmDialog";
import PaginationBar from "./PaginationBar";
import { extractApiError } from "../utils/apiError";
import { formatCurrency } from "../utils/formatters";
import { unwrapPage } from "../utils/pagination";

const AdminProducts = () => {
  const { refreshData } = useContext(AppContext);
  const [products, setProducts] = useState([]);
  const [pageState, setPageState] = useState({
    page: 0,
    totalPages: 0,
    totalElements: 0,
    first: true,
    last: true,
  });
  const [page, setPage] = useState(0);
  const [productToDelete, setProductToDelete] = useState(null);
  const [isDeleting, setIsDeleting] = useState(false);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");

  const loadProducts = useCallback(async () => {
    setError("");
    try {
      const response = await API.get("/products", { params: { page, size: 15, sort: "id,asc" } });
      const parsed = unwrapPage(response.data);
      setProducts(parsed.content);
      setPageState({
        page: parsed.page,
        totalPages: parsed.totalPages,
        totalElements: parsed.totalElements,
        first: parsed.first,
        last: parsed.last,
      });
    } catch (requestError) {
      setError(extractApiError(requestError, "Products could not be loaded."));
    }
  }, [page]);

  useEffect(() => {
    void loadProducts();
  }, [loadProducts]);

  const confirmDelete = async () => {
    if (!productToDelete || isDeleting) return;
    setIsDeleting(true);
    setError("");
    setMessage("");
    try {
      await API.delete(`/product/${productToDelete.id}`);
      setProducts((current) => current.filter((item) => item.id !== productToDelete.id));
      await refreshData();
      setMessage(`“${productToDelete.name}” deleted.`);
      setProductToDelete(null);
    } catch (requestError) {
      setProductToDelete(null);
      setError(extractApiError(requestError, "Product could not be deleted."));
    } finally {
      setIsDeleting(false);
    }
  };

  return (
    <section>
      <header className="admin-section-heading">
        <div>
          <p className="form-eyebrow">Catalog</p>
          <h2>Products</h2>
          <p>Maintain the items shown in the ShopSphere storefront.</p>
        </div>
        <Link className="btn btn-primary" to="/admin/products/new">
          <i className="bi bi-plus-lg" aria-hidden="true" /> Add product
        </Link>
      </header>
      {message && <p className="notice notice-success" role="status">{message}</p>}
      {error && <p className="notice notice-error" role="alert">{error}</p>}
      <section className="admin-panel">
        <div className="admin-table-wrap">
          <table className="admin-table">
            <thead>
              <tr><th>Product</th><th>Category</th><th>Price</th><th>Stock</th><th>Availability</th><th>Actions</th></tr>
            </thead>
            <tbody>
              {products.map((product) => (
                <tr key={product.id}>
                  <td>
                    <div className="admin-product-cell">
                      <img src={product.imageName ? `${API.defaults.baseURL}/product/${product.id}/image` : "/shopsphere.svg"} alt="" />
                      <span><strong>{product.name}</strong><small>{product.brand} · {product.model}</small></span>
                    </div>
                  </td>
                  <td>{product.category}</td>
                  <td>{formatCurrency(product.price)}</td>
                  <td>{product.stockQuantity}</td>
                  <td>{product.productAvailable ? "Active" : "Unavailable"}</td>
                  <td>
                    <div className="admin-row-actions">
                      <Link className="btn btn-sm btn-outline-primary" to={`/admin/products/${product.id}/edit`}>Edit</Link>
                      <button
                        className="btn btn-sm btn-outline-danger"
                        type="button"
                        onClick={() => setProductToDelete(product)}
                      >
                        Delete
                      </button>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          {products.length === 0 && <p className="admin-empty">No products found.</p>}
        </div>
        <PaginationBar
          page={pageState.page}
          totalPages={pageState.totalPages}
          totalElements={pageState.totalElements}
          first={pageState.first}
          last={pageState.last}
          label="Admin products pagination"
          onPageChange={setPage}
        />
      </section>
      <ConfirmDialog
        show={Boolean(productToDelete)}
        title="Delete product"
        message={productToDelete ? `Delete “${productToDelete.name}”? This cannot be undone.` : ""}
        confirmLabel="Delete product"
        isBusy={isDeleting}
        onCancel={() => setProductToDelete(null)}
        onConfirm={() => void confirmDelete()}
      />
    </section>
  );
};

export default AdminProducts;
