# Contextual Support Chat (WebSocket/STOMP) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build the real-time contextual Customer Support Chat module (`iostar.vn.support`) for AgriTrace with multi-case conversations anchored to Orders, Products, or QR Batches, `StorageGateway` image attachments, hardened native WebSocket/STOMP security, a Storefront floating widget, and a 3-column Admin inbox at `/admin/ho-tro`.

**Architecture:** Hybrid protocol inside the existing Spring Boot 4 Modular Monolith: REST APIs (`/api/support/**`, `/api/admin/support/**`) handle conversation open/reuse, keyset message pagination/reconnect catch-up, multipart image uploads, Admin FEFO context panels, status/category updates, and canned replies; native WebSocket/STOMP (`/ws/support`, vendored `@stomp/stompjs` v7, no SockJS) handles bidirectional chat `SEND`/read-receipts and real-time push to `/user/queue/support`, `/topic/admin/support`, and aggregate `/topic/support/presence`. A custom `ChannelInterceptor` enforces Spring Security 7 XOR CSRF on `CONNECT`, live DB `locked`/`sessionVersion` checks on every inbound frame, default-deny destination allowlists, `ROLE_USER` conversation IDOR checks, `AuditLog` `WARNING` entries, and immediate WebSocket session closure on revocation.

**Tech Stack:** Java 17, Spring Boot `4.2.2-SNAPSHOT`, Spring Security 7 (`XorCsrfTokenRequestAttributeHandler`), Spring WebSocket/STOMP (`SimpleBroker`, native WebSocket), Spring Data JPA / Hibernate 7 (MySQL 8 / H2 `MODE=MySQL`), Jackson 3 (`tools.jackson.*`), Thymeleaf Native Fragments, vanilla ES6 JS + local vendored `stomp.umd.min.js`, native CSS (`storefront.css`, `admin.css`).

**Spec:** `docs/superpowers/specs/2026-12-26-contextual-support-chat-design.md`

## Global Constraints

- **No CDN & No SockJS:** Vendor `@stomp/stompjs` v7 UMD locally at `src/main/resources/static/js/vendor/stomp.umd.min.js`; register `/ws/support` without `.withSockJS()`; write all UI styling in `storefront.css` and `admin.css` using existing CSS tokens.
- **Guest Zero-Session Invariant:** Anonymous `GET /`, `/san-pham/**`, `/truy-xuat/**` MUST keep `request.getSession(false) == null`, MUST NOT load `stomp.umd.min.js`, and MUST NOT invoke `/api/csrf`, `/api/support/**`, or `new WebSocket(...)`.
- **CSRF Always Enforced:** Do NOT add `/ws/**` or `/api/support/**` to `csrf.ignoringRequestMatchers(...)` in `SecurityConfig`.
- **UTC+7 Clock & `open-in-view=false`:** All timestamps MUST use `LocalDateTime.now(clock)` (`TimeConfig` UTC+7 bean); all lazy entity graphs (`Order`, `OrderItem`, `OrderBatchAllocation`, `ProductBatch`, `User`) MUST be initialized inside `@Transactional(readOnly = true)` before returning DTOs.
- **No Deferred Links or Extra Modules:** Do NOT link `/admin/khieu-nai` (forbidden by `AdminPortalWebMvcTests`), do NOT send offline notification emails, and do NOT create a separate `FR-083` complaint table.
- **Admin WebSocket Scoped to `/admin/ho-tro`:** Only `/admin/ho-tro` opens an Admin WebSocket (`adminOnline` reflects open `/admin/ho-tro` admin sessions); Order/Batch context links open in `target="_blank" rel="noopener"`; `GlobalModelAdvice` queries `adminSupportUnreadCount` ONLY when `isAdmin() == true` and path starts with `/admin`.
- **Jackson 3 & Maven on Windows PowerShell:** Use `tools.jackson.databind.json.JsonMapper` (never `com.fasterxml.jackson.*`); run Maven tests with `.\mvnw.cmd test "-Dtest=..."` inside `d:\Dang hoc\Web\1pro\vn`.
- **Test Isolation (FK Safety):** Every new support test class MUST delete `supportAttachmentRepository`, `supportMessageRepository`, and `supportConversationRepository` in both `@BeforeEach` and `@AfterEach` so existing test suites calling `userRepository.deleteAll()` never hit FK constraint errors.

## Review Focus

1. **Open-redirect & privilege-crossing `next` on `/dang-nhap` (`//evil.com`, `https://evil.com`, `/\evil.com`, `/admin/nguoi-dung` for `ROLE_USER`, CR/LF):** Must sanitize to fallback `/` (`ROLE_USER`) or `/admin/dashboard` (`ROLE_ADMIN`), while preserving valid same-origin `next` across failed logins -> *Pinned in Task 1 (`SafeRedirectAndRevocationTests`).*
2. **Concurrent duplicate conversation creation & multiple `RESOLVED` rows sharing `(customer_id, NULL)`:** Simultaneous `POST /api/support/conversations` for the same `(customer_id, ORDER:{id})` must converge onto 1 active conversation without throwing `500`, and resolving 2 sequential cases for the same order must keep both rows with `active_context_key = NULL` without violating `uk_support_conv_customer_active_ctx` -> *Pinned in Tasks 2 & 3 (`SupportPersistenceAndConcurrencyTests`).*
3. **Cross-conversation attachment hijacking & malicious `attachmentUrl` injection on STOMP `SEND`:** User A supplying `javascript:alert(1)`, `https://evil.com/x.png`, or an `/uploads/support/<uuid>.jpg` uploaded by User B (or uploaded to another conversation) must be rejected with `INVALID_ATTACHMENT` -> *Pinned in Task 3 (`SupportPersistenceAndConcurrencyTests`).*
4. **Revoked WebSocket session & STOMP authorization bypass (`CONNECT` bad CSRF, `SUBSCRIBE /topic/admin/**`, `SEND` IDOR, live socket after `setUserLocked`):** Bad/missing CSRF on `CONNECT`, `ROLE_USER` `SUBSCRIBE /topic/admin/**`, and `ROLE_USER` `SEND` to another customer's `conversationId` must be blocked with `AuditLog` `WARNING`; locking a user must proactively close active sockets AND reject any in-flight STOMP frame -> *Pinned in Tasks 4 & 7 (`SupportStompSecurityTests`, `SupportWebSocketIntegrationTests`).*
5. **Guest `HttpSession` leak & Admin sidebar regression (`AdminPortalWebMvcTests` / `SecurityAndAuthTests`):** Public Storefront pages must remain session-free with zero STOMP script for Guests, Admin sidebar must render `/admin/ho-tro` without breaking the 10-module + zero-dead-links suite, and all support test classes must leave clean tables -> *Pinned in Tasks 5, 6 & 7 (`SupportApiAndWebMvcTests` + full `.\mvnw.cmd test`).*

---

## File Structure

### Create
- `src/main/java/iostar/vn/auth/SafeRedirectUtil.java` — Same-origin relative-path sanitizer for post-login `next` URLs.
- `src/main/java/iostar/vn/auth/UserSessionRevokedEvent.java` — Application event record emitted when a user's `sessionVersion` increments.
- `src/main/java/iostar/vn/support/SupportContextType.java` — Context enum (`GENERAL`, `ORDER`, `PRODUCT`, `BATCH`).
- `src/main/java/iostar/vn/support/SupportConversationStatus.java` — Lifecycle enum (`OPEN`, `WAITING_CUSTOMER`, `RESOLVED`) with `displayName`.
- `src/main/java/iostar/vn/support/SupportIssueCategory.java` — Issue category enum (`GENERAL`, `ORDER_PAYMENT`, `DELIVERY_FRESH`, `QUALITY_DAMAGE`, `TRACE_QR`).
- `src/main/java/iostar/vn/support/SupportSenderRole.java` — Sender role enum (`CUSTOMER`, `ADMIN`, `SYSTEM`).
- `src/main/java/iostar/vn/support/SupportMessageType.java` — Message type enum (`TEXT`, `IMAGE`, `TEXT_IMAGE`, `SYSTEM_NOTICE`).
- `src/main/java/iostar/vn/support/SupportConversation.java` — JPA entity `support_conversations`.
- `src/main/java/iostar/vn/support/SupportMessage.java` — JPA entity `support_messages`.
- `src/main/java/iostar/vn/support/SupportAttachment.java` — JPA entity `support_attachments` (ownership metadata for `StorageGateway` uploads).
- `src/main/java/iostar/vn/support/SupportConversationRepository.java` — Conversation queries, `PESSIMISTIC_WRITE` lock, filtered admin inbox search, unread totals.
- `src/main/java/iostar/vn/support/SupportMessageRepository.java` — Keyset message pagination (`beforeId`, `afterId`), unread recount, `clientMessageId` idempotency lookup.
- `src/main/java/iostar/vn/support/SupportAttachmentRepository.java` — Attachment ownership check by `(conversationId, uploaderUserId, attachmentUrl)`.
- `src/main/java/iostar/vn/support/SupportDtos.java` — Immutable record DTOs for REST and STOMP payloads (including Order/FEFO/Batch/Product context panels).
- `src/main/java/iostar/vn/support/SupportPresenceService.java` — Tracks connected `/admin/ho-tro` admin sessions and exposes aggregate `adminOnline` state changes.
- `src/main/java/iostar/vn/support/SupportChatService.java` — Transactional business logic for conversations, messages, attachments, read sync, status/category transitions, context panels, and canned replies.
- `src/main/java/iostar/vn/support/SupportCsrfValidator.java` — Validates STOMP `CONNECT` CSRF header via Spring Security 7 `XorCsrfTokenRequestAttributeHandler`.
- `src/main/java/iostar/vn/support/SupportWebSocketSessionRegistry.java` — Tracks live `WebSocketSession`s per `userId`, updates `SupportPresenceService`, and closes sockets on `UserSessionRevokedEvent` (`AFTER_COMMIT`).
- `src/main/java/iostar/vn/support/SupportHandshakeInterceptor.java` — Copies existing `HttpSession` `CsrfToken` (strictly `getSession(false)`) into WebSocket attributes.
- `src/main/java/iostar/vn/support/SupportStompChannelInterceptor.java` — Inbound STOMP security gate (`CONNECT`/`SUBSCRIBE`/`SEND` auth, DB `locked`/`sessionVersion`, CSRF, allowlists, IDOR, `AuditLog`).
- `src/main/java/iostar/vn/support/SupportWebSocketConfig.java` — `@EnableWebSocketMessageBroker` configuration for native `/ws/support` and `SimpleBroker`.
- `src/main/java/iostar/vn/support/SupportStompController.java` — `@MessageMapping("/support/send")`, `@MessageMapping("/support/read")`, and `@MessageExceptionHandler`.
- `src/main/java/iostar/vn/support/SupportCustomerApiController.java` — Customer REST `/api/support/**`.
- `src/main/java/iostar/vn/support/SupportAdminApiController.java` — Admin REST `/api/admin/support/**`.
- `src/main/java/iostar/vn/web/AdminSupportController.java` — Admin MVC `GET /admin/ho-tro`.
- `src/main/resources/static/js/vendor/stomp.umd.min.js` — Vendored `@stomp/stompjs` v7 UMD bundle.
- `src/main/resources/static/js/support-widget.js` — Storefront floating widget & contextual support buttons controller.
- `src/main/resources/static/js/admin-support.js` — Admin `/admin/ho-tro` 3-column live inbox controller.
- `src/main/resources/templates/admin/support.html` — Admin 3-column support inbox template.
- `src/test/java/iostar/vn/auth/SafeRedirectAndRevocationTests.java`
- `src/test/java/iostar/vn/support/SupportPersistenceAndConcurrencyTests.java`
- `src/test/java/iostar/vn/support/SupportStompSecurityTests.java`
- `src/test/java/iostar/vn/support/SupportApiAndWebMvcTests.java`
- `src/test/java/iostar/vn/support/SupportWebSocketIntegrationTests.java`

### Modify
- `pom.xml` — Added `spring-boot-starter-websocket` dependency.
- `src/main/java/iostar/vn/auth/AuthService.java` — Publish `UserSessionRevokedEvent` on lock, role change, password change, password reset.
- `src/main/java/iostar/vn/config/SecurityConfig.java` — Require authentication on `/ws/support` and `/api/support/**`; preserve and validate `next` redirect in success & failure handlers.
- `src/main/java/iostar/vn/web/AuthController.java` — Accept/sanitize `?next=` in `loginPage`.
- `src/main/resources/templates/storefront/login.html` — Persist sanitized `nextUrl` in hidden form input.
- `src/main/java/iostar/vn/config/GlobalModelAdvice.java` — Add `adminSupportUnreadCount` scoped exclusively to `isAdmin() && activePath.startsWith("/admin")`.
- `src/main/resources/templates/layout/storefront.html` — Expose `data-is-admin`, render floating support FAB/panel, conditionally load vendored STOMP only for authenticated non-admin users, load `support-widget.js`.
- `src/main/resources/templates/storefront/order-detail.html` — Add contextual support button (`ORDER`).
- `src/main/resources/templates/storefront/product-detail.html` — Add contextual support button (`PRODUCT`).
- `src/main/resources/templates/storefront/trace-passport.html` — Add contextual support button (`BATCH`).
- `src/main/resources/static/css/storefront.css` — Append Storefront support widget styles.
- `src/main/resources/templates/layout/admin.html` — Add `/admin/ho-tro` sidebar link with unread badge in *"Bán hàng & Vận hành"*.
- `src/main/resources/static/css/admin.css` — Append Admin 3-column support inbox styles.

---

### Task 1: Auth Hooks — Safe `next` Login Redirect & `UserSessionRevokedEvent`

**Files:**
- Create: `src/main/java/iostar/vn/auth/SafeRedirectUtil.java`
- Create: `src/main/java/iostar/vn/auth/UserSessionRevokedEvent.java`
- Modify: `src/main/java/iostar/vn/auth/AuthService.java:26-41,81-105,183-282`
- Modify: `src/main/java/iostar/vn/config/SecurityConfig.java:78-85,170-196`
- Modify: `src/main/java/iostar/vn/web/AuthController.java:23-26`
- Modify: `src/main/resources/templates/storefront/login.html:54-73`
- Test: `src/test/java/iostar/vn/auth/SafeRedirectAndRevocationTests.java`

**Interfaces:**
- Consumes: `AuthService`, `SecurityConfig`, `AuthController` (existing).
- Produces:
  - `iostar.vn.auth.UserSessionRevokedEvent(Long userId)` (public record)
  - `iostar.vn.auth.SafeRedirectUtil.sanitize(String rawNext) -> String` (returns sanitized same-origin path or `null`)
  - `iostar.vn.auth.SafeRedirectUtil.sanitizeForRole(String rawNext, boolean isAdmin) -> String` (returns safe target or fallback `"/"` / `"/admin/dashboard"`)

- [x] **Step 1: Write failing tests in `src/test/java/iostar/vn/auth/SafeRedirectAndRevocationTests.java`**

```java
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SafeRedirectAndRevocationTests {
    // 1. safeRedirectRejectsOpenRedirectsAndCrossRoleAdminPaths:
    //    assertThat(SafeRedirectUtil.sanitize("https://evil.com")).isNull();
    //    assertThat(SafeRedirectUtil.sanitize("//evil.com/x")).isNull();
    //    assertThat(SafeRedirectUtil.sanitize("/\\evil.com")).isNull();
    //    assertThat(SafeRedirectUtil.sanitize("/ok\r\nSet-Cookie:a=1")).isNull();
    //    assertThat(SafeRedirectUtil.sanitize("/dang-nhap?next=/")).isNull();
    //    assertThat(SafeRedirectUtil.sanitize("/dang-xuat")).isNull();
    //    assertThat(SafeRedirectUtil.sanitize("/san-pham/xoai?openSupport=1")).isEqualTo("/san-pham/xoai?openSupport=1");
    //    assertThat(SafeRedirectUtil.sanitizeForRole("/admin/nguoi-dung", false)).isEqualTo("/");
    //    assertThat(SafeRedirectUtil.sanitizeForRole("/admin/ho-tro?conversationId=5", true)).isEqualTo("/admin/ho-tro?conversationId=5");
    //    assertThat(SafeRedirectUtil.sanitizeForRole("/san-pham/xoai", true)).isEqualTo("/admin/dashboard");
    // 2. loginPreservesValidNextAcrossFailureAndRedirectsCustomerOnSuccess:
    //    GET /dang-nhap?next=/truy-xuat/AT-1?openSupport=1 -> HTML contains hidden input name="next" value="/truy-xuat/AT-1?openSupport=1"
    //    POST /dang-nhap (wrong password, param next=/truy-xuat/AT-1?openSupport=1) -> 302 Location contains "/dang-nhap?error&next="
    //    POST /dang-nhap (valid ROLE_USER, param next=/truy-xuat/AT-1?openSupport=1) -> 302 redirectedUrl("/truy-xuat/AT-1?openSupport=1")
    //    POST /dang-nhap (valid ROLE_USER, param next=//evil.com) -> 302 redirectedUrl("/")
    //    POST /dang-nhap (valid ROLE_USER, param next=/admin/dashboard) -> 302 redirectedUrl("/")
    // 3. authServicePublishesUserSessionRevokedEventOnLockRoleChangeAndPasswordReset:
    //    Use @RecordApplicationEvents + ApplicationEvents to verify UserSessionRevokedEvent(user.getId())
    //    is published on setUserLocked(..., true), changeUserRole(...), changePassword(...), and resetPassword(...),
    //    and NOT published on setUserLocked(..., false).
    // 4. unauthenticatedRequestsToSupportEndpointsAreRejected:
    //    GET /api/support/bootstrap (anonymous) -> 401 JSON code="UNAUTHORIZED"
    //    GET /ws/support (anonymous) -> 302 redirectedUrl("/dang-nhap")
}
```

- [x] **Step 2: Run test to verify it fails**

Run: `Push-Location "d:\Dang hoc\Web\1pro\vn"; .\mvnw.cmd test "-Dtest=SafeRedirectAndRevocationTests"; Pop-Location`
Expected: FAIL (compile error: `SafeRedirectUtil` and `UserSessionRevokedEvent` do not exist).

- [x] **Step 3: Implement `SafeRedirectUtil`, `UserSessionRevokedEvent`, and hook into `AuthService`, `SecurityConfig`, `AuthController`, `login.html`**

- Create `SafeRedirectUtil` with `public static String sanitize(String rawNext)` (rejects null/blank, length > 500, missing leading `/`, `//`, `\`, CR/LF, control chars, or paths `/dang-nhap`, `/dang-xuat`, and their query/subpath variants) and `public static String sanitizeForRole(String rawNext, boolean isAdmin)` (for `ROLE_USER`, requires `!clean.equals("/admin") && !clean.startsWith("/admin/")`, fallback `"/"`; for `ROLE_ADMIN`, requires `clean.equals("/admin") || clean.startsWith("/admin/")`, fallback `"/admin/dashboard"`).
- Create `public record UserSessionRevokedEvent(Long userId) {}`.
- In `AuthService`: inject `ApplicationEventPublisher eventPublisher`; call `eventPublisher.publishEvent(new UserSessionRevokedEvent(userId))` when `sessionVersion` increments in `changePassword`, `resetPassword`, `setUserLocked` (when `locked && changed`), and `changeUserRole` (when `oldRole != role`).
- In `SecurityConfig`:
  - Add `"/ws/support"` and `"/api/support/**"` to `.authenticated()` (do NOT touch `csrf.ignoringRequestMatchers`).
  - Update `roleBasedSuccessHandler()` to read `request.getParameter("next")` and resolve target via `SafeRedirectUtil.sanitizeForRole(rawNext, isAdmin)`.
  - Update `loginFailureHandler(...)` to append `&next=` + URL-encoded `SafeRedirectUtil.sanitize(request.getParameter("next"))` when non-null.
- In `AuthController.loginPage`: accept `@RequestParam(required = false) String next, Model model` and set `model.addAttribute("nextUrl", SafeRedirectUtil.sanitize(next))`.
- In `storefront/login.html`: inside `<form th:action="@{/dang-nhap}" method="post">`, add `<input type="hidden" name="next" th:if="${nextUrl != null}" th:value="${nextUrl}" />`.

- [x] **Step 4: Run tests to verify pass and zero regression in `SecurityAndAuthTests`**

Run: `Push-Location "d:\Dang hoc\Web\1pro\vn"; .\mvnw.cmd test "-Dtest=SafeRedirectAndRevocationTests,SecurityAndAuthTests"; Pop-Location`
Expected: PASS (all tests green, including `anonymousGetHomeAndTraceDoesNotCreateHttpSession`).

- [x] **Step 5: Commit**

```powershell
git -C "d:\Dang hoc\Web\1pro\vn" add src/main/java/iostar/vn/auth/SafeRedirectUtil.java src/main/java/iostar/vn/auth/UserSessionRevokedEvent.java src/main/java/iostar/vn/auth/AuthService.java src/main/java/iostar/vn/config/SecurityConfig.java src/main/java/iostar/vn/web/AuthController.java src/main/resources/templates/storefront/login.html src/test/java/iostar/vn/auth/SafeRedirectAndRevocationTests.java
git -C "d:\Dang hoc\Web\1pro\vn" commit -m "feat(auth): add safe post-login next redirect and session revocation event"
```

---

### Task 2: Support Domain Schema, Entities & Repositories

**Files:**
- Create: `src/main/java/iostar/vn/support/SupportContextType.java`
- Create: `src/main/java/iostar/vn/support/SupportConversationStatus.java`
- Create: `src/main/java/iostar/vn/support/SupportIssueCategory.java`
- Create: `src/main/java/iostar/vn/support/SupportSenderRole.java`
- Create: `src/main/java/iostar/vn/support/SupportMessageType.java`
- Create: `src/main/java/iostar/vn/support/SupportConversation.java`
- Create: `src/main/java/iostar/vn/support/SupportMessage.java`
- Create: `src/main/java/iostar/vn/support/SupportAttachment.java`
- Create: `src/main/java/iostar/vn/support/SupportConversationRepository.java`
- Create: `src/main/java/iostar/vn/support/SupportMessageRepository.java`
- Create: `src/main/java/iostar/vn/support/SupportAttachmentRepository.java`
- Test: `src/test/java/iostar/vn/support/SupportPersistenceAndConcurrencyTests.java`

**Interfaces:**
- Consumes: `User`, `Order`, `Product`, `ProductBatch` entities (read-only FK links, NO cascade `REMOVE`).
- Produces:
  - `SupportConversation.buildActiveContextKey(SupportContextType type, Long orderId, Long productId, Long batchId) -> String` (`"GENERAL"`, `"ORDER:{id}"`, `"PRODUCT:{id}"`, `"BATCH:{id}"`)
  - `SupportIssueCategory.defaultFor(SupportContextType type) -> SupportIssueCategory` (`ORDER -> ORDER_PAYMENT`, `BATCH -> TRACE_QR`, others `-> GENERAL`)
  - `SupportConversationRepository`:
    - `Optional<SupportConversation> findByIdForUpdate(Long id)` (`@Lock(PESSIMISTIC_WRITE)`)
    - `Optional<SupportConversation> findByCustomerIdAndActiveContextKey(Long customerId, String activeContextKey)`
    - `boolean existsByIdAndCustomerId(Long id, Long customerId)`
    - `Page<SupportConversation> findByCustomerIdOrderByLastMessageAtDescIdDesc(Long customerId, Pageable pageable)`
    - `Page<SupportConversation> searchAdminInbox(SupportConversationStatus status, SupportIssueCategory issueCategory, String keyword, Pageable pageable)`
    - `long sumAdminUnreadCount()`
    - `long sumCustomerUnreadCountByCustomerId(Long customerId)`
  - `SupportMessageRepository`:
    - `Optional<SupportMessage> findByConversationIdAndClientMessageId(Long conversationId, String clientMessageId)`
    - `List<SupportMessage> findByConversationIdOrderByIdDesc(Long conversationId, Pageable pageable)`
    - `List<SupportMessage> findByConversationIdAndIdLessThanOrderByIdDesc(Long conversationId, Long beforeId, Pageable pageable)`
    - `List<SupportMessage> findByConversationIdAndIdGreaterThanOrderByIdAsc(Long conversationId, Long afterId, Pageable pageable)`
    - `long countByConversationIdAndIdGreaterThanAndSenderRole(Long conversationId, Long afterId, SupportSenderRole senderRole)`
    - `long countByConversationIdAndSenderRole(Long conversationId, SupportSenderRole senderRole)`
  - `SupportAttachmentRepository`:
    - `boolean existsByConversationIdAndUploaderUserIdAndAttachmentUrl(Long conversationId, Long uploaderUserId, String attachmentUrl)`

- [x] **Step 1: Write failing persistence & unique-constraint tests in `src/test/java/iostar/vn/support/SupportPersistenceAndConcurrencyTests.java`**

```java
@SpringBootTest
@ActiveProfiles("test")
class SupportPersistenceAndConcurrencyTests {
    // Cleanup supportAttachmentRepository, supportMessageRepository, supportConversationRepository in @BeforeEach & @AfterEach
    // 1. activeContextKeyPreventsDuplicateOpenConversationsButAllowsMultipleResolvedNulls:
    //    Save conv1 with (customer, activeContextKey="ORDER:10", status=OPEN).
    //    Assert saving conv2 with same (customer, "ORDER:10") throws DataIntegrityViolationException.
    //    Resolve conv1 (status=RESOLVED, activeContextKey=null), save conv2 (status=OPEN, activeContextKey="ORDER:10"),
    //    resolve conv2 (status=RESOLVED, activeContextKey=null) -> both RESOLVED rows coexist cleanly in DB!
    // 2. messageKeysetQueriesAndClientMessageIdUniquenessWork:
    //    Save 5 messages (m1..m5); assert beforeId=m4 limit=2 returns [m3, m2];
    //    assert afterId=m2 limit=5 returns [m3, m4, m5];
    //    assert duplicate (conversationId, clientMessageId="cid-1") throws DataIntegrityViolationException.
    // 3. adminInboxSearchFiltersByStatusCategoryAndKeywordAndSumsUnread:
    //    Verify searchAdminInbox matches conversationCode, customer fullName, orderCode, batchCode,
    //    and sumAdminUnreadCount() / sumCustomerUnreadCountByCustomerId() return exact totals.
}
```

- [x] **Step 2: Run test to verify it fails**

Run: `Push-Location "d:\Dang hoc\Web\1pro\vn"; .\mvnw.cmd test "-Dtest=SupportPersistenceAndConcurrencyTests"; Pop-Location`
Expected: FAIL (compile error: support entities/repositories do not exist).

- [x] **Step 3: Implement the 5 enums, 3 entities, and 3 repositories in `iostar.vn.support`**

- Match exact column names, lengths, unique constraints, and indexes from Spec Section 5.5 (`uk_support_conv_code`, `uk_support_conv_customer_active_ctx`, `idx_support_conv_status_last_msg`, `idx_support_conv_customer_last_msg`, `idx_support_conv_category_last_msg`, `idx_support_msg_conv_id`, `uk_support_msg_conv_client_id`, `idx_support_att_conv_url`).
- Use `GenerationType.IDENTITY` and `FetchType.LAZY` on all `@ManyToOne` relations (no cascade `REMOVE`).
- In `SupportConversationRepository.searchAdminInbox`, left-join `customer`, `order`, `batch` so keyword searches safely match `conversationCode`, `customer.fullName`, `customer.email`, `order.orderCode`, or `batch.batchCode` case-insensitively without dropping `GENERAL` conversations, ordered by `lastMessageAt DESC, id DESC`.

- [x] **Step 4: Run test to verify it passes**

Run: `Push-Location "d:\Dang hoc\Web\1pro\vn"; .\mvnw.cmd test "-Dtest=SupportPersistenceAndConcurrencyTests"; Pop-Location`
Expected: PASS (3 tests green).

- [x] **Step 5: Commit**

```powershell
git -C "d:\Dang hoc\Web\1pro\vn" add src/main/java/iostar/vn/support/ src/test/java/iostar/vn/support/SupportPersistenceAndConcurrencyTests.java
git -C "d:\Dang hoc\Web\1pro\vn" commit -m "feat(support): add support conversation, message, and attachment schema and repositories"
```

---

### Task 3: `SupportChatService`, `SupportPresenceService` & DTOs

**Files:**
- Create: `src/main/java/iostar/vn/support/SupportDtos.java`
- Create: `src/main/java/iostar/vn/support/SupportPresenceService.java`
- Create: `src/main/java/iostar/vn/support/SupportChatService.java`
- Modify: `src/test/java/iostar/vn/support/SupportPersistenceAndConcurrencyTests.java`

**Interfaces:**
- Consumes: Task 2 entities/repositories, `OrderRepository`, `OrderLifecycleService.initializeOrderGraph`, `ProductRepository`, `ProductBatchRepository.findByIdWithDetails`, `BatchStatusResolver.resolveStatus`, `StorageGateway.upload`, `HybridProperties`, `AuditService.record`, `UserRepository`, `Clock`.
- Produces:
  - `SupportPresenceService`:
    - `public static final String SUPPORT_HOURS = "07:00–21:00";`
    - `boolean registerAdminSession(String sessionId)` (returns `true` ONLY when `adminOnline` transitions `false -> true`)
    - `boolean unregisterSession(String sessionId)` (returns `true` ONLY when `adminOnline` transitions `true -> false`)
    - `boolean isAdminOnline()`
    - `SupportDtos.PresencePayload currentPresence()` (strictly `{ adminOnline, supportHours }` — NO emails/usernames!)
  - `SupportChatService`:
    - `SupportDtos.CustomerBootstrapResponse getCustomerBootstrap(Long customerId)`
    - `SupportDtos.OpenConversationResult openOrReuseConversation(Long customerId, SupportDtos.OpenConversationRequest request)`
    - `SupportDtos.ConversationPageResponse getCustomerConversations(Long customerId, int page, int size)`
    - `SupportDtos.AdminInboxPageResponse getAdminConversations(SupportConversationStatus status, SupportIssueCategory category, String query, int page, int size)`
    - `SupportDtos.AdminConversationDetailResponse getAdminConversationDetail(Long conversationId)` (includes Order 3-axis + FEFO `BatchStatusResolver` allocations, Batch details, or Product details)
    - `SupportDtos.MessagePageResponse getMessages(Long actorUserId, Role actorRole, Long conversationId, Long beforeId, Long afterId, int limit)`
    - `SupportDtos.AttachmentResponse uploadAttachment(Long actorUserId, Role actorRole, Long conversationId, MultipartFile file)`
    - `SupportDtos.MessageDispatchResult sendMessage(Long senderUserId, Role senderRole, SupportDtos.SendMessageCommand command)`
    - `SupportDtos.ReadSyncResult markRead(Long actorUserId, Role actorRole, Long conversationId, Long lastReadMessageId)`
    - `SupportDtos.ConversationUpdatedResult updateStatus(Long adminUserId, String adminEmail, Long conversationId, SupportConversationStatus newStatus)`
    - `SupportDtos.ConversationUpdatedResult updateIssueCategory(Long adminUserId, String adminEmail, Long conversationId, SupportIssueCategory newCategory)`
    - `List<SupportDtos.CannedReplyDto> getCannedReplies()`

- [x] **Step 1: Add failing service & concurrency tests to `src/test/java/iostar/vn/support/SupportPersistenceAndConcurrencyTests.java`**

Add tests covering:
- `openConversationValidatesOrderOwnershipAndReusesActiveContext`: `ORDER` owned by another user throws `BusinessException` `403` + writes `AuditLog` (`ORDER_CONTEXT_IDOR_DENIED`, `WARNING`); `PRODUCT` `INACTIVE` throws `404`; `BATCH` `RECALLED` or `EXPIRED` succeeds; second open for same `(customer, ORDER:{id})` returns `reused = true` with same `id`; 2 concurrent threads opening the same context via `ExecutorService` + `CountDownLatch` converge to the exact same `conversation.id` with 1 DB row.
- `sendMessageEnforcesAttachmentOwnershipOfflineNoticeAndStatusRules`:
  - Valid upload via `uploadAttachment` + `sendMessage` persists `TEXT_IMAGE`, increments `adminUnreadCount` to 1, and when `adminOnline == false` inserts exactly ONE `SYSTEM_NOTICE` mentioning `07:00–21:00` (second consecutive customer message does NOT insert a second `SYSTEM_NOTICE`).
  - Passing `javascript:alert(1)`, `https://evil.com/x.png`, or an attachment URL uploaded to a different conversation throws `BusinessException("INVALID_ATTACHMENT", BAD_REQUEST, ...)`.
  - Sending with same `clientMessageId` twice is idempotent (returns existing message, does NOT double-increment `adminUnreadCount`).
  - Admin reply keeps current status, resets `offlineNoticeSent = false`, increments `customerUnreadCount`, records `lastAdminResponderName`; Admin manually setting `WAITING_CUSTOMER` followed by customer reply auto-transitions status back to `OPEN`.
  - Admin resolving (`RESOLVED`) sets `activeContextKey = null`; sending into `RESOLVED` throws `CONVERSATION_RESOLVED`; opening a new case for the same context creates a new `id`; attempting to reopen the old `RESOLVED` case while the new case is open throws `409 CONFLICT`.
- `markReadIsMonotonicAndRecountsUnreadAccurately`:
  - `markRead(lastReadId = m2)` followed by stale `markRead(lastReadId = m1)` keeps `lastReadMessageId == m2`; if `m3` arrived concurrently after `m2`, `unreadCount` equals `1` (not `0`).
- `adminConversationDetailLoadsOrderFefoBatchStatusesAndCannedReplies`:
  - Opens an `ORDER` conversation, calls `getAdminConversationDetail(id)`, asserts 3 statuses (`orderStatus`, `paymentStatus`, `shipmentStatus`), FEFO allocations with live `BatchStatus`, `/admin/don-hang/{id}` link, and `getCannedReplies()` returns >= 6 Vietnamese templates.

- [x] **Step 2: Run test to verify it fails**

Run: `Push-Location "d:\Dang hoc\Web\1pro\vn"; .\mvnw.cmd test "-Dtest=SupportPersistenceAndConcurrencyTests"; Pop-Location`
Expected: FAIL (compile error: `SupportChatService`, `SupportDtos`, `SupportPresenceService` do not exist).

- [x] **Step 3: Implement `SupportDtos`, `SupportPresenceService`, and `SupportChatService`**

- `SupportPresenceService`: use `ConcurrentHashMap.newKeySet()` for active admin `sessionId`s; synchronize state transitions (`empty -> non-empty` and `non-empty -> empty`) so `registerAdminSession` / `unregisterSession` atomically report transitions.
- `SupportChatService`:
  - Use `TransactionTemplate` (with `PROPAGATION_REQUIRES_NEW` on the create attempt) inside `openOrReuseConversation` so catching `DataIntegrityViolationException` cleanly falls back to `findByCustomerIdAndActiveContextKey` in a fresh transaction (avoids Hibernate marked-rollback session corruption!).
  - Validate `attachmentUrl` in `sendMessage` with two checks: (1) matches strict storage regex (`^/uploads/support/[a-f0-9-]{36}\.(jpg|jpeg|png|webp)$` for `local`, or `^https://res\.cloudinary\.com/<cloudName>/.*` for `cloudinary`, rejecting `..`, `javascript:`, `data:`), AND (2) `supportAttachmentRepository.existsByConversationIdAndUploaderUserIdAndAttachmentUrl(conversationId, senderUserId, attachmentUrl)`.
  - Lock conversation with `findByIdForUpdate(conversationId)` in `sendMessage`, `markRead`, `updateStatus`, and `updateIssueCategory`.
  - Truncate `lastMessagePreview` cleanly to <= 200 chars (use `"[Hình ảnh]"` when image-only).
  - Generate `conversationCode` like `"SUP-" + LocalDate.now(clock).format(BASIC_ISO_DATE) + "-" + shortRandomHex(6)`.
  - Include 6–8 practical Vietnamese canned replies (FRESH TP.HCM zone D4, VNPay pending reconciliation, QR/FEFO batch check, damaged fresh produce photo verification, delivery ETA, closing & thanks).

- [x] **Step 4: Run test to verify it passes**

Run: `Push-Location "d:\Dang hoc\Web\1pro\vn"; .\mvnw.cmd test "-Dtest=SupportPersistenceAndConcurrencyTests"; Pop-Location`
Expected: PASS (all persistence, concurrency, security, and context-panel tests green).

- [x] **Step 5: Commit**

```powershell
git -C "d:\Dang hoc\Web\1pro\vn" add src/main/java/iostar/vn/support/SupportDtos.java src/main/java/iostar/vn/support/SupportPresenceService.java src/main/java/iostar/vn/support/SupportChatService.java src/test/java/iostar/vn/support/SupportPersistenceAndConcurrencyTests.java
git -C "d:\Dang hoc\Web\1pro\vn" commit -m "feat(support): implement SupportChatService, presence tracking, and FEFO context DTOs"
```

---

### Task 4: WebSocket/STOMP Security Infrastructure & STOMP Controller

**Files:**
- Create: `src/main/java/iostar/vn/support/SupportCsrfValidator.java`
- Create: `src/main/java/iostar/vn/support/SupportWebSocketSessionRegistry.java`
- Create: `src/main/java/iostar/vn/support/SupportHandshakeInterceptor.java`
- Create: `src/main/java/iostar/vn/support/SupportStompChannelInterceptor.java`
- Create: `src/main/java/iostar/vn/support/SupportWebSocketConfig.java`
- Create: `src/main/java/iostar/vn/support/SupportStompController.java`
- Test: `src/test/java/iostar/vn/support/SupportStompSecurityTests.java`

**Interfaces:**
- Consumes: `UserSessionRevokedEvent`, `SupportChatService`, `SupportPresenceService`, `SupportConversationRepository.existsByIdAndCustomerId`, `UserRepository`, `AuditService`, `HybridProperties`, `SimpMessagingTemplate`, `JsonMapper`.
- Produces:
  - Native WebSocket STOMP endpoint `/ws/support` (no SockJS), broker `/topic`, `/queue`, app prefix `/app`, user prefix `/user`, heartbeat `10000ms`.
  - `SupportWebSocketSessionRegistry`:
    - `void closeSessionsForUser(Long userId, CloseStatus status)`
    - `@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true) void onUserSessionRevoked(UserSessionRevokedEvent event)`
  - `SupportStompController`:
    - `@MessageMapping("/support/send") void handleSend(SupportDtos.SendMessageCommand cmd, Principal principal)` -> dispatches to `/user/queue/support` (customer) and `/topic/admin/support` (admins).
    - `@MessageMapping("/support/read") void handleRead(SupportDtos.MarkReadCommand cmd, Principal principal)` -> dispatches `READ_SYNC` to `/topic/admin/support` and `/user/queue/support`.
    - `@MessageExceptionHandler(BusinessException.class) @SendToUser("/queue/support/errors") SupportDtos.StompErrorPayload handleBusinessException(BusinessException ex)`.

- [x] **Step 1: Write failing STOMP interceptor & registry unit/slice tests in `src/test/java/iostar/vn/support/SupportStompSecurityTests.java`**

```java
@SpringBootTest
@ActiveProfiles("test")
class SupportStompSecurityTests {
    // Cleanup support tables in @BeforeEach & @AfterEach
    // 1. connectRejectsMissingOrInvalidCsrfAndAcceptsXorMaskedCsrfToken:
    //    Build STOMP CONNECT message with sessionAttributes containing DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", rawToken).
    //    Assert missing header -> throws AccessDeniedException + AuditLog WARNING ("STOMP_CSRF_DENIED").
    //    Assert wrong header -> throws AccessDeniedException + AuditLog WARNING.
    //    Assert XOR-masked token generated by XorCsrfTokenRequestAttributeHandler -> preSend returns message.
    // 2. subscribeEnforcesRoleAllowlistAndAuditsAdminChannelSnooping:
    //    ROLE_USER SUBSCRIBE /user/queue/support -> allowed.
    //    ROLE_USER SUBSCRIBE /topic/support/presence -> allowed.
    //    ROLE_USER SUBSCRIBE /topic/admin/support -> throws AccessDeniedException + AuditLog WARNING ("STOMP_SUBSCRIBE_DENIED").
    //    ROLE_USER SUBSCRIBE /user/other@agritrace.vn/queue/support -> throws AccessDeniedException + AuditLog WARNING.
    //    ROLE_ADMIN SUBSCRIBE /topic/admin/support -> allowed.
    //    ROLE_ADMIN SUBSCRIBE /topic/anything-else -> throws AccessDeniedException.
    // 3. sendEnforcesDestinationAllowlistAndBlocksCustomerIdorWithAuditLog:
    //    ROLE_USER SEND /app/support/send with conversationId owned by Customer B ->
    //    throws AccessDeniedException + AuditLog WARNING ("STOMP_IDOR_DENIED").
    //    ROLE_USER SEND /app/support/send with own conversationId -> allowed.
    //    ROLE_USER SEND /app/unknown -> throws AccessDeniedException.
    // 4. lockedOrRevokedUserBlockedOnInboundFrameAndProactivelyDisconnected:
    //    Register mock WebSocketSession for Customer A in SupportWebSocketSessionRegistry.
    //    Lock Customer A via authService.setUserLocked(..., true) -> verify mock session.close(POLICY_VIOLATION) called!
    //    Also simulate stale Authentication in SEND frame -> interceptor throws AccessDeniedException + AuditLog WARNING ("STOMP_SESSION_REVOKED").
    // 5. presenceBroadcastContainsOnlyAdminOnlineFlagWithoutEmails:
    //    Verify SupportPresenceService.currentPresence() exposes only adminOnline and supportHours ("07:00–21:00").
}
```

- [x] **Step 2: Run test to verify it fails**

Run: `Push-Location "d:\Dang hoc\Web\1pro\vn"; .\mvnw.cmd test "-Dtest=SupportStompSecurityTests"; Pop-Location`
Expected: FAIL (compile error: STOMP security classes do not exist).

- [x] **Step 3: Implement `SupportCsrfValidator`, `SupportWebSocketSessionRegistry`, `SupportHandshakeInterceptor`, `SupportStompChannelInterceptor`, `SupportWebSocketConfig`, and `SupportStompController`**

- `SupportCsrfValidator`: delegate to Spring Security 7's `XorCsrfTokenRequestAttributeHandler.resolveCsrfTokenValue(proxyHttpRequest, expectedToken)` (using a minimal `java.lang.reflect.Proxy` for `HttpServletRequest` answering `getHeader(expected.getHeaderName())` -> `providedToken` and `getParameter(...)` -> `null`) and compare with `MessageDigest.isEqual` (UTF-8).
- `SupportHandshakeInterceptor`: call `new HttpSessionCsrfTokenRepository().loadToken(servletRequest)` (internally uses `getSession(false)`, never creates a session!) and store under `ATTR_CSRF_TOKEN` in `attributes`.
- `SupportStompChannelInterceptor`:
  - Extract `CustomUserDetails` from `Authentication` (`accessor.getUser()`); reject if missing.
  - On `CONNECT`, `SUBSCRIBE`, `SEND`: reload `User` from `UserRepository.findById(principal.getId())`; if missing, `user.isLocked()`, or `user.getSessionVersion() != principal.getSessionVersion()`, log `AuditLog` (`SUPPORT_WS`, `STOMP_SESSION_REVOKED`, `WARNING`), call `sessionRegistry.closeSessionsForUser(principal.getId(), CloseStatus.POLICY_VIOLATION)`, and throw `AccessDeniedException`.
  - On `CONNECT`: verify CSRF via `SupportCsrfValidator`.
  - On `SUBSCRIBE`: default-deny exact allowlists (`ROLE_USER`: `/user/queue/support`, `/user/queue/support/errors`, `/topic/support/presence`; `ROLE_ADMIN`: add `/topic/admin/support`); deny -> `AuditLog` (`SUPPORT_WS`, `STOMP_SUBSCRIBE_DENIED`, `WARNING`) + throw `AccessDeniedException`.
  - On `SEND`: allow only `/app/support/send` and `/app/support/read`; for `ROLE_USER`, parse `conversationId` from JSON payload via `JsonMapper` and verify `supportConversationRepository.existsByIdAndCustomerId(convId, principal.getId())`; deny -> `AuditLog` (`SUPPORT_WS`, `STOMP_IDOR_DENIED`, `WARNING`) + throw `AccessDeniedException`.
  - **No circular dependency:** Do NOT inject `SimpMessagingTemplate` into `SupportStompChannelInterceptor`.
- `SupportWebSocketSessionRegistry`: wraps `WebSocketHandler` via `WebSocketHandlerDecoratorFactory`:
  - `afterConnectionEstablished`: record session under `userId`; if `ROLE_ADMIN`, call `presenceService.registerAdminSession(session.getId())` and publish `SupportPresenceChangedEvent` (or broadcast via `@Lazy ObjectProvider<SimpMessagingTemplate>`).
  - `afterConnectionClosed`: remove session; if `presenceService.unregisterSession(session.getId())` returns `true`, broadcast updated `PresencePayload` to `/topic/support/presence`.
  - `onUserSessionRevoked`: close all active sessions for `event.userId()` with `CloseStatus.POLICY_VIOLATION`.
- `SupportWebSocketConfig`: `@EnableWebSocketMessageBroker`, configure `ThreadPoolTaskScheduler` for heartbeat `10000, 10000`, set allowed origin patterns from `hybridProperties.getBaseUrl()` origin plus `http://localhost:*`, `http://127.0.0.1:*`.

- [x] **Step 4: Run test to verify it passes**

Run: `Push-Location "d:\Dang hoc\Web\1pro\vn"; .\mvnw.cmd test "-Dtest=SupportStompSecurityTests"; Pop-Location`
Expected: PASS (5 tests green).

- [x] **Step 5: Commit**

```powershell
git -C "d:\Dang hoc\Web\1pro\vn" add src/main/java/iostar/vn/support/SupportCsrfValidator.java src/main/java/iostar/vn/support/SupportWebSocketSessionRegistry.java src/main/java/iostar/vn/support/SupportHandshakeInterceptor.java src/main/java/iostar/vn/support/SupportStompChannelInterceptor.java src/main/java/iostar/vn/support/SupportWebSocketConfig.java src/main/java/iostar/vn/support/SupportStompController.java src/test/java/iostar/vn/support/SupportStompSecurityTests.java
git -C "d:\Dang hoc\Web\1pro\vn" commit -m "feat(support): add hardened native WebSocket/STOMP config, interceptor, and session revocation"
```

---

### Task 5: Customer & Admin REST APIs, Admin MVC `/admin/ho-tro` & Sidebar Unread Badge

**Files:**
- Create: `src/main/java/iostar/vn/support/SupportCustomerApiController.java`
- Create: `src/main/java/iostar/vn/support/SupportAdminApiController.java`
- Create: `src/main/java/iostar/vn/web/AdminSupportController.java`
- Modify: `src/main/java/iostar/vn/config/GlobalModelAdvice.java:11-43`
- Test: `src/test/java/iostar/vn/support/SupportApiAndWebMvcTests.java`

**Interfaces:**
- Consumes: `SupportChatService`, `SupportConversationRepository.sumAdminUnreadCount`, `SimpMessagingTemplate` (broadcasting `CONVERSATION_CREATED` on REST open and `CONVERSATION_UPDATED` on REST status/category PATCH).
- Produces:
  - Customer REST (`/api/support/**`): `GET /bootstrap`, `POST /conversations`, `GET /conversations`, `GET /conversations/{id}/messages`, `POST /conversations/{id}/attachments` (returns `ApiResponse<T>`; enforces `Role.ROLE_USER` explicitly).
  - Admin REST (`/api/admin/support/**`, `@PreAuthorize("hasRole('ADMIN')")`): `GET /conversations` (`issueCategory` primary + `category` alias), `GET /conversations/{id}`, `GET /conversations/{id}/messages`, `POST /conversations/{id}/attachments`, `PATCH /conversations/{id}/status` (disallows `RESOLVED -> WAITING_CUSTOMER`), `PATCH /conversations/{id}/category`, `GET /canned-replies` (returns `ApiResponse<T>`).
  - Admin MVC: `GET /admin/ho-tro` -> template `admin/support`.
  - `GlobalModelAdvice`: `@ModelAttribute("adminSupportUnreadCount") long adminSupportUnreadCount(HttpServletRequest request)` -> returns `0L` unless `isAdmin() && uri.startsWith(contextPath + "/admin")`.

- [x] **Step 1: Write failing REST & MVC tests in `src/test/java/iostar/vn/support/SupportApiAndWebMvcTests.java`**

```java
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SupportApiAndWebMvcTests {
    // Cleanup support tables in @BeforeEach & @AfterEach
    // 1. customerCanBootstrapOpenContextualConversationsUploadValidImageAndPaginateMessages:
    //    POST /api/support/conversations (ORDER owned by customer) -> 200 ApiResponse with orderCode.
    //    POST /api/support/conversations (ORDER owned by other user) -> 403 FORBIDDEN.
    //    POST /api/support/conversations/{id}/attachments with valid PNG magic bytes -> 200 with attachmentUrl starting with "/uploads/support/".
    //    POST /api/support/conversations/{id}/attachments with fake ".png" text bytes -> 400 INVALID_FILE_CONTENT.
    //    GET /api/support/conversations/{id}/messages?afterId=... -> 200 returns only newer messages.
    //    GET /api/support/conversations/{id}/messages as other ROLE_USER -> 403 FORBIDDEN.
    // 2. adminEndpointsRequireAdminRoleAndReturnFefoContextStatusCategoryAndCannedReplies:
    //    ROLE_USER on GET /admin/ho-tro and GET /api/admin/support/conversations -> 403.
    //    ROLE_ADMIN on GET /api/admin/support/conversations -> 200 with totalUnread.
    //    ROLE_ADMIN on GET /api/admin/support/conversations/{id} -> 200 with orderContext.allocations (FEFO).
    //    ROLE_ADMIN on PATCH /api/admin/support/conversations/{id}/status (WAITING_CUSTOMER, then RESOLVED) -> 200.
    //    ROLE_ADMIN on PATCH /api/admin/support/conversations/{id}/category (QUALITY_DAMAGE) -> 200.
    //    ROLE_ADMIN on GET /api/admin/support/canned-replies -> 200 non-empty list.
    // 3. globalModelAdvicePopulatesAdminSupportUnreadCountOnlyOnAdminRoutesAndNeverCreatesGuestSession:
    //    Anonymous GET / -> session(false) is null, model adminSupportUnreadCount == 0L.
    //    ROLE_ADMIN GET /admin/dashboard -> model adminSupportUnreadCount equals sum of open admin_unread_count.
}
```

- [x] **Step 2: Run test to verify it fails**

Run: `Push-Location "d:\Dang hoc\Web\1pro\vn"; .\mvnw.cmd test "-Dtest=SupportApiAndWebMvcTests"; Pop-Location`
Expected: FAIL (404 on `/api/support/**`, `/api/admin/support/**`, `/admin/ho-tro`).

- [x] **Step 3: Implement `SupportCustomerApiController`, `SupportAdminApiController`, `AdminSupportController`, and update `GlobalModelAdvice`**

- Note: In `SupportCustomerApiController.openConversation`, if `!result.reused()`, broadcast `CONVERSATION_CREATED` to `/topic/admin/support` via `SimpMessagingTemplate`.
- In `SupportAdminApiController.updateStatus` and `updateIssueCategory`, broadcast `CONVERSATION_UPDATED` to `/topic/admin/support` (and for `updateStatus`, also to customer `/user/queue/support`).
- Create minimal stub `src/main/resources/templates/admin/support.html` (or build full template in Task 6 — create valid Thymeleaf page wrapping `layout/admin` here so `GET /admin/ho-tro` returns 200 immediately!).
- In `GlobalModelAdvice`, inject `SupportConversationRepository` (constructor injection) and guard `adminSupportUnreadCount` strictly with `if (!isAdmin() || request == null) return 0L;` and `String uri = request.getRequestURI(); if (!uri.startsWith(request.getContextPath() + "/admin")) return 0L;`.

- [x] **Step 4: Run tests to verify pass**

Run: `Push-Location "d:\Dang hoc\Web\1pro\vn"; .\mvnw.cmd test "-Dtest=SupportApiAndWebMvcTests,SecurityAndAuthTests"; Pop-Location`
Expected: PASS (all API, RBAC, and Guest zero-session tests green).

- [x] **Step 5: Commit**

```powershell
git -C "d:\Dang hoc\Web\1pro\vn" add src/main/java/iostar/vn/support/SupportCustomerApiController.java src/main/java/iostar/vn/support/SupportAdminApiController.java src/main/java/iostar/vn/web/AdminSupportController.java src/main/java/iostar/vn/config/GlobalModelAdvice.java src/main/resources/templates/admin/support.html src/test/java/iostar/vn/support/SupportApiAndWebMvcTests.java
git -C "d:\Dang hoc\Web\1pro\vn" commit -m "feat(support): add customer and admin support REST APIs, /admin/ho-tro route, and unread count advice"
```

---

### Task 6: Storefront Widget, 3 Contextual Entry Points & Admin 3-Column Inbox UI (Vendored STOMP + Native CSS)

**Files:**
- Create: `src/main/resources/static/js/vendor/stomp.umd.min.js`
- Create: `src/main/resources/static/js/support-widget.js`
- Create: `src/main/resources/static/js/admin-support.js`
- Modify: `src/main/resources/templates/admin/support.html`
- Modify: `src/main/resources/templates/layout/storefront.html:10,154-157`
- Modify: `src/main/resources/templates/storefront/order-detail.html:23-36`
- Modify: `src/main/resources/templates/storefront/product-detail.html:74-85`
- Modify: `src/main/resources/templates/storefront/trace-passport.html:96-114`
- Modify: `src/main/resources/static/css/storefront.css` (append)
- Modify: `src/main/resources/templates/layout/admin.html:119-129`
- Modify: `src/main/resources/static/css/admin.css` (append)
- Modify: `src/test/java/iostar/vn/support/SupportApiAndWebMvcTests.java`

**Interfaces:**
- Consumes: Task 5 REST APIs, Task 4 STOMP `/ws/support` endpoints, existing `storefront.css` / `admin.css` tokens.
- Produces:
  - Vendored `@stomp/stompjs` v7 UMD served at `/js/vendor/stomp.umd.min.js`.
  - Storefront floating chat FAB (`#support-chat-fab`), unread badge (`#support-chat-badge`), and dialog/panel (`#support-chat-panel`) + contextual triggers (`[data-support-trigger]` with `data-support-context="ORDER|PRODUCT|BATCH"`).
  - Admin 3-column `/admin/ho-tro` inbox (`#admin-support-app`) + sidebar nav link `/admin/ho-tro` with `#admin-sidebar-support-badge`.

- [x] **Step 1: Add failing UI markup & asset tests to `src/test/java/iostar/vn/support/SupportApiAndWebMvcTests.java`**

Add assertions verifying:
- `vendoredStompAndSupportScriptsServedNonEmpty`: `GET /js/vendor/stomp.umd.min.js`, `GET /js/support-widget.js`, `GET /js/admin-support.js` all return `200` and non-empty body (and `stomp.umd.min.js` contains `StompJs`).
- `guestStorefrontPagesHaveNoSessionNoStompScriptAndRenderLoginPrompt`: anonymous `GET /`, `/san-pham/{slug}`, `/truy-xuat/{qrToken}` keep `request.getSession(false) == null`, contain `id="support-chat-fab"`, contain `07:00–21:00`, do NOT include `/js/vendor/stomp.umd.min.js`, and render contextual buttons (`data-support-context="PRODUCT"` on PDP, `data-support-context="BATCH"` on trace passport).
- `authenticatedCustomerOrderDetailRendersOrderContextTriggerAndStompScript`: `ROLE_USER` `GET /tai-khoan/don-hang/{orderCode}` contains `data-support-context="ORDER"`, `data-order-code="{orderCode}"`, and `/js/vendor/stomp.umd.min.js`.
- `adminSupportPageAndSidebarRenderWithoutForbiddenDeadLinks`: `ROLE_ADMIN` `GET /admin/ho-tro` returns `200`, contains `id="admin-support-app"`, `/js/vendor/stomp.umd.min.js`, `/js/admin-support.js`, sidebar link `href="/admin/ho-tro"`, and does NOT contain `/admin/khieu-nai`.

- [x] **Step 2: Run test to verify it fails**

Run: `Push-Location "d:\Dang hoc\Web\1pro\vn"; .\mvnw.cmd test "-Dtest=SupportApiAndWebMvcTests"; Pop-Location`
Expected: FAIL (missing vendored `stomp.umd.min.js`, widget markup, contextual triggers, sidebar link).

- [x] **Step 3: Vendor `stomp.umd.min.js` and implement Storefront & Admin UI templates, JS, and CSS**

- Download official `@stomp/stompjs@7.0.0` UMD minified bundle (`https://cdn.jsdelivr.net/npm/@stomp/stompjs@7.0.0/bundles/stomp.umd.min.js`) into `src/main/resources/static/js/vendor/stomp.umd.min.js` (verify file is non-empty and exposes `window.StompJs.Client`).
- Update `layout/storefront.html`:
  - Add `data-is-admin=${isAdmin}` on `<body>`.
  - Render `#support-chat-fab`, `#support-chat-badge`, and `#support-chat-panel` (Guest view with `07:00–21:00` + login button; Admin view with link to `/admin/ho-tro`; Customer view with list/chat panes, status dot, attachment input `accept="image/jpeg,image/png,image/webp"`, preview, composer).
  - Include `<script th:if="${isAuthenticated and !isAdmin}" th:src="@{/js/vendor/stomp.umd.min.js}" defer></script>` and `<script th:src="@{/js/support-widget.js}" defer></script>`.
- Add contextual buttons on `order-detail.html` (`ORDER`), `product-detail.html` (`PRODUCT`), and `trace-passport.html` (`BATCH`).
- Implement `static/js/support-widget.js`:
  - When `document.body.dataset.authenticated !== 'true'`: ONLY wire button clicks to show Guest login panel with `/dang-nhap?next=<encodedPath + openSupport=1>` — ZERO `/api/csrf`, ZERO `/api/support`, ZERO WebSocket calls!
  - When `ROLE_USER`: lazy-fetch `/api/csrf` & `/api/support/bootstrap`, open native WebSocket `ws(s)://<host>/ws/support` with `StompJs.Client({ brokerURL, connectHeaders: { [csrf.headerName]: csrf.token }, reconnectDelay: 3000 })`, subscribe to `/user/queue/support`, `/user/queue/support/errors`, `/topic/support/presence`, handle `?openSupport=1` auto-open (cleaning URL via `history.replaceState`), upload attachments via `POST /api/support/conversations/{id}/attachments`, send via `/app/support/send` with UUID `clientMessageId`, emit `/app/support/read` when viewing, and on every reconnect call `GET .../messages?afterId=<maxId>` merging by `Map<id, msg>` (deduplicated, sorted ASC). Always escape user text with `escapeHtml` (XSS-safe).
- Update `layout/admin.html`: add `/admin/ho-tro` (*"Hỗ trợ khách hàng"*) inside group *"Bán hàng & Vận hành"* with badge `#admin-sidebar-support-badge` bound to `adminSupportUnreadCount` (hidden when `0`).
- Build `templates/admin/support.html` + `static/js/admin-support.js`:
  - 3-column layout (inbox filters + search + list | live conversation + status/category selectors + canned reply chips + image upload + composer | right-hand Order 3-axis + FEFO table / Batch / Product context panel with `target="_blank" rel="noopener"` links).
  - Load `stomp.umd.min.js` and `admin-support.js` ONLY inside `templates/admin/support.html` (NOT globally in `layout/admin.html`!).
  - Subscribe `/topic/admin/support` and `/user/queue/support/errors` (does not subscribe `/topic/support/presence`); synchronize `READ_SYNC`, `CONVERSATION_CREATED`, `MESSAGE_CREATED`, `CONVERSATION_UPDATED` across multiple admins live; run `afterId` catch-up on reconnect; support `?conversationId=` deep-link and render `orderContext.items` + `lastAdminResponderName`.
  - Post-review updates implemented: STOMP 1.2 `StompCommand.STOMP` guard (`SupportStompChannelInterceptor`), `configureMessageConverters` returning `true` (`SupportWebSocketConfig`), `markRead` clamping to `conversation.lastMessageId` (with offline `SYSTEM_NOTICE` advancing `lastMessageId`), deferred admin presence activation after `CONNECT`/`STOMP` validation, `STOMP_IDOR_DENIED` push to `/user/queue/support/errors`, `supportContext` query param + background `ensureInitialized()` in `support-widget.js`.
- Append responsive, accessible CSS (using existing CSS variables, zero external CDN) to `storefront.css` and `admin.css`.

- [x] **Step 4: Run UI & regression web tests to verify pass**

Run: `Push-Location "d:\Dang hoc\Web\1pro\vn"; .\mvnw.cmd test "-Dtest=SupportApiAndWebMvcTests,StorefrontWebMvcTests,AdminPortalWebMvcTests,SecurityAndAuthTests"; Pop-Location`
Expected: PASS (all 4 test suites green).

- [x] **Step 5: Commit**

```powershell
git -C "d:\Dang hoc\Web\1pro\vn" add src/main/resources/static/js/vendor/stomp.umd.min.js src/main/resources/static/js/support-widget.js src/main/resources/static/js/admin-support.js src/main/resources/templates/admin/support.html src/main/resources/templates/layout/storefront.html src/main/resources/templates/storefront/order-detail.html src/main/resources/templates/storefront/product-detail.html src/main/resources/templates/storefront/trace-passport.html src/main/resources/static/css/storefront.css src/main/resources/templates/layout/admin.html src/main/resources/static/css/admin.css src/test/java/iostar/vn/support/SupportApiAndWebMvcTests.java
git -C "d:\Dang hoc\Web\1pro\vn" commit -m "feat(support): add Storefront contextual chat widget and Admin 3-column support inbox UI"
```

---

### Task 7: End-to-End Live WebSocket/STOMP Integration Tests (CUJ 1–5) & Full Regression Suite

**Files:**
- Create: `src/test/java/iostar/vn/support/SupportWebSocketIntegrationTests.java`

**Interfaces:**
- Consumes: Full running Spring Boot application on `@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)` with real Tomcat WebSocket upgrade, `RestClient` HTTP login + `/api/csrf`, and `WebSocketStompClient(new StandardWebSocketClient())` configured with `JacksonJsonMessageConverter`.

- [x] **Step 1: Write end-to-end live WebSocket/STOMP tests in `src/test/java/iostar/vn/support/SupportWebSocketIntegrationTests.java`**

Cover all real-time CUJs over actual network sockets:
- `cuj1AndCuj2CustomerOrderChatWithImageAndMultiAdminReadSync`:
  - Customer logs in (`POST /dang-nhap`), fetches `/api/csrf`, opens `ORDER` conversation via `POST /api/support/conversations`, uploads valid PNG via `POST /api/support/conversations/{id}/attachments`.
  - Admin 1 and Admin 2 both log in, fetch `/api/csrf`, connect over `ws://localhost:{port}/ws/support`, subscribe `/topic/admin/support`.
  - Customer connects over `ws://localhost:{port}/ws/support` with CSRF header, subscribes `/user/queue/support` and `/topic/support/presence`, sends message + `attachmentUrl` to `/app/support/send`.
  - Assert both Admin 1 and Admin 2 receive `MESSAGE_CREATED` with `adminUnreadCount == 1`; Admin 1 sends `/app/support/read` -> assert Admin 2 receives `READ_SYNC` with `adminUnreadCount == 0`; Admin 1 replies -> assert Customer receives `MESSAGE_CREATED` with `lastAdminResponderName` and `customerUnreadCount == 1`.
- `cuj4LiveStompRejectsUnauthorizedSubscribeIdorSendAndDisconnectsLockedCustomer`:
  - Unauthenticated WS upgrade to `/ws/support` fails handshake.
  - Customer A connects without CSRF header -> STOMP connection rejected.
  - Customer A connects with valid CSRF, sends `SUBSCRIBE /topic/admin/support` -> receives STOMP `ERROR` / disconnect and `AuditLog` contains `STOMP_SUBSCRIBE_DENIED` (`WARNING`).
  - Customer A connects again and sends `/app/support/send` with Customer B's `conversationId` -> blocked, Customer B's conversation untouched, `AuditLog` contains `STOMP_IDOR_DENIED` (`WARNING`).
  - Admin locks Customer A (`authService.setUserLocked(customerA.getId(), true, ...)`): Customer A's open `StompSession` disconnects automatically (`!session.isConnected()` within 3 seconds).
- `cuj5OfflineAdminSystemNoticeAndReconnectAfterIdCatchUp`:
  - With zero admins connected (`adminOnline == false`), Customer sends message via STOMP -> receives both own message and 1 `SYSTEM_NOTICE` containing `07:00–21:00` (and `/topic/support/presence` never leaks emails).
  - Customer disconnects, Admin connects & sends 2 replies, Customer reconnects and calls `GET /api/support/conversations/{id}/messages?afterId={lastId}` -> receives both missed replies in ascending `id` order with zero duplicates.

- [x] **Step 2: Run `SupportWebSocketIntegrationTests` to verify all live STOMP flows pass**

Run: `Push-Location "d:\Dang hoc\Web\1pro\vn"; .\mvnw.cmd test "-Dtest=SupportWebSocketIntegrationTests"; Pop-Location`
Expected: PASS (all 3 live WebSocket integration tests green; if any framing/header/converter issue surfaces on Spring Boot 4, fix cleanly and re-run).

- [x] **Step 3: Run the ENTIRE AgriTrace test suite for full regression verification**

Run: `Push-Location "d:\Dang hoc\Web\1pro\vn"; .\mvnw.cmd test; Pop-Location`
Expected: `BUILD SUCCESS`, 0 failures, 0 errors across all existing and new tests (`SecurityAndAuthTests`, `AdminPortalWebMvcTests`, `StorefrontWebMvcTests`, `EndToEndMvpAcceptanceTests`, `PlatformBootstrapTests`, plus all 5 new test classes).

- [x] **Step 4: Commit**

```powershell
git -C "d:\Dang hoc\Web\1pro\vn" add src/test/java/iostar/vn/support/SupportWebSocketIntegrationTests.java
git -C "d:\Dang hoc\Web\1pro\vn" commit -m "test(support): add end-to-end live WebSocket/STOMP CUJ integration tests"
```
