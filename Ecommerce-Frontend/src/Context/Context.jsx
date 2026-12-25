import axios from "../axios";
import { createContext, useCallback, useEffect, useRef, useState } from "react";
import { useAuth } from "./useAuth";
import {
  getCartStorageKey,
  reconcileCartWithCatalog,
  sanitizeCartItems,
} from "../utils/cartState";
import { fetchAllPages } from "../utils/pagination";
import { safeGetJson, safeRemoveItem, safeSetJson } from "../utils/storage";

const readStoredCart = (storageKey) => sanitizeCartItems(safeGetJson(storageKey, []));

const AppContext = createContext({
  data: [],
  isError: "",
  isLoading: false,
  cart: [],
  cartCount: 0,
  cartNotice: "",
  clearCartNotice: () => {},
  addToCart: () => false,
  updateCartQuantity: () => {},
  removeFromCart: () => {},
  clearCart: () => {},
  refreshData: async () => {},
});

export const AppProvider = ({ children }) => {
  const { user, isLoading: isAuthLoading } = useAuth();
  const [data, setData] = useState([]);
  const [isError, setIsError] = useState("");
  const [isLoading, setIsLoading] = useState(true);
  const [activeStorageKey, setActiveStorageKey] = useState("cart:guest");
  const [cart, setCart] = useState(() => readStoredCart("cart:guest"));
  const [cartNotice, setCartNotice] = useState("");
  const previousUserIdRef = useRef(null);
  const cartRef = useRef(cart);

  useEffect(() => {
    cartRef.current = cart;
  }, [cart]);

  // Isolate cart state per authenticated user and clear the previous user's stored cart on logout.
  useEffect(() => {
    if (isAuthLoading) {
      return;
    }
    const nextUserId = user?.id ?? null;
    const previousUserId = previousUserIdRef.current;
    const nextKey = getCartStorageKey(user);

    if (previousUserId !== null && nextUserId === null) {
      safeRemoveItem(`cart:user:${previousUserId}`);
      setCart([]);
      setCartNotice("");
    } else if (nextKey !== activeStorageKey) {
      setCart(readStoredCart(nextKey));
      setCartNotice("");
    }

    previousUserIdRef.current = nextUserId;
    setActiveStorageKey(nextKey);
  }, [activeStorageKey, isAuthLoading, user]);

  const addToCart = (product) => {
    const stock = Number(product?.stockQuantity);
    if (
      user?.role === "ADMIN" ||
      !product?.productAvailable ||
      !Number.isInteger(stock) ||
      stock < 1
    ) {
      return false;
    }

    const existing = cart.find((item) => String(item.id) === String(product.id));
    const quantity = existing?.quantity ?? 0;
    if (quantity >= stock) {
      return false;
    }

    setCart((currentCart) => {
      const currentItem = currentCart.find(
        (item) => String(item.id) === String(product.id)
      );
      if (currentItem) {
        return currentCart.map((item) =>
          String(item.id) === String(product.id)
            ? { ...item, quantity: item.quantity + 1 }
            : item
        );
      }
      return [...currentCart, { ...product, quantity: 1 }];
    });
    return true;
  };

  const updateCartQuantity = (productId, quantity) => {
    setCart((currentCart) =>
      currentCart.map((item) => {
        if (String(item.id) !== String(productId)) {
          return item;
        }
        const stock = Math.max(1, Number(item.stockQuantity) || 0);
        return {
          ...item,
          quantity: Math.min(Math.max(1, Number(quantity) || 1), stock),
        };
      })
    );
  };

  const removeFromCart = (productId) => {
    setCart((currentCart) =>
      currentCart.filter((item) => String(item.id) !== String(productId))
    );
  };

  const clearCart = () => {
    setCart([]);
    setCartNotice("");
  };

  const clearCartNotice = () => setCartNotice("");

  const refreshData = useCallback(async () => {
    setIsLoading(true);
    try {
      const products = await fetchAllPages(axios, "/products", { size: 100 });
      setData(products);
      const { nextCart, notice } = reconcileCartWithCatalog(
        cartRef.current,
        products
      );
      setCart(nextCart);
      if (notice) {
        setCartNotice(notice);
      }
      setIsError("");
    } catch (error) {
      setIsError(error.message);
    } finally {
      setIsLoading(false);
    }
  }, []);

  useEffect(() => {
    void refreshData();
    const refreshVisibleCatalog = () => {
      if (document.visibilityState === "visible") {
        void refreshData();
      }
    };
    const intervalId = window.setInterval(refreshVisibleCatalog, 30_000);
    window.addEventListener("focus", refreshVisibleCatalog);
    document.addEventListener("visibilitychange", refreshVisibleCatalog);
    return () => {
      window.clearInterval(intervalId);
      window.removeEventListener("focus", refreshVisibleCatalog);
      document.removeEventListener("visibilitychange", refreshVisibleCatalog);
    };
  }, [refreshData]);

  useEffect(() => {
    if (isAuthLoading) {
      return;
    }
    safeSetJson(activeStorageKey, cart);
  }, [activeStorageKey, cart, isAuthLoading]);

  const cartCount = cart.reduce((total, item) => total + item.quantity, 0);

  return (
    <AppContext.Provider
      value={{
        data,
        isError,
        isLoading,
        cart,
        cartCount,
        cartNotice,
        clearCartNotice,
        addToCart,
        updateCartQuantity,
        removeFromCart,
        clearCart,
        refreshData,
      }}
    >
      {children}
    </AppContext.Provider>
  );
};

export default AppContext;
