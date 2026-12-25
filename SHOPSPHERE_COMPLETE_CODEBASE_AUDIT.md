# ShopSphere — Complete Codebase & Production-Readiness Audit

**Audit Date:** 2026-12-25  
**Repository:** https://github.com/Harishkumar1309/ShopSphere-Full-Stack-E-Commerce-Platform  
**Audited Commit:** `45ff8d6` (`Implement secure ShopSphere RBAC and documentation`)  
**Audit Mode:** Analysis-only (no existing source, config, dependency, or schema files were modified)  
**Remediation Status:** **P0, P1, P2, P3 & P4 batches remediated on 2026-12-25** — All implementation bugs, security defects, performance issues, and UI/UX/accessibility findings are fixed and verified (40/40 backend tests, 27/27 frontend tests). See [P0](file:///Users/apple/ShopSphere-Full-Stack-E-Commerce-Platform/SHOPSPHERE_P0_REMEDIATION_REPORT.md), [P1](file:///Users/apple/ShopSphere-Full-Stack-E-Commerce-Platform/SHOPSPHERE_P1_REMEDIATION_REPORT.md), [P2](file:///Users/apple/ShopSphere-Full-Stack-E-Commerce-Platform/SHOPSPHERE_P2_REMEDIATION_REPORT.md), [P3](file:///Users/apple/ShopSphere-Full-Stack-E-Commerce-Platform/SHOPSPHERE_P3_REMEDIATION_REPORT.md), and [P4](file:///Users/apple/ShopSphere-Full-Stack-E-Commerce-Platform/SHOPSPHERE_P4_REMEDIATION_REPORT.md). Only P5 production-readiness items (`PR-001`–`PR-006`) remain open.

---

## 1. Executive Summary

ShopSphere is a well-structured full-stack e-commerce demo built with **Spring Boot 3.3.3** (Java 21 target, executed on OpenJDK 23.0.2) and **React 18.2 / Vite 5.2.8**. Its latest commit (`45ff8d6`) introduces meaningful security foundations: BCrypt password hashing, session-based authentication with `HttpOnly` + `SameSite=Lax` cookies, CSRF protection via cookie tokens, explicit RBAC enforcing `CUSTOMER` vs `ADMIN` roles on the server, ownership-scoped address/order queries (preventing basic IDOR), server-side checkout pricing, deadlock-ordered pessimistic locks on checkout stock deduction, image magic-byte validation, and an explicit admin bootstrap mechanism with no hardcoded default password.

However, exhaustive static inspection, build/test execution, and live runtime probing uncovered **51 total findings** (**2 CRITICAL, 10 HIGH, 19 MEDIUM, 14 LOW, 6 INFO**):

- **Critical Security & Error-Handling Defects:**
  1. **Plaintext passwords leaked into server logs (`SEC-001`)** when `MethodArgumentNotValidException` fires on `RegisterRequest` (observed directly in runtime logs during this audit — value redacted).
  2. **Spring Security blocks internal `/error` dispatches (`SEC-002`)**, converting every unauthenticated `400`, `404`, `409`, and `500` response into an empty `HTTP 401 Unauthorized` (`Content-Length: 0`).
- **Systemic API Error Contract Failure (`BE-001`):** No `@RestControllerAdvice`, `server.error.include-message`, or RFC 7807 `ProblemDetail` configuration exists. Specific backend messages are stripped, and `AccountAccess.jsx` / `Cart.jsx` can render `[object Object]`.
- **Data Integrity & Concurrency Bugs (`BE-002`, `BE-003`, `BE-004`, `BE-005`, `DB-001`):** Lost-update race on `ProductService.updateProduct`, double-restock race on `OrderService.updateStatus`, `varchar(255)` vs `maxLength={1000}` mismatch on product descriptions, `OrderLine.productName` (120) vs `Product.name` (255) mismatch, timezone shift subtracting 1 day from `releaseDate` on edit, and missing foreign keys for `Product.category` and `OrderLine.productId`.
- **Frontend Functional & Accessibility Defects (`FE-001`, `FE-002`):** Admin sign-out is completely hidden on viewports `<= 850px`, and `CheckoutPopup` renders light text on a white modal background in dark mode.
- **Production-Readiness Gaps (`PR-001`–`PR-006`):** Demo-only H2 in-memory DB and checkout (clearly separated from bugs below), missing Docker/CI/CD/Actuator/migrations/rate-limiting/pagination, and thin automated test coverage.

### Summary Count by Severity

| Severity | Count | Categories |
| --- | ---: | --- |
| **CRITICAL** | 2 | Security / Error Dispatch / Credential Logging |
| **HIGH** | 10 | Error Contract, Concurrency, Validation, Timezone, DB Integrity, Mobile/Dark-Mode UI, Brute Force, Build |
| **MEDIUM** | 19 | N+1, Performance, Pagination, File/Search Edge Cases, Session/State, UX/Confirmations, LOB Storage |
| **LOW** | 14 | Startup Warnings, Session Noise, Code Hygiene, Formatting, Accessibility, Indexes, Repo Artifacts |
| **INFO** | 6 | Production-Readiness Gaps & Demo-Only Limitations |
| **TOTAL** | **51** | 45 actionable findings + 6 production-readiness limitations |

---

## 2. Existing Technology Stack

| Layer | Technology / Version | Source |
| --- | --- | --- |
| **Backend Language / JDK** | Java 21 target (`<java.version>21</java.version>`); runtime JDK 23.0.2 (Temurin) | `Ecommerce-Backend/pom.xml`, runtime check |
| **Backend Framework** | Spring Boot 3.3.3 (`spring-boot-starter-web`, `data-jpa`, `security`, `validation`) | `Ecommerce-Backend/pom.xml` |
| **ORM / JPA** | Hibernate ORM 6.5.2.Final, Spring Data JPA 3.3.3, HikariCP 5.1.0 | `mvn dependency:tree` |
| **Servlet Container** | Apache Tomcat 10.1.28 (embedded) | `task-12.log`, `mvn dependency:tree` |
| **Security** | Spring Security 6.3.3, BCrypt, Session (`JSESSIONID`), Cookie CSRF (`XSRF-TOKEN`) | `SecurityConfiguration.java` |
| **Database** | H2 2.2.224 in-memory (`jdbc:h2:mem:shopsphere;MODE=MySQL`) | `application.properties` |
| **Build Tool** | Apache Maven 3.9.16 (`mvnw` broken — missing `.mvn/` directory) | `pom.xml`, filesystem |
| **Codegen / Helpers** | Lombok 1.18.34 (optional), JetBrains Annotations (`RELEASE` — deprecated dynamic version) | `pom.xml` |
| **Backend Tests** | JUnit 5.10.3, Spring Boot Test, Spring Security Test, MockMvc, Mockito 5.11.0 | `src/test/java/...` |
| **Frontend Framework** | React 18.2.0, React DOM 18.2.0, React Router DOM 6.22.3 | `Ecommerce-Frontend/package.json` |
| **Bundler / Dev Server** | Vite 5.2.8 with `@vitejs/plugin-react-swc` 3.6.0 | `package.json`, `vite.config.js` |
| **HTTP Client** | Axios 1.6.8 (`withCredentials: true`, `withXSRFToken: true`) | `src/axios.jsx` |
| **UI / Styling** | Bootstrap 5.3.3, React-Bootstrap 2.10.2, Bootstrap Icons 1.11.3, React Icons 5.2.0 (check usage), Sass 1.74.1 (unused), custom `App.css` (1,921 lines) | `package.json`, `src/App.css` |
| **Frontend Tests / Lint** | Vitest 1.6.1, ESLint 8.57.0 (`react`, `react-hooks`, `react-refresh`) | `package.json`, `.eslintrc.json` |
| **Node / npm** | Node.js v24.21.0, npm 11.19.0 | Runtime check |
| **Catalog Generator** | Python script (`Ecommerce-Backend/scripts/generate_catalog.py`) → 124 products, 13 categories | `generate_catalog.py`, `products.json`, `data1.sql` |

---

## 3. Complete Application Architecture

```text
┌─────────────────────────────────────────────────────────────────────────┐
│                    React 18 + Vite SPA (localhost:5173)                  │
│  AuthProvider (session/CSRF poll)  +  AppProvider (catalog + cart LS)   │
│  Storefront: /, /product/:id, /cart, /login, /register, /orders, /profile│
│  Admin Console (/admin/*): Dashboard, Products, Categories, Orders,      │
│                            Customers, Inventory                          │
└─────────────────────────────┬───────────────────────────────────────────┘
                              │ Axios (withCredentials, X-XSRF-TOKEN)
                              ▼
┌─────────────────────────────────────────────────────────────────────────┐
│               Spring Boot 3.3.3 REST API (localhost:8080)                │
│  CORS (frontend-origins) → CSRF (CookieCsrfTokenRepository) →            │
│  Session Auth (HttpSessionSecurityContextRepository) →                   │
│  EnabledAccountFilter (DB role/enabled check) → AuthorizationFilter      │
│  Controllers: Auth, Product, Category, CustomerAccount,                  │
│               CustomerAddress, CustomerOrder, AdminManagement            │
│  Services:    ProductService, OrderService, CategoryManagementService,   │
│               CurrentAccountService                                      │
│  Repos:       ProductRepo, CategoryRepo, CustomerAccountRepo,            │
│               CustomerAddressRepo, CustomerOrderRepo, OrderLineRepo      │
└─────────────────────────────┬───────────────────────────────────────────┘
                              │ Spring Data JPA / Hibernate 6.5
                              ▼
┌─────────────────────────────────────────────────────────────────────────┐
│            H2 In-Memory DB (MODE=MySQL, ddl-auto=update)                 │
│  Tables: product, product_categories, customer_accounts,                 │
│          customer_addresses, customer_orders, order_lines                │
│  Seed:   data1.sql (124 products) + CategoryManagementService runner     │
└─────────────────────────────────────────────────────────────────────────┘
```

### API Surface Inventory

| Method | Endpoint | Auth / Role | Controller | Notes |
| --- | --- | --- | --- | --- |
| `GET` | `/api/auth/csrf` | `permitAll` | `AuthController` | Returns `{token}` and sets `XSRF-TOKEN` cookie |
| `POST` | `/api/auth/register` | `permitAll` | `AuthController` | Always assigns `CUSTOMER` role; 201 |
| `POST` | `/api/auth/login` | `permitAll` | `AuthController` | Session fixation rotation via `changeSessionId()` |
| `POST` | `/api/auth/logout` | `authenticated` | `AuthController` | Calls `SecurityContextLogoutHandler.logout()`; 204 |
| `GET` | `/api/auth/me` | `authenticated` | `AuthController` | Returns `UserView` |
| `GET` | `/api/products` | `permitAll` | `ProductController` | Full unpaginated list (124 items) |
| `GET` | `/api/products/search?keyword=` | `permitAll` | `ProductController` | Unpaginated, unescaped LIKE |
| `GET` | `/api/product/{id}` | `permitAll` | `ProductController` | 404 currently masked as 401 (`SEC-002`) |
| `GET` | `/api/product/{id}/image` | `permitAll` | `ProductController` | Returns raw bytes from `@Lob imageDate` |
| `POST` | `/api/product` | `ADMIN` | `ProductController` | Multipart (`product` JSON + required `imageFile`) |
| `PUT` | `/api/product/{id}` | `ADMIN` | `ProductController` | Multipart (`product` JSON + optional `imageFile`) |
| `DELETE` | `/api/product/{id}` | `ADMIN` | `ProductController` | Blocked (409) if in active order |
| `GET` | `/api/categories` | `permitAll` | `CategoryController` | Sorted alphabetically |
| `GET` | `/api/me` | `CUSTOMER` | `CustomerAccountController` | Profile read |
| `PUT` | `/api/me` | `CUSTOMER` | `CustomerAccountController` | Updates `fullName` & `phone` |
| `PUT` | `/api/me/password` | `CUSTOMER` | `CustomerAccountController` | Verifies current password; returns 200 empty |
| `GET` | `/api/addresses` | `CUSTOMER` | `CustomerAddressController` | Scoped to principal |
| `POST` | `/api/addresses` | `CUSTOMER` | `CustomerAddressController` | First address forced default |
| `PUT` | `/api/addresses/{id}` | `CUSTOMER` | `CustomerAddressController` | Ownership verified |
| `DELETE` | `/api/addresses/{id}` | `CUSTOMER` | `CustomerAddressController` | Ownership verified |
| `POST` | `/api/checkout` | `CUSTOMER` | `CustomerOrderController` | Server-side prices; pessimistic product lock |
| `GET` | `/api/orders` | `CUSTOMER` | `CustomerOrderController` | Own orders only |
| `GET` | `/api/orders/{id}` | `CUSTOMER` | `CustomerOrderController` | Ownership verified |
| `GET` | `/api/admin/dashboard` | `ADMIN` | `AdminManagementController` | Loads all orders to take 8 |
| `GET` | `/api/admin/orders` | `ADMIN` | `AdminManagementController` | All orders, unpaginated |
| `PUT` | `/api/admin/orders/{id}/status` | `ADMIN` | `AdminManagementController` | State machine; restores stock on `CANCELLED` |
| `GET` | `/api/admin/customers` | `ADMIN` | `AdminManagementController` | N+1 order count query |
| `GET` | `/api/admin/customers/{id}` | `ADMIN` | `AdminManagementController` | Detail + addresses + orders |
| `PUT` | `/api/admin/customers/{id}/enabled` | `ADMIN` | `AdminManagementController` | Immediate session rejection via filter |
| `GET/POST/PUT/DELETE` | `/api/admin/categories{/{id}}` | `ADMIN` | `AdminManagementController` | Rename updates `product.category` |
| `GET` | `/api/admin/inventory` | `ADMIN` | `AdminManagementController` | `?lowStockThreshold=5` (0..1000) |
| `PUT` | `/api/admin/inventory/{productId}` | `ADMIN` | `AdminManagementController` | Pessimistic lock; forces unavailable if stock = 0 |

---

## 4. Repository Structure

Every tracked and untracked file (excluding `.git/`, `node_modules/`, `dist/`, and most of `target/`) was inspected:

```text
ShopSphere-Full-Stack-E-Commerce-Platform/
├── README.md
├── .vscode/settings.json                           [untracked]
├── .github/modernize/                              [IDE/agent hooks, no CI workflows]
├── Ecommerce-Backend/
│   ├── pom.xml, HELP.md, mvnw, mvnw.cmd            [mvnw broken: no .mvn/]
│   ├── scripts/generate_catalog.py
│   ├── target/                                     [8 compiled/resource files tracked in Git!]
│   └── src/
│       ├── main/java/com/cart/ecom_proj/
│       │   ├── EcomProjApplication.java
│       │   ├── controller/ (7 files)
│       │   ├── dto/ApiDtos.java
│       │   ├── model/ (9 files)
│       │   ├── repo/ (6 files)
│       │   ├── security/ (4 files)
│       │   └── service/ (4 files)
│       ├── main/resources/
│       │   ├── application.properties
│       │   ├── data1.sql                           [124 H2 INSERT rows]
│       │   └── products.json                       [124 items; unused at runtime]
│       └── test/java/com/cart/ecom_proj/
│           ├── EcomProjApplicationTests.java       [3 tests]
│           └── SecurityIntegrationTests.java       [4 tests]
└── Ecommerce-Frontend/
    ├── .eslintignore, .eslintrc.json, .gitignore, README.md
    ├── .tsupgrader/                                [untracked]
    ├── index.html, package.json, package-lock.json, vite.config.js
    ├── public/ (shopsphere.svg, vite.svg [unused])
    └── src/
        ├── App.css (1,921 lines), App.jsx, axios.jsx, index.css, main.jsx
        ├── assets/ (product-placeholder.svg, react.svg [unused], unplugged.png [unused])
        ├── constants/categories.js
        ├── Context/ (AuthContext.jsx, authContextValue.js, Context.jsx, useAuth.js)
        ├── utils/ (productSpecifications.js, productSpecifications.test.js [3 tests])
        └── components/ (18 files: AccountAccess, AddProduct, AdminCategories,
                         AdminCustomers, AdminDashboard, AdminInventory, AdminLayout,
                         AdminOrders, AdminProducts, Cart, CheckoutPopup,
                         CustomerOrders, CustomerProfile, Home, Navbar, Product,
                         RequireRole, UpdateProduct)
```

---

## 5. Detailed Findings (Backend, Frontend, Database, Security, Build, Performance)

> **Note:** Findings are organized by domain sections (Sections 5–15) and each carries a unique ID (`SEC-xxx`, `BE-xxx`, `FE-xxx`, `DB-xxx`, `PERF-xxx`, `CFG-xxx`, `REPO-xxx`, `PR-xxx`). Secrets/password values are strictly redacted.

### 5.1 Security Audit Findings (Section 10)

#### `SEC-001` — Plaintext passwords logged on validation failure *(Remediation: FIXED in P0, 2026-12-25)*
- **Severity:** **CRITICAL**
- **File / Location:** `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/controller/AuthController.java` (`register`), `CustomerAccountController.java` (`updatePassword`), `ApiDtos.java` (`RegisterRequest`, `PasswordUpdateRequest`) — missing `@RestControllerAdvice`
- **Description:** When a request fails `@Size(min = 12, max = 72)` validation on `password` or `newPassword`, Spring Boot's default `DefaultHandlerExceptionResolver` logs the full `FieldError` including `rejected value [<REDACTED>]` in plaintext at `WARN` level.
- **Root Cause:** No custom `@RestControllerAdvice` handles `MethodArgumentNotValidException` to sanitize/omit rejected field values before logging, and DTOs don't suppress rejected value exposure.
- **Reproduction Steps:** Submit `POST /api/auth/register` with a valid email/name and a password shorter than 12 characters. Inspect server stdout/log file.
- **Expected Behavior:** Password values must never appear in application logs under any circumstance.
- **Actual Behavior:** Observed directly in `task-12.log` lines 75–81: Spring logged `on field 'password': rejected value [<REDACTED>]` seven consecutive times during live testing.
- **Recommended Solution:** Add a `@RestControllerAdvice` handler for `MethodArgumentNotValidException` that builds safe field-error messages without logging `getRejectedValue()`. Avoid logging raw `BindingResult`/`MethodArgumentNotValidException` messages anywhere.
- **Affected Modules:** Auth registration, password change, log aggregation/SIEM pipelines.
- **Suggested Test Cases:** Integration test capturing Logback output for invalid `RegisterRequest` and `PasswordUpdateRequest` asserting the submitted password never appears in logs.

#### `SEC-002` — Spring Security blocks internal `/error` dispatch, masking all unauthenticated errors as empty `401` *(Remediation: FIXED in P0, 2026-12-25)*
- **Severity:** **CRITICAL** (breaks API contracts, security observability, and client error handling)
- **File / Location:** `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/security/SecurityConfiguration.java` (`securityFilterChain`, lines 83–99)
- **Description:** `authorizeHttpRequests` does not permit `DispatcherType.ERROR` or `/error`. When any unauthenticated request throws `ResponseStatusException` or `MethodArgumentNotValidException` (e.g., 404 on unknown product, 400 on bad registration payload, 409 on duplicate email, 401 on wrong login), Tomcat internally dispatches to `/error`, which hits `.anyRequest().authenticated()` and is replaced by an empty `HTTP 401` response (`Content-Length: 0`).
- **Root Cause:** Missing `.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()` and/or missing `@RestControllerAdvice` that writes error responses directly without forwarding to `/error`.
- **Reproduction Steps:**
  1. `GET http://localhost:8080/api/product/99999` (unauthenticated).
  2. `POST http://localhost:8080/api/auth/login` with CSRF token and wrong credentials.
- **Expected Behavior:** `404 Not Found` with JSON error body for missing product; `401 Unauthorized` with JSON error body (`"Email or password is incorrect."`) for bad login.
- **Actual Behavior:** Verified live: both returned `HTTP/1.1 401` with `Content-Length: 0` (empty body).
- **Recommended Solution:** Add a `@RestControllerAdvice` returning consistent RFC 7807 `ProblemDetail` JSON (so exceptions never fall through to `/error`), AND explicitly permit `DispatcherType.ERROR` (or `/error`) in `SecurityConfiguration`.
- **Affected Modules:** All public/unauthenticated endpoints (`/api/product/*`, `/api/auth/register`, `/api/auth/login`).
- **Suggested Test Cases:** MockMvc tests asserting unauthenticated `GET /api/product/99999` returns `404`, duplicate `POST /api/auth/register` returns `409`, invalid `RegisterRequest` returns `400`, wrong login returns `401` with JSON `detail`.

#### `SEC-003` — No rate limiting, lockout, or brute-force protection on authentication endpoints *(Remediation: FIXED in P0, 2026-12-25)*
- **Severity:** **HIGH**
- **File / Location:** `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/controller/AuthController.java` (`login`, `register`), `SecurityConfiguration.java`
- **Description:** Unlimited login and registration attempts are accepted per IP and per account with no throttling, progressive delay, or CAPTCHA/bot protection.
- **Root Cause:** No Bucket4j/Resilience4j/reverse-proxy rate-limiting layer implemented.
- **Reproduction Steps:** Send rapid repeated `POST /api/auth/login` requests (observed 7 rapid `POST /api/auth/register` requests within 2 seconds in `task-12.log` with no throttling).
- **Expected Behavior:** Rate-limit auth endpoints (e.g., 5–10 failed attempts/min per IP+email) returning `429 Too Many Requests`.
- **Actual Behavior:** Every request is processed synchronously through BCrypt and H2 (also enabling CPU exhaustion DoS via BCrypt).
- **Recommended Solution:** Add per-IP/per-email rate limiting (Bucket4j/Redis in multi-instance deployments or API gateway/WAF) and emit audit logs for repeated failed logins.
- **Affected Modules:** `AuthController`, security operations.
- **Suggested Test Cases:** Verify `N+1` failed login attempts return `429` with `Retry-After`.

#### Additional Security Checks Reviewed (No Vulnerability Found)
- **Public Registration Privilege Escalation:** Verified `AuthController.register()` hardcodes `AccountRole.CUSTOMER` and ignores any `"role":"ADMIN"` field (also covered by `SecurityIntegrationTests`).
- **IDOR on Addresses / Orders:** Verified `CustomerAddressController` and `OrderService` scope queries by `account.getId()`.
- **Checkout Price Manipulation:** Verified `OrderService.placeOrder()` reads prices strictly from the locked `Product` entity, ignoring client-side prices.
- **SQL Injection:** All repositories use Spring Data JPA parameterized queries (`@Param`). No string concatenation in SQL/JPQL.
- **XSS:** React JSX escapes output by default; no `dangerouslySetInnerHTML`, `innerHTML`, or `eval` found anywhere in `Ecommerce-Frontend/src/`.
- **Image Upload Spoofing:** `ProductService.applyImage()` checks magic bytes (`PNG`, `JPEG`, `GIF`, `WEBP`) and sets `X-Content-Type-Options: nosniff` on download.
- **Hardcoded Credentials:** None found. `AdminAccountBootstrap` reads `SHOPSPHERE_ADMIN_EMAIL` / `SHOPSPHERE_ADMIN_PASSWORD` from env and enforces 12+ chars.
- **CSRF Protection:** Enabled with `CookieCsrfTokenRepository.withHttpOnlyFalse()` and Axios `withXSRFToken: true`. (See `BE-018` for XOR nuance.)

---

### 5.2 Backend Audit Findings (Section 5)

#### `BE-001` — No global exception handler or consistent error schema; frontend renders `[object Object]` *(Remediation: FIXED in P0, 2026-12-25)*
- **Severity:** **HIGH**
- **File / Location:** Backend: missing `@RestControllerAdvice`; `application.properties` (missing `server.error.include-message` / `spring.mvc.problemdetails.enabled`). Frontend: `AccountAccess.jsx` (lines 30–35), `Cart.jsx` (lines 89–94), and all Admin/Customer components reading `data?.detail`.
- **Description:** Spring Boot 3 omits `message` and `detail` from default `/error` JSON (`{timestamp, status, error, path}`). Frontend components expect `data.detail` (RFC 7807) or `data.message`, and `AccountAccess.jsx` / `Cart.jsx` fall back to `String(error.response.data)`, which evaluates to `"[object Object]"` whenever a JSON error object lacks those keys.
- **Root Cause:** Inconsistent error contract between backend (default Spring Boot error attributes) and frontend (RFC 7807 `detail`).
- **Reproduction Steps:** Trigger any authenticated `400`/`409` error (e.g., checkout with out-of-stock item, or delete category with products).
- **Expected Behavior:** Clear JSON `{ "title", "status", "detail", "fieldErrors" }` displayed cleanly in UI.
- **Actual Behavior:** Specific backend error messages are lost; `Cart.jsx` / `AccountAccess.jsx` display `"[object Object]"` on JSON fallback.
- **Recommended Solution:** Implement `@RestControllerAdvice` returning RFC 7807 `ProblemDetail` for `ResponseStatusException`, `MethodArgumentNotValidException`, `DataIntegrityViolationException`, `HttpMessageNotReadableException`, `MaxUploadSizeExceededException`, and fallback `Exception` (never leaking stack traces). Add a shared `extractApiError(error, fallback)` helper on the frontend.
- **Affected Modules:** All controllers and all frontend forms/lists.
- **Suggested Test Cases:** Verify 400/404/409/413/500 responses return valid `ProblemDetail` with `detail` and frontend never displays `[object Object]`.

#### `BE-002` — Lost-update race condition on concurrent product edit and checkout *(Remediation: FIXED in P0, 2026-12-25)*
- **Severity:** **HIGH**
- **File / Location:** `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/service/ProductService.java` (`updateProduct`, lines 49–65); `model/Product.java`
- **Description:** `updateProduct()` has no `@Transactional`, uses `productRepo.findById(id)` (no pessimistic lock), and overwrites the entire `Product` row with client-supplied `stockQuantity` and `productAvailable`.
- **Root Cause:** Missing transaction boundary, missing `findByIdForUpdate`, missing `@Version`, and binding full entity instead of dedicated update DTO.
- **Reproduction Steps:** Admin opens edit form (stock=10). Customer buys 3 units (stock→7). Admin saves unrelated description edit with stale form value (stock overwritten back to 10!).
- **Expected Behavior:** Description edit preserves stock=7, or fails with `409 Conflict` if stock field changed concurrently.
- **Actual Behavior:** Inventory deduction is silently erased.
- **Recommended Solution:** Mark `updateProduct` `@Transactional`, use `findByIdForUpdate` (and/or add `@Version` to `Product`), separate metadata editing from stock adjustment, and bind an explicit `ProductUpdateRequest` DTO.
- **Affected Modules:** `ProductService`, `ProductController`, `OrderService`, `UpdateProduct.jsx`.
- **Suggested Test Cases:** Concurrent test executing `placeOrder` and `updateProduct` verifying stock cannot be reverted.

#### `BE-003` — Double-restock race condition on concurrent order cancellation *(Remediation: FIXED in P0, 2026-12-25)*
- **Severity:** **HIGH**
- **File / Location:** `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/service/OrderService.java` (`updateStatus`, lines 134–149); `model/CustomerOrder.java`
- **Description:** `updateStatus()` fetches the order with `orderRepo.findById(orderId)` (no lock) and `CustomerOrder` has no `@Version`. Two concurrent admin cancellation requests both observe `PENDING`, pass `isAllowedTransition`, and both invoke `restoreInventory(order)`.
- **Root Cause:** No pessimistic write lock or optimistic `@Version` on `CustomerOrder`.
- **Reproduction Steps:** Dispatch two simultaneous `PUT /api/admin/orders/{id}/status` with `{"status":"CANCELLED"}` for a `PENDING` order.
- **Expected Behavior:** First request succeeds (200) and restores stock once; second request fails (409).
- **Actual Behavior:** Both can commit and double-restore product stock.
- **Recommended Solution:** Add `@Version private Long version;` to `CustomerOrder` and/or add `findByIdForUpdate` (`PESSIMISTIC_WRITE`) in `CustomerOrderRepo`.
- **Affected Modules:** `OrderService`, `CustomerOrder`, `CustomerOrderRepo`.
- **Suggested Test Cases:** Multithreaded integration test firing two concurrent cancellations and asserting exact stock equals initial stock.

#### `BE-004` — Missing Bean Validation, raw entity binding, and column-length mismatches on `Product` *(Remediation: FIXED in P1, 2026-12-25)*
- **Severity:** **HIGH**
- **File / Location:** `ProductController.java` (lines 48–75), `ProductService.java` (`validateProduct`, lines 85–107), `Product.java` (lines 23–41), `OrderLine.java` (line 29), `AddProduct.jsx` (line 232), `UpdateProduct.jsx` (line 185)
- **Description:**
  1. `POST /api/product` and `PUT /api/product/{id}` bind the raw JPA entity `Product` without `@Valid` (mass assignment risk on `id`, `imageName`, `imageType`, etc.).
  2. `Product.description` has no `@Column(length = ...)`, defaulting to `VARCHAR(255)` in H2/SQL, while `AddProduct.jsx` and `UpdateProduct.jsx` allow `maxLength={1000}`. Saving a 256–1000 char description throws a 500 DB error.
  3. `Product.name` defaults to `VARCHAR(255)`, whereas `OrderLine.productName` is `VARCHAR(120)`. A product name of 121–255 chars saves fine in catalog but crashes checkout with a DB truncation error.
  4. `Product.price` has no `@Column(precision = 12, scale = 2)` or max bound; `specifications` structure (`size`, `color`, `features`) is unvalidated on the backend; `CheckoutRequest.items` lacks `@Valid` in `ApiDtos.java`.
- **Root Cause:** Entity reused directly as request/response model instead of validated DTOs with aligned DB constraints.
- **Reproduction Steps:** Add a product with a 300-character description in `/admin/products/new`.
- **Expected Behavior:** Product saves cleanly up to documented max length (e.g., 1000/2000), or returns clear `400` validation error.
- **Actual Behavior:** Unhandled persistence exception (`500`).
- **Recommended Solution:** Create `ProductRequest` / `ProductResponse` DTOs with `@Valid` annotations; align `@Column(length = 1000)` on `Product.description`, `length = 120` on `Product.name`, `nullable = false` and `precision = 12, scale = 2` on `Product.price`, and add `@Valid` to `CheckoutRequest.items`.
- **Affected Modules:** Product CRUD, Checkout, Order creation.
- **Suggested Test Cases:** Test 256-char and 1000-char description save, 121-char name rejection, negative/zero price, malformed `specifications`, and invalid `CheckoutItemRequest`.

#### `BE-005` — Release date timezone shift loses 1 day on every product edit *(Remediation: FIXED in P1, 2026-12-25)*
- **Severity:** **HIGH**
- **File / Location:** `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/model/Product.java` (line 34), `Ecommerce-Frontend/src/components/UpdateProduct.jsx` (line 17)
- **Description:** `Product.releaseDate` is typed as `java.util.Date`. In IST (`+05:30`), SQL `DATE` `'2025-01-01'` serializes over JSON as `"2024-12-31T18:30:00.000+00:00"` (verified live via `curl /api/products/search?keyword=`). `UpdateProduct.jsx` runs `current.releaseDate?.slice(0, 10)`, yielding `"2024-12-31"`.
- **Root Cause:** Using legacy timezone-sensitive `java.util.Date` instead of `java.time.LocalDate`.
- **Reproduction Steps:** Open `/admin/products/1/edit` for a product seeded with `'2025-01-01'`. Inspect the Release date input.
- **Expected Behavior:** `"2025-01-01"`.
- **Actual Behavior:** `"2024-12-31"` (shifted back 1 day).
- **Recommended Solution:** Change `Product.releaseDate` to `java.time.LocalDate` (serializes as `"2025-01-01"`).
- **Affected Modules:** `Product`, `UpdateProduct.jsx`, `Product.jsx`.
- **Suggested Test Cases:** Assert `GET /api/product/1` returns `"releaseDate": "2025-01-01"` under non-UTC JVM timezone (e.g., `Asia/Kolkata`).

#### `BE-006` — N+1 query in `GET /api/admin/customers` *(Remediation: FIXED in P3, 2026-12-25)*
- **Severity:** **MEDIUM**
- **File / Location:** `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/controller/AdminManagementController.java` (lines 103–116)
- **Description:** Executes `orderRepo.countByAccount_Id(account.getId())` inside a stream loop for every customer row (`1 + N` SQL queries).
- **Recommended Solution:** Use a single grouped JPQL projection query (`SELECT o.account.id, COUNT(o) FROM CustomerOrder o GROUP BY o.account.id`) or constructor DTO projection with `LEFT JOIN`.

#### `BE-007` — `GET /api/admin/dashboard` loads entire order history into memory *(Remediation: FIXED in P3, 2026-12-25)*
- **Severity:** **MEDIUM**
- **File / Location:** `AdminManagementController.java` (lines 71–75), `CustomerOrderRepo.java`
- **Description:** Calls `orderRepo.findAllByOrderByCreatedAtDesc()` (with `@EntityGraph(attributePaths = {"items", "account"})`) and streams `.limit(8)` in Java. Scales `O(total_orders * items)`.
- **Recommended Solution:** Add `findTop8ByOrderByCreatedAtDesc()` (or `Pageable` `PageRequest.of(0, 8)`).

#### `BE-008` — Missing pagination/sorting on list endpoints *(Remediation: FIXED in P3, 2026-12-25)*
- **Severity:** **MEDIUM**
- **File / Location:** `ProductController.getAllProducts`, `ProductController.searchProducts`, `CustomerOrderController.orders`, `AdminManagementController.orders`, `AdminManagementController.customers`
- **Description:** Every list endpoint returns the entire table unconditionally.
- **Recommended Solution:** Introduce Spring Data `Pageable` with capped page size (e.g., max 100) and backward-compatible metadata envelope (keeping frontend in sync).

#### `BE-009` — Image upload MIME/filename edge cases and unguarded `MediaType.parseMediaType` *(Remediation: FIXED in P2, 2026-12-25)*
- **Severity:** **MEDIUM**
- **File / Location:** `ProductService.java` (`applyImage`, lines 122–141), `ProductController.java` (`getImageByProductId`, line 64)
- **Description:** Rejects valid JPEG files if a client sends non-standard `image/jpg`; does not sanitize/truncate `originalName` beyond filename extraction (`>255` chars or control characters); `MediaType.parseMediaType(product.getImageType())` throws unhandled 500 if `imageType` in DB is null or malformed.
- **Recommended Solution:** Accept `image/jpg` alias for detected `image/jpeg`, sanitize/limit `imageName` length (or store generated UUID key), and handle invalid/null `imageType` safely (fallback or 404).

#### `BE-010` — Unescaped SQL LIKE wildcards and empty keyword catalog dump in product search *(Remediation: FIXED in P2, 2026-12-25)*
- **Severity:** **MEDIUM**
- **File / Location:** `ProductRepo.java` (`searchProducts`, lines 18–23), `ProductController.java` (`searchProducts`, lines 88–90)
- **Description:** Searching `%` or `_` matches arbitrary records; empty `keyword=` returns all 124 products (~72 KB verified live); no keyword length limit.
- **Recommended Solution:** Return empty list on blank keyword, validate max keyword length (e.g., 100), escape `\`, `%`, `_` with `ESCAPE '\'`, and add pagination/limit (e.g., top 20 for navbar autocomplete).

#### `BE-011` — Concurrent duplicate-email registration throws unhandled `500`
- **Severity:** **MEDIUM**
- **File / Location:** `AuthController.java` (`register`, lines 62–76)
- **Description:** Check-then-insert (`existsByEmailIgnoreCase` → `save`) is not protected against `DataIntegrityViolationException` when two requests register the same email simultaneously.
- **Recommended Solution:** Catch `DataIntegrityViolationException` (or handle in `@RestControllerAdvice`) and return `409 Conflict`.

#### `BE-012` — Password change does not revoke other sessions or block password reuse *(Remediation: FIXED in P2, 2026-12-25)*
- **Severity:** **MEDIUM**
- **File / Location:** `CustomerAccountController.java` (`updatePassword`, lines 51–60)
- **Description:** Updating a password leaves existing sessions active (on other devices or stolen session cookies), does not rotate the current session ID, and allows setting `newPassword` equal to `currentPassword`. Returns `200` with empty body instead of `204`.
- **Recommended Solution:** Rotate session ID, invalidate other active sessions for that user (via `SessionRegistry` / Spring Session index), reject reuse of current password, and return `204 No Content`.

#### `BE-013` — `setCustomerEnabled` silently defaults missing JSON field to `false` *(Remediation: FIXED in P1, 2026-12-25)*
- **Severity:** **MEDIUM**
- **File / Location:** `AdminManagementController.java` (`setCustomerEnabled`, lines 142–158, `EnabledRequest`, line 227)
- **Description:** `EnabledRequest(boolean enabled)` uses primitive `boolean` without `@NotNull Boolean enabled` or `@Valid`. An empty `{}` body silently disables the customer account.
- **Recommended Solution:** Change to `record EnabledRequest(@NotNull Boolean enabled)` and add `@Valid`.

#### `BE-014` — Default address invariant broken on delete/update *(Remediation: FIXED in P2, 2026-12-25)*
- **Severity:** **MEDIUM**
- **File / Location:** `CustomerAddressController.java` (`update`, `delete`, lines 62–83)
- **Description:** Deleting the default address or unchecking `defaultAddress` leaves the account with zero default addresses.
- **Recommended Solution:** On deleting a default address, promote the oldest remaining address to default within `@Transactional`.

#### `BE-015` — Order cancellation unconditionally sets `productAvailable = true` *(Remediation: FIXED in P2, 2026-12-25)*
- **Severity:** **MEDIUM**
- **File / Location:** `OrderService.java` (`restoreInventory`, lines 151–168)
- **Description:** Cancelling an order forces `productAvailable = true`, unintentionally re-listing a product an admin may have deliberately discontinued or hidden. Also contains an `O(n²)` nested stream scan over `order.getItems()`.
- **Recommended Solution:** Track discontinued/hidden status separately from out-of-stock status (e.g., `boolean active` vs derived `inStock = stockQuantity > 0`), and sum quantities in a `Map<Integer, Integer>` (`O(n)`).

#### `BE-016` — `DaoAuthenticationProvider` bean triggers startup warning *(Remediation: FIXED in P3, 2026-12-25)*
- **Severity:** **LOW**
- **File / Location:** `SecurityConfiguration.java` (lines 38–46), `task-12.log` line 66
- **Description:** Emits `WARN: Global AuthenticationManager configured with an AuthenticationProvider bean. UserDetailsService beans will not be used for username/password login.` on every startup and test run.
- **Recommended Solution:** Instantiate `DaoAuthenticationProvider` inside `AuthenticationManager` or rely on auto-configured `UserDetailsService` + `PasswordEncoder` beans.

#### `BE-017` — `JSESSIONID` created on failed unauthenticated API requests *(Remediation: FIXED in P3, 2026-12-25)*
- **Severity:** **LOW**
- **File / Location:** `SecurityConfiguration.java` (verified live on `GET /api/product/99999` and `GET /api/admin/dashboard`)
- **Description:** Unauthenticated `401` responses set a new `JSESSIONID` cookie, allocating server session memory for unauthenticated/scanner traffic (mitigated partly once `SEC-002` is fixed).
- **Recommended Solution:** Re-verify after fixing `/error` dispatch and ensure no unnecessary session creation in `AuthenticationEntryPoint`.

#### `BE-018` — Raw `CsrfTokenRequestAttributeHandler` disables BREACH XOR masking *(Remediation: FIXED in P3, 2026-12-25)*
- **Severity:** **LOW**
- **File / Location:** `SecurityConfiguration.java` (lines 68–70)
- **Description:** Uses non-XOR `CsrfTokenRequestAttributeHandler` (Spring Security 6 recommends a hybrid `SpaCsrfTokenRequestHandler` that uses XOR for non-header tokens and plain handler for `X-XSRF-TOKEN` headers).
- **Recommended Solution:** Implement Spring Security 6's official `SpaCsrfTokenRequestHandler` pattern.

#### `BE-019` — Per-request DB hit in `EnabledAccountFilter` and redundant CORS `Set-Cookie` header *(Remediation: FIXED in P3, 2026-12-25)*
- **Severity:** **LOW**
- **File / Location:** `EnabledAccountFilter.java` (line 38), `SecurityConfiguration.java` (line 116)
- **Description:** `EnabledAccountFilter` queries `customer_accounts` on every authenticated request (effective for immediate revocation, minor DB load at scale). `setExposedHeaders(List.of("Set-Cookie"))` has no effect in browsers because `Set-Cookie` is a forbidden response header.
- **Recommended Solution:** Consider short-TTL cache or session-registry revocation at scale; remove `"Set-Cookie"` from `exposedHeaders`.

#### `BE-020` — Inconsistent UTF-8 password length validation and admin bootstrap behavior *(Remediation: FIXED in P3, 2026-12-25)*
- **Severity:** **LOW**
- **File / Location:** `ApiDtos.java` (`@Size(max = 72)`), `AuthController.java` (`validateBcryptPasswordLength`), `AdminAccountBootstrap.java`
- **Description:** `@Size(max = 72)` checks UTF-16 code units, while BCrypt enforces 72 UTF-8 bytes; multi-byte passwords can behave differently across DTO validation vs `AdminAccountBootstrap`. Also `AdminAccountBootstrap` returns early without note if an admin already exists (cannot rotate password via env alone).
- **Recommended Solution:** Introduce a custom `@BcryptPassword` validator enforcing 12 chars min and 72 UTF-8 bytes max uniformly across all DTOs and bootstrap.

#### `BE-021` — Code hygiene issues in `Product.java` and unused imports *(Remediation: FIXED in P3, 2026-12-25)*
- **Severity:** **LOW**
- **File / Location:** `Product.java` (typo `imageDate`, `@Data` + manual getters/setters, CRLF endings), `CustomerOrderController.java` (line 13 unused `RequestMapping` import), `CategoryManagementService.java` (line 15 unused `Locale` import)
- **Description:** `@Data` generates `equals`/`hashCode`/`toString` including `byte[] imageDate` (potential large log dumps if `toString()` is called).
- **Recommended Solution:** Remove `@Data` (or add `@ToString.Exclude` / `@EqualsAndHashCode.Exclude`), rename `imageDate` → `imageData` in a coordinated migration, normalize to LF endings, remove unused imports.

---

### 5.3 Frontend Audit Findings (Section 6)

#### `FE-001` — Admin sign-out button completely hidden on mobile/tablet (`<= 850px`) *(Remediation: FIXED in P1, 2026-12-25)*
- **Severity:** **HIGH**
- **File / Location:** `Ecommerce-Frontend/src/App.css` (lines 1833–1836), `AdminLayout.jsx` (lines 50–70)
- **Description:** At `@media (max-width: 850px)`, `.admin-sidebar-footer { display: none; }` hides the only Sign Out button in the admin console. `.admin-topbar` has no sign-out button or user menu.
- **Expected Behavior:** Admin users can sign out on all screen sizes.
- **Actual Behavior:** Sign-out is completely inaccessible below 850px width.
- **Recommended Solution:** Render a responsive Sign Out control inside `.admin-topbar` (or keep a compact sign-out button visible on mobile).

#### `FE-002` — Dark-mode text invisible in `CheckoutPopup` modal *(Remediation: FIXED in P1, 2026-12-25)*
- **Severity:** **HIGH**
- **File / Location:** `Ecommerce-Frontend/src/App.css` (line 900), `CheckoutPopup.jsx`
- **Description:** `.modal-content { color: var(--text); }` overrides Bootstrap's text color to `#f0f4fa` in dark theme **without** overriding `background-color` (remains Bootstrap white `#ffffff`), making checkout text nearly invisible.
- **Recommended Solution:** Set `background: var(--surface); border-color: var(--border);` on `.modal-content` (and `border-color: var(--border)` on `.modal-header` / `.modal-footer`), or bind `data-bs-theme={theme === "dark-theme" ? "dark" : "light"}` on `document.documentElement`.

#### `FE-003` — `CustomerOrders` flashes full loading state every 30 seconds during polling *(Remediation: FIXED in P2, 2026-12-25)*
- **Severity:** **MEDIUM**
- **File / Location:** `Ecommerce-Frontend/src/components/CustomerOrders.jsx` (lines 16–37)
- **Description:** Background `setInterval` calls `loadOrders()`, which unconditionally calls `setIsLoading(true)`, replacing the entire rendered order list with `"Loading your orders..."` every 30 seconds. Also lacks `AbortController` cleanup.
- **Recommended Solution:** Pass `{ silent: true }` for background polls so existing orders remain visible while refreshing, and cancel in-flight requests on unmount.

#### `FE-004` — `AuthContext` polls `/api/auth/me` every 60 seconds for unauthenticated guests *(Remediation: FIXED in P2, 2026-12-25)*
- **Severity:** **MEDIUM**
- **File / Location:** `Ecommerce-Frontend/src/Context/AuthContext.jsx` (lines 50–64)
- **Description:** Runs `setInterval(refreshUser, 60_000)` plus `focus` and `visibilitychange` listeners even when `user === null`, causing repeated `401 Unauthorized` network errors in browser DevTools for anonymous shoppers.
- **Recommended Solution:** Only poll/re-verify on interval when `user !== null` (or check a lightweight `GET /api/auth/session` returning `{authenticated: false}` with `200`).

#### `FE-005` — `CustomerProfile` validation mismatch, stale state, and double-submit risk *(Remediation: FIXED in P2, 2026-12-25)*
- **Severity:** **MEDIUM**
- **File / Location:** `Ecommerce-Frontend/src/components/CustomerProfile.jsx` (lines 52–125, line 292)
- **Description:**
  1. `maxLength={field === "postalCode" ? 20 : 100}` allows 100 chars for `country`, but backend `AddressRequest.country` enforces `@Size(max = 80)`.
  2. Deleting the address currently loaded into `editingAddressId` does not reset the form; clicking Save calls `PUT /addresses/{deletedId}` (`404`).
  3. Updating `profile.fullName` does not call `refreshUser()`, leaving `AuthContext.user` stale.
  4. Forms and Delete buttons lack `isSubmitting` disabled states (double-submit possible).
- **Recommended Solution:** Set `country` `maxLength={80}`, clear draft if `editingAddressId === id`, call `refreshUser()` after profile save, and track loading/submitting state per form.

#### `FE-006` — Cart persists across user accounts and retains deleted products *(Remediation: FIXED in P2, 2026-12-25)*
- **Severity:** **MEDIUM**
- **File / Location:** `Ecommerce-Frontend/src/Context/Context.jsx` (lines 108–115, 141–147), `AuthContext.jsx` (`logout`), `Cart.jsx` (lines 48–62)
- **Description:** `localStorage["cart"]` is not cleared on logout, so User B on the same browser inherits User A's cart. In `refreshData()`, if a product was deleted on the server, `: item` keeps the stale ghost item in cart (causing checkout failure). In `Cart.jsx`, if `GET /addresses` fails, `CheckoutPopup` still opens and misleadingly says `"Add a delivery address to your profile before checkout."`.
- **Recommended Solution:** Clear or namespace cart on logout, flag/prune deleted or out-of-stock cart items during `refreshData()` with clear UI alerts, and surface address-load errors inside `CheckoutPopup`.

#### `FE-007` — `ADMIN` users see enabled `"Add to cart"` buttons on storefront *(Remediation: FIXED in P2, 2026-12-25)*
- **Severity:** **MEDIUM**
- **File / Location:** `Ecommerce-Frontend/src/components/Home.jsx` (lines 74–90), `Product.jsx` (lines 111–122)
- **Description:** `Navbar` hides Cart for `ADMIN` and backend rejects `POST /api/checkout` with `403`, yet `Home.jsx` and `Product.jsx` allow admins to click `"Add to cart"`.
- **Recommended Solution:** Hide or replace `"Add to cart"` for `ADMIN` users (e.g., show `"Edit product"` link on `Home` / hide add button on `Product`).

#### `FE-008` — `AdminInventory` starts empty for all seeded products and has input bugs *(Remediation: FIXED in P2, 2026-12-25)*
- **Severity:** **MEDIUM**
- **File / Location:** `Ecommerce-Frontend/src/components/AdminInventory.jsx` (lines 6–44)
- **Description:**
  1. Default `lowStockThreshold = 5`, but all 124 seeded products have stock `8–45`, so the page opens empty (`"No products are below this stock threshold."`).
  2. Changing `threshold` triggers an immediate API call per keystroke with no debounce/abort; clearing the input sends `0`; entering `> 1000` causes `400`.
  3. Clearing a row's stock input and hitting Save sends `Number("") === 0`, silently zeroing inventory.
  4. Saving stock does not call `refreshData()` in `AppContext`.
- **Recommended Solution:** Add a toggle (`"Show all products"` vs `"Low stock only"`), debounce threshold queries with `AbortController`, validate non-empty integer stock before Save, and refresh `AppContext`.

#### `FE-009` — Missing confirmation dialogs on destructive/irreversible actions *(Remediation: FIXED in P2, 2026-12-25)*
- **Severity:** **MEDIUM**
- **File / Location:** `Product.jsx` (`deleteProduct`), `AdminCategories.jsx` (`removeCategory`), `AdminCustomers.jsx` (`toggleEnabled`), `AdminOrders.jsx` (`updateStatus` to `CANCELLED`), `CustomerProfile.jsx` (`deleteAddress`)
- **Description:** Single accidental clicks immediately delete products/addresses/categories, disable customer accounts (killing active sessions), or cancel orders (restoring inventory). Only `AdminProducts.jsx` asks for confirmation.
- **Recommended Solution:** Replace ad-hoc `window.confirm` with a reusable accessible React-Bootstrap confirmation modal across all destructive actions.

#### `FE-010` — `AddProduct` vs `UpdateProduct` UX/validation inconsistencies *(Remediation: FIXED in P2, 2026-12-25)*
- **Severity:** **MEDIUM**
- **File / Location:** `AddProduct.jsx` (lines 1–421), `UpdateProduct.jsx` (lines 1–295)
- **Description:**
  - `AddProduct`: no client-side 5 MB limit or strict JPEG/PNG/GIF/WEBP check (`accept="image/*"` allows SVG/AVIF/BMP); Cancel button routes to `"/"` instead of `"/admin/products"`.
  - `UpdateProduct`: uses raw JSON `<textarea>` instead of structured fields; sends entire raw entity object (`id`, `imageName`, `imageType`) to `PUT`; has no Cancel/Back button; has no MIME/size validation; performs a redundant `GET /product/${id}` after `PUT` already returns the updated product.
- **Recommended Solution:** Extract a shared `<ProductForm />` component with structured specifications, explicit MIME/size checks (`image/jpeg,image/png,image/gif,image/webp`, `<= 5 MB`), Cancel link to `/admin/products`, and DTO-shaped payload.

#### `FE-011` — Cart confirmation and logout errors hidden from sighted users (`.sr-status`) *(Remediation: FIXED in P4, 2026-12-25)*
- **Severity:** **LOW**
- **File / Location:** `Home.jsx` (line 32), `Navbar.jsx` (line 95), `App.css` (lines 324–333)
- **Description:** Both messages render inside `.sr-status` (visually clipped 1px box), so sighted users receive zero confirmation when adding to cart and zero error message if logout fails.
- **Recommended Solution:** Render visible toast/banner notifications (keeping `role="status"` / `role="alert"` for assistive tech).

#### `FE-012` — `Navbar` accessibility, navigation, and category sync issues *(Remediation: FIXED in P4, 2026-12-25)*
- **Severity:** **LOW**
- **File / Location:** `Navbar.jsx` (lines 11–18, 24–29, 77–80, 107–120, 183–204)
- **Description:** `role="status"` wraps interactive `<Link>` search results (noisy live announcements); search dropdown stays open on Escape/blur/outside-click; mobile Bootstrap collapse menu does not close on navigation; `localStorage` access lacks `try/catch`; categories derive from `data` rather than `/api/categories` (hiding empty categories created by admin); `selectedCategory` lives only in `App.jsx` state (lost on reload, not reset when clicking `Home` or brand logo).
- **Recommended Solution:** Move category filter to URL search params (`/?category=...`), fetch categories from `/api/categories`, close search/collapse properly, wrap `localStorage` in `try/catch`, and use accessible combobox/listbox semantics.

#### `FE-013` — Duplicated and inconsistent INR currency formatting *(Remediation: FIXED in P4, 2026-12-25)*
- **Severity:** **LOW**
- **File / Location:** `Home.jsx`, `Product.jsx`, `Cart.jsx`, `CheckoutPopup.jsx`, `CustomerOrders.jsx` (2 decimals), `AdminDashboard.jsx` (0 decimals), `AdminProducts.jsx` (2 decimals), `AdminOrders.jsx` (0 decimals)
- **Recommended Solution:** Centralize `formatCurrency` and `formatDate` in `src/utils/formatters.js`.

#### `FE-014` — Hardcoded `:8080` API fallback URL in `axios.jsx` *(Remediation: FIXED in P4, 2026-12-25)*
- **Severity:** **LOW**
- **File / Location:** `Ecommerce-Frontend/src/axios.jsx` (lines 4–5)
- **Description:** If `VITE_API_BASE_URL` is unset at build time, production HTTPS builds behind a reverse proxy will attempt `https://<domain>:8080/api`.
- **Recommended Solution:** Default to `/api` in production builds (`import.meta.env.PROD ? "/api" : ...`) with Vite dev proxy for `/api` → `http://localhost:8080`.

#### `FE-015` — Stale storefront cache after admin mutations & sparse admin details *(Remediation: FIXED in P2, 2026-12-25)*
- **Severity:** **LOW**
- **File / Location:** `AdminProducts.jsx`, `AdminCategories.jsx`, `AdminInventory.jsx`, `AdminOrders.jsx`, `AdminCustomers.jsx`
- **Description:** Admin product delete, category rename, and inventory update do not call `refreshData()`. `AdminOrders` shows only item count and city (no line items or full street address). `AdminCustomers` detail omits order totals.
- **Recommended Solution:** Call `refreshData()` after catalog mutations, add expandable order detail rows, and display totals in customer order history.

#### `FE-016` — Minor UI/UX polish items *(Remediation: FIXED in P4, 2026-12-25)*
- **Severity:** **LOW**
- **File / Location:** `CustomerOrders.jsx` (no link to products / incomplete address line), `CustomerProfile.jsx` (no confirm password field), `Cart.jsx` (no `"View my orders"` link after checkout confirmation), `AdminDashboard.jsx` (7 metric cards leave 1 empty slot in 4-column grid), `AdminLayout.jsx` (static `<h1>ShopSphere Admin</h1>` across subpages).

---

### 5.4 Database Audit Findings (Section 7)

#### `DB-001` — Missing foreign-key integrity for `Product.category` and `OrderLine.productId` *(Remediation: FIXED in P2, 2026-12-25)*
- **Severity:** **HIGH**
- **File / Location:** `Product.java` (line 28), `OrderLine.java` (line 26), `CategoryManagementService.java` (lines 67–76)
- **Description:** `product.category` is a free-text `VARCHAR` with no FK to `product_categories`, and `order_lines.product_id` is a plain `INTEGER` with no FK to `product`. Category deletion checks `countByCategoryIgnoreCase` before `delete` — a race with concurrent product creation can delete a category that now has a product referencing it.
- **Recommended Solution:** Link `Product` to `Category` via `@ManyToOne` FK (`category_id`), and either enforce FK with soft-delete (`active = false`) on `Product` or keep explicit immutable snapshot columns with documented archival strategy.

#### `DB-002` — Missing database indexes and column constraints *(Remediation: FIXED in P3, 2026-12-25)*
- **Severity:** **LOW**
- **File / Location:** `CustomerOrder.java`, `CustomerAddress.java`, `OrderLine.java`, `Product.java`
- **Description:** No explicit `@Index` declarations on `product(category)`, `product(name)`, `product(brand)`, `product(stock_quantity)`, `customer_orders(account_id, created_at)`, `customer_addresses(account_id)`, `order_lines(order_id)`. `Product` lacks `nullable = false` on required columns and `precision/scale` on `price`.
- **Recommended Solution:** Define explicit indexes and constraints in versioned SQL migrations (Flyway/Liquibase).

---

### 5.5 Performance Findings (Section 12)

#### `PERF-001` — `@Lob byte[] imageDate` stored on main `Product` entity *(Remediation: FIXED in P3, 2026-12-25)*
- **Severity:** **MEDIUM**
- **File / Location:** `Product.java` (lines 40–42), `ProductRepo.java`, `ProductController.java`
- **Description:** Although `@JsonIgnore` hides `imageDate` from JSON serialization, Hibernate eagerly selects `@Lob` columns when loading `Product` entities (unless bytecode enhancement is enabled). Once admins upload real images (up to 5 MB each), `GET /api/products` will load tens/hundreds of megabytes of image bytes into JVM heap on every request (and every 30-second frontend poll).
- **Recommended Solution:** Move images to object storage (S3/GCS/MinIO) storing only a URL/key on `Product`, or split binary data into a separate `product_images` table fetched only by `GET /api/product/{id}/image`. Add HTTP `Cache-Control` / `ETag` headers on image responses.

Other performance notes already tracked: `BE-006` (N+1 customer counts), `BE-007` (dashboard loads all orders), `BE-008` (no pagination), `BE-010` (leading-wildcard `LIKE` full-table scan), `BE-015` (`O(n²)` loop in `restoreInventory`), `BE-019` (per-request DB check in `EnabledAccountFilter`).

---

### 5.6 Build, Configuration, Repository & Runtime Findings (Sections 11 & 15)

#### `CFG-001` — Non-reproducible Maven dependency (`RELEASE`) and broken Maven wrapper *(Remediation: FIXED in P1, 2026-12-25)*
- **Severity:** **HIGH**
- **File / Location:** `Ecommerce-Backend/pom.xml` (lines 76–81), `Ecommerce-Backend/mvnw`, `Ecommerce-Backend/mvnw.cmd`
- **Description:**
  1. `org.jetbrains:annotations` specifies `<version>RELEASE</version>`, triggering Maven warnings (`threaten the stability of your build ... future Maven versions might no longer support building such malformed projects`).
  2. `Ecommerce-Backend/.mvn/` directory is missing, rendering `mvnw` and `mvnw.cmd` non-functional.
- **Recommended Solution:** Pin `org.jetbrains:annotations` to an explicit version (or remove it if unused) and either regenerate `.mvn/wrapper/` or remove the broken wrapper scripts.

#### `REPO-001` — Tracked build artifacts, unused files, and missing root `.gitignore` *(Remediation: FIXED in P3, 2026-12-25)*
- **Severity:** **LOW**
- **File / Location:** Root (no `.gitignore`), `Ecommerce-Backend/target/` (8 files tracked in Git), `.vscode/settings.json` (untracked), `Ecommerce-Frontend/.tsupgrader/` (untracked), `.github/modernize/` (IDE/agent hook scripts), `Ecommerce-Backend/src/main/resources/products.json` (unused at runtime), `Ecommerce-Frontend/src/assets/unplugged.png` (unused), `Ecommerce-Frontend/src/assets/react.svg` (unused), `Ecommerce-Frontend/public/vite.svg` (unused).
- **Recommended Solution:** Add a root `.gitignore` covering `target/`, `dist/`, `node_modules/`, `.env`, `.vscode/`, `.tsupgrader/`; untrack `Ecommerce-Backend/target/` via `git rm -r --cached`; remove unused starter assets and verify whether `products.json` should live outside `src/main/resources/`.

---

## 6. End-to-End Business Workflow Audit (Section 9)

| # | Workflow | Trace Summary | Status | Key Issues |
| --- | --- | --- | --- | --- |
| 1 | Customer registration | `AccountAccess` → `POST /api/auth/register` → `AuthController` → `CustomerAccountRepo` | **PASS w/ defects** | `SEC-001` (logs plaintext password), `SEC-002` (400/409 masked as empty 401), `BE-011` (concurrent duplicate 500) |
| 2 | Customer login & logout | `AccountAccess`/`Navbar` → `POST /api/auth/login` / `logout` → `AuthController` | **PASS w/ defects** | `SEC-002` (empty 401 on bad login), `SEC-003` (no rate limit), `FE-011` (logout error hidden), `FE-006` (cart kept on logout) |
| 3 | Auth persistence | `AuthContext` → `GET /api/auth/csrf` & `/api/auth/me` → `EnabledAccountFilter` | **PASS w/ defects** | `FE-004` (60s 401 polling for guests), session lost on backend restart (in-memory) |
| 4 | Product browsing | `AppProvider` → `GET /api/products` → `ProductController` → `ProductRepo` | **PASS w/ defects** | `BE-008` (no pagination), `PERF-001` (`@Lob`), `FE-007` (admin sees Add to cart) |
| 5 | Product search | `Navbar` (250ms debounce + abort) → `GET /api/products/search` → `ProductRepo` | **PASS w/ defects** | `BE-010` (unescaped LIKE, empty returns all), `FE-012` (ARIA `role=status`, no Escape close) |
| 6 | Filtering & categories | `Navbar` → `App.selectedCategory` → `Home` client filter | **PARTIAL** | `FE-012` (uses `data` not `/api/categories`, not in URL, not reset on Home click) |
| 7 | Product details | `Product` → `GET /api/product/:id` → `ProductController` | **PASS w/ defects** | `SEC-002` (missing product returns 401 instead of 404), `BE-005` (date shift), `FE-009` (no delete confirm) |
| 8–11 | Cart (add/qty/remove/total) | `Context.jsx` (`localStorage`) + `Cart.jsx` | **PASS w/ defects** | `FE-006` (shared across users, ghost deleted items), `FE-011` (invisible feedback), `FE-007` (admin button) |
| 12–14 | Checkout, order, stock | `Cart` + `CheckoutPopup` → `POST /api/checkout` → `OrderService.placeOrder` | **PASS w/ defects** | `FE-002` (dark mode modal invisible), `BE-001` (`[object Object]` error), `BE-004` (name >120 crash), `BE-002` (edit race) |
| 15 | Order history | `CustomerOrders` → `GET /api/orders` → `OrderService.ownOrders` | **PASS w/ defects** | `FE-003` (30s loading flash), `BE-008` (no pagination), `FE-013` (decimal mismatch) |
| 16 | Customer profile & password | `CustomerProfile` → `PUT /api/me` & `/api/me/password` | **PASS w/ defects** | `FE-005` (stale `AuthContext`, no double-submit guard), `BE-012` (sessions stay alive), `SEC-001` (password logged on invalid size) |
| 17 | Delivery addresses | `CustomerProfile` → `/api/addresses` → `CustomerAddressController` | **PASS w/ defects** | `FE-005` (country 100 vs 80, stale edit ID), `BE-014` (default invariant), `FE-009` (no delete confirm) |
| 18 | Admin login | `AccountAccess` → `POST /api/auth/login` → `/admin` | **PASS w/ defects** | `FE-001` (cannot sign out on mobile `<= 850px`), `SEC-003` (no rate limit) |
| 19 | Admin dashboard | `AdminDashboard` → `GET /api/admin/dashboard` | **PASS w/ defects** | `BE-007` (loads all orders for top 8), `FE-016` (7-card orphan grid) |
| 20 | Product CRUD | `AdminProducts`, `AddProduct`, `UpdateProduct` → `/api/product` | **BROKEN EDGE CASES** | `BE-002` (race), `BE-004` (255 vs 1000 desc), `BE-005` (date shift), `FE-010` (UX mismatch), `BE-009` (`image/jpg`) |
| 21 | Category management | `AdminCategories` → `/api/admin/categories` | **PASS w/ defects** | `DB-001` (no FK / race on delete), `FE-009` (no confirm), `FE-015` (no `refreshData()`) |
| 22 | Customer management | `AdminCustomers` → `/api/admin/customers` | **PASS w/ defects** | `BE-006` (N+1), `BE-013` (missing `enabled` disables), `FE-009` (no confirm), `FE-015` (missing order total) |
| 23–25 | Order mgmt, inventory, status | `AdminOrders`, `AdminInventory` → `/api/admin/orders`, `/inventory` | **PARTIAL / DEFECTS** | `BE-003` (double-restock race), `BE-015` (re-enables hidden product), `FE-008` (empty default inventory view, empty input→0) |

---

## 7. Build, Test, and Runtime Verification Results (Section 11)

| Check | Command | Result | Details |
| --- | --- | --- | --- |
| Backend compile & tests (sandboxed) | `mvn -f Ecommerce-Backend/pom.xml test -o` | **ERROR (env)** | 7/7 errors: `MockitoInitializationException: Could not self-attach to current VM` (sandbox blocks ByteBuddy agent attach on JDK 23). |
| Backend compile & tests (unsandboxed) | `mvn -f Ecommerce-Backend/pom.xml test -o` | **PASS (with POM warning)** | **7/7 passed** (`EcomProjApplicationTests`: 3, `SecurityIntegrationTests`: 4) in 11.8s. Warnings: `org.jetbrains:annotations:RELEASE`, `AuthenticationProvider` warning. |
| Maven dependency tree | `mvn -f Ecommerce-Backend/pom.xml dependency:tree -o` | **PASS (with POM warning)** | Clean Spring Boot 3.3.3 tree; confirms `h2:2.2.224`, `spring-security:6.3.3`, `hibernate:6.5.2.Final`, `annotations:RELEASE`. |
| Backend live startup | `mvn -f Ecommerce-Backend/pom.xml spring-boot:run` | **PASS (with logs findings)** | Started on `:8080` in 5.26s. Logs caught **`SEC-001`** (plaintext password logged) and **`BE-016`** (`AuthenticationProvider` warning). |
| Live API probes | `curl` against `:8080` | **EXPOSED DEFECTS** | `GET /api/products` → `200` (124 items); `GET /api/categories` → `200` (13 items); `GET /api/product/99999` → **`401` empty** (`SEC-002`); `POST /api/auth/login` bad creds → **`401` empty** (`SEC-002`); `GET /api/products/search?keyword=` → **`200` all 124 items (~72 KB)** (`BE-010`); `releaseDate` → **`2024-12-31T18:30:00.000+00:00`** (`BE-005`). |
| Frontend unit tests | `npm --prefix Ecommerce-Frontend test` | **PASS** | Vitest 1.6.1: `1` test file passed, `3` tests passed (`productSpecifications.test.js`). |
| Frontend ESLint | `npm --prefix Ecommerce-Frontend run lint` | **PASS** | 0 errors, 0 warnings (`--max-warnings 0`). |
| Frontend production build | `npm --prefix Ecommerce-Frontend run build` | **PASS** | Vite 5.2.8 built in 2.14s (`index.js` 372.38 kB / 115.91 kB gzip, `index.css` 334.35 kB / 49.93 kB gzip). |

---

## 8. Production-Readiness Gaps & Demo Limitations (Section 14)

Clearly separated from implementation bugs as requested:

| ID | Category | Current State | Production Requirement |
| --- | --- | --- | --- |
| `PR-001` | Database (Demo-only) | In-memory H2, `ddl-auto=update`, H2-specific `data1.sql` (`JSON '...'`), `sql.init.mode=always` | PostgreSQL/MySQL + Flyway/Liquibase versioned migrations + `ddl-auto=validate` + idempotent dev-only seed profile |
| `PR-002` | Commerce (Demo-only) | Demo checkout; no payment gateway, tax/shipping, coupons, refunds, or email notifications | Stripe/Razorpay integration with webhook verification, idempotency keys, transactional outbox for emails |
| `PR-003` | DevOps / CI/CD | No `Dockerfile`, `docker-compose.yml`, `.env.example`, or `.github/workflows/` | Multi-stage Docker builds, GitHub Actions (build, test, lint, SAST, dependency audit), documented env template |
| `PR-004` | Observability | Default console logging, no Actuator, no metrics/tracing, no React ErrorBoundary | Spring Boot Actuator (`/actuator/health`), structured JSON logs w/ correlation IDs, Micrometer/OTel, frontend ErrorBoundary |
| `PR-005` | Deployment Security | `SHOPSPHERE_COOKIE_SECURE` defaults `false`, in-memory HTTP sessions, no CSP/HSTS tuning, no API versioning/OpenAPI | `Secure` cookies behind HTTPS, Redis/Spring Session for horizontal scaling, CSP/Permissions-Policy headers, SpringDoc OpenAPI |
| `PR-006` | Testing & Licensing | 7 backend tests, 3 frontend unit tests, no E2E, no `LICENSE` file | Add concurrency, validation, error-contract, upload, category/inventory, React Testing Library, and Playwright E2E tests; add `LICENSE` |

---

## 9. Duplicate, Unused, and Incomplete Code (Sections 15 & 16)

- **Duplicated logic:** `formatCurrency` / `Intl.NumberFormat` duplicated across 7+ frontend components with inconsistent decimals (`FE-013`). `toView` user conversion duplicated in `AuthController` and `CustomerAccountController`. `AddProduct.jsx` and `UpdateProduct.jsx` duplicate product form logic with diverging UX (`FE-010`). Lombok `@Data` duplicates manual getters/setters in `Product.java` (`BE-021`).
- **Unused assets & code:** `src/assets/unplugged.png`, `src/assets/react.svg`, `public/vite.svg`, `src/main/resources/products.json` (only `data1.sql` executes at runtime), `react-icons` & `sass` in `package.json` (verify removal — neither used in inspected source; `bootstrap-icons` used instead), unused imports in `CustomerOrderController.java` and `CategoryManagementService.java`.
- **Missing / incomplete features:** Password reset / forgot password, email verification, admin self-profile/password change (admins blocked from `/api/me`), product sorting/filtering (price range, brand, availability), reviews/ratings, wishlist, order cancellation by customer, order detail page/invoice, server-side persistent cart, admin audit log.

---

## 10. Prioritized Remediation Roadmap (Phase 9)

### P0 — Critical Security & Data Integrity
1. **Sanitize validation error handling & implement RFC 7807 `@RestControllerAdvice` (`SEC-001`, `SEC-002`, `BE-001`, `BE-011`).**  
   *Dependencies:* None.  
   *Acceptance Criteria:* Password never appears in logs on invalid input; unauthenticated 400/404/409/401 return exact status with JSON `ProblemDetail`; frontend `extractApiError()` displays real messages and never `[object Object]`.
2. **Fix concurrent stock & order-status races (`BE-002`, `BE-003`).**  
   *Dependencies:* P0.1 recommended.  
   *Acceptance Criteria:* `@Version` + `PESSIMISTIC_WRITE` on `CustomerOrder` cancellation and `Product` edits; multithreaded integration tests pass with zero lost updates or double-restocks.
3. **Add rate limiting on `/api/auth/login` and `/api/auth/register` (`SEC-003`).**  
   *Dependencies:* None.  
   *Acceptance Criteria:* Excessive auth attempts return `429 Too Many Requests`.

### P1 — Application-Breaking Bugs & Major Functional Failures
4. **Fix `Product` validation, DTO separation, and column lengths (`BE-004`, `BE-005`, `BE-013`).**  
   *Dependencies:* P0.1.  
   *Acceptance Criteria:* `ProductRequest`/`ProductResponse` DTOs with `@Valid`; `description` length >= 1000, `name` aligned (120 or 255 in both tables), `releaseDate` is `LocalDate` (no timezone shift), `EnabledRequest` uses `@NotNull Boolean`.
5. **Fix mobile admin sign-out (`FE-001`) and dark-mode `CheckoutPopup` (`FE-002`).**  
   *Dependencies:* None.  
   *Acceptance Criteria:* Admin can sign out at 375px width; dark-mode checkout modal meets WCAG AA contrast (>= 4.5:1).
6. **Pin `org.jetbrains:annotations` and fix/remove broken `mvnw` (`CFG-001`).**  
   *Dependencies:* None.  
   *Acceptance Criteria:* `mvn test` emits zero malformed-POM warnings; wrapper works or is cleanly removed.

### P2 — Business Logic Defects & Frontend/Backend Integration
7. **Add DB foreign keys & preserve default-address / product-visibility invariants (`DB-001`, `BE-014`, `BE-015`).**  
   *Acceptance Criteria:* Category FK prevents orphan states; deleting default address promotes another; cancelling order never re-enables a discontinued product.
8. **Fix image upload edge cases, password session revocation, and search escaping (`BE-009`, `BE-010`, `BE-012`).**  
   *Acceptance Criteria:* `image/jpg` accepted; blank search returns `[]`; password change invalidates other sessions and rejects reuse.
9. **Fix cart isolation, ghost items, polling flashes, and `CustomerProfile`/`AdminInventory` bugs (`FE-003`–`FE-010`, `FE-015`).**  
   *Dependencies:* P1.4.  
   *Acceptance Criteria:* Logout clears cart; guests do not poll `/api/auth/me`; `CustomerOrders` polls silently; `AdminInventory` defaults to all products with debounced search; shared `<ProductForm />` and confirmation modals used everywhere.

### P3 — Performance, Maintainability & Architecture
10. **Fix N+1 customer count, dashboard query, pagination, DB indexes, and externalize image blobs (`BE-006`, `BE-007`, `BE-008`, `DB-002`, `PERF-001`).**  
    *Acceptance Criteria:* Customer list runs constant queries; dashboard fetches only top 8; list endpoints paginated; images separated from `product` table with `Cache-Control` headers.
11. **Clean up startup warnings, CSRF handler, repo hygiene, and unused assets (`BE-016`–`BE-021`, `REPO-001`).**  
    *Acceptance Criteria:* Root `.gitignore` added; `target/` untracked; unused assets removed; zero Spring Security startup warnings.

### P4 — UI/UX, Accessibility & Responsiveness
12. **Improve accessibility, URL state, formatting helpers, and feedback toasts (`FE-011`–`FE-014`, `FE-016`).**  
    *Acceptance Criteria:* Visible toasts for cart/logout; keyboard-navigable search closing on Escape; URL-synced category filter; unified `formatCurrency` helper; `/api` production default in `axios.jsx`.

### P5 — Testing, Documentation & Production Readiness
13. **Expand automated test suite (`PR-006`).**  
    *Acceptance Criteria:* Integration tests covering error contract (`SEC-002`), log sanitization (`SEC-001`), concurrency (`BE-002`/`BE-003`), upload validation, category/inventory CRUD, plus React Testing Library & Playwright E2E flows.
14. **Containerization, PostgreSQL migrations, CI/CD, observability & security headers (`PR-001`–`PR-005`).**  
    *Acceptance Criteria:* Flyway + PostgreSQL profile, `Dockerfile` + `docker-compose.yml`, GitHub Actions CI, Actuator health probes, Redis sessions, `.env.example`, CSP/HSTS headers, OpenAPI docs, `LICENSE`.
