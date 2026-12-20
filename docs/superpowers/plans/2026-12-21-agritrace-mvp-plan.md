# AgriTrace MVP Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build the complete AgriTrace MVP e-commerce & QR traceability platform (100% SRS v1.3 MUST-HAVE scope) inside `d:\Dang hoc\E-Commerce\pro2\vn` using Spring Boot `4.2.2-SNAPSHOT`, Thymeleaf native fragments, handcrafted CSS from the two Figma/design folders, MySQL 8 + H2 tests, and Hybrid simulators for VNPay, GHN, Storage, and Mail.

**Architecture:** Modular Monolith organized by domain package under `iostar.vn`, pairing SSR Thymeleaf views (native `th:replace` fragment layouts, zero React/Node.js/Tailwind CDN) with JSON REST endpoints for dynamic zones (cart, GHN shipping quotes, FEFO checkout, packing swaps, and Admin Dashboard 6-KPI aggregates). All time-sensitive rules (`D1–D6`, `BR-175`, batch statuses, VNPay `QueryDR`) read from an injectable UTC+7 `java.time.Clock` bean, and all concurrent stock mutations follow a fixed pessimistic lock ordering (`product_batches.id ASC` -> `flash_sale_campaigns.id ASC`).

**Tech Stack:** Java 17 (`JDK 17.0.12`), Spring Boot `4.2.2-SNAPSHOT`, Spring Framework `7.1.1-SNAPSHOT`, Spring Security `7.2.1-SNAPSHOT`, Spring Data JPA / Hibernate `7.4.18.Final`, Thymeleaf `3.1.7.RELEASE`, Jackson 3 (`tools.jackson.databind.*`), ZXing `3.5.3`, MySQL 8 (`mysql-connector-j:26.10.0`), H2 `2.5.252`, Lombok, JUnit Jupiter `6.1.3`, Vanilla ES6 JS, Chart.js, Leaflet.

**Spec:** `d:\Dang hoc\E-Commerce\pro2\vn\docs\superpowers\specs\2026-12-21-agritrace-mvp-design.md`

## Global Constraints

- Keep `spring-boot-starter-parent:4.2.2-SNAPSHOT`, `java.version:17`, and existing dependencies in `vn/pom.xml`; add only `spring-boot-starter-security`, `spring-boot-starter-security-test`, `com.google.zxing:core:3.5.3`, and `com.google.zxing:javase:3.5.3`.
- Do NOT use React, Node.js, Tailwind Browser CDN, or `thymeleaf-layout-dialect`.
- Run all Maven commands from `d:\Dang hoc\E-Commerce\pro2\vn` in Windows PowerShell 5.1 with `$env:JAVA_HOME='C:\Program Files\Java\jdk-17'` and `.\mvnw.cmd`.
- Initialize Git strictly inside `d:\Dang hoc\E-Commerce\pro2\vn` (never at parent `pro2/`), and ignore `uploads/` and `application-local.properties`.
- Isolate pre-installed starters: prevent `spring-data-rest-webmvc` from claiming `GET /` or exposing JPA repositories, set `spring.graphql.http.enabled=false`, and restrict `/h2-console/**` to `test`/`h2` profiles.
- Use Jackson 3 (`tools.jackson.databind.ObjectMapper`), Boot 4 web test imports (`org.springframework.boot.webmvc.test.autoconfigure.*`), and `org.springframework.test.context.bean.override.mockito.MockitoBean`.
- Do not eagerly read `CsrfToken.getToken()` inside `@ControllerAdvice` on anonymous GET requests (Spring Security 7 deferred CSRF).
- Fix timezone to `Asia/Ho_Chi_Minh` (`UTC+7`) via `TimeZone.setDefault(...)`, injectable `Clock` bean, and MySQL JDBC `serverTimezone=Asia/Ho_Chi_Minh`.
- Unify brand name to **AgriTrace** across Storefront and Admin (zero `"NôngTrực QR"` strings), and hide all deferred SHOULD-HAVE links (Voucher, Blog/Góc xanh, Reviews, Complaints, standalone Audit Log UI, FR-084) from navigation menus so zero dead links exist.
- Copy exact static assets from `phân trang/public/favicon.png` and `nôngtrực-qr-—-quản-lý-nông-sản-&-truy-xuất-nguồn-gốc/src/assets/images/*.jpg` into `vn/src/main/resources/static/` without renaming or dropping non-empty files; preserve SVG `Fieldscape` and 24×24 icons verbatim.
- Ignore `d:\Dang hoc\E-Commerce\pro2\food.parquet`.

## Review Focus

1. **`spring-data-rest-webmvc` hijacking `GET /` or auto-exposing unauthenticated JPA repositories** -> pinned by `PlatformBootstrapTests.rootRouteNotHijackedByDataRestAndGraphqlDisabled` in **Task 1**.
2. **Malformed, stale-priced, or over-quota Guest `localStorage` cart merged upon login** -> pinned by `CartServiceTests.mergeGuestCartClampsQuotaFlagsPriceChangeAndIgnoresNonPositiveQty` in **Task 6**.
3. **Checkout double-submit arriving immediately after request 1 already cleared `cart_items` (`T23`)** -> pinned by `FefoCheckoutTests.duplicateSubmitAfterCartClearedReturnsSameOrderAndMismatchedPayloadReturns409` in **Task 7**.
4. **Late VNPay success IPN (`00`) arriving after minute-16/25 `QueryDR` already marked order `FAILED` and released stock** -> pinned by `VnpayPaymentAndLifecycleTests.lateSuccessIpnOnFailedOrderCreatesCriticalReconciliationWithoutReopeningOrder` in **Task 8**.
5. **Image upload path traversal / disallowed extension / oversize (>5MB) and cross-customer order IDOR** -> pinned by `CatalogAndStorageTests.rejectsPathTraversalAndDisallowedFileTypes` in **Task 3** and `VnpayPaymentAndLifecycleTests.customerCannotAccessOrCancelAnotherCustomersOrder` in **Task 8**.

---

## File Structure Map

```text
d:\Dang hoc\E-Commerce\pro2\vn\
├── pom.xml                                     # Add Security, Security Test, ZXing 3.5.3
├── .gitignore                                  # Add uploads/, application-local.properties
├── src/main/resources/
│   ├── application.properties                  # MySQL 8 local, Hybrid flags, Data REST/GraphQL isolation
│   ├── application-h2.properties               # Optional local H2 file/mem demo profile
│   ├── static/
│   │   ├── favicon.png                         # Copied from phân trang/public/favicon.png
│   │   ├── images/products/*.jpg               # 5 real product photos copied from admin folder
│   │   ├── css/storefront.css                  # Handcrafted CSS matching phân trang/ design tokens
│   │   ├── css/admin.css                       # Handcrafted CSS matching admin/ design tokens + print QR
│   │   ├── js/storefront.js                    # Guest cart localStorage/merge, SKU picker, GHN/BR-175, Checkout
│   │   └── js/admin.js                         # Dashboard Chart.js/API loader, Packing FEFO swap, modals
│   └── templates/
│       ├── fragments/icons.html                # Verbatim Fieldscape SVG & 24x24 icon set
│       ├── layout/storefront.html              # Native Thymeleaf fragment layout for User
│       ├── layout/admin.html                   # Native Thymeleaf fragment layout for Admin (10 items)
│       ├── storefront/*.html                   # Home, catalog, detail, flash-sale, trace, farms, cart, checkout, account, auth, sandbox VNPay
│       └── admin/*.html                        # Dashboard + 9 operational management pages
├── src/main/java/iostar/vn/
│   ├── VnApplication.java                      # @EnableScheduling, UTC+7 TimeZone
│   ├── config/                                 # TimeConfig, HybridProperties, SecurityConfig, WebMvcConfig, GlobalModelAdvice
│   ├── common/                                 # ApiResponse, BusinessException, GlobalExceptionHandler, SlugUtil, AuditLog*
│   ├── settings/                               # SystemSetting*, SystemSettingsService (21 keys D1-D6 & LIMIT)
│   ├── auth/                                   # Role, User, PasswordResetToken, SessionVersionFilter, AuthService, Auth/Account/AdminUser controllers
│   ├── mail/                                   # MailLog*, MailService (simulator + smtp)
│   ├── catalog/                                # DeliveryGroup, ProductStatus, Category, Product, ProductImage, ProductSku, StorageGateway, CatalogService, controllers
│   ├── farm/                                   # Farm, Certification*, FarmService, Storefront/Admin controllers
│   ├── inventory/                              # ProductBatch, BatchStatus*, CultivationLog, InventoryAdjustment, QrCodeService, Br175Evaluator, InventoryService, controllers
│   ├── flashsale/                              # FlashSaleCampaign*, FlashSaleService, controllers
│   ├── cart/                                   # SaleType, CartItem*, CartLineStatus, CartService, CartController
│   ├── shipping/                               # DeliveryMode, ShippingGateway (Simulator/Real), ShippingService, ShippingApiController
│   ├── order/                                  # Order*, OrderItem, OrderBatchAllocation, FefoOrderService, OrderLifecycleService, controllers
│   ├── payment/                                # PaymentTransaction*, VnpaySignatureUtil, VnpayGateway, VnpayService, VnpayQueryDrScheduler, controllers
│   ├── dashboard/                              # DashboardDtos, AdminDashboardService, AdminDashboardView/ApiController
│   └── seed/                                   # DataSeeder (default ~20 SP + load-seed 70/180/400)
└── src/test/
    ├── resources/application-test.properties   # H2 MODE=MySQL, UTC+7, simulator modes
    └── java/iostar/vn/...                      # Unit, integration, concurrency, MockMvc, E2E & NFR tests
```

---

### Task 1: Project Git Init, Boot 4 Starter Isolation, `Clock` (UTC+7), Audit Log & `D1–D6` System Settings (`FR-081`)

**Files:**
- Modify: `vn/.gitignore`, `vn/pom.xml`, `vn/src/main/java/iostar/vn/VnApplication.java`, `vn/src/main/resources/application.properties`
- Create: `vn/src/main/resources/application-h2.properties`, `vn/src/test/resources/application-test.properties`
- Create: `vn/src/main/java/iostar/vn/config/TimeConfig.java`, `vn/src/main/java/iostar/vn/config/HybridProperties.java`
- Create: `vn/src/main/java/iostar/vn/common/ApiResponse.java`, `BusinessException.java`, `GlobalExceptionHandler.java`, `SlugUtil.java`, `AuditSeverity.java`, `AuditLog.java`, `AuditLogRepository.java`, `AuditService.java`
- Create: `vn/src/main/java/iostar/vn/settings/SystemSetting.java`, `SystemSettingRepository.java`, `SystemSettingsService.java`
- Test: `vn/src/test/java/iostar/vn/PlatformBootstrapTests.java`, `vn/src/test/java/iostar/vn/settings/SystemSettingsServiceTests.java`

**Interfaces:**
- Consumes: Spring Boot `4.2.2-SNAPSHOT` BOM.
- Produces:
  - `Clock` bean fixed to `ZoneId.of("Asia/Ho_Chi_Minh")`
  - `HybridProperties` bound to prefix `agritrace` (`baseUrl`, `vnpay.{mode,tmnCode,hashSecret,payUrl,apiUrl}`, `ghn.{mode,token,shopId,baseUrl}`, `storage.{mode,localDir,cloudinaryCloudName,cloudinaryApiKey,cloudinaryApiSecret}`, `mail.{mode,from}`)
  - `ApiResponse<T>` (`ok(T data)`, `ok(String message, T data)`, `error(String code, String message)`)
  - `BusinessException(String code, HttpStatus status, String message)`
  - `SlugUtil.toSlug(String input) -> String`
  - `AuditService.record(Long actorUserId, String actorEmail, String module, String action, String targetRef, AuditSeverity severity, String details) -> AuditLog`
  - `SystemSettingsService`: `ensureDefaults()`, `getString(String key) -> String`, `getInt(String key) -> int`, `getLong(String key) -> long`, `getAllGrouped() -> Map<String, List<SystemSetting>>`, `getAllowedFreshDistrictIds() -> Set<Integer>`, `updateSettings(Map<String, String> updates, Long actorUserId, String actorEmail) -> void`
  - Pinned setting keys: `D1_VNPAY_EXPIRE_MINUTES=15`, `D1_QUERYDR_FIRST_MINUTE=16`, `D1_QUERYDR_RETRY_MINUTE=25`, `D2_FRESH_NEAR_EXPIRY_DAYS=2`, `D2_STANDARD_NEAR_EXPIRY_DAYS=7`, `D3_TIMEZONE=Asia/Ho_Chi_Minh`, `D3_EXPIRY_TIME=23:59:59`, `D4_WAREHOUSE_PROVINCE_ID=202`, `D4_WAREHOUSE_NAME=Kho trung tâm TP. Hồ Chí Minh`, `D4_FRESH_ALLOWED_DISTRICT_IDS=1442,1443,1444,1446,1447,1448,1449,1450,1451,1452,1453,1454,1455,1456,1457,1458,1461,1462,1463,1464,1465,1466,1467,3695`, `D4_FRESH_FREE_SHIP_THRESHOLD_VND=399000`, `D4_FRESH_CUTOFF_HOUR=18`, `D5_TEMPLATE_START_TIME=16:00`, `D5_TEMPLATE_END_TIME=20:00`, `D5_TEMPLATE_DISCOUNT_PERCENT=30`, `D5_TEMPLATE_MAX_QTY_PER_USER=2`, `D6_FRESH_BUFFER_MINUTES=240`, `D6_STANDARD_BUFFER_MINUTES=1440`, `D6_FRESH_LEAD_MINUTES=120`, `LIMIT_MAX_PENDING_COD=2`, `LIMIT_MAX_PENDING_VNPAY=2`.

- [ ] **Step 1: Initialize Git inside `vn/`, update `.gitignore`, and add Security + ZXing deps to `vn/pom.xml`**
  Run `git init` in `d:\Dang hoc\E-Commerce\pro2\vn`; append `uploads/` and `application-local.properties` to `vn/.gitignore`; add `spring-boot-starter-security`, `spring-boot-starter-security-test` (test), `com.google.zxing:core:3.5.3`, and `com.google.zxing:javase:3.5.3` to `vn/pom.xml`.
- [ ] **Step 2: Write failing tests `PlatformBootstrapTests` and `SystemSettingsServiceTests`**
  - `PlatformBootstrapTests.clockBeanUsesAsiaHoChiMinhTimezone()` — asserts `clock.getZone().equals(ZoneId.of("Asia/Ho_Chi_Minh"))`.
  - `PlatformBootstrapTests.rootRouteNotHijackedByDataRestAndGraphqlDisabled()` — asserts Spring context has no `RepositoryRestHandlerMapping` serving `/` and `spring.graphql.http.enabled=false`.
  - `SystemSettingsServiceTests.ensureDefaultsSeedsAll21KeysAndUpdateWritesAuditLog()` — asserts all 21 keys exist with exact spec defaults, `updateSettings` rejects negative `D1_VNPAY_EXPIRE_MINUTES`, persists valid updates, and writes 1 `AuditLog` entry with module `"SETTINGS"`.
  - `SlugUtil` check inside `PlatformBootstrapTests.slugUtilNormalizesVietnameseDiacritics()` — asserts `"Cà chua bi hữu cơ Đắk Lắk"` -> `"ca-chua-bi-huu-co-dak-lak"`.
- [ ] **Step 3: Run tests to verify failure**
  Run: `$env:JAVA_HOME='C:\Program Files\Java\jdk-17'; Set-Location 'd:\Dang hoc\E-Commerce\pro2\vn'; .\mvnw.cmd test -Dtest=PlatformBootstrapTests,SystemSettingsServiceTests`
  Expected: FAIL (missing classes).
- [ ] **Step 4: Implement config, properties, common utilities, `AuditService`, and `SystemSettingsService`**
  Inspect the exact `DataRest` / `RepositoryRestMvc` auto-config class name in `.m2` jar so `spring.autoconfigure.exclude` disables Data REST cleanly; set `spring.data.rest.base-path=/_internal/data-rest`, `spring.data.rest.detection-strategy=annotated`, `spring.graphql.http.enabled=false`, and MySQL 8 defaults in `application.properties` (`AGRITRACE_DB_USER`, `AGRITRACE_DB_PASSWORD`); set H2 `MODE=MySQL;DATABASE_TO_LOWER=TRUE;TIME ZONE=+07:00` in `application-test.properties` and `application-h2.properties`.
- [ ] **Step 5: Run tests to verify pass**
  Run: `$env:JAVA_HOME='C:\Program Files\Java\jdk-17'; Set-Location 'd:\Dang hoc\E-Commerce\pro2\vn'; .\mvnw.cmd test -Dtest=PlatformBootstrapTests,SystemSettingsServiceTests`
  Expected: PASS.
- [ ] **Step 6: Commit**
  `git add . && git commit -m "feat: bootstrap Spring Boot 4 config, UTC+7 clock, audit log, and D1-D6 settings"` (run with PowerShell `;`).

---

### Task 2: Users, Spring Security 7 RBAC, Immediate `session_version` Revocation & Hybrid Mail Password Reset

**Files:**
- Create: `vn/src/main/java/iostar/vn/auth/Role.java`, `User.java`, `UserRepository.java`, `PasswordResetToken.java`, `PasswordResetTokenRepository.java`, `CustomUserDetails.java`, `CustomUserDetailsService.java`, `AuthService.java`, `SessionVersionFilter.java`
- Create: `vn/src/main/java/iostar/vn/mail/MailMode.java`, `MailStatus.java`, `MailLog.java`, `MailLogRepository.java`, `MailService.java`
- Create: `vn/src/main/java/iostar/vn/config/SecurityConfig.java`, `GlobalModelAdvice.java`
- Test: `vn/src/test/java/iostar/vn/auth/SecurityAndAuthTests.java`

**Interfaces:**
- Consumes: `Clock`, `HybridProperties`, `AuditService`, `BusinessException` from Task 1.
- Produces:
  - `Role` enum (`ROLE_USER`, `ROLE_ADMIN`)
  - `CustomUserDetails` exposing `getId() -> Long`, `getRole() -> Role`, `getFullName() -> String`, `getSessionVersion() -> int`
  - `MailService.send(String toEmail, String subject, String body) -> MailLog` (logs to `mail_logs` in `simulator` mode; sends via `JavaMailSender` in `smtp` mode)
  - `AuthService`: `register(String fullName, String email, String password, String confirmPassword) -> User`, `changePassword(Long userId, String currentPassword, String newPassword) -> void`, `updateProfile(Long userId, String fullName, String phone) -> User`, `createPasswordResetToken(String email) -> Optional<String>` (returns raw token for simulator UI preview while storing SHA-256 `token_hash`, 30m expiry), `resetPassword(String rawToken, String newPassword) -> void`, `setUserLocked(Long targetUserId, boolean locked, Long actorUserId, String actorEmail) -> User`, `changeUserRole(Long targetUserId, Role role, Long actorUserId, String actorEmail) -> User`, `createAdminUser(String fullName, String email, String password, Long actorUserId, String actorEmail) -> User`
  - `SecurityConfig` (`BCryptPasswordEncoder(12)`, `@EnableMethodSecurity`, `/admin/**` & `/api/admin/**` require `ROLE_ADMIN`, `/tai-khoan/**`, `/thanh-toan`, `/api/checkout/**`, `/api/cart/sync/**` authenticated, `/payment/vnpay/ipn` CSRF-ignored server callback, `/h2-console/**` denied outside `test`/`h2`, deferred CSRF token handler).
  - `GlobalModelAdvice` adds `currentUser`, `isAuthenticated`, `isAdmin`, `activePath`, `brandName="AgriTrace"` WITHOUT reading `CsrfToken.getToken()`.

- [ ] **Step 1: Write failing tests in `SecurityAndAuthTests`**
  - `anonymousGetHomeAndTraceDoesNotCreateHttpSession()` — asserts `GET /truy-xuat` creates no session (`request.getSession(false) == null`).
  - `roleUserReceives403OnAdminPagesAndApis()` — asserts `ROLE_USER` gets `403` on `/admin/dashboard` and `/api/admin/dashboard/summary` (once secured).
  - `lockingUserIncrementsSessionVersionAndInvalidatesExistingSessionOnNextRequest()` — asserts locked user's active session is invalidated and redirected to `/dang-nhap?locked` on the next authenticated request.
  - `passwordResetTokenIsSingleUseAndStoredHashed()` — asserts DB stores SHA-256 hash (not raw token), first reset succeeds and increments `sessionVersion`, second use throws `BusinessException`.
  - `registerValidatesPasswordMatchAndUniqueEmail()` — asserts mismatched passwords or duplicate email throw `BusinessException`.
  - `mailServiceSimulatorPersistsMailLogEntry()` — asserts `MailLog` row written with `mode=SIMULATOR`, `status=LOGGED`.
- [ ] **Step 2: Run test to verify failure**
  Run: `$env:JAVA_HOME='C:\Program Files\Java\jdk-17'; Set-Location 'd:\Dang hoc\E-Commerce\pro2\vn'; .\mvnw.cmd test -Dtest=SecurityAndAuthTests`
  Expected: FAIL.
- [ ] **Step 3: Implement `auth/*`, `mail/*`, `SecurityConfig`, and `GlobalModelAdvice`**
  Ensure `SessionVersionFilter` runs after `SecurityContextHolderFilter`, compares DB `user.sessionVersion` and `locked` against `CustomUserDetails.getSessionVersion()`, clears `SecurityContext` and invalidates session on mismatch. Set `/dang-nhap` as login page with default success URL redirecting `ROLE_ADMIN` to `/admin/dashboard` and `ROLE_USER` to `/`.
- [ ] **Step 4: Run test to verify pass**
  Run: `$env:JAVA_HOME='C:\Program Files\Java\jdk-17'; Set-Location 'd:\Dang hoc\E-Commerce\pro2\vn'; .\mvnw.cmd test -Dtest=SecurityAndAuthTests`
  Expected: PASS.
- [ ] **Step 5: Commit**
  `git add src pom.xml; git commit -m "feat: add Spring Security 7 RBAC, session revocation, auth, and hybrid mail"`

---

### Task 3: Product Catalog (`Category`, `Product`, `ProductSku`) & Hybrid Image Storage (`Local` / `Cloudinary`)

**Files:**
- Create: `vn/src/main/java/iostar/vn/catalog/DeliveryGroup.java`, `ProductStatus.java`, `Category.java`, `CategoryRepository.java`, `Product.java`, `ProductRepository.java`, `ProductImage.java`, `ProductImageRepository.java`, `ProductSku.java`, `ProductSkuRepository.java`
- Create: `vn/src/main/java/iostar/vn/catalog/StorageGateway.java`, `LocalStorageGateway.java`, `CloudinaryStorageGateway.java`, `CatalogService.java`
- Create: `vn/src/main/java/iostar/vn/config/WebMvcConfig.java`
- Test: `vn/src/test/java/iostar/vn/catalog/CatalogAndStorageTests.java`

**Interfaces:**
- Consumes: `SlugUtil`, `BusinessException`, `HybridProperties`, `AuditService` from Task 1.
- Produces:
  - `DeliveryGroup` (`FRESH`, `STANDARD`), `ProductStatus` (`ACTIVE`, `INACTIVE`)
  - `StorageGateway.upload(MultipartFile file, String folder) -> String` (returns public URL `/uploads/{folder}/{uuid}.{ext}` or Cloudinary URL)
  - `CatalogService`:
    - `saveCategory(CategoryCommand cmd, Long actorId, String actorEmail) -> Category`
    - `saveProductWithImages(ProductCommand cmd, List<MultipartFile> files, Long actorId, String actorEmail) -> Product`
    - `saveSku(SkuCommand cmd, Long actorId, String actorEmail) -> ProductSku`
    - `searchStorefront(String query, String categorySlug, DeliveryGroup group, Long minPrice, Long maxPrice, Boolean inStockOnly, Map<Long, Integer> skuAvailableMap) -> List<ProductCardView>` (keeps `ACTIVE` products with 0 stock visible, labeled `"Tạm hết hàng"`, sorted AFTER in-stock items; hides `INACTIVE` products)
    - `getProductDetailBySlug(String slug) -> Product`
    - `listCategories(boolean activeOnly) -> List<Category>`

- [ ] **Step 1: Write failing tests in `CatalogAndStorageTests`**
  - `rejectsPathTraversalAndDisallowedFileTypes()` — tests `LocalStorageGateway` with `"../evil.jsp"`, `"photo.svg"`, empty file, and `6MB` byte payload; asserts `BusinessException(400)` and zero files written outside target folder.
  - `acceptsValidPngUnder5MbAndServesPath()` — asserts valid PNG writes inside temp dir and returns `/uploads/products/{uuid}.png`.
  - `searchStorefrontKeepsOutOfStockActiveProductsLastAndHidesInactive()` — asserts `ACTIVE` product with `available=0` stays in results with `outOfStock=true` and `stockLabel="Tạm hết hàng"` sorted after in-stock items; `INACTIVE` product is excluded (`FR-007 AC4`).
  - `saveCategoryAndProductGenerateUniqueVietnameseSlugs()` — asserts slug collision appends numeric suffix.
- [ ] **Step 2: Run test to verify failure**
  Run: `$env:JAVA_HOME='C:\Program Files\Java\jdk-17'; Set-Location 'd:\Dang hoc\E-Commerce\pro2\vn'; .\mvnw.cmd test -Dtest=CatalogAndStorageTests`
  Expected: FAIL.
- [ ] **Step 3: Implement catalog entities, repositories, `StorageGateway` (`Local` + `Cloudinary`), `WebMvcConfig`, and `CatalogService`**
  Validate magic bytes / extension allowlist (`jpg`, `jpeg`, `png`, `webp`), `<= 5_242_880` bytes, normalize target path and verify `target.startsWith(rootDir)` in `LocalStorageGateway`; expose `/uploads/**` via `WebMvcConfig`. Keep `CloudinaryStorageGateway` conditional on `agritrace.storage.mode=cloudinary` via `RestClient`.
- [ ] **Step 4: Run test to verify pass**
  Run: `$env:JAVA_HOME='C:\Program Files\Java\jdk-17'; Set-Location 'd:\Dang hoc\E-Commerce\pro2\vn'; .\mvnw.cmd test -Dtest=CatalogAndStorageTests`
  Expected: PASS.
- [ ] **Step 5: Commit**
  `git add src; git commit -m "feat: add catalog, SKU model, FR-007 out-of-stock sorting, and hybrid image storage"`

---

### Task 4: Partner Farms, Scoped Certifications, Batches (`H/R/F`), Append-Only Cultivation Logs, ZXing QR & `FR-082` Stock Adjustments

**Files:**
- Create: `vn/src/main/java/iostar/vn/farm/CertificationType.java`, `CertificationScopeType.java`, `CertificationStatus.java`, `Farm.java`, `FarmRepository.java`, `FarmCertification.java`, `FarmCertificationRepository.java`, `FarmService.java`
- Create: `vn/src/main/java/iostar/vn/inventory/BatchStatus.java`, `CultivationStage.java`, `AdjustmentReason.java`, `ProductBatch.java`, `ProductBatchRepository.java`, `CultivationLog.java`, `CultivationLogRepository.java`, `InventoryAdjustment.java`, `InventoryAdjustmentRepository.java`
- Create: `vn/src/main/java/iostar/vn/inventory/BatchStatusResolver.java`, `BatchStatusScheduler.java`, `QrCodeService.java`, `InventoryService.java`, `BatchSupplyView.java`, `PublicTracePassport.java`
- Test: `vn/src/test/java/iostar/vn/inventory/QrTrustAndInventoryTests.java`

**Interfaces:**
- Consumes: `Clock`, `HybridProperties`, `AuditService`, `SystemSettingsService`, `Category`, `Product`, `ProductSku`, `StorageGateway` from Tasks 1 & 3.
- Produces:
  - `FarmService.findValidCertificationsForBatch(Farm farm, Product product, LocalDate harvestDate) -> List<FarmCertification>` (filters `status == ACTIVE && !harvestDate.isBefore(issueDate) && !harvestDate.isAfter(expiryDate)` and matches `ALL_FARM` / `CATEGORY` / `PRODUCT`)
  - `BatchStatusResolver.resolveStatus(ProductBatch batch, ProductSku sku, Product product, LocalDate todayUtc7) -> BatchStatus` (exact D2/D3 math: preserve `DISPOSED`/`RECALLED`; `H == 0` -> `SOLD_OUT`; `daysRemaining < 0` -> `EXPIRED`; `0..threshold` -> `NEAR_EXPIRY`; `> threshold` -> `SAFE`)
  - `QrCodeService.generateQrPng(String qrToken, int sizePx) -> byte[]` (encodes `{baseUrl}/truy-xuat/{qrToken}`)
  - `InventoryService`:
    - `createBatch(CreateBatchCommand cmd, Long actorId, String actorEmail) -> ProductBatch`
    - `updateBatch(Long batchId, UpdateBatchCommand cmd, Long actorId, String actorEmail) -> ProductBatch` (throws `400` if `issuedQty > 0` and any of `farmId`, `skuId`, `harvestDate`, `expiryDate` changes)
    - `markBatchRecalled(Long batchId, String reason, Long actorId, String actorEmail) -> ProductBatch`
    - `appendCultivationLog(AppendLogCommand cmd, MultipartFile evidence, Long actorId, String actorEmail) -> CultivationLog` (`version = 1`, new `logGroupId`)
    - `correctCultivationLog(Long previousLogId, AppendLogCommand cmd, MultipartFile evidence, Long actorId, String actorEmail) -> CultivationLog` (creates `version + 1` in same `logGroupId`, sets `previous.supersededById = newLog.id`, never mutates old content)
    - `adjustStock(StockAdjustCommand cmd, Long actorId, String actorEmail) -> InventoryAdjustment` (`FR-082`: `STOCKTAKE_ADJUST` +/-, others - only, `|delta| <= F`, `EXPIRED_DISPOSED` requires `EXPIRED` & `R==0`, sets `H=0` & `status=DISPOSED`)
    - `getRegularAvailableBySku(Long skuId) -> int` (`SUM(F)` on `SAFE` batches)
    - `getRegularAvailableMapForSkus(Collection<Long> skuIds) -> Map<Long, Integer>`
    - `getActiveSupplyForProduct(Long productId) -> List<BatchSupplyView>`
    - `getPublicPassport(String qrTokenOrBatchCode) -> PublicTracePassport` (includes `dataSourceLabel="Thông tin do AgriTrace ghi nhận"`, `hasCertifiedProofBadge`, active latest logs + version history map, `validCertifications`, `repurchaseSlug`, `repurchaseActive`)
  - `ProductBatchRepository.findByIdInForUpdateOrderByIdAsc(Collection<Long> ids)` (`@Lock(LockModeType.PESSIMISTIC_WRITE)` ordered by `id ASC`).
  - Composite indexes: `idx_batches_sku_exp_qty (sku_id, expiry_date, on_hand_qty)` on `product_batches` and `idx_inv_adj_reason_created (reason, created_at)` on `inventory_adjustments`.

- [ ] **Step 1: Write failing tests in `QrTrustAndInventoryTests` (covers `T21`, `D2/D3`, `FR-082`)**
  - `batchStatusResolverBoundaryMathForFreshAndStandard()` — FRESH (`2d`): `daysRemaining=3 -> SAFE`, `2 -> NEAR_EXPIRY`, `0 -> NEAR_EXPIRY`, `-1 -> EXPIRED`; `H=0 -> SOLD_OUT`; `DISPOSED` and `RECALLED` preserved.
  - `t21QrTrustFiltersCertificationsAndPreservesAppendOnlyLogVersions()` — Tomato batch with valid organic cert scoped to Morning Glory (`CATEGORY`/`PRODUCT`) and expired VietGAP cert scoped to Tomato + one `REVOKED` cert: asserts `validCertifications` is empty; log `v1` corrected to `v2` keeps `v1` unchanged with `supersededById == v2.id`; passport shows `v2`, history contains `v1`, `dataSourceLabel` equals `"Thông tin do AgriTrace ghi nhận"`, and `repurchaseSlug` matches product slug.
  - `batchWithIssuedQtyGreaterThanZeroLocksOriginFields()` — sets `issuedQty=1`, attempts changing `farmId`, `skuId`, `harvestDate`, or `expiryDate` -> throws `BusinessException(400)`.
  - `t24StockAdjustmentsRespectFreeStockAndDisposeExpiredBatch()` — batch A (`H=12, R=2, F=10`): `DAMAGED -11` rejected; `DAMAGED -1` leaves `H=11, F=9`; `STOCKTAKE_ADJUST +3` raises `H=14`; expired batch B (`H=5, R=0`) with `EXPIRED_DISPOSED -5` sets `H=0, status=DISPOSED`.
  - `qrCodeServiceProducesValidNonEmptyPng()` — asserts PNG header bytes `89 50 4E 47` and length > 100.
- [ ] **Step 2: Run test to verify failure**
  Run: `$env:JAVA_HOME='C:\Program Files\Java\jdk-17'; Set-Location 'd:\Dang hoc\E-Commerce\pro2\vn'; .\mvnw.cmd test -Dtest=QrTrustAndInventoryTests`
  Expected: FAIL.
- [ ] **Step 3: Implement `farm/*` and `inventory/*` entities, repositories, scheduler, ZXing QR service, and services**
  Add `@Table(indexes = ...)` declarations for both required composite indexes. Run `BatchStatusScheduler` with `@Scheduled(cron = "5 0 0 * * *", zone = "Asia/Ho_Chi_Minh")`.
- [ ] **Step 4: Run test to verify pass**
  Run: `$env:JAVA_HOME='C:\Program Files\Java\jdk-17'; Set-Location 'd:\Dang hoc\E-Commerce\pro2\vn'; .\mvnw.cmd test -Dtest=QrTrustAndInventoryTests`
  Expected: PASS.
- [ ] **Step 5: Commit**
  `git add src; git commit -m "feat: add farms, scoped certifications, FEFO batches, append-only logs, ZXing QR, and FR-082"`

---

### Task 5: Near-Expiry Flash Sale (`D5` 1-Click Template) & Hybrid GHN Shipping + `BR-175` Freshness Evaluator

**Files:**
- Create: `vn/src/main/java/iostar/vn/flashsale/FlashSaleCampaign.java`, `FlashSaleCampaignRepository.java`, `FlashSaleService.java`
- Create: `vn/src/main/java/iostar/vn/shipping/DeliveryMode.java`, `LocationOption.java`, `ShippingQuote.java`, `ShippingGateway.java`, `LocalGhnSimulator.java`, `RealGhnClient.java`, `ShippingService.java`
- Create: `vn/src/main/java/iostar/vn/inventory/Br175Evaluator.java`
- Test: `vn/src/test/java/iostar/vn/shipping/Br175AndFlashSaleTests.java`

**Interfaces:**
- Consumes: `Clock`, `SystemSettingsService`, `HybridProperties`, `AuditService`, `ProductBatch`, `BatchStatusResolver`, `InventoryService` from Tasks 1, 3, 4.
- Produces:
  - `FlashSaleCampaignRepository.findByIdInForUpdateOrderByIdAsc(Collection<Long> ids)` (`@Lock(PESSIMISTIC_WRITE)` ordered by `id ASC`)
  - `FlashSaleService`:
    - `createCampaign(CreateFlashSaleCommand cmd, Long actorId, String actorEmail) -> FlashSaleCampaign` (requires target batch `NEAR_EXPIRY`, rejects duplicate active campaign on same batch, computes `salePriceVnd = HALF_UP(sku.priceVnd * (1 - discount/100))`, does NOT reserve `batch.R`)
    - `createFromD5Template(Long batchId, Long actorId, String actorEmail) -> FlashSaleCampaign` (uses `D5_TEMPLATE_*` settings)
    - `toggleActive(Long campaignId, boolean active, Long actorId, String actorEmail) -> FlashSaleCampaign`
    - `getSaleAvailable(FlashSaleCampaign campaign, ProductBatch batch) -> int` (`max(0, min(batch.F, quota - reserved - sold))`)
    - `findActiveCampaignsForStorefront() -> List<FlashSaleCampaign>`
    - `findActiveCampaignsForProduct(Long productId) -> List<FlashSaleCampaign>`
  - `DeliveryMode` (`FRESH_SAME_DAY`, `WAREHOUSE_PICKUP`, `STANDARD_GHN`)
  - `ShippingService`: `listProvinces()`, `listDistricts(int provinceId)`, `listWards(int districtId)`, `isFreshAllowedDistrict(int districtId) -> boolean`, `quote(int districtId, String wardCode, int totalWeightGrams, long subtotalVnd, boolean containsFresh, DeliveryMode requestedMode) -> ShippingQuote`
  - `Br175Evaluator`:
    - `calculateExpectedDelivery(DeliveryMode mode, LocalDate ghnExpectedDate, LocalDateTime nowUtc7) -> LocalDateTime` (`WAREHOUSE_PICKUP`: `now`; `FRESH_SAME_DAY`: after `18:00` -> `today+1 10:00`, else `now + 120m`; `STANDARD_GHN`: `ghnExpectedDate 23:59:00`)
    - `isBatchEligible(LocalDate batchExpiryDate, DeliveryGroup lineGroup, LocalDateTime expectedDeliveryUtc7) -> boolean` (strict `<`: `expectedDelivery.plusMinutes(buffer) < expiryDate.atTime(23, 59, 59)`)

- [ ] **Step 1: Write failing tests in `Br175AndFlashSaleTests`**
  - `br175StrictBoundaryFreshAndStandard()` — checks `1 second before` -> `true`, `exact equality` -> `false`, `1 second after` -> `false` for both `FRESH` (`+240m`) and `STANDARD` (`23:59 + 1440m`).
  - `freshSameDayAfter18CutoffRollsToNextDay10Am()` — fixed `Clock` at `18:01` UTC+7 asserts ETA is `tomorrow 10:00`; at `17:59` asserts `now + 120m`.
  - `shippingServiceBlocksFreshOutsideInnerHcmUnlessWarehousePickupAndAppliesFreeShipAt399k()` — outer HCM district with `containsFresh=true` and `FRESH_SAME_DAY` throws `BusinessException(400)`; `WAREHOUSE_PICKUP` returns fee `0`; inner HCM `FRESH_SAME_DAY` returns `25000` at `398999` and `0` at `399000`; `STANDARD_GHN` applies `22k/28k/32k/42k` + `5k/kg` over `3kg`.
  - `flashSaleRejectsSafeBatchAndDuplicateActiveCampaignAndComputesSaleAvailable()` — verifies `HALF_UP` rounding, `batch.R` untouched on creation, and `min(batch.F, quota - reserved - sold)`.
- [ ] **Step 2: Run test to verify failure**
  Run: `$env:JAVA_HOME='C:\Program Files\Java\jdk-17'; Set-Location 'd:\Dang hoc\E-Commerce\pro2\vn'; .\mvnw.cmd test -Dtest=Br175AndFlashSaleTests`
  Expected: FAIL.
- [ ] **Step 3: Implement `flashsale/*`, `shipping/*`, and `Br175Evaluator`**
  Seed realistic HCM inner-city (`24` districts matching `D4_FRESH_ALLOWED_DISTRICT_IDS`), HCM outer districts (Bình Chánh, Củ Chi, Hóc Môn, Cần Giờ, Nhà Bè), and major provinces (Hà Nội, Đà Nẵng, Lâm Đồng, Cần Thơ, Đồng Nai, Bình Dương) inside `LocalGhnSimulator`.
- [ ] **Step 4: Run test to verify pass**
  Run: `$env:JAVA_HOME='C:\Program Files\Java\jdk-17'; Set-Location 'd:\Dang hoc\E-Commerce\pro2\vn'; .\mvnw.cmd test -Dtest=Br175AndFlashSaleTests`
  Expected: PASS.
- [ ] **Step 5: Commit**
  `git add src; git commit -m "feat: add D5 flash sale campaigns, hybrid GHN shipping, and BR-175 evaluator"`

---

### Task 6: Cart Engine (Customer DB Cart, Guest `localStorage` Merge & Line Exception Diagnosis)

**Files:**
- Create: `vn/src/main/java/iostar/vn/cart/SaleType.java`, `CartLineStatus.java`, `CartItem.java`, `CartItemRepository.java`, `CartDtos.java`, `CartService.java`
- Test: `vn/src/test/java/iostar/vn/cart/CartServiceTests.java`

**Interfaces:**
- Consumes: `CatalogService`, `InventoryService`, `FlashSaleService`, `BusinessException` from Tasks 3, 4, 5.
- Produces:
  - `SaleType` (`REGULAR`, `FLASH_SALE`)
  - `CartLineStatus` (`OK`, `OUT_OF_STOCK`, `FLASH_SALE_ENDED`, `PRICE_CHANGED`, `QUOTA_EXCEEDED`)
  - `CartService`:
    - `getCartView(Long userId) -> CartDtos.CartView` (diagnoses each line independently, calculates `totalWeightGrams`, `subtotalVnd` for valid selected lines only, `containsFresh`, `maxSelectableMore`)
    - `addItem(Long userId, Long skuId, SaleType saleType, Long flashSaleId, int qty) -> CartDtos.CartView` (separates `lineKey` `"SKU:{id}"` vs `"FS:{fsId}"`)
    - `updateQuantity(Long userId, Long cartItemId, int qty) -> CartDtos.CartView`
    - `toggleSelected(Long userId, Long cartItemId, boolean selected) -> CartDtos.CartView`
    - `acknowledgePriceChange(Long userId, Long cartItemId) -> CartDtos.CartView` (updates `unitPriceSnapshotVnd` to live price, sets `priceChangeAcknowledged=true`, `selected=true`)
    - `removeItem(Long userId, Long cartItemId) -> CartDtos.CartView`
    - `mergeGuestCart(Long userId, List<CartDtos.GuestCartItem> guestItems) -> CartDtos.CartView` (ignores `qty <= 0`, ignores unknown/inactive SKUs, clamps to available/`maxQtyPerUser`, locks & flags `PRICE_CHANGED` if guest snapshot differs from server price)
    - `countItems(Long userId) -> int`

- [ ] **Step 1: Write failing tests in `CartServiceTests`**
  - `separatesRegularAndFlashSaleLinesForSameSku()` — adds both Regular and Flash Sale for same `skuId`, asserts 2 distinct `cart_items` rows (`SKU:{id}` and `FS:{fsId}`).
  - `flagsOutOfStockFlashSaleEndedAndPriceChangedLinesAndExcludesFromSubtotal()` — asserts invalid/unacknowledged lines auto-unselect and do not contribute to `subtotalVnd` or `totalWeightGrams`; calling `acknowledgePriceChange` restores eligibility.
  - `mergeGuestCartClampsQuotaFlagsPriceChangeAndIgnoresNonPositiveQty()` *(Review Focus #2)* — merges malformed guest payload (`qty=0`, `qty=-3`, `qty=99` on Flash Sale with `maxQtyPerUser=2`, stale price `10000` vs server `49000`, nonexistent SKU) and asserts safe sanitization without throwing 500.
  - `preventsCrossUserCartMutationIdor()` — user B attempting to modify/delete user A's `cartItemId` throws `BusinessException(403)`.
- [ ] **Step 2: Run test to verify failure**
  Run: `$env:JAVA_HOME='C:\Program Files\Java\jdk-17'; Set-Location 'd:\Dang hoc\E-Commerce\pro2\vn'; .\mvnw.cmd test -Dtest=CartServiceTests`
  Expected: FAIL.
- [ ] **Step 3: Implement `cart/*`**
  Use `@Transactional` across all mutating methods and check `item.getUser().getId().equals(userId)` on every item lookup.
- [ ] **Step 4: Run test to verify pass**
  Run: `$env:JAVA_HOME='C:\Program Files\Java\jdk-17'; Set-Location 'd:\Dang hoc\E-Commerce\pro2\vn'; .\mvnw.cmd test -Dtest=CartServiceTests`
  Expected: PASS.
- [ ] **Step 5: Commit**
  `git add src; git commit -m "feat: add cart engine with guest merge, split sale lines, and exception guards"`

---

### Task 7: Transactional FEFO Checkout, Canonical Payload Idempotency (`cart_hash`) & `PENDING` Order Cap

**Files:**
- Create: `vn/src/main/java/iostar/vn/order/OrderStatus.java`, `PaymentMethod.java`, `PaymentStatus.java`, `ShipmentStatus.java`, `DeliveryFailReason.java`, `AllocationStatus.java`
- Create: `vn/src/main/java/iostar/vn/order/Order.java`, `OrderRepository.java`, `OrderItem.java`, `OrderBatchAllocation.java`, `OrderBatchAllocationRepository.java`, `CheckoutDtos.java`, `FefoOrderService.java`
- Test: `vn/src/test/java/iostar/vn/order/FefoCheckoutTests.java`

**Interfaces:**
- Consumes: `Clock`, `SystemSettingsService`, `CartService`, `ShippingService`, `Br175Evaluator`, `ProductBatchRepository`, `FlashSaleCampaignRepository`, `InventoryService` from Tasks 1–6.
- Produces:
  - `Order` entity with composite indexes `idx_orders_status_completed (order_status, completed_at)` and `idx_orders_created (created_at)` plus `UNIQUE(user_id, idempotency_key)`
  - `FefoOrderService.computeCanonicalCartHash(CheckoutDtos.CheckoutRequest req) -> String` (SHA-256 hex over sorted lines, address, deliveryMode, paymentMethod)
  - `FefoOrderService.placeOrder(Long userId, CheckoutDtos.CheckoutRequest req) -> CheckoutDtos.CheckoutResult` (`order`, `idempotentReplay` boolean)
  - `FefoOrderService.countUserFlashSaleQty(Long userId, Long flashSaleId) -> int` (sums `order_items.quantity` where `order_status NOT IN (CANCELLED, FAILED)`)

- [ ] **Step 1: Write failing tests in `FefoCheckoutTests` (covers FEFO concurrency & `T23`)**
  - `duplicateSubmitAfterCartClearedReturnsSameOrderAndMismatchedPayloadReturns409()` *(Review Focus #3, `T23`)* — places order 1 (clearing `cart_items`), immediately replays identical payload + `idempotencyKey` -> returns same `orderCode` with `idempotentReplay=true` and `reserved_qty` unchanged; replays same key with altered quantity/address -> throws `BusinessException(409)`.
  - `pendingCapBlocksThirdCodAndThirdVnpayOrderIndependently()` (`T23`) — creates 2 COD `PENDING` orders -> 3rd COD throws `BusinessException(400)`; VNPay order 1 still succeeds.
  - `fefoAllocatesInExpiryThenReceivedThenIdOrderSkippingExpiredAndBr175FailingLots()` — asserts exact `OrderBatchAllocation` rows and quantities.
  - `concurrentLastPackRaceNeverOversellsOrDeadlocks()` — 10 threads via `CountDownLatch` competing for last 3 packs of 1 SKU -> exactly 3 succeed, 7 fail cleanly, final `reserved_qty == 3 == on_hand_qty`.
  - `flashSaleMaxQtyPerUserEnforcedAcrossOrders()` — user buys 2 packs of Flash Sale (`maxQtyPerUser=2`) -> second attempt for 1 more pack throws `BusinessException(400)`.
- [ ] **Step 2: Run test to verify failure**
  Run: `$env:JAVA_HOME='C:\Program Files\Java\jdk-17'; Set-Location 'd:\Dang hoc\E-Commerce\pro2\vn'; .\mvnw.cmd test -Dtest=FefoCheckoutTests`
  Expected: FAIL.
- [ ] **Step 3: Implement `order` entities, repositories, and `FefoOrderService`**
  Strictly execute in order: (1) compute canonical `cart_hash`, check `(userId, idempotencyKey)` BEFORE reading `cart_items`; (2) check `PENDING` cap; (3) quote shipping + validate `D4`; (4) lock candidate `product_batches` (`id ASC`) then `flash_sale_campaigns` (`id ASC`); (5) validate `BR-175`, `maxQtyPerUser`, allocate FEFO, increment `R`, delete purchased `cart_items`. Catch `DataIntegrityViolationException` on unique `(user_id, idempotency_key)` for simultaneous double-clicks and return the winning order if `cart_hash` matches.
- [ ] **Step 4: Run test to verify pass**
  Run: `$env:JAVA_HOME='C:\Program Files\Java\jdk-17'; Set-Location 'd:\Dang hoc\E-Commerce\pro2\vn'; .\mvnw.cmd test -Dtest=FefoCheckoutTests`
  Expected: PASS.
- [ ] **Step 5: Commit**
  `git add src; git commit -m "feat: add transactional FEFO checkout, canonical idempotency, and PENDING caps"`

---

### Task 8: 3-State Order Lifecycle, PACKING Damaged-Pack Swap, Idempotent Handover & Hybrid VNPay (`15m`, IPN, `QueryDR` Scheduler, Reconciliation & Simulated Refund)

**Files:**
- Create: `vn/src/main/java/iostar/vn/payment/PaymentTransactionStatus.java`, `PaymentTransaction.java`, `PaymentTransactionRepository.java`, `VnpaySignatureUtil.java`, `VnpayGateway.java`, `SimulatorVnpayGateway.java`, `SandboxVnpayGateway.java`, `VnpayService.java`, `VnpayQueryDrScheduler.java`
- Create: `vn/src/main/java/iostar/vn/order/OrderLifecycleService.java`
- Test: `vn/src/test/java/iostar/vn/order/VnpayPaymentAndLifecycleTests.java`

**Interfaces:**
- Consumes: `Clock`, `HybridProperties`, `SystemSettingsService`, `AuditService`, `MailService`, `Br175Evaluator`, `BatchStatusResolver`, `InventoryService`, `Order*`, `FlashSaleCampaignRepository` from Tasks 1–7.
- Produces:
  - `VnpaySignatureUtil`: `hmacSha512(String key, String data) -> String`, `signParams(Map<String, String> params, String secret) -> String`, `verifyParams(Map<String, String> params, String secret) -> boolean`
  - `VnpayService`:
    - `createPaymentUrl(Order order, String clientIp) -> String` (creates `INITIATED` `PaymentTransaction` with `expireAt = now + 15m`)
    - `handleReturnUrl(Map<String, String> params) -> VnpayReturnView` (READ-ONLY — NEVER mutates `paymentStatus` or `orderStatus`!)
    - `handleIpnCallback(Map<String, String> params) -> Map<String, String>` (returns VNPay `RspCode`/`Message`; verifies signature & amount; confirms `PAID`/`CONFIRMED`; late `00` IPN on `FAILED`/`CANCELLED` -> `NEEDS_RECONCILIATION` + `AuditLog(CRITICAL)`)
    - `runQueryDrSweep(boolean forceAllInitiatedForDemo) -> int` (minute 16 first check, minute 25 retry; fails & releases stock once on unpaid/expired; network error at min 16 waits for min 25; network error at min 25 or mismatch -> `NEEDS_RECONCILIATION`)
    - `manualQueryDr(Long txnId, Long actorId, String actorEmail) -> PaymentTransaction`
    - `simulateRefund(Long txnId, String reason, Long actorId, String actorEmail) -> PaymentTransaction` (`REFUND_PENDING -> REFUNDED` + `AuditLog`)
  - `OrderLifecycleService`:
    - `approveCodOrder(Long orderId, Long actorId, String actorEmail) -> Order` (`PENDING -> CONFIRMED`)
    - `startPacking(Long orderId, Long actorId, String actorEmail) -> Order` (`CONFIRMED -> PACKING`)
    - `reportDamagedAndSwapInPacking(Long orderId, Long allocationId, int damagedQty, String note, Long actorId, String actorEmail) -> Order` (locks batches `id ASC`, writes `DAMAGED`, swaps to `SAFE` for `REGULAR` or `NEAR_EXPIRY`/`SAFE` for `FLASH_SALE` keeping original sale price; rolls back atomically if no replacement passes `BR-175`)
    - `swapNearExpiryBatchToSafe(Long orderId, Long allocationId, Long actorId, String actorEmail) -> Order`
    - `confirmHandover(Long orderId, boolean confirmNearExpiryAcceptedByCustomer, String overrideNote, Long actorId, String actorEmail) -> Order` (idempotent via `stock_deducted`; re-checks `BR-175` at `Clock.now()`; hard-blocks `RECALLED`; guards Regular `NEAR_EXPIRY` slip; deducts `H`, `R`, increments `issuedQty`, moves `flashSale.reserved -> sold`, sets `shipment=IN_TRANSIT`)
    - `markDelivered(Long orderId, Long actorId, String actorEmail) -> Order` (COD stays `SHIPPING`/`UNPAID`; VNPay `PAID` advances to `COMPLETED` with `completedAt`)
    - `confirmCodCollected(Long orderId, Long actorId, String actorEmail) -> Order` (`payment=PAID`, if `DELIVERED` -> `COMPLETED` with `completedAt`)
    - `cancelByCustomer(Long orderId, Long userId, String reason) -> Order` (only `PENDING` & `UNPAID`; IDOR-checked)
    - `cancelByAdmin(Long orderId, String reason, Long actorId, String actorEmail) -> Order` (before shipping; VNPay `PAID` -> `REFUND_PENDING`; releases stock once)
    - `markDeliveryFailed(Long orderId, DeliveryFailReason reason, Long actorId, String actorEmail) -> Order` (`SHIPPING -> FAILED`, does NOT restock, VNPay `PAID` -> `REFUND_PENDING`)
    - `getOrderForCustomer(String orderCode, Long userId) -> Order` (IDOR-checked -> `403`)

- [ ] **Step 1: Write failing tests in `VnpayPaymentAndLifecycleTests` (covers `T22`, `T24`, IDOR, late IPN)**
  - `returnUrlNeverMarksOrderPaid()` — calls `handleReturnUrl` with valid `vnp_ResponseCode=00` -> asserts `order.paymentStatus == PENDING`.
  - `t22QueryDrAtMinute16ReleasesStockOnceForUnpaidVnpayOrder()` — advances mutable `Clock` +16m, runs `runQueryDrSweep(false)` -> order `FAILED`, `payment=FAILED`, `reserved_qty` released exactly once; second sweep is no-op.
  - `networkErrorAtMinute16RetriesAtMinute25ThenMarksNeedsReconciliation()` — simulates gateway exception at min 16 (keeps `INITIATED`/`PENDING`), then at min 25 (moves to `NEEDS_RECONCILIATION` + `AuditLog(CRITICAL)`).
  - `lateSuccessIpnOnFailedOrderCreatesCriticalReconciliationWithoutReopeningOrder()` *(Review Focus #4)* — order already `FAILED` (`stock_released=true`), receives signed `00` IPN -> asserts order stays `FAILED`, txn moves to `NEEDS_RECONCILIATION`, `AuditLog(CRITICAL)` written.
  - `t24HandoverIsIdempotentAndBlocksRecalledOrNearExpiryWithoutOverride()` — calls `confirmHandover` twice -> `on_hand_qty` deducted ONCE and `issued_qty` incremented ONCE; `RECALLED` lot hard-blocked even with `confirmNearExpiry=true`; Regular lot slipped to `NEAR_EXPIRY` blocked without override flag/note, allowed with flag+note (`AuditLog` written).
  - `packingDamagedSwapReplacesBatchOrRollsBackWhenOutOfStock()` — tests both successful swap (keeping Flash Sale price) and atomic rollback when zero replacement lots exist.
  - `deliveryFailedDoesNotRestockAndTriggersRefundPendingIfPaid()` — verifies `on_hand_qty` unchanged and `paymentStatus == REFUND_PENDING` for VNPay.
  - `customerCannotAccessOrCancelAnotherCustomersOrder()` *(Review Focus #5)* — asserts `403` for cross-user view & cancel, and denies customer self-canceling `VNPAY PENDING`.
- [ ] **Step 2: Run test to verify failure**
  Run: `$env:JAVA_HOME='C:\Program Files\Java\jdk-17'; Set-Location 'd:\Dang hoc\E-Commerce\pro2\vn'; .\mvnw.cmd test -Dtest=VnpayPaymentAndLifecycleTests`
  Expected: FAIL.
- [ ] **Step 3: Implement `payment/*` and `OrderLifecycleService`**
  Keep `VnpayQueryDrScheduler` on `@Scheduled(fixedDelay = 60_000L)`. Handle `SimulatorVnpayGateway` deterministic test triggers (`SIM_NETWORK_ERROR`, `SIM_UNPAID`, `SIM_PAID`) alongside live HMAC-SHA512 signing.
- [ ] **Step 4: Run test to verify pass**
  Run: `$env:JAVA_HOME='C:\Program Files\Java\jdk-17'; Set-Location 'd:\Dang hoc\E-Commerce\pro2\vn'; .\mvnw.cmd test -Dtest=VnpayPaymentAndLifecycleTests`
  Expected: PASS.
- [ ] **Step 5: Commit**
  `git add src; git commit -m "feat: add 3-state order lifecycle, PACKING swap, idempotent handover, and hybrid VNPay QueryDR"`

---

### Task 9: Admin Dashboard 6-KPI SQL/JPQL Aggregation & Hybrid REST API (`/api/admin/dashboard/**`)

**Files:**
- Create: `vn/src/main/java/iostar/vn/dashboard/DashboardDtos.java`, `AdminDashboardService.java`, `AdminDashboardApiController.java`
- Test: `vn/src/test/java/iostar/vn/dashboard/AdminDashboardServiceTests.java`

**Interfaces:**
- Consumes: `Clock`, `BatchStatusResolver`, `OrderRepository`, `ProductBatchRepository`, `InventoryAdjustmentRepository`, `FlashSaleCampaignRepository`, `PaymentTransactionRepository` from Tasks 1, 4, 5, 7, 8.
- Produces:
  - `GET /api/admin/dashboard/summary?from=YYYY-MM-DD&to=YYYY-MM-DD&categoryId={id}` -> `DashboardDtos.SummaryDto` (`kpi001NetRevenueVnd`, `kpi002TotalOrders`, `kpi002CompletedOrders`, `kpi002CancelRatePercent`, `kpi003AovVnd` nullable, `kpi003Label`, `kpi004FreeQty`, `kpi004OnHandQty`, `kpi004NearExpiryBatches`, `kpi004ExpiredUndisposedBatches`, `kpi005FlashSaleSellThroughPercent`, `kpi005FlashSaleSoldKg`, `kpi006LossQty`, `kpi006LossKg`, `kpi006LossRatePercent`)
  - `GET /api/admin/dashboard/charts?from=...&to=...&granularity=DAY|MONTH&categoryId={id}` -> `DashboardDtos.ChartsDto` (`labels`, `netRevenueSeries`, `orderCountSeries`, `batchStatusCounts` for `SAFE`/`NEAR_EXPIRY`/`EXPIRED`/`DISPOSED`)
  - `GET /api/admin/dashboard/alerts` -> `DashboardDtos.AlertsDto` (`nearExpiryWithoutFlashSale`, `expiredUndisposed`, `vnpayNeedsReconciliation`, `refundPending`) — capped at 10 per group, independent of date filter
  - All endpoints protected with `@PreAuthorize("hasRole('ADMIN')")`.

- [ ] **Step 1: Write failing tests in `AdminDashboardServiceTests`**
  - `computesAllSixKpisAccuratelyExcludingShippingAndDisposedBatches()` (`T24` `KPI-006`) — asserts `KPI-001` excludes `shippingFeeVnd`, `KPI-003` returns `"Không đủ dữ liệu"` when completed orders == 0, `KPI-004` ignores date filter and excludes `DISPOSED` batch, `KPI-006` sums `DAMAGED`/`LOST`/`EXPIRED_DISPOSED` + `SHIPPING -> FAILED` items divided by `initial_qty`.
  - `alertsQueueReturnsTopPriorityOperationalItemsIndependentOfDateFilter()` — asserts near-expiry batch without active Flash Sale, expired undisposed batch, and `NEEDS_RECONCILIATION` VNPay txn appear.
  - `apiEndpointsRejectRoleUserWith403AndReturnDtosForAdmin()` — MockMvc check using `org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc`.
- [ ] **Step 2: Run test to verify failure**
  Run: `$env:JAVA_HOME='C:\Program Files\Java\jdk-17'; Set-Location 'd:\Dang hoc\E-Commerce\pro2\vn'; .\mvnw.cmd test -Dtest=AdminDashboardServiceTests`
  Expected: FAIL.
- [ ] **Step 3: Implement `DashboardDtos`, `AdminDashboardService`, and `AdminDashboardApiController`**
  Use aggregate JPQL/SQL `SUM`/`COUNT`/`GROUP BY` projections directly at DB level (do not load full order/batch entity lists into JVM memory).
- [ ] **Step 4: Run test to verify pass**
  Run: `$env:JAVA_HOME='C:\Program Files\Java\jdk-17'; Set-Location 'd:\Dang hoc\E-Commerce\pro2\vn'; .\mvnw.cmd test -Dtest=AdminDashboardServiceTests`
  Expected: PASS.
- [ ] **Step 5: Commit**
  `git add src; git commit -m "feat: add 6-KPI DB-aggregated dashboard service and REST API"`

---

### Task 10: Storefront Design System (`storefront.css`), Figma Static Assets & All Customer Views + Interactive JS

**Files:**
- Copy assets: `phân trang/public/favicon.png` -> `vn/src/main/resources/static/favicon.png`; 5 JPGs from `nôngtrực-qr-—-quản-lý-nông-sản-&-truy-xuất-nguồn-gốc/src/assets/images/*.jpg` -> `vn/src/main/resources/static/images/products/`
- Create: `vn/src/main/resources/static/css/storefront.css`, `vn/src/main/resources/static/js/storefront.js`, `vn/src/main/resources/templates/fragments/icons.html`, `vn/src/main/resources/templates/layout/storefront.html`
- Create controllers: `StorefrontCatalogController`, `StorefrontFarmController`, `StorefrontFlashSaleController`, `PublicTraceController`, `CartController`, `ShippingApiController`, `CheckoutController`, `CustomerOrderController`, `AuthController`, `AccountController`, `VnpayCallbackController`, `VnpaySimulatorController`
- Create templates: `templates/storefront/` (`home.html`, `catalog.html`, `product-detail.html`, `flash-sale.html`, `trace-search.html`, `trace-passport.html`, `farms.html`, `cart.html`, `checkout.html`, `orders.html`, `order-detail.html`, `profile.html`, `login.html`, `register.html`, `forgot-password.html`, `reset-password.html`, `vnpay-sandbox.html`, `vnpay-return.html`)
- Test: `vn/src/test/java/iostar/vn/web/StorefrontWebMvcTests.java`

**Interfaces:**
- Consumes: All services from Tasks 1–8.
- Produces:
  - 17 Storefront routes (`/`, `/san-pham`, `/danh-muc/{slug}`, `/san-pham/{slug}`, `/flash-sale`, `/truy-xuat`, `/truy-xuat/{qrToken}`, `/qr/{qrToken}.png`, `/nong-trai`, `/gio-hang`, `/thanh-toan`, `/tai-khoan/don-hang`, `/tai-khoan/don-hang/{orderCode}`, `/tai-khoan/ho-so`, `/dang-nhap`, `/dang-ky`, `/quen-mat-khau`, `/dat-lai-mat-khau`) + `/sandbox/vnpay/**`, `/payment/vnpay/{return,ipn}`.
  - REST JSON APIs: `/api/products/{id}/availability`, `/api/cart/**`, `/api/shipping/{provinces,districts,wards,quote}`, `/api/checkout/orders`.

- [ ] **Step 1: Copy static Figma assets and verify byte sizes match sources**
  Copy `favicon.png` and all 5 `agri_*.jpg` files into `vn/src/main/resources/static/` preserving exact filenames.
- [ ] **Step 2: Write `storefront.css`, `icons.html` (verbatim `Fieldscape` + 19 icons), `layout/storefront.html`, and `storefront.js`**
  Match `phân trang/` tokens (`#fbfdf9`, `#edf7f1`, `#d7efdf`, `#174b3b`, `#143e32`, `#276b54`, `#2c9c71`, `#f29b65`, `#8ca99c`, `Lora` + `Be Vietnam Pro`), responsive down to `360px` with zero horizontal overflow. Navigation contains ONLY MVP items (`Trang chủ`, `Sản phẩm`, `Flash Sale`, `Truy xuất QR`, `Nông trại`, Account icon, Cart Drawer button) — zero dead SHOULD-HAVE links (`Blog`/`Góc xanh`). `storefront.js` implements Guest `localStorage` cart + auto-merge on login, SKU switcher separating Regular vs Flash Sale cards with `"Còn có thể chọn thêm: X gói"`, GHN cascading selects + `BR-175` live validation, double-click locked Checkout sending `idempotencyKey`, and QR Leaflet map with text fallback.
- [ ] **Step 3: Implement Storefront/Auth/Sandbox controllers and Thymeleaf templates**
  Ensure `/truy-xuat/{qrToken}` renders mobile-360px Status Card, red warning banner + icon for `EXPIRED`/`RECALLED`, provenance badge, Leaflet map + text fallback, valid certifications modal/image link, append-only timeline with expandable version history, and `"Mua lại sản phẩm này"` CTA. Ensure `/sandbox/vnpay/pay` renders all 5 simulator buttons (only active when `agritrace.vnpay.mode=simulator`). Ensure `/quen-mat-khau` displays the demo reset link box when `mail.mode=simulator`.
- [ ] **Step 4: Write & run `StorefrontWebMvcTests`**
  Tests `GET /`, `/san-pham`, `/san-pham/{slug}`, `/flash-sale`, `/truy-xuat`, `/truy-xuat/{qrToken}`, `/qr/{qrToken}.png`, `/nong-trai`, `/gio-hang`, `/dang-nhap`, `/dang-ky` return `200`, HTML contains brand `"AgriTrace"` (never `"NôngTrực QR"`), contains zero `/blog` or `/goc-xanh` dead nav links, QR page displays provenance label & `"Mua lại sản phẩm này"`, and all 6 copied static assets exist non-empty.
  Run: `$env:JAVA_HOME='C:\Program Files\Java\jdk-17'; Set-Location 'd:\Dang hoc\E-Commerce\pro2\vn'; .\mvnw.cmd test -Dtest=StorefrontWebMvcTests`
  Expected: PASS.
- [ ] **Step 5: Commit**
  `git add src; git commit -m "feat: add storefront design system, Figma assets, all customer views, and VNPay simulator"`

---

### Task 11: Admin Portal Design System (`admin.css`) & All 10 MVP Admin Modules + Chart.js / Packing JS

**Files:**
- Create: `vn/src/main/resources/static/css/admin.css`, `vn/src/main/resources/static/js/admin.js`, `vn/src/main/resources/templates/layout/admin.html`
- Create controllers: `AdminDashboardViewController`, `AdminCategoryController`, `AdminProductController`, `AdminFarmController`, `AdminBatchController`, `AdminFlashSaleController`, `AdminOrderController`, `AdminReconciliationController`, `AdminSettingsController`, `AdminUserController` (all annotated `@PreAuthorize("hasRole('ADMIN')")`)
- Create templates: `templates/admin/` (`dashboard.html`, `categories.html`, `products.html`, `farms.html`, `batches.html`, `flash-sales.html`, `orders.html`, `order-detail.html`, `reconciliation.html`, `settings.html`, `users.html`)
- Test: `vn/src/test/java/iostar/vn/web/AdminPortalWebMvcTests.java`

**Interfaces:**
- Consumes: All services from Tasks 1–9 + `layout/admin.html`.
- Produces:
  - 10 Admin routes across 4 sidebar groups (*Tổng quan*: `/admin/dashboard`; *Dữ liệu nền & Kho*: `/admin/danh-muc`, `/admin/san-pham`, `/admin/nong-trai`, `/admin/lo-hang` [4 tabs: `batches`, `timeline`, `qr`, `adjustments`]; *Bán hàng & Vận hành*: `/admin/flash-sale`, `/admin/don-hang`, `/admin/doi-soat`; *Hệ thống*: `/admin/cau-hinh`, `/admin/nguoi-dung`).

- [ ] **Step 1: Write `admin.css`, `layout/admin.html`, and `admin.js`**
  Match `admin/` tokens (`#F7F9F7`, `#FFFFFF`, `#F1F5F2`, `#E2E8E4`, `#141E18`, `#526358`, `#166534`, `#14532D`, `Plus Jakarta Sans` + `Manrope` + `IBM Plex Mono` `tabular-nums`, `@media print` rules for QR label printing). Brand unified to **AgriTrace**. Sidebar lists strictly the 10 MVP routes — hide Voucher, Khiếu nại, Đánh giá, Blog, Audit Log UI. `admin.js` loads `/api/admin/dashboard/{summary,charts,alerts}` asynchronously into 4 fixed zones (Filter bar -> 6 KPI cards with Drill-down links -> 7:5 Chart.js Combo Bar+Line & Donut/Stacked Bar with text+icon+count labels -> 2-column Alert queue) and handles inline QR label printing, FEFO packing swap modal, and QueryDR/refund dialogs.
- [ ] **Step 2: Implement all 10 Admin controllers and Thymeleaf templates**
  Ensure `/admin/lo-hang` includes all 4 tabs (`Lô hàng H/R/F`, `Nhật ký Append-only` with version correction form, `Cấp/In Tem QR` using `/qr/{qrToken}.png`, `Phiếu điều chỉnh tồn FR-082`); `/admin/flash-sale` includes 1-click D5 preset launch; `/admin/don-hang/{id}` shows 3 independent status badges, FEFO picking slip, `"Báo gói hỏng / Đổi lô"`, handover near-expiry guard, COD collection, cancel/fail reason dialogs; `/admin/doi-soat` includes `"Chạy quét QueryDR ngay"`, manual retry, and mandatory-reason simulated refund modal.
- [ ] **Step 3: Write & run `AdminPortalWebMvcTests`**
  Asserts `ROLE_USER` gets `403` on every `/admin/**` route, `ROLE_ADMIN` gets `200` on all 10 routes, zero `"NôngTrực QR"` text, zero links to `/admin/voucher`, `/admin/blog`, `/admin/khieu-nai`, `/admin/danh-gia`, or `/admin/nhat-ky-bao-mat`, and `/admin/dashboard` contains all 6 KPI cards and Chart.js canvas slots.
  Run: `$env:JAVA_HOME='C:\Program Files\Java\jdk-17'; Set-Location 'd:\Dang hoc\E-Commerce\pro2\vn'; .\mvnw.cmd test -Dtest=AdminPortalWebMvcTests`
  Expected: PASS.
- [ ] **Step 4: Commit**
  `git add src; git commit -m "feat: add admin design system and all 10 MVP admin portal modules"`

---

### Task 12: Curated Vietnamese Seed Data (`~20 SP`), `load-seed` Profile (`70 SP / 180 Lô / 400 Đơn`) & End-to-End Acceptance / NFR Verification

**Files:**
- Create: `vn/src/main/java/iostar/vn/seed/DataSeeder.java`
- Test: `vn/src/test/java/iostar/vn/EndToEndMvpAcceptanceTests.java`

**Interfaces:**
- Consumes: All services/repositories from Tasks 1–9.
- Produces:
  - Default `ApplicationRunner` (`!test` profile, idempotent when `users` is empty): 2 demo accounts (`admin@agritrace.vn` / `Admin@123456`, `khachhang@agritrace.vn` / `User@123456`), 5 categories, 6 Vietnamese farms with real GPS (Đà Lạt, Cầu Đất, Đắk Lắk, Sóc Trăng, Đồng Tháp, Phú Quốc) + valid / expired / wrong-scope / revoked certifications, ~20 products reusing the 5 real local JPGs + clean fallbacks, ~36 SKUs, ~45 batches across `SAFE`, `NEAR_EXPIRY`, `EXPIRED`, `DISPOSED`, `SOLD_OUT`, append-only logs including a `v1 -> v2` correction, 3–4 active Flash Sale campaigns, orders across lifecycle states, and 1 `NEEDS_RECONCILIATION` VNPay txn.
  - `@Profile("load-seed")` deterministic generator: `70` products, `180` batches, `400` orders distributed over 6 months (for NFR testing).

- [ ] **Step 1: Write `DataSeeder` (default curated dataset + `load-seed` generator)**
  Also call `SystemSettingsService.ensureDefaults()` on startup in all non-empty/empty states. Never read `food.parquet`.
- [ ] **Step 2: Write `EndToEndMvpAcceptanceTests` (covers seeded `T21–T24` + NFR timing on `load-seed` volume)**
  - Verifies default seed counts, demo logins (`admin@agritrace.vn`, `khachhang@agritrace.vn`), `T21` seeded passport, `T22` demo sweep, `T23` replay, `T24` adjustment + `KPI-006`.
  - Runs 20 catalog search/QR passport requests and asserts `p95 < 1000ms` and 10 6-month Dashboard summary/charts requests asserting `p95 < 2000ms`.
- [ ] **Step 3: Run full test suite and clean Maven package**
  Run: `$env:JAVA_HOME='C:\Program Files\Java\jdk-17'; Set-Location 'd:\Dang hoc\E-Commerce\pro2\vn'; .\mvnw.cmd clean test package`
  Expected: All test suites PASS and executable JAR builds cleanly in `vn/target/`.
- [ ] **Step 4: Commit**
  `git add src docs; git commit -m "feat: add curated seed data, load-seed profile, and E2E/NFR acceptance tests"`
