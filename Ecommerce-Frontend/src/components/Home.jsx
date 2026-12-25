import { useCallback, useContext, useEffect, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import axios from "../axios";
import AppContext from "../Context/Context";
import placeholderImage from "../assets/product-placeholder.svg";
import { useAuth } from "../Context/useAuth";
import { useNotifications } from "../Context/useNotifications";
import PaginationBar from "./PaginationBar";
import { unwrapPage } from "../utils/pagination";
import { formatCurrency } from "../utils/formatters";

const Home = () => {
  const { addToCart } = useContext(AppContext);
  const { user } = useAuth();
  const { notify } = useNotifications();
  const [searchParams, setSearchParams] = useSearchParams();
  const selectedCategory = searchParams.get("category")?.trim() || "";

  const [pageState, setPageState] = useState({
    content: [],
    page: 0,
    size: 20,
    totalElements: 0,
    totalPages: 0,
    first: true,
    last: true,
  });
  const [page, setPage] = useState(0);
  const [sort, setSort] = useState("id,asc");
  const [isLoading, setIsLoading] = useState(true);
  const [isError, setIsError] = useState("");

  useEffect(() => {
    setPage(0);
  }, [selectedCategory, sort]);

  const loadProducts = useCallback(async (signal) => {
    setIsLoading(true);
    setIsError("");
    try {
      const params = { page, size: 20, sort };
      if (selectedCategory) {
        params.category = selectedCategory;
      }
      const response = await axios.get("/products", { params, signal });
      if (!signal?.aborted) {
        setPageState(unwrapPage(response.data));
      }
    } catch (error) {
      if (error.code !== "ERR_CANCELED" && !signal?.aborted) {
        setIsError("Products could not be loaded. Check the connection and try again.");
      }
    } finally {
      if (!signal?.aborted) {
        setIsLoading(false);
      }
    }
  }, [page, selectedCategory, sort]);

  useEffect(() => {
    const controller = new AbortController();
    void loadProducts(controller.signal);
    return () => controller.abort();
  }, [loadProducts]);

  const clearCategoryFilter = () => {
    const next = new URLSearchParams(searchParams);
    next.delete("category");
    setSearchParams(next);
  };

  if (isError && pageState.content.length === 0) {
    return (
      <main className="page-content status-panel" role="alert">
        <p>{isError}</p>
        <button className="btn btn-primary" type="button" onClick={() => void loadProducts()}>
          Retry
        </button>
      </main>
    );
  }

  if (isLoading && pageState.content.length === 0) {
    return <main className="page-content status-panel" role="status">Loading products…</main>;
  }

  return (
    <main className="page-content">
      {isError && (
        <p className="notice notice-error" role="alert">{isError}</p>
      )}
      <div className="catalog-toolbar">
        <p className="catalog-count">
          {selectedCategory ? (
            <>
              {selectedCategory}{" "}
              <button
                type="button"
                className="btn btn-sm btn-link p-0 align-baseline"
                onClick={clearCategoryFilter}
              >
                Clear filter
              </button>{" "}
              ·{" "}
            </>
          ) : null}
          {pageState.totalElements} {pageState.totalElements === 1 ? "product" : "products"}
        </p>
        <label className="catalog-sort-control">
          Sort by
          <select
            className="form-select form-select-sm"
            value={sort}
            onChange={(event) => setSort(event.target.value)}
          >
            <option value="id,asc">Featured</option>
            <option value="price,asc">Price: low to high</option>
            <option value="price,desc">Price: high to low</option>
            <option value="name,asc">Name: A to Z</option>
            <option value="releaseDate,desc">Newest first</option>
          </select>
        </label>
      </div>
      {pageState.content.length === 0 ? (
        <div className="status-panel" role="status">
          <p>
            {selectedCategory
              ? `No products are currently listed in “${selectedCategory}”.`
              : "No products available."}
          </p>
          {selectedCategory && (
            <button type="button" className="btn btn-outline-primary" onClick={clearCategoryFilter}>
              Browse all products
            </button>
          )}
        </div>
      ) : (
        <>
          <section className="product-grid" aria-label="Products">
            {pageState.content.map((product) => (
              <article className="product-card" key={product.id}>
                <Link className="product-card-link" to={`/product/${product.id}`}>
                  <img
                    className="product-card-image"
                    src={
                      product.imageName
                        ? `${axios.defaults.baseURL}/product/${product.id}/image`
                        : placeholderImage
                    }
                    alt={product.name}
                    loading="lazy"
                    onError={(event) => {
                      event.currentTarget.onerror = null;
                      event.currentTarget.src = placeholderImage;
                    }}
                  />
                  <div className="product-card-content">
                    <h2>{product.name}</h2>
                    <p className="product-brand">{product.brand}</p>
                    {product.model && <p className="product-model">Model: {product.model}</p>}
                    <p className="product-price">{formatCurrency(product.price)}</p>
                  </div>
                </Link>
                {user?.role === "ADMIN" ? (
                  <Link
                    className="btn btn-outline-primary add-to-cart-button"
                    to={`/admin/products/${product.id}/edit`}
                  >
                    Edit product
                  </Link>
                ) : (
                  <button
                    className="btn btn-primary add-to-cart-button"
                    type="button"
                    disabled={!product.productAvailable || product.stockQuantity < 1}
                    onClick={() => {
                      const added = addToCart(product);
                      notify(
                        added
                          ? `${product.name} added to cart.`
                          : `${product.name} is unavailable or at its stock limit.`,
                        { type: added ? "success" : "error" }
                      );
                    }}
                  >
                    {product.productAvailable && product.stockQuantity > 0
                      ? "Add to cart"
                      : "Out of stock"}
                  </button>
                )}
              </article>
            ))}
          </section>
          <PaginationBar
            page={pageState.page}
            totalPages={pageState.totalPages}
            totalElements={pageState.totalElements}
            first={pageState.first}
            last={pageState.last}
            isBusy={isLoading}
            label="Product catalog pagination"
            onPageChange={setPage}
          />
        </>
      )}
    </main>
  );
};

export default Home;
