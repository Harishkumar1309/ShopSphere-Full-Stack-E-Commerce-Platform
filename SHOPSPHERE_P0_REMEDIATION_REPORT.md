# ShopSphere — P0 Critical Security & Data Integrity Remediation Report

**Remediation Date:** 2026-12-25  
**Base Commit:** `45ff8d6` (`Implement secure ShopSphere RBAC and documentation`)  
**Source Audit:** [SHOPSPHERE_COMPLETE_CODEBASE_AUDIT.md](file:///Users/apple/ShopSphere-Full-Stack-E-Commerce-Platform/SHOPSPHERE_COMPLETE_CODEBASE_AUDIT.md)  
**Scope:** Strictly P0 remediation batch (`SEC-001`, `SEC-002`, `BE-001`, `BE-002`, `BE-003`, `SEC-003`). No frontend files modified; no Spring Boot, Java, or H2 upgrades; no extra dependencies added.

---

## 1. Summary of Issues Fixed

| ID | Severity | Status | Summary of Fix |
| --- | --- | --- | --- |
| `SEC-001` | CRITICAL | **FIXED** | Sanitized `MethodArgumentNotValidException` & `ConstraintViolationException` handling logs only field names — never rejected values, raw `BindingResult`, or malformed request snippets. |
| `SEC-002` | CRITICAL | **FIXED** | Permitted `DispatcherType.ERROR` (without exposing direct external `/error` requests) and replaced `response.sendError(...)` in security handlers/filter with direct RFC 7807 JSON writes. |
| `BE-001` | HIGH | **FIXED** | Added `@Order(Ordered.HIGHEST_PRECEDENCE)` `@RestControllerAdvice` (`GlobalExceptionHandler`) returning consistent RFC 7807 `ProblemDetail` (`type`, `title`, `status`, `detail`, `instance`, optional `fieldErrors`). |
| `BE-002` | HIGH | **FIXED** | Wrapped `ProductService.addProduct`/`updateProduct`/`deleteProduct` in `@Transactional`, locked rows with `findByIdForUpdate`, prevented `updateProduct` from overwriting `stockQuantity`/`productAvailable`, and forced `id=0` on creation. |
| `BE-003` | HIGH | **FIXED** | Added `CustomerOrderRepo.findByIdForUpdate` (`PESSIMISTIC_WRITE`), updated `OrderService.updateStatus` to lock the order row before state checks and `saveAndFlush`, and kept consistent lock ordering (`customer_orders` → `product` ascending ID). |
| `SEC-003` | HIGH | **FIXED** | Added bounded, thread-safe, clock-injectable in-memory `AuthRateLimiter` protecting `/api/auth/login` (IP + IP/email, cleared on success) and `/api/auth/register` (IP), returning `429 Too Many Requests` + `Retry-After` without account enumeration. |

---

## 2. Root Causes & Implementation Decisions

### `SEC-001` & `BE-001` — Password Logging & Global RFC 7807 Exception Handling
- **Root Cause:** No `@RestControllerAdvice` existed. Spring's `DefaultHandlerExceptionResolver` logged full `FieldError` details including plaintext `rejected value` for `password`, while Spring Boot 3 omitted `message`/`detail` from default `/error` JSON.
- **Implementation:**
  - Created `ProblemDetailsWriter` (shared RFC 7807 builder and servlet response writer using `application/problem+json`).
  - Created `RateLimitExceededException` carrying `retryAfterSeconds`.
  - Created `GlobalExceptionHandler` annotated with **`@Order(Ordered.HIGHEST_PRECEDENCE)`** and `@RestControllerAdvice`.
    - *Important discovery during testing:* Enabling `spring.mvc.problemdetails.enabled=true` causes Spring Boot's auto-configured `ProblemDetailsExceptionHandler` to intercept `MethodArgumentNotValidException` and `HttpMessageNotReadableException` before an unordered `@RestControllerAdvice`. Adding `@Order(Ordered.HIGHEST_PRECEDENCE)` resolved this cleanly so our sanitized handler always executes first (verified by `P0SecurityAndErrorTests`).
  - Handlers cover: `MethodArgumentNotValidException` (safe `fieldErrors`), `ConstraintViolationException`, `RateLimitExceededException` (`429` + `Retry-After`), `ResponseStatusException`, `OptimisticLockingFailureException` / `PessimisticLockingFailureException` (`409`), `DataIntegrityViolationException` (`409`, no SQL leakage), `HttpMessageNotReadableException` (`400`, no raw snippet echo), `MaxUploadSizeExceededException` (`413`), missing part/param/type mismatch (`400`), `HttpRequestMethodNotSupportedException` (`405`), `NoResourceFoundException` (`404`), `AccessDeniedException` (`403`), `AuthenticationException` (`401`), and fallback `Exception` (`500`, generic client detail).
  - Configured `application.properties`: `spring.mvc.problemdetails.enabled=true`, `server.error.include-stacktrace=never`, `server.error.include-exception=false`, `server.error.include-message=never`.

### `SEC-002` — Error Dispatch & Security Filter Responses
- **Root Cause:** `SecurityConfiguration.authorizeHttpRequests` did not allow `DispatcherType.ERROR`, so Tomcat error forwards from unauthenticated `400`/`404`/`409`/`401` exceptions fell through to `.anyRequest().authenticated()` and returned empty `401` responses (`Content-Length: 0`).
- **Implementation:**
  - Added `.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()` in `SecurityConfiguration.java`. Direct external `GET /error` requests remain blocked (`401`, verified in tests).
  - Updated `authenticationEntryPoint`, `accessDeniedHandler`, and `EnabledAccountFilter` to write RFC 7807 `application/problem+json` directly via `ProblemDetailsWriter` instead of `response.sendError(...)`.
  - Preserved all existing CSRF, session, CORS, `CUSTOMER`, and `ADMIN` authorization rules.

### `BE-002` — Product Metadata vs. Inventory Concurrency
- **Root Cause:** `ProductService.updateProduct` lacked `@Transactional` and row locking, and blindly saved the incoming `Product` object over the DB row — overwriting concurrent stock deductions performed by checkout.
- **Implementation:**
  - Annotated `addProduct`, `updateProduct`, and `deleteProduct` with `@Transactional`.
  - Updated `updateProduct` to acquire `productRepo.findByIdForUpdate(id)`, update metadata + optional image only, and **never overwrite `stockQuantity` or `productAvailable`** (dedicated inventory adjustments stay in `PUT /api/admin/inventory/{productId}`). This preserves 100% API compatibility with existing `UpdateProduct.jsx`.
  - Updated `deleteProduct` to lock the row via `findByIdForUpdate(id)` before checking active orders and deleting.
  - Updated `addProduct` to force `product.setId(0)` so `POST` cannot overwrite an existing row via merge.

### `BE-003` — Order Cancellation Double-Restock Prevention
- **Root Cause:** `OrderService.updateStatus` fetched `CustomerOrder` without locking (`findById`), allowing concurrent `CANCELLED` requests to both pass `isAllowedTransition` and both call `restoreInventory`.
- **Implementation:**
  - Added `CustomerOrderRepo.findByIdForUpdate(@Param("id") Long id)` using `@Lock(LockModeType.PESSIMISTIC_WRITE)` without `@EntityGraph` outer joins (compatible with H2, PostgreSQL, and MySQL).
  - Updated `OrderService.updateStatus` to lock the order row first, verify the state machine, call `restoreInventory` (locking products in ascending `productId` order and aggregating quantities in `O(n)` via `HashMap`), set status, and `saveAndFlush`.
  - **Deadlock Prevention:** Consistent global lock order: `customer_orders` row → `product` rows in ascending `productId` order (`placeOrder` only locks `product` rows in ascending ID order and inserts a new order; `updateProduct`/`deleteProduct`/`updateStock` lock a single `product` row).

### `SEC-003` — Bounded In-Memory Auth Rate Limiter
- **Root Cause:** No brute-force or registration-abuse throttling existed on `/api/auth/login` or `/api/auth/register`.
- **Implementation:**
  - Added `AuthRateLimiter` using `ConcurrentHashMap`, injectable `Clock`, periodic expired-entry cleanup, and bounded capacity (`maxEntries`, evicting oldest entries on overflow).
  - Login limits track failed attempts by both `clientIp` (default `20 / 5 min`) and `(clientIp, normalizedEmail)` (default `5 / 5 min`) — preventing an attacker from locking out a victim from a different IP while stopping both targeted guessing and IP-based password spraying. Successful login clears the `(clientIp, normalizedEmail)` counter.
  - Registration limits track attempts by `clientIp` (default `10 / 1 hour`).
  - Rate limits are checked **before** `authenticationManager.authenticate(...)` and return identical `429` + `Retry-After` responses regardless of whether the account exists (no enumeration).
  - `X-Forwarded-For` is ignored unless `shopsphere.security.rate-limit.trust-proxy-headers=true`.
  - All thresholds are configurable via `shopsphere.security.rate-limit.*` / environment variables in `application.properties`.
- **Single-Instance Limitation:** Because state is stored in JVM memory, counters are not shared across multiple application instances. Clustered deployments should move rate limiting to Redis or an API gateway/WAF.

---

## 3. Files Created & Modified

### Created
- `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/exception/RateLimitExceededException.java`
- `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/exception/ProblemDetailsWriter.java`
- `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/exception/GlobalExceptionHandler.java`
- `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/security/AuthRateLimiter.java`
- `Ecommerce-Backend/src/test/java/com/cart/ecom_proj/security/AuthRateLimiterTest.java`
- `Ecommerce-Backend/src/test/java/com/cart/ecom_proj/P0SecurityAndErrorTests.java`
- `Ecommerce-Backend/src/test/java/com/cart/ecom_proj/ConcurrencyIntegrationTests.java`
- `SHOPSPHERE_P0_REMEDIATION_REPORT.md` (this file)

### Modified
- `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/security/SecurityConfiguration.java`
- `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/security/EnabledAccountFilter.java`
- `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/controller/AuthController.java`
- `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/repo/CustomerOrderRepo.java`
- `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/service/OrderService.java`
- `Ecommerce-Backend/src/main/java/com/cart/ecom_proj/service/ProductService.java`
- `Ecommerce-Backend/src/main/resources/application.properties`
- `SHOPSPHERE_COMPLETE_CODEBASE_AUDIT.md` (remediation status notes updated; historical findings preserved)

---

## 4. New Automated Tests Added (14 New Tests → 21 Total)

1. **`AuthRateLimiterTest` (6 unit tests):**
   - `enforcesPerAccountLimitAndRecoversAfterWindow`
   - `successfulLoginClearsAccountFailureCount`
   - `enforcesPerIpSprayingLimitAcrossDifferentAccounts`
   - `enforcesRegistrationRateLimitAndRecovers`
   - `ignoresForwardedHeaderUnlessTrustedProxyEnabled`
   - `boundsTrackedEntriesUnderFlood`
2. **`P0SecurityAndErrorTests` (6 MockMvc + Logback integration tests):**
   - `registrationValidationFailureNeverLogsPasswordAndReturnsProblemDetail`
   - `passwordUpdateValidationFailureNeverLogsPasswordAndReturnsProblemDetail`
   - `unauthenticatedErrorsReturnAccurateStatusCodesAndJsonBodies` (404, 401, 409, 400 malformed JSON w/ secret redaction, 401 protected, 401 direct `/error`, 403 customer→admin)
   - `unexpectedExceptionHandlerNeverLeaksInternalDetails` (500 safe generic detail)
   - `loginRateLimiterEnforces429WithoutAccountEnumeration` (existing vs missing email identical `429` + `Retry-After`, legitimate login from separate IP succeeds)
   - `registrationRateLimiterBlocksAbuseFromSameIp`
3. **`ConcurrencyIntegrationTests` (2 multithreaded integration tests):**
   - `concurrentMetadataUpdateDoesNotOverwriteCheckoutStockDeduction`
   - `concurrentOrderCancellationsRestoreInventoryExactlyOnce`

---

## 5. Verification Results

- **Baseline (`mvn -f Ecommerce-Backend/pom.xml test -o`):** 7/7 passed.
- **Post-fix (`mvn -f Ecommerce-Backend/pom.xml clean test -o`):**
  - Initial run caught Spring Boot `ProblemDetailsExceptionHandler` precedence issue (3 assertions failed in `P0SecurityAndErrorTests`).
  - Added `@Order(Ordered.HIGHEST_PRECEDENCE)` to `GlobalExceptionHandler`.
  - Re-run passed: **21 run, 0 failures, 0 errors, 0 skipped** (`BUILD SUCCESS`, 16.5s).
- **Post-fix (`mvn -f Ecommerce-Backend/pom.xml clean verify -o`):** **BUILD SUCCESS** (21.5s) — **21 run, 0 failures, 0 errors, 0 skipped**; executable JAR packaged (`target/ecom-proj-0.0.1-SNAPSHOT.jar`).

*(Note: Maven offline tests require running outside restricted JVM sandboxes on JDK 23 because Mockito ByteBuddy performs VM self-attach.)*

---

## 6. Remaining Limitations & Outstanding Audit Items

- **In-memory rate limiter (`SEC-003`):** Per-instance only; move to Redis/API gateway when scaling horizontally. Distributed brute-force across many IPs targeting one account would also benefit from global monitoring/CAPTCHA.
- **Metadata update stock field:** `PUT /api/product/{id}` still accepts the full `Product` JSON shape for backward compatibility with `UpdateProduct.jsx`, silently ignoring `stockQuantity`/`productAvailable`. Full DTO separation (`ProductRequest` / `ProductResponse`) is tracked under **P1 (`BE-004`)**.
- **Pre-existing warnings intentionally outside P0 scope:**
  - `org.jetbrains:annotations:RELEASE` warning in `pom.xml` (`CFG-001`, P1).
  - `AuthenticationProvider` startup warning in `SecurityConfiguration.java` (`BE-016`, P3).
- **Remaining audit items (P1–P5):** All non-P0 issues in `SHOPSPHERE_COMPLETE_CODEBASE_AUDIT.md` remain open as scheduled (`BE-004`–`BE-021`, `DB-001`–`DB-002`, `FE-001`–`FE-016`, `PERF-001`, `CFG-001`, `REPO-001`, `PR-001`–`PR-006`).
