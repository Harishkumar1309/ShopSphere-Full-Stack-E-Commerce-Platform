export const extractApiError = (error, fallback = "Something went wrong. Please try again.") => {
  const data = error?.response?.data;
  if (typeof data === "string" && data.trim()) {
    return data.trim();
  }
  if (data && typeof data === "object") {
    if (data.fieldErrors && typeof data.fieldErrors === "object") {
      const firstMessage = Object.values(data.fieldErrors).find(
        (value) => typeof value === "string" && value.trim()
      );
      if (firstMessage) {
        return firstMessage;
      }
    }
    if (typeof data.detail === "string" && data.detail.trim()) {
      return data.detail.trim();
    }
    if (typeof data.message === "string" && data.message.trim()) {
      return data.message.trim();
    }
  }
  return fallback;
};
