export const resolveApiBaseUrl = ({
  envBaseUrl,
  isProd,
  location,
} = {}) => {
  if (typeof envBaseUrl === "string" && envBaseUrl.trim()) {
    return envBaseUrl.trim().replace(/\/+$/, "");
  }
  if (isProd) {
    return "/api";
  }
  // In development, default to same-origin /api so Vite proxies to :8080 without cross-origin cookie issues.
  if (location && location.protocol && location.hostname) {
    return "/api";
  }
  return "/api";
};
