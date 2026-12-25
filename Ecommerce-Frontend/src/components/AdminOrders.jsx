import { Fragment, useCallback, useEffect, useState } from "react";
import API from "../axios";
import ConfirmDialog from "./ConfirmDialog";
import PaginationBar from "./PaginationBar";
import { extractApiError } from "../utils/apiError";
import { formatCurrency, formatDate } from "../utils/formatters";
import { unwrapPage } from "../utils/pagination";

const NEXT_STATUSES = {
  PENDING: ["CONFIRMED", "CANCELLED"],
  CONFIRMED: ["PROCESSING", "CANCELLED"],
  PROCESSING: ["SHIPPED", "CANCELLED"],
  SHIPPED: ["DELIVERED"],
  DELIVERED: [],
  CANCELLED: [],
};

const AdminOrders = () => {
  const [orders, setOrders] = useState([]);
  const [pageState, setPageState] = useState({
    page: 0,
    totalPages: 0,
    totalElements: 0,
    first: true,
    last: true,
  });
  const [page, setPage] = useState(0);
  const [expandedId, setExpandedId] = useState(null);
  const [pendingCancel, setPendingCancel] = useState(null);
  const [isUpdating, setIsUpdating] = useState(false);
  const [error, setError] = useState("");

  const loadOrders = useCallback(async () => {
    try {
      const response = await API.get("/admin/orders", { params: { page, size: 15 } });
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
    } catch (requestError) {
      setError(extractApiError(requestError, "Orders could not be loaded."));
    }
  }, [page]);

  useEffect(() => {
    void loadOrders();
    const intervalId = window.setInterval(() => {
      if (document.visibilityState === "visible") {
        void loadOrders();
      }
    }, 30_000);
    return () => window.clearInterval(intervalId);
  }, [loadOrders]);

  const applyStatusUpdate = async (orderId, status) => {
    setIsUpdating(true);
    setError("");
    try {
      const response = await API.put(`/admin/orders/${orderId}/status`, { status });
      setOrders((current) => current.map((order) => (order.id === orderId ? response.data : order)));
      setPendingCancel(null);
    } catch (requestError) {
      setPendingCancel(null);
      setError(extractApiError(requestError, "Order status could not be updated."));
    } finally {
      setIsUpdating(false);
    }
  };

  const handleStatusSelect = (order, nextStatus) => {
    if (nextStatus === "CANCELLED") {
      setPendingCancel(order);
      return;
    }
    void applyStatusUpdate(order.id, nextStatus);
  };

  return (
    <section>
      <header className="admin-section-heading">
        <div>
          <p className="form-eyebrow">Fulfillment</p>
          <h2>Orders</h2>
          <p>Review customer purchases and keep delivery status current.</p>
        </div>
        <button className="btn btn-outline-primary" type="button" onClick={() => void loadOrders()}>Refresh</button>
      </header>
      {error && <p className="notice notice-error" role="alert">{error}</p>}
      <section className="admin-panel">
        <div className="admin-table-wrap">
          <table className="admin-table">
            <thead>
              <tr><th>Order</th><th>Customer &amp; delivery</th><th>Items</th><th>Total</th><th>Placed</th><th>Status</th></tr>
            </thead>
            <tbody>
              {orders.map((order) => {
                const isExpanded = expandedId === order.id;
                return (
                  <Fragment key={order.id}>
                    <tr>
                      <td>
                        <button
                          type="button"
                          className="btn btn-sm btn-link p-0"
                          aria-expanded={isExpanded}
                          onClick={() => setExpandedId(isExpanded ? null : order.id)}
                        >
                          #{order.id} {isExpanded ? "▴" : "▾"}
                        </button>
                      </td>
                      <td>
                        <span className="admin-cell-stack">
                          <strong>{order.customerName}</strong>
                          <small>{order.customerEmail}</small>
                          <small>{order.recipientName}, {order.deliveryCity}</small>
                        </span>
                      </td>
                      <td>{order.items.reduce((count, item) => count + item.quantity, 0)}</td>
                      <td>{formatCurrency(order.total)}</td>
                      <td>{formatDate(order.createdAt)}</td>
                      <td>
                        <label className="visually-hidden" htmlFor={`order-status-${order.id}`}>Update status for order {order.id}</label>
                        <select
                          id={`order-status-${order.id}`}
                          className="form-select admin-status-select"
                          value={order.status}
                          disabled={isUpdating || NEXT_STATUSES[order.status].length === 0}
                          onChange={(event) => handleStatusSelect(order, event.target.value)}
                        >
                          <option value={order.status}>{order.status}</option>
                          {NEXT_STATUSES[order.status].map((status) => <option value={status} key={status}>{status}</option>)}
                        </select>
                      </td>
                    </tr>
                    {isExpanded && (
                      <tr>
                        <td colSpan={6}>
                          <div className="p-2">
                            <p className="mb-1">
                              <strong>Delivery address:</strong>{" "}
                              {order.recipientName} ({order.deliveryPhone}) · {order.deliveryLine1}
                              {order.deliveryLine2 ? `, ${order.deliveryLine2}` : ""}, {order.deliveryCity},{" "}
                              {order.deliveryRegion} {order.deliveryPostalCode}, {order.deliveryCountry}
                            </p>
                            <ul className="mb-0">
                              {order.items.map((item) => (
                                <li key={`${order.id}-${item.productId}`}>
                                  {item.productName} × {item.quantity} — {formatCurrency(item.unitPrice * item.quantity)}
                                </li>
                              ))}
                            </ul>
                          </div>
                        </td>
                      </tr>
                    )}
                  </Fragment>
                );
              })}
            </tbody>
          </table>
          {orders.length === 0 && <p className="admin-empty">No customer orders have been placed yet.</p>}
        </div>
        <PaginationBar
          page={pageState.page}
          totalPages={pageState.totalPages}
          totalElements={pageState.totalElements}
          first={pageState.first}
          last={pageState.last}
          label="Admin orders pagination"
          onPageChange={setPage}
        />
      </section>
      <ConfirmDialog
        show={Boolean(pendingCancel)}
        title="Cancel order"
        message={
          pendingCancel
            ? `Cancel order #${pendingCancel.id} for ${pendingCancel.customerName}? This is irreversible and restores stock for eligible active products.`
            : ""
        }
        confirmLabel="Cancel order"
        isBusy={isUpdating}
        onCancel={() => setPendingCancel(null)}
        onConfirm={() => pendingCancel && void applyStatusUpdate(pendingCancel.id, "CANCELLED")}
      />
    </section>
  );
};

export default AdminOrders;
