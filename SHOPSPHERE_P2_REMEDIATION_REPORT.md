# ShopSphere — P2 Business Logic, Database Integrity & Frontend Workflow Remediation Report

**Remediation Date:** 2026-12-25  
**Base Commit:** `45ff8d6` (`Implement secure ShopSphere RBAC and documentation`)  
**Source Audit:** [SHOPSPHERE_COMPLETE_CODEBASE_AUDIT.md](file:///Users/apple/ShopSphere-Full-Stack-E-Commerce-Platform/SHOPSPHERE_COMPLETE_CODEBASE_AUDIT.md)  
**Prior Batches:** [SHOPSPHERE_P0_REMEDIATION_REPORT.md](file:///Users/apple/ShopSphere-Full-Stack-E-Commerce-Platform/SHOPSPHERE_P0_REMEDIATION_REPORT.md), [SHOPSPHERE_P1_REMEDIATION_REPORT.md](file:///Users/apple/ShopSphere-Full-Stack-E-Commerce-Platform/SHOPSPHERE_P1_REMEDIATION_REPORT.md)  
**Scope:** Strictly P2 items (`DB-001`, `BE-009`, `BE-010`, `BE-012`, `BE-014`, `BE-015`, `FE-003`–`FE-010`, `FE-015`).

---

## 1. Summary of Issues Fixed (15 Audit Findings)

| ID | Severity | Status | Summary |
| --- | --- | --- | --- |
| `DB-001` | HIGH | **FIXED** | Added real DB foreign keys `fk_product_category` (`Product.category_id → product_categories.id`) and `fk_order_line_product` (`OrderLine.product_ref_id → product.id`). Startup links all 124 seeded products; category rename/delete lock the category row; deleting a product in a terminal historical order detaches the FK while preserving order line snapshots. |
| `BE-009` | MEDIUM | **FIXED** | Image upload supports genuine JPEG with `image/jpg`, validates magic bytes, sanitizes/truncates `imageName`, and guards `MediaType.parseMediaType` against corrupted DB values (returning `404` instead of `500`), keeping `X-Content-Type-Options: nosniff`. |
| `BE-010` | MEDIUM | **FIXED** | Empty/whitespace search returns `[]`; keywords `> 100` chars return `400`; `\`, `%`, and `_` are escaped with `ESCAPE '\'` inside parameterized JPQL queries. |
| `BE-012` | MEDIUM | **FIXED** | Added `CustomerAccount.sessionVersion` checked by `EnabledAccountFilter`. Password change rejects wrong current password and password reuse, increments `sessionVersion` under account lock, rotates the caller's current session (keeping caller signed in), immediately revokes all other sessions (`401`), and returns `204 No Content`. |
| `BE-014` | MEDIUM | **FIXED** | `CustomerAddressController` locks the owning `CustomerAccount` row (`findByIdForUpdate`) on `create`, `update`, and `delete`, guaranteeing at most one default address under concurrency and promoting another address when deleting/unchecking the default. |
| `BE-015` | MEDIUM | **FIXED** | Added `Product.active` (`boolean default true`) to separate admin-hidden/discontinued visibility from temporary zero-stock state. Order cancellation restores stock for active sold-out products (`productAvailable=true`) while leaving hidden/discontinued products unavailable (`productAvailable=false`). |
| `FE-003` | MEDIUM | **FIXED** | `CustomerOrders.jsx` performs silent background refreshes without flashing the loading panel, uses `AbortController`, prevents overlapping requests (`inFlightRef`), and retains previously loaded orders on error. |
| `FE-004` | MEDIUM | **FIXED** | `AuthContext.jsx` skips 60s/focus `/api/auth/me` polling when unauthenticated (`user === null`). |
| `FE-005` | MEDIUM | **FIXED** | `CustomerProfile.jsx` calls `refreshUser()` after profile save, sets `country` `maxLength={80}`, resets stale edit state when deleting the edited address (or on `404`), adds per-form submitting guards, and uses `ConfirmDialog`. |
| `FE-006` | MEDIUM | **FIXED** | Cart is isolated per user (`cart:user:<id>` vs `cart:guest`), cleared on logout, reconciled against the catalog (pruning deleted items, clamping quantities, refreshing prices with dismissible notice), and `Cart`/`CheckoutPopup` surface `addressError` and unavailable item warnings. |
| `FE-007` | MEDIUM | **FIXED** | `Home.jsx` and `Product.jsx` hide `"Add to cart"` for `ADMIN` users (showing `"Edit product"` instead). |
| `FE-008` | MEDIUM | **FIXED** | `AdminInventory.jsx` defaults to `"All products"` with a `"Low stock only"` toggle, debounced catalog search and threshold input with `AbortController`, strict non-negative whole-number validation (empty input cannot save as `0`), and calls `refreshData()`. |
| `FE-009` | MEDIUM | **FIXED** | Added accessible React-Bootstrap `ConfirmDialog` across `Product`, `AdminProducts` (replacing `window.confirm`), `AdminCategories`, `AdminOrders` (before `CANCELLED`), `AdminCustomers` (before disabling), and `CustomerProfile` (before deleting an address). |
| `FE-010` | MEDIUM | **FIXED** | Shared `validateProductImage` (`<= 5 MB`, JPEG/JPG/PNG/GIF/WEBP) in `AddProduct` & `UpdateProduct`; `UpdateProduct` now uses structured specification inputs (`size`, `color`, `features`) matching `AddProduct`; both Cancel links navigate to `/admin/products`; metadata-only updates never touch inventory fields. |
| `FE-015` | LOW | **FIXED** | `AdminProducts`, `AdminCategories`, and `AdminInventory` call `refreshData()` after mutations; `AdminOrders` supports expandable rows showing full delivery address and line items; `AdminCustomers` detail shows order totals. |

---

## 2. Database Relationship & Security Decisions

- **`Product.category_id` (`fk_product_category`):** Keeps `Product.category` string column for seamless `data1.sql` seeding and API compatibility while adding a real `@ManyToOne` FK to `product_categories`. `CategoryManagementService.run()` links all 124 seeded products on startup. Category deletion and rename acquire a pessimistic lock on the category row (`CategoryRepo.findByIdForUpdate`).
- **`OrderLine.product_ref_id` (`fk_order_line_product`):** Enforces FK integrity for active references without cascading deletes. `ProductService.deleteProduct` blocks deletion (`409`) if referenced by any active order, and detaches `product_ref_id` only for terminal historical orders (`DELIVERED`, `CANCELLED`), keeping immutable snapshot columns (`productId`, `productName`, `unitPrice`, `quantity`).
- **Product visibility (`Product.active`):** Distinguishes deliberate hiding/discontinuing (set via `PUT /api/admin/inventory/{productId}`) from temporary stock depletion at checkout. Prevents cancellation from accidentally re-listing discontinued items.
- **Session revocation (`CustomerAccount.sessionVersion`):** Deterministic integer counter incremented on password change; verified on every authenticated request in `EnabledAccountFilter`. Avoids introducing Redis or Spring Session while immediately revoking all other active sessions. Caller's current session ID is rotated via `changeSessionId()` and remains signed in.
- **API contract changes:**
  - `PUT /api/me/password` now returns **`204 No Content`** (previously `200` empty body) and rejects reusing the current password (`400`).
  - `GET /api/products/search?keyword=` returns **`[]`** on blank/whitespace input (previously returned all 124 products) and **`400`** when `> 100` characters.
  - All other existing API paths and JSON shapes remain backward-compatible.

---

## 3. Files Created & Modified

### Created
- `Ecommerce-Backend/src/test/java/com/cart/ecom_proj/P2BusinessLogicAndIntegrityTests.java`
- `Ecommerce-Frontend/src/utils/apiError.js`
- `Ecommerce-Frontend/src/utils/cartState.js`
- `Ecommerce-Frontend/src/utils/productImageValidation.js`
- `Ecommerce-Frontend/src/components/ConfirmDialog.jsx`
- `Ecommerce-Frontend/src/components/p2WorkflowRegression.test.js`
- `SHOPSPHERE_P2_REMEDIATION_REPORT.md` (this file)

### Modified
- **Backend:**
  - `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/model/Product.java`
  - `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/model/OrderLine.java`
  - `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/model/CustomerAccount.java`
  - `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/repo/CategoryRepo.java`
  - `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/repo/CustomerAccountRepo.java`
  - `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/repo/OrderLineRepo.java`
  - `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/repo/ProductRepo.java`
  - `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/service/CategoryManagementService.java`
  - `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/service/ProductService.java`
  - `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/service/OrderService.java`
  - `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/controller/ProductController.java`
  - `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/controller/AdminManagementController.java`
  - `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/controller/CustomerAddressController.java`
  - `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/controller/CustomerAccountController.java`
  - `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/controller/AuthController.java`
  - `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/security/EnabledAccountFilter.java`
- **Frontend:**
  - `Ecommerce-Frontend/src/Context/AuthContext.jsx`
  - `Ecommerce-Frontend/src/Context/Context.jsx`
  - `Ecommerce-Frontend/src/components/AccountAccess.jsx`
  - `Ecommerce-Frontend/src/components/Home.jsx`
  - `Ecommerce-Frontend/src/components/Product.jsx`
  - `Ecommerce-Frontend/src/components/Cart.jsx`
  - `Ecommerce-Frontend/src/components/CheckoutPopup.jsx`
  - `Ecommerce-Frontend/src/components/CustomerOrders.jsx`
  - `Ecommerce-Frontend/src/components/CustomerProfile.jsx`
  - `Ecommerce-Frontend/src/components/AdminInventory.jsx`
  - `Ecommerce-Frontend/src/components/AdminProducts.jsx`
  - `Ecommerce-Frontend/src/components/AdminCategories.jsx`
  - `Ecommerce-Frontend/src/components/AdminOrders.jsx`
  - `Ecommerce-Frontend/src/components/AdminCustomers.jsx`
  - `Ecommerce-Frontend/src/components/AddProduct.jsx`
  - `Ecommerce-Frontend/src/components/UpdateProduct.jsx`
- **Documentation:**
  - `SHOPSPHERE_COMPLETE_CODEBASE_AUDIT.md` (inline P2 status markers updated; historical findings preserved)

---

## 4. Verification Results

| Command | Result |
| --- | --- |
| `mvn -f Ecommerce-Backend/pom.xml clean test -o` | **PASS** — `32` run, `0` failures, `0` errors, `0` skipped (`22.0s`) |
| `mvn -f Ecommerce-Backend/pom.xml clean verify -o` | **PASS** — `32` run, `0` failures, `0` errors, `0` skipped (`21.9s`, JAR packaged, zero POM warnings) |
| `npm --prefix Ecommerce-Frontend test` | **PASS** — `3` test files passed, `16` tests passed (`393ms`) |
| `npm --prefix Ecommerce-Frontend run lint` | **PASS** — `0` errors, `0` warnings |
| `npm --prefix Ecommerce-Frontend run build` | **PASS** — built in `1.81s` (`index.js`: `381.81 kB`, `index.css`: `335.55 kB`) |

All P0 and P1 test suites (`P0SecurityAndErrorTests`, `ConcurrencyIntegrationTests`, `AuthRateLimiterTest`, `P1ValidationAndDtoTests`, `SecurityIntegrationTests`, `EcomProjApplicationTests`, `p1UiRegression.test.js`, `productSpecifications.test.js`) passed unchanged alongside the new P2 suites (`P2BusinessLogicAndIntegrityTests`, `p2WorkflowRegression.test.js`).

---

## 5. Remaining Limitations & Open Audit Items

- **Deferred / Not in P2 scope:**
  - `Product.category_id` remains nullable at DDL creation time because H2 executes `data1.sql` before `CategoryManagementService` populates `product_categories`; switching to Flyway/PostgreSQL in P5 will enforce `NOT NULL` directly in DDL.
  - Password reset / email verification and Playwright E2E tests are explicitly out of scope for P2.
- **Open audit batches (P3–P5):**
  - P3: `BE-006` (N+1 customer counts), `BE-007` (dashboard top-8 query), `BE-008` (pagination), `DB-002` (explicit indexes), `PERF-001` (`@Lob` image externalization), `BE-016`–`BE-021`, `REPO-001`.
  - P4: `FE-011`–`FE-014`, `FE-016`.
  - P5: `PR-001`–`PR-006`.
