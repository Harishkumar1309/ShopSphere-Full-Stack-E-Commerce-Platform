import { useContext, useEffect, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import axios from "../axios";
import AppContext from "../Context/Context";
import CheckoutPopup from "./CheckoutPopup";
import placeholderImage from "../assets/product-placeholder.svg";
import { useAuth } from "../Context/useAuth";
import { extractApiError } from "../utils/apiError";
import { formatCurrency } from "../utils/formatters";

const Cart = () => {
  const {
    cart,
    cartNotice,
    clearCartNotice,
    removeFromCart,
    updateCartQuantity,
    clearCart,
    refreshData,
  } = useContext(AppContext);
  const { user, isLoading: isAuthLoading } = useAuth();
  const navigate = useNavigate();
  const [showModal, setShowModal] = useState(false);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [checkoutError, setCheckoutError] = useState("");
  const [confirmation, setConfirmation] = useState("");
  const [addresses, setAddresses] = useState([]);
  const [selectedAddressId, setSelectedAddressId] = useState("");
  const [addressError, setAddressError] = useState("");
  const totalPrice = cart.reduce(
    (total, item) => total + Number(item.price) * item.quantity,
    0
  );

  useEffect(() => {
    let active = true;
    if (user?.role !== "CUSTOMER") {
      setAddresses([]);
      setSelectedAddressId("");
      return undefined;
    }

    axios.get("/addresses")
      .then((response) => {
        if (active) {
          setAddresses(response.data);
          const preferred = response.data.find((address) => address.defaultAddress) || response.data[0];
          setSelectedAddressId(preferred ? String(preferred.id) : "");
          setAddressError("");
        }
      })
      .catch((error) => {
        if (active) {
          console.error("Could not load delivery addresses:", error);
          setAddressError("Saved delivery addresses could not be loaded.");
        }
      });

    return () => {
      active = false;
    };
  }, [user]);

  const hasUnavailableItems = cart.some(
    (item) => !item.productAvailable || Number(item.stockQuantity) < item.quantity
  );

  const handleCheckout = async () => {
    if (hasUnavailableItems) {
      setCheckoutError("Remove or adjust unavailable items before placing your order.");
      return;
    }
    if (!selectedAddressId) {
      setCheckoutError("Choose a delivery address before placing your order.");
      return;
    }
    setIsSubmitting(true);
    setCheckoutError("");
    try {
      await axios.post(
        "/checkout",
        {
          addressId: Number(selectedAddressId),
          items: cart.map(({ id, quantity }) => ({
            productId: Number(id),
            quantity,
          })),
        }
      );
      clearCart();
      await refreshData();
      setShowModal(false);
      setConfirmation("Demo order confirmed. No payment was processed.");
    } catch (error) {
      setCheckoutError(extractApiError(error, "Checkout failed. Your cart has been kept."));
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <main className="page-content cart-page">
      <section className="shopping-cart" aria-labelledby="cart-title">
        <h1 id="cart-title" className="cart-title">Shopping cart</h1>
        {confirmation && (
          <div role="status" className="notice notice-success cart-confirmation">
            <span>{confirmation}</span>
            {user?.role === "CUSTOMER" && (
              <Link className="btn btn-sm btn-outline-primary" to="/orders">
                View my orders
              </Link>
            )}
          </div>
        )}
        {cartNotice && (
          <p role="status" className="notice notice-error">
            {cartNotice}{" "}
            <button type="button" className="btn btn-sm btn-link p-0 align-baseline" onClick={clearCartNotice}>
              Dismiss
            </button>
          </p>
        )}
        {checkoutError && (
          <p role="alert" className="notice notice-error">{checkoutError}</p>
        )}
        {cart.length === 0 ? (
          <div className="empty-cart">
            <p>Your cart is empty.</p>
            <Link className="btn btn-outline-primary" to="/">Browse products</Link>
          </div>
        ) : (
          <>
            <ul className="cart-items">
              {cart.map((item) => (
                <li className="cart-item" key={item.id}>
                  <img
                    className="cart-item-image"
                    src={
                      item.imageName
                        ? `${axios.defaults.baseURL}/product/${item.id}/image`
                        : placeholderImage
                    }
                    alt=""
                    loading="lazy"
                    onError={(event) => {
                      event.currentTarget.onerror = null;
                      event.currentTarget.src = placeholderImage;
                    }}
                  />
                  <div className="cart-item-description">
                    <strong>{item.name}</strong>
                    <span>{item.brand}</span>
                    <span>{formatCurrency(item.price)} each</span>
                    {(!item.productAvailable || Number(item.stockQuantity) < 1) ? (
                      <span className="text-danger">Currently unavailable — remove to check out.</span>
                    ) : Number(item.stockQuantity) < item.quantity ? (
                      <span className="text-danger">Only {item.stockQuantity} left in stock.</span>
                    ) : null}
                  </div>
                  <div className="quantity-control" aria-label={`Quantity for ${item.name}`}>
                    <button
                      type="button"
                      className="quantity-button"
                      aria-label={`Decrease ${item.name} quantity`}
                      disabled={item.quantity <= 1}
                      onClick={() =>
                        updateCartQuantity(item.id, item.quantity - 1)
                      }
                    >
                      <i className="bi bi-dash-lg" aria-hidden="true" />
                    </button>
                    <output aria-label="Quantity">{item.quantity}</output>
                    <button
                      type="button"
                      className="quantity-button"
                      aria-label={`Increase ${item.name} quantity`}
                      disabled={item.quantity >= item.stockQuantity}
                      onClick={() =>
                        updateCartQuantity(item.id, item.quantity + 1)
                      }
                    >
                      <i className="bi bi-plus-lg" aria-hidden="true" />
                    </button>
                  </div>
                  <strong className="cart-line-total">
                    {formatCurrency(Number(item.price) * item.quantity)}
                  </strong>
                  <button
                    type="button"
                    className="remove-button"
                    onClick={() => removeFromCart(item.id)}
                    aria-label={`Remove ${item.name} from cart`}
                  >
                    Remove
                  </button>
                </li>
              ))}
            </ul>
            <div className="cart-summary">
              <strong>Total</strong>
              <strong>{formatCurrency(totalPrice)}</strong>
            </div>
            <button
              type="button"
              className="btn btn-primary checkout-button"
              onClick={() => {
                setCheckoutError("");
                if (!user && !isAuthLoading) {
                  navigate("/login", { state: { from: { pathname: "/cart" } } });
                } else if (user?.role === "CUSTOMER") {
                  setShowModal(true);
                }
              }}
              disabled={isAuthLoading || user?.role === "ADMIN" || hasUnavailableItems}
            >
              {isAuthLoading
                ? "Checking account…"
                : hasUnavailableItems
                  ? "Adjust unavailable items to checkout"
                  : user?.role === "CUSTOMER"
                  ? "Continue to checkout"
                  : user?.role === "ADMIN"
                    ? "Checkout is for customer accounts"
                    : "Sign in to checkout"}
            </button>
            {addressError && <p className="notice notice-error" role="alert">{addressError}</p>}
          </>
        )}
      </section>
      <CheckoutPopup
        show={showModal}
        handleClose={() => setShowModal(false)}
        cartItems={cart}
        totalPrice={formatCurrency(totalPrice)}
        addresses={addresses}
        addressError={addressError}
        selectedAddressId={selectedAddressId}
        onSelectAddress={setSelectedAddressId}
        handleCheckout={handleCheckout}
        isSubmitting={isSubmitting}
        error={checkoutError}
      />
    </main>
  );
};

export default Cart;
