# ShopSphere — P1 Application Bugs & UX Remediation Report

**Remediation Date:** 2026-12-25  
**Base Commit:** `45ff8d6` (`Implement secure ShopSphere RBAC and documentation`)  
**Source Audit:** [SHOPSPHERE_COMPLETE_CODEBASE_AUDIT.md](file:///Users/apple/ShopSphere-Full-Stack-E-Commerce-Platform/SHOPSPHERE_COMPLETE_CODEBASE_AUDIT.md)  
**Prior Batch:** [SHOPSPHERE_P0_REMEDIATION_REPORT.md](file:///Users/apple/ShopSphere-Full-Stack-E-Commerce-Platform/SHOPSPHERE_P0_REMEDIATION_REPORT.md)  
**Scope:** Strictly P1 items (`BE-004`, `BE-005`, `BE-013`, `FE-001`, `FE-002`, `CFG-001`). No database engine swap, no Redis/Docker/Flyway additions, no unrelated dependency upgrades.

---

## 1. Summary of Issues Fixed

| ID | Severity | Status | Summary of Fix |
| --- | --- | --- | --- |
| `BE-004` | HIGH | **FIXED** | Added `ProductRequest` and `ProductResponse` DTOs with `@Valid` Bean Validation, aligned `Product` / `OrderLine` column lengths (`name`: 120, `description`: 1000, `brand`/`model`: 100, `category`: 80, `price`: `precision=12, scale=2`), added `@Valid` + `@NotNull`/`@Min(1)` on `CheckoutItemRequest`, and validated `specifications` (`size`, `color`, non-empty `features`). |
| `BE-005` | HIGH | **FIXED** | Replaced `java.util.Date` with `java.time.LocalDate` on `Product`, `ProductRequest`, and `ProductResponse` with explicit ISO `yyyy-MM-dd` `@JsonFormat`; updated `Product.jsx` to parse `YYYY-MM-DD` without UTC day-shift. |
| `BE-013` | MEDIUM | **FIXED** | Changed `AdminManagementController.EnabledRequest` from primitive `boolean enabled` to `@NotNull Boolean enabled` with `@Valid` so omitted `{}` or `null` returns `400` instead of silently disabling the customer. |
| `FE-001` | HIGH | **FIXED** | Added `.admin-topbar-actions` with `.admin-topbar-signout` (hidden `> 850px`, shown `<= 850px`, `min-height: 44px`, `flex-wrap: wrap`, keyboard accessible) so sign-out works at `375px`, `768px`, `850px`, and desktop without duplicate visible buttons. |
| `FE-002` | HIGH | **FIXED** | Explicitly themed `.modal-content`, `.modal-header`, `.modal-footer`, `.form-select`, `.form-control`, links, `.btn-secondary`, and `.btn-close` (inverted in dark mode), and synced `data-bs-theme` on `<html>` from `Navbar.jsx`. All tested text/background pairs exceed WCAG AA `4.5:1`. |
| `CFG-001` | HIGH | **FIXED** | Pinned `org.jetbrains:annotations` from malformed `RELEASE` to explicit `26.1.0` (cached locally; zero POM warnings) and removed broken `Ecommerce-Backend/mvnw` and `Ecommerce-Backend/mvnw.cmd` scripts (missing `.mvn/`). |

---

## 2. Root Causes & Implementation Decisions

### `BE-004` — Product DTOs, Validation & Length Alignment
- **Root Cause:** `ProductController` bound and returned the raw `Product` JPA entity without `@Valid`. Default JPA column lengths left `Product.description` at `VARCHAR(255)` (vs. UI `maxLength={1000}`) and `Product.name` at `VARCHAR(255)` (vs. `OrderLine.productName` `VARCHAR(120)`). `CheckoutRequest.items` also lacked `@Valid`.
- **Implementation:**
  - Added `ProductRequest` and `ProductResponse` records in `ApiDtos.java` with `@NotBlank`, `@Size`, `@DecimalMin("0.01")`, `@Digits(integer = 10, fraction = 2)`, `@Min(0)`, and `@JsonFormat(pattern = "yyyy-MM-dd")`.
  - Aligned `@Column` definitions on `Product.java` (`name`: 120, `model`: 100, `brand`: 100, `description`: 1000, `category`: 80, `price`: `precision = 12, scale = 2`, `releaseDate`: `nullable = false`).
  - Added `@NotNull @Min(1)` on `CheckoutItemRequest` and `@Valid` on `CheckoutRequest.items`.
  - Enforced `specifications` structure (`size`, `color`, non-empty `features` list of non-blank strings) in `ProductService`.
  - Kept `stockQuantity`/`productAvailable` required on create (`POST /api/product`) and completely ignored on metadata update (`PUT /api/product/{id}`), preserving the P0 `BE-002` concurrency guarantee.
  - Updated `AdminManagementController.inventory` and `updateStock` to return `ProductResponse` DTOs.
  - Updated `UpdateProduct.jsx` to submit an explicit metadata-only payload (omitting `id`, `imageName`, `imageType`, `stockQuantity`, and `productAvailable`) and reuse the `PUT` response directly instead of issuing a redundant `GET`.

### `BE-005` — `LocalDate` Release Dates
- **Root Cause:** `java.util.Date` converted SQL `DATE` `'2025-01-01'` to midnight in the server timezone (`Asia/Kolkata`, `+05:30`), serializing as `"2024-12-31T18:30:00.000+00:00"` and shifting the edit form back by one day.
- **Implementation:** Migrated `Product.releaseDate` to `java.time.LocalDate` and formatted `ProductRequest`/`ProductResponse` as ISO `yyyy-MM-dd`. Updated `Product.jsx` to parse `YYYY-MM-DD` directly as local calendar parts instead of UTC-midnight `new Date(value)`.

### `BE-013` — `EnabledRequest` Validation
- **Root Cause:** Primitive `boolean enabled` deserialized missing JSON properties as `false`, risking accidental customer account disablement.
- **Implementation:** Changed `EnabledRequest` to `record EnabledRequest(@NotNull Boolean enabled)` and added `@Valid` in `AdminManagementController.setCustomerEnabled`.

### `FE-001` — Admin Mobile Sign-Out
- **Root Cause:** `.admin-sidebar-footer { display: none; }` hid the only logout button below `850px`.
- **Implementation:** Added `.admin-topbar-actions` + `.admin-topbar-signout` in `AdminLayout.jsx` reusing `handleLogout`. Desktop (`> 850px`) shows only the sidebar sign-out; viewports `<= 850px` show only the topbar sign-out (`min-height: 44px`, `flex-wrap: wrap`, keyboard accessible with visible `:focus-visible` ring). Used specificity rather than `!important`.

### `FE-002` — `CheckoutPopup` Dark-Mode Contrast
- **Root Cause:** `App.css` set `.modal-content { color: var(--text); }` without overriding `background-color`, causing light text (`#f0f4fa`) on Bootstrap's white modal surface (`#ffffff`).
- **Implementation:** Defined explicit `background-color: var(--surface)`, `color: var(--text)`, border colors, form control colors, link contrast (`var(--accent)`), secondary button colors, inverted `.btn-close`, and `data-bs-theme` synchronization on `<html>` in `Navbar.jsx`.

### `CFG-001` — Maven Dependency & Wrapper
- **Root Cause:** `org.jetbrains:annotations` used deprecated `<version>RELEASE</version>`, and `Ecommerce-Backend/.mvn/` was missing so `mvnw`/`mvnw.cmd` could not run.
- **Implementation:** Pinned `org.jetbrains:annotations` to `26.1.0` (verified present in local Maven cache; zero POM warnings) and removed broken `mvnw` and `mvnw.cmd` scripts. Installed Maven (`mvn`) remains the documented build command.

---

## 3. Files Created, Modified, and Removed

### Created
- `Ecommerce-Backend/src/test/java/com/cart/ecom_proj/P1ValidationAndDtoTests.java`
- `Ecommerce-Frontend/src/components/p1UiRegression.test.js`
- `SHOPSPHERE_P1_REMEDIATION_REPORT.md` (this file)

### Modified
- `Ecommerce-Backend/pom.xml`
- `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/model/Product.java`
- `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/model/CheckoutItemRequest.java`
- `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/dto/ApiDtos.java`
- `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/service/ProductService.java`
- `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/controller/ProductController.java`
- `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/controller/AdminManagementController.java`
- `Ecommerce-Backend/src/test/java/com/cart/ecom_proj/ConcurrencyIntegrationTests.java`
- `Ecommerce-Frontend/src/components/AdminLayout.jsx`
- `Ecommerce-Frontend/src/components/Navbar.jsx`
- `Ecommerce-Frontend/src/components/UpdateProduct.jsx`
- `Ecommerce-Frontend/src/components/Product.jsx`
- `Ecommerce-Frontend/src/App.css`
- `SHOPSPHERE_COMPLETE_CODEBASE_AUDIT.md` (inline P1 remediation status updated; historical findings preserved)

### Removed
- `Ecommerce-Backend/mvnw` (broken — missing `.mvn/wrapper/`)
- `Ecommerce-Backend/mvnw.cmd` (broken — missing `.mvn/wrapper/`)

---

## 4. Tests Added

### Backend — `P1ValidationAndDtoTests` (5 integration tests)
1. `productSupports1000CharDescription120CharNameAndCheckoutSnapshot`
2. `productDtoRejectsInvalidAndOverLengthFields`
3. `localDateSerializesWithoutOneDayShiftOnReadAndUpdate` (tested explicitly under `Asia/Kolkata`)
4. `checkoutValidatesNestedItemConstraints`
5. `enabledRequestRequiresExplicitBooleanAndTogglesAccount`

### Frontend — `p1UiRegression.test.js` (3 Vitest tests)
1. `defines explicit modal surface and text colors with WCAG AA contrast in light and dark modes`
2. `keeps admin sign-out accessible at mobile widths (<=850px) without overflowing or duplicating on desktop`
3. `sends metadata-only payload in UpdateProduct and formats ISO LocalDate without UTC shift`

---

## 5. Exact Commands & Verification Results

| Command | Result |
| --- | --- |
| `mvn -f Ecommerce-Backend/pom.xml test -o` (P0 baseline) | **PASS** — `21` run, `0` failures, `0` errors, `0` skipped |
| `mvn -f Ecommerce-Backend/pom.xml clean test -o` | **PASS** — `26` run, `0` failures, `0` errors, `0` skipped (`18.3s`, zero POM warnings) |
| `mvn -f Ecommerce-Backend/pom.xml clean verify -o` | **PASS** — `26` run, `0` failures, `0` errors, `0` skipped (`19.2s`, JAR packaged, zero POM warnings) |
| `npm --prefix Ecommerce-Frontend test` | **PASS** — `2` test files passed, `6` tests passed (`371ms`) |
| `npm --prefix Ecommerce-Frontend run lint` | **PASS** — `0` errors, `0` warnings |
| `npm --prefix Ecommerce-Frontend run build` | **PASS** — built in `2.28s` (`index.js`: `373.05 kB`, `index.css`: `335.55 kB`) |

*(No Playwright or E2E test suite is configured in this repository; `p1UiRegression.test.js` runs directly in Vitest without adding `jsdom`/`@testing-library/react` dependencies.)*

---

## 6. Confirmation of P0 Protections & Remaining Limitations

- **P0 protections intact:** All 21 baseline tests — including `P0SecurityAndErrorTests` (password log sanitization, `DispatcherType.ERROR` handling, RFC 7807 `ProblemDetail`, rate limiting), `ConcurrencyIntegrationTests` (lost-update & double-restock prevention), and `SecurityIntegrationTests` (RBAC, CSRF, ownership checks, disabled-session rejection) — continue passing without modification or weakening.
- **Limitations:**
  - Frontend modal/mobile tests validate CSS rules, WCAG AA contrast ratios via luminance math, and component contracts without a headless browser (`Playwright` is not installed). Visual inspection in a real browser at `375px`/`768px`/`850px` is recommended when starting the live dev server.
  - `org.jetbrains:annotations` is pinned to `26.1.0` rather than removed; removing it completely can be evaluated during P3 cleanup since it has zero references in `src/`.
  - Pre-existing `AuthenticationProvider` startup warning (`BE-016`) remains scheduled for P3.
  - Remaining P2–P5 audit items (`DB-001`–`DB-002`, `BE-006`–`BE-012`, `BE-014`–`BE-021`, `FE-003`–`FE-016`, `PERF-001`, `REPO-001`, `PR-001`–`PR-006`) remain open.
