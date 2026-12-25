const getStorage = () => {
  try {
    return typeof window !== "undefined" ? window.localStorage : null;
  } catch {
    return null;
  }
};

export const safeGetItem = (key, fallback = null) => {
  try {
    const storage = getStorage();
    if (!storage) {
      return fallback;
    }
    const value = storage.getItem(key);
    return value === null ? fallback : value;
  } catch {
    return fallback;
  }
};

export const safeSetItem = (key, value) => {
  try {
    const storage = getStorage();
    if (!storage) {
      return false;
    }
    storage.setItem(key, value);
    return true;
  } catch {
    return false;
  }
};

export const safeRemoveItem = (key) => {
  try {
    const storage = getStorage();
    if (!storage) {
      return false;
    }
    storage.removeItem(key);
    return true;
  } catch {
    return false;
  }
};

export const safeGetJson = (key, fallback = null) => {
  const raw = safeGetItem(key, null);
  if (raw === null) {
    return fallback;
  }
  try {
    return JSON.parse(raw);
  } catch {
    return fallback;
  }
};

export const safeSetJson = (key, value) => {
  try {
    return safeSetItem(key, JSON.stringify(value));
  } catch {
    return false;
  }
};
