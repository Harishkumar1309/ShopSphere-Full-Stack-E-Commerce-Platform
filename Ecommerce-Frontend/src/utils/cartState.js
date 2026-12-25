export const getCartStorageKey = (user) =>
  user?.id ? `cart:user:${user.id}` : "cart:guest";

export const sanitizeCartItems = (raw) => {
  if (!Array.isArray(raw)) {
    return [];
  }
  return raw
    .filter(
      (item) =>
        item &&
        Number.isInteger(Number(item.id)) &&
        Number.isInteger(Number(item.quantity)) &&
        Number(item.quantity) > 0
    )
    .map((item) => ({
      ...item,
      id: Number(item.id),
      quantity: Number(item.quantity),
    }));
};

export const reconcileCartWithCatalog = (currentCart, catalog) => {
  let removedCount = 0;
  let adjustedCount = 0;
  const nextCart = [];
  for (const item of currentCart) {
    const currentProduct = catalog.find(
      (product) => String(product.id) === String(item.id)
    );
    if (!currentProduct) {
      removedCount += 1;
      continue;
    }
    const stock = Number(currentProduct.stockQuantity) || 0;
    const isAvailable = Boolean(currentProduct.productAvailable) && stock > 0;
    const nextQuantity = isAvailable ? Math.min(item.quantity, stock) : item.quantity;
    if (isAvailable && nextQuantity !== item.quantity) {
      adjustedCount += 1;
    }
    nextCart.push({
      ...currentProduct,
      quantity: Math.max(1, nextQuantity),
    });
  }

  const parts = [];
  if (removedCount > 0) {
    parts.push(
      `${removedCount} unavailable ${removedCount === 1 ? "item was" : "items were"} removed from your cart.`
    );
  }
  if (adjustedCount > 0) {
    parts.push("Some cart quantities were adjusted to match current stock.");
  }
  return { nextCart, notice: parts.join(" ") };
};
