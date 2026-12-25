import { createContext, useCallback, useEffect, useMemo, useRef, useState } from "react";

const NotificationContext = createContext(null);

const MAX_TOASTS = 4;
const DEFAULT_DURATIONS = {
  success: 4000,
  info: 4000,
  error: 6000,
};

export const NotificationProvider = ({ children }) => {
  const [toasts, setToasts] = useState([]);
  const timersRef = useRef(new Map());
  const nextIdRef = useRef(1);

  const dismiss = useCallback((id) => {
    const timer = timersRef.current.get(id);
    if (timer) {
      window.clearTimeout(timer);
      timersRef.current.delete(id);
    }
    setToasts((current) => current.filter((toast) => toast.id !== id));
  }, []);

  const notify = useCallback((message, { type = "info", duration } = {}) => {
    const text = String(message ?? "").trim();
    if (!text) {
      return null;
    }
    const safeType = type === "success" || type === "error" ? type : "info";
    const autoCloseMs = typeof duration === "number" ? duration : DEFAULT_DURATIONS[safeType];

    let createdId = null;
    setToasts((current) => {
      // Avoid stacking duplicate active notifications.
      if (current.some((toast) => toast.type === safeType && toast.message === text)) {
        return current;
      }
      const id = nextIdRef.current++;
      createdId = id;
      const next = [...current, { id, type: safeType, message: text }];
      if (next.length > MAX_TOASTS) {
        const dropped = next.shift();
        const droppedTimer = timersRef.current.get(dropped.id);
        if (droppedTimer) {
          window.clearTimeout(droppedTimer);
          timersRef.current.delete(dropped.id);
        }
      }
      return next;
    });

    if (createdId !== null && autoCloseMs > 0) {
      const idToClose = createdId;
      const timerId = window.setTimeout(() => {
        timersRef.current.delete(idToClose);
        setToasts((current) => current.filter((toast) => toast.id !== idToClose));
      }, autoCloseMs);
      timersRef.current.set(idToClose, timerId);
    }
    return createdId;
  }, []);

  useEffect(() => {
    const timers = timersRef.current;
    return () => {
      timers.forEach((timerId) => window.clearTimeout(timerId));
      timers.clear();
    };
  }, []);

  const value = useMemo(() => ({ notify, dismiss, toasts }), [dismiss, notify, toasts]);

  return (
    <NotificationContext.Provider value={value}>
      {children}
      <div className="toast-stack" aria-label="Notifications">
        {toasts.map((toast) => (
          <div
            key={toast.id}
            className={`app-toast app-toast--${toast.type}`}
            role={toast.type === "error" ? "alert" : "status"}
            aria-live={toast.type === "error" ? "assertive" : "polite"}
          >
            <i
              className={`bi ${
                toast.type === "success"
                  ? "bi-check-circle-fill"
                  : toast.type === "error"
                    ? "bi-exclamation-triangle-fill"
                    : "bi-info-circle-fill"
              }`}
              aria-hidden="true"
            />
            <span className="app-toast-message">{toast.message}</span>
            <button
              type="button"
              className="app-toast-close"
              aria-label="Dismiss notification"
              onClick={() => dismiss(toast.id)}
            >
              <i className="bi bi-x-lg" aria-hidden="true" />
            </button>
          </div>
        ))}
      </div>
    </NotificationContext.Provider>
  );
};

export default NotificationContext;
