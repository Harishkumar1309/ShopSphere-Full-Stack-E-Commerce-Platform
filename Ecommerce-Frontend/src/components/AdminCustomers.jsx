import { useCallback, useEffect, useState } from "react";
import API from "../axios";
import ConfirmDialog from "./ConfirmDialog";
import PaginationBar from "./PaginationBar";
import { extractApiError } from "../utils/apiError";
import { formatCurrency, formatDate } from "../utils/formatters";
import { unwrapPage } from "../utils/pagination";

const AdminCustomers = () => {
  const [customers, setCustomers] = useState([]);
  const [pageState, setPageState] = useState({
    page: 0,
    totalPages: 0,
    totalElements: 0,
    first: true,
    last: true,
  });
  const [page, setPage] = useState(0);
  const [selectedCustomer, setSelectedCustomer] = useState(null);
  const [customerToDisable, setCustomerToDisable] = useState(null);
  const [isUpdating, setIsUpdating] = useState(false);
  const [error, setError] = useState("");

  const loadCustomers = useCallback(async () => {
    setError("");
    try {
      const response = await API.get("/admin/customers", { params: { page, size: 15 } });
      const parsed = unwrapPage(response.data);
      setCustomers(parsed.content);
      setPageState({
        page: parsed.page,
        totalPages: parsed.totalPages,
        totalElements: parsed.totalElements,
        first: parsed.first,
        last: parsed.last,
      });
    } catch (requestError) {
      setError(extractApiError(requestError, "Customers could not be loaded."));
    }
  }, [page]);

  useEffect(() => {
    void loadCustomers();
  }, [loadCustomers]);

  const viewCustomer = async (customer) => {
    setError("");
    try {
      const response = await API.get(`/admin/customers/${customer.id}`);
      setSelectedCustomer(response.data);
    } catch (requestError) {
      setError(extractApiError(requestError, "Customer details could not be loaded."));
    }
  };

  const applyEnabled = async (customer, enabled) => {
    setIsUpdating(true);
    setError("");
    try {
      const response = await API.put(`/admin/customers/${customer.id}/enabled`, { enabled });
      setCustomers((current) => current.map((item) => (item.id === customer.id ? response.data : item)));
      if (selectedCustomer?.customer.id === customer.id) {
        setSelectedCustomer((current) => ({
          ...current,
          customer: { ...current.customer, enabled: response.data.enabled },
        }));
      }
      setCustomerToDisable(null);
    } catch (requestError) {
      setCustomerToDisable(null);
      setError(extractApiError(requestError, "Customer access could not be updated."));
    } finally {
      setIsUpdating(false);
    }
  };

  const handleToggle = (customer) => {
    if (customer.enabled) {
      setCustomerToDisable(customer);
      return;
    }
    void applyEnabled(customer, true);
  };

  return (
    <section>
      <header className="admin-section-heading">
        <div>
          <p className="form-eyebrow">Accounts</p>
          <h2>Customers</h2>
          <p>Review account activity and manage customer access.</p>
        </div>
      </header>
      {error && <p className="notice notice-error" role="alert">{error}</p>}
      <section className="admin-panel">
        <div className="admin-table-wrap">
          <table className="admin-table">
            <thead>
              <tr><th>Customer</th><th>Phone</th><th>Orders</th><th>Joined</th><th>Access</th><th>Actions</th></tr>
            </thead>
            <tbody>
              {customers.map((customer) => (
                <tr key={customer.id}>
                  <td><span className="admin-cell-stack"><strong>{customer.fullName}</strong><small>{customer.email}</small></span></td>
                  <td>{customer.phone || "—"}</td>
                  <td>{customer.orderCount}</td>
                  <td>{formatDate(customer.createdAt)}</td>
                  <td>{customer.enabled ? "Enabled" : "Disabled"}</td>
                  <td>
                    <div className="admin-row-actions">
                      <button className="btn btn-sm btn-outline-primary" type="button" onClick={() => void viewCustomer(customer)}>Details</button>
                      <button
                        className={`btn btn-sm ${customer.enabled ? "btn-outline-danger" : "btn-outline-success"}`}
                        type="button"
                        disabled={isUpdating}
                        onClick={() => handleToggle(customer)}
                      >
                        {customer.enabled ? "Disable" : "Enable"}
                      </button>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          {customers.length === 0 && <p className="admin-empty">No customer accounts have registered yet.</p>}
        </div>
        <PaginationBar
          page={pageState.page}
          totalPages={pageState.totalPages}
          totalElements={pageState.totalElements}
          first={pageState.first}
          last={pageState.last}
          label="Admin customers pagination"
          onPageChange={setPage}
        />
      </section>
      {selectedCustomer && (
        <section className="admin-panel customer-detail-panel">
          <div className="admin-panel-heading">
            <div>
              <h3>{selectedCustomer.customer.fullName}</h3>
              <p>{selectedCustomer.customer.email} · {selectedCustomer.customer.enabled ? "Enabled" : "Disabled"}</p>
            </div>
            <button className="btn btn-sm btn-outline-secondary" type="button" onClick={() => setSelectedCustomer(null)}>Close</button>
          </div>
          <h4>Delivery addresses</h4>
          {selectedCustomer.addresses.map((address) => (
            <p key={address.id}>{address.recipientName} · {address.line1}, {address.city}, {address.region} {address.postalCode}</p>
          ))}
          {selectedCustomer.addresses.length === 0 && <p className="field-hint">No saved addresses.</p>}
          <h4>Order history</h4>
          {selectedCustomer.orders.map((order) => (
            <p key={order.id}>
              #{order.id} · {order.status} · {formatCurrency(order.total)} · {formatDate(order.createdAt)}
            </p>
          ))}
          {selectedCustomer.orders.length === 0 && <p className="field-hint">No orders yet.</p>}
        </section>
      )}
      <ConfirmDialog
        show={Boolean(customerToDisable)}
        title="Disable customer account"
        message={
          customerToDisable
            ? `Disable “${customerToDisable.fullName}” (${customerToDisable.email})? Their active sessions will be signed out immediately.`
            : ""
        }
        confirmLabel="Disable account"
        isBusy={isUpdating}
        onCancel={() => setCustomerToDisable(null)}
        onConfirm={() => customerToDisable && void applyEnabled(customerToDisable, false)}
      />
    </section>
  );
};

export default AdminCustomers;
