import { useCallback, useEffect, useRef, useState } from "react";
import { Link } from "react-router-dom";
import API from "../axios";
import { extractApiError } from "../utils/apiError";
import PaginationBar from "./PaginationBar";
import { unwrapPage } from "../utils/pagination";
import { formatCurrency, formatDateTime } from "../utils/formatters";

const CustomerOrders = () => {
  const [orders, setOrders] = useState([]);
  const [pageState, setPageState] = useState({
    page: 0,
    totalPages: 0,
    totalElements: 0,
    first: true,
    last: true,
  });
  const [page, setPage] = useState(0);
  const [isLoading, setIsLoading] = useState(true);
  const [isRefreshing, setIsRefreshing] = useState(false);
  const [error, setError] = useState("");
  const inFlightRef = useRef(false);
  const controllerRef = useRef(null);

  const loadOrders = useCallback(async ({ silent = false } = {}) => {
    if (inFlightRef.current) {
      return;
    }
    inFlightRef.current = true;
    const controller = new AbortController();
    controllerRef.current = controller;

    if (silent) {
      setIsRefreshing(true);
    } else {
      setIsLoading(true);
    }

    try {
      const response = await API.get("/orders", {
        params: { page, size: 10 },
        signal: controller.signal,
      });
      if (!controller.signal.aborted) {
        const parsed = unwrapPage(response.data);
        setOrders(parsed.content);
        setPageState({
          page: parsed.page,
          totalPages: parsed.totalPages,
          totalElements: parsed.totalElements,
          first: parsed.first,
          last: parsed.last,
        });
        setError("");
      }
    } catch (requestError) {
      if (requestError.code !== "ERR_CANCELED" && !controller.signal.aborted) {
        // Keep previously loaded orders visible during background refresh failures.
        setError(extractApiError(requestError, "Your orders could not be loaded."));
      }
    } finally {
      inFlightRef.current = false;
      if (controllerRef.current === controller) {
        controllerRef.current = null;
      }
      if (!controller.signal.aborted) {
        setIsLoading(false);
        setIsRefreshing(false);
      }
    }
  }, [page]);

  useEffect(() => {
    void loadOrders({ silent: false });
    const intervalId = window.setInterval(() => {
      if (document.visibilityState === "visible") {
        void loadOrders({ silent: true });
      }
    }, 30_000);
    return () => {
      window.clearInterval(intervalId);
      controllerRef.current?.abort();
    };
  }, [loadOrders]);

  return (
    <main className="page-content customer-page">
      <header className="customer-page-heading">
        <div>
          <p className="form-eyebrow">Your account</p>
          <h1>My orders</h1>
          <p>Track the latest status of your ShopSphere purchases.</p>
        </div>
        <div className="customer-heading-actions">
          <Link className="btn btn-outline-secondary" to="/">
            Continue shopping
          </Link>
          <button
            className="btn btn-outline-primary"
            type="button"
            disabled={isLoading || isRefreshing}
            onClick={() => void loadOrders({ silent: orders.length > 0 })}
          >
            {isRefreshing ? "Refreshing…" : "Refresh orders"}
          </button>
        </div>
      </header>
      {error && <p className="notice notice-error" role="alert">{error}</p>}
      {isLoading ? (
        <p className="status-panel" role="status">Loading your orders…</p>
      ) : orders.length === 0 ? (
        <section className="customer-empty-state">
          <i className="bi bi-bag" aria-hidden="true" />
          <h2>No orders yet</h2>
          <p>Your orders and delivery updates will appear here after checkout.</p>
          <Link className="btn btn-primary" to="/">Explore products</Link>
        </section>
      ) : (
        <div className="customer-order-list">
          {orders.map((order) => (
            <article className="customer-order-card" key={order.id}>
              <header className="customer-order-header">
                <div>
                  <p className="form-eyebrow">Order #{order.id}</p>
                  <p>{formatDateTime(order.createdAt)}</p>
                </div>
                <span className={`order-status order-status--${order.status.toLowerCase()}`}>
                  {order.status}
                </span>
              </header>
              <ul className="customer-order-items">
                {order.items.map((item) => (
                  <li key={`${order.id}-${item.productId}`}>
                    <span>{item.productName} <span>× {item.quantity}</span></span>
                    <strong>{formatCurrency(item.unitPrice * item.quantity)}</strong>
                  </li>
                ))}
              </ul>
              <div className="customer-order-footer">
                <span className="customer-order-address">
                  Delivering to {order.recipientName} ({order.deliveryPhone}) · {order.deliveryLine1}
                  {order.deliveryLine2 ? `, ${order.deliveryLine2}` : ""}, {order.deliveryCity},{" "}
                  {order.deliveryRegion} {order.deliveryPostalCode}, {order.deliveryCountry}
                </span>
                <strong>Total {formatCurrency(order.total)}</strong>
              </div>
            </article>
          ))}
        </div>
      )}
      <PaginationBar
        page={pageState.page}
        totalPages={pageState.totalPages}
        totalElements={pageState.totalElements}
        first={pageState.first}
        last={pageState.last}
        isBusy={isLoading || isRefreshing}
        label="Order history pagination"
        onPageChange={setPage}
      />
    </main>
  );
};

export default CustomerOrders;
