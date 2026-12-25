import axios from "axios";
import { resolveApiBaseUrl } from "./utils/apiBaseUrl";

const API = axios.create({
  baseURL: resolveApiBaseUrl({
    envBaseUrl: import.meta.env.VITE_API_BASE_URL,
    isProd: import.meta.env.PROD,
    location: typeof window !== "undefined" ? window.location : undefined,
  }),
  withCredentials: true,
  withXSRFToken: true,
  xsrfCookieName: "XSRF-TOKEN",
  xsrfHeaderName: "X-XSRF-TOKEN",
});

export default API;
