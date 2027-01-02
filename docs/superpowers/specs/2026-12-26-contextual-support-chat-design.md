# Thiết kế Phân hệ Chat Chăm sóc Khách hàng Gắn Ngữ cảnh (WebSocket/STOMP) — AgriTrace

- **Author:** hoang nguyen
- **Date:** 2026-12-26
- **Status:** Implemented
- **Module / Package:** `iostar.vn.support`
- **Quy mô công việc:** Project (phân hệ dọc hoàn chỉnh: CSDL, bảo mật WebSocket/STOMP, REST API, Storefront Widget + 3 điểm khởi tạo gắn ngữ cảnh + login `next`, Admin Inbox `/admin/ho-tro`, kiểm thử tự động & hồi quy)

---

## 1. Mục tiêu & Lý do (Intent & Why)

Bổ sung phân hệ **Chat Chăm sóc Khách hàng (CSKH) thời gian thực gắn ngữ cảnh** sử dụng WebSocket (STOMP) tích hợp trực tiếp vào ứng dụng Modular Monolith AgriTrace (`1pro/vn`) nhằm giải quyết 3 điểm nghẽn hiện tại:

1. **Thiếu kênh tương tác trực tiếp trong ứng dụng cho hàng tươi sống & giao dịch gấp:** Footer Storefront hiện chỉ hiển thị số điện thoại và email tĩnh (`layout/storefront.html`). Khi khách gặp vướng mắc vùng giao nhanh `FRESH` (`D4`), đơn VNPay chờ đối soát (`PENDING`), hoặc phát hiện sản phẩm dập hỏng / nghi ngờ hạn sử dụng sau khi quét QR, khách phải thoát khỏi ứng dụng để liên hệ ngoài hệ thống.
2. **Đứt gãy dữ liệu giữa CSKH và nghiệp vụ Đơn hàng / Lô FEFO:** Đội vận hành (`ROLE_ADMIN`) phải hỏi thủ công mã đơn, tên sản phẩm, mã lô trên bao bì rồi tự chuyển qua lại giữa `/admin/don-hang` và `/admin/lo-hang` để đối chiếu.
3. **Không thể tái sử dụng trực tiếp mã nguồn tham chiếu `bt10/websocket-chat`:** Dự án mẫu tồn tại nhiều lỗ hổng chặn triển khai: thiếu phân quyền STOMP `SUBSCRIBE`/`SEND` (khách đọc trộm preview hội thoại người khác), công khai danh sách username online qua `/topic/presence` (lộ email khách trong AgriTrace), hardcode duy nhất tài khoản `"agent"`, tắt CSRF cho `/ws/**`, bỏ lọt `SessionVersionFilter` khi khóa tài khoản, mất tin khi reconnect, không hỗ trợ ảnh đính kèm và phụ thuộc Bootstrap/CDN.

---

## 2. Goals, Non-Goals & Anti-Goals

### Goals
- **G1 — Chat 1-1 thời gian thực gắn ngữ cảnh Đơn hàng, Sản phẩm và Lô QR:** Khách hàng (`ROLE_USER`) nhắn tin 2 chiều với đội quản trị (`ROLE_ADMIN`); khi mở từ Chi tiết đơn hàng (`/tai-khoan/don-hang/{orderCode}`), Chi tiết sản phẩm (`/san-pham/{slug}`) hoặc Hộ chiếu QR (`/truy-xuat/{qrToken}`), hội thoại tự động gắn mã tham chiếu (`orderId`, `productId`, `batchId`) mà không cần khách nhập lại.
- **G2 — Gửi ảnh minh chứng trực tiếp trong luồng chat:** Tải lên ảnh hiện trạng hàng hóa / bao bì / tem QR (`jpg`, `jpeg`, `png`, `webp`; tối đa `5MB`/ảnh) sử dụng trực tiếp `StorageGateway.upload(file, "support")`.
- **G3 — Hộp thư đa quản trị viên kèm ngữ cảnh vận hành:** Mọi tài khoản `ROLE_ADMIN` dùng chung hộp thư `/admin/ho-tro`, quản lý hội thoại theo vòng đời `OPEN` / `WAITING_CUSTOMER` / `RESOLVED`, gắn nhãn phân loại sự cố (`issueCategory`), có bộ đếm chưa đọc chính xác 2 phía, mẫu trả lời nhanh (canned replies) và panel tóm tắt Đơn hàng (3 trục trạng thái) + Lô FEFO song song cạnh khung chat.
- **G4 — Tuân thủ đầy đủ bảo mật và kiến trúc AgriTrace:**
  - Phân quyền default-deny ở tầng STOMP (`CONNECT`, `SUBSCRIBE`, `SEND`) theo vai trò và quyền sở hữu hội thoại.
  - Không công khai danh sách email/username online; chỉ broadcast cờ tổng hợp `adminOnline`.
  - Kiểm tra `locked` và `session_version` từ CSDL trên các frame STOMP đến và chủ động ngắt kết nối WebSocket khi tài khoản bị khóa/thu hồi phiên.
  - Giữ nguyên CSRF (không miễn trừ `/ws/**`).
  - **Không tạo `HttpSession` cho khách vãng lai (Guest)** trên các trang Storefront công khai (`GET /`, `/san-pham/**`, `/truy-xuat/**`).
  - Dùng `Clock` bean UTC+7, ghi `AuditLog` cho các sự kiện từ chối truy cập/thao tác nhạy cảm, CSS/JS tự chủ không dùng CDN.
- **G5 — Ổn định đồng thời, chống mất tin & minh bạch ngoại tuyến:** Chống tạo trùng ca đang mở và chống lệch bộ đếm chưa đọc khi đồng thời; phân trang lịch sử tin nhắn; tự đồng bộ tin bị lỡ sau reconnect theo `afterId` + loại trùng theo `id`; hiển thị rõ trạng thái ngoại tuyến cùng khung giờ hỗ trợ `07:00–21:00` khi không có Admin trực.

### Non-Goals
- Không tích hợp AI Chatbot / LLM (Phase 2).
- Không mở chat ẩn danh cho khách chưa đăng nhập (Guest).
- Không triển khai đa máy chủ / external STOMP broker (dùng `SimpleBroker` trong bộ nhớ).
- Không tự động hủy đơn, hoàn tiền VNPay hay đổi lô FEFO từ trong khung chat (Admin bấm link mở tab mới sang `/admin/don-hang/{id}` hoặc `/admin/doi-soat`).
- Không gọi thoại/video (WebRTC), không gửi tệp phi hình ảnh (PDF/ZIP/DOC), không chat nhóm khách–khách.
- Không gửi email nhắc khi Admin ngoại tuyến *(chốt Q4-A)*.
- Không tạo bảng/module phiếu khiếu nại `FR-083` riêng hay tuyến `/admin/khieu-nai` *(chốt Q4-A)*.

### Anti-Goals (Thất bại dù tính năng chạy được)
- Guest truy cập `/`, `/san-pham/**`, `/truy-xuat/**` làm phát sinh `HttpSession` (phá `SecurityAndAuthTests`).
- Khách A đọc trộm tin nhắn/preview hội thoại của Khách B, subscribe được kênh quản trị `/topic/admin/**`, gửi tin/gắn ảnh của hội thoại khác, hoặc nhìn thấy email người dùng khác qua presence. *(Lưu ý: theo quyết định Q2-B, URL ảnh lưu qua `StorageGateway` ở `/uploads/support/<uuid>.<ext>` hoặc Cloudinary là URL không đoán được nhưng không kiểm soát cookie phiên khi tải tĩnh — đây là đánh đổi đã chấp nhận có chủ đích.)*
- Tài khoản bị khóa (`locked = true`) hoặc bị tăng `session_version` vẫn tiếp tục gửi hoặc nhận tin trên WebSocket đã mở trước đó.
- Tắt CSRF cho `/ws/**`, hoặc tải thư viện JS/CSS từ CDN ngoài (Bootstrap, Tailwind, STOMP CDN).
- Phá kiểm thử `AdminPortalWebMvcTests` (gắn link `/admin/khieu-nai` hoặc link chết) hoặc `StorefrontWebMvcTests`.

---

## 3. Ràng buộc nền tảng AgriTrace

- **Stack:** Spring Boot `4.2.2-SNAPSHOT`, Java 17, Spring Security 7, JPA/Hibernate 7 (`spring.jpa.hibernate.ddl-auto=update` trên MySQL 8, `create-drop` trên H2 `MODE=MySQL`), Jackson 3 (`tools.jackson.*`), Thymeleaf Native Fragments.
- **Lazy loading:** `spring.jpa.open-in-view=false` — toàn bộ entity graph (`Order`, `OrderItem`, `OrderBatchAllocation`, `ProductBatch`, `User`) phải được tải và ánh xạ DTO trong `@Transactional(readOnly = true)` trước khi trả ra controller/STOMP.
- **Thời gian:** Mọi timestamp dùng `LocalDateTime.now(clock)` với `Clock` bean UTC+7 (`TimeConfig`), tuyệt đối không gọi `LocalDateTime.now()` không tham số.
- **API & Lỗi:** Toàn bộ REST API dùng vỏ `ApiResponse<T>`, xử lý lỗi chuẩn qua `BusinessException` + `GlobalExceptionHandler`.
- **Giao diện & Tài nguyên tĩnh:** CSS tự chủ bám biến màu/font của `storefront.css` và `admin.css`; JS thuần không framework; thư viện STOMP đóng gói cục bộ tại `src/main/resources/static/js/vendor/stomp.umd.min.js`.

---

## 4. Phương án kiến trúc đã cân nhắc (Approaches)

| Phương án | Mô tả tóm tắt | Đánh đổi | Trạng thái |
|---|---|---|---|
| **Phương án 1 — Hybrid: STOMP 2 chiều + REST** | REST đảm nhiệm mở/lấy ca gắn ngữ cảnh, phân trang danh sách & lịch sử, đồng bộ reconnect (`afterId`), upload ảnh (`StorageGateway`), panel ngữ cảnh FEFO, đổi trạng thái/nhãn sự cố, mẫu trả lời nhanh. STOMP (`/ws/support`) đảm nhiệm gửi tin (`/app/support/send`), đánh dấu đã đọc (`/app/support/read`) và đẩy realtime tới khách (`/user/queue/support`), Admin (`/topic/admin/support`), presence (`/topic/support/presence`). | Có 2 điểm vào (REST + STOMP) cùng gọi `SupportChatService`, cần kênh `/user/queue/support/errors`. Đổi lại tận dụng trọn vẹn chuẩn REST/multipart/exception của AgriTrace cho nghiệp vụ quản trị, đồng thời giữ đúng luồng STOMP 2 chiều và kiểm soát trực tiếp `CONNECT`/`SUBSCRIBE`/`SEND` khớp CUJ 4. | **Đã chọn** |
| **Phương án 2 — REST cho toàn bộ lệnh ghi + STOMP push 1 chiều** | Toàn bộ gửi tin, đánh dấu đã đọc, mở ca, upload, đổi trạng thái đi qua HTTP REST; STOMP chỉ nhận `CONNECT`/`SUBSCRIBE` để đẩy sự kiện 1 chiều xuống client. | Mọi lệnh ghi tự đi qua `SessionVersionFilter`/`CsrfFilter`/`ApiResponse` đơn giản hơn, nhưng mỗi tin nhắn phát sinh 1 HTTP `POST` riêng và không có luồng kiểm soát frame STOMP `SEND` 2 chiều như CUJ 4. | Không chọn |
| **Phương án 3 — Full STOMP-first** | Đưa cả tạo hội thoại, đổi trạng thái, phân loại sự cố vào STOMP `@MessageMapping`. | Phức tạp hóa validation, idempotency, mã lỗi HTTP cho tác vụ hành chính và khó kiểm thử `MockMvc`. | Loại sớm |

---

## 5. Quyết định thiết kế chi tiết

### 5.1 Mô hình hội thoại nhiều ca & máy trạng thái *(Tác giả chốt Q1-A)*
- Mỗi khách hàng có nhiều hội thoại (`support_conversations`), mỗi hội thoại gắn cứng **1 ngữ cảnh** (`SupportContextType`: `GENERAL`, `ORDER`, `PRODUCT`, `BATCH`).
- **Chống tạo trùng ca đang mở:** Cột `active_context_key` (`VARCHAR(64)`, nullable) kết hợp unique constraint `uk_support_conv_customer_active_ctx (customer_id, active_context_key)`:
  - Khi hội thoại đang `OPEN` hoặc `WAITING_CUSTOMER`: `active_context_key` nhận giá trị `"GENERAL"`, `"ORDER:{orderId}"`, `"PRODUCT:{productId}"` hoặc `"BATCH:{batchId}"`.
  - Khi hội thoại chuyển sang `RESOLVED`: đặt `active_context_key = NULL` (cả MySQL 8 và H2 `MODE=MySQL` đều cho phép nhiều `NULL` trong unique composite index).
- **Mở/tìm hội thoại (`POST /api/support/conversations`):**
  - `ORDER`: tra cứu theo `orderId` hoặc `orderCode`; bắt buộc `order.user.id == currentUser.id`. Nếu không thuộc chủ -> trả `403 FORBIDDEN` và ghi `AuditLog` (`module="SUPPORT"`, `action="ORDER_CONTEXT_IDOR_DENIED"`, `severity=WARNING`).
  - `PRODUCT`: tra cứu theo `productId`, phải tồn tại và có `status == ACTIVE` (nếu không -> `404`).
  - `BATCH`: tra cứu theo `batchId` hoặc `qrToken`, chỉ cần tồn tại (cho phép ngay cả khi lô `EXPIRED`/`RECALLED` hoặc sản phẩm `INACTIVE` để khách quét QR vẫn báo sự cố được).
  - `GENERAL`: không cần khóa tham chiếu.
  - Nếu đã có hội thoại khớp `(customer_id, active_context_key)` -> trả lại hội thoại đó (idempotent). Nếu chưa -> tạo mới trạng thái `OPEN`. Khi 2 request đồng thời gây `DataIntegrityViolationException` -> tra cứu lại trong giao dịch mới và trả về bản ghi vừa tạo. *(HTTP response trả trực tiếp `ConversationSummaryDto`, không bọc trường `reused`.)*
- **Máy trạng thái hội thoại** *(được củng cố theo CUJ 2; các chi tiết biên là đề xuất đã tự chốt)*:
  - Tạo mới -> `OPEN`.
  - Admin gửi tin nhắn -> **giữ nguyên trạng thái hiện tại** (Admin chủ động đổi sang `WAITING_CUSTOMER` hoặc `RESOLVED` qua nút điều khiển, khớp CUJ 2).
  - Admin được chuyển tự do: `OPEN <-> WAITING_CUSTOMER`, `OPEN -> RESOLVED`, `WAITING_CUSTOMER -> RESOLVED`.
  - Khách gửi tin khi hội thoại đang `WAITING_CUSTOMER` -> tự động chuyển về `OPEN`.
  - Hội thoại đã `RESOLVED`: không cho gửi thêm tin nhắn (`CONVERSATION_RESOLVED`). Khách mở hỗ trợ lại từ widget hoặc Đơn/Sản phẩm/QR sẽ tạo ca mới.
  - Admin mở lại (`RESOLVED -> OPEN`): chỉ cho phép nếu khách **chưa có** ca đang mở khác cùng `active_context_key`; nếu đã có -> trả `409 CONFLICT` (nêu rõ mã hội thoại đang mở). Chuyển thẳng `RESOLVED -> WAITING_CUSTOMER` bị từ chối với `400 INVALID_STATUS_TRANSITION`.

### 5.2 Đính kèm ảnh minh chứng *(Tác giả chốt Q2-B; gắn sở hữu metadata là đề xuất đã tự chốt)*
- **Endpoint tách biệt rõ phân quyền** (multipart/form-data, field `file`, `<= 5MB`, yêu cầu đăng nhập + CSRF HTTP chuẩn):
  - Khách hàng (`ROLE_USER`, kiểm tra chủ sở hữu): `POST /api/support/conversations/{id}/attachments` (các endpoint `/api/support/**` cố ý truyền cứng `Role.ROLE_USER` để chặn Admin thao tác nhầm qua đường dẫn của khách).
  - Quản trị viên (`ROLE_ADMIN`, `@PreAuthorize("hasRole('ADMIN')")`): `POST /api/admin/support/conversations/{id}/attachments`.
  - Cả hai đều kiểm tra hội thoại chưa `RESOLVED`.
  - Gọi trực tiếp `storageGateway.upload(file, "support")` (tái sử dụng kiểm tra `<= 5MB`, đuôi `jpg/jpeg/png/webp`, magic bytes, chống path traversal cho cả 2 chế độ `local` và `cloudinary`).
  - **[Đề xuất đã tự chốt — Chống gắn chéo ảnh giữa các hội thoại]:** Lưu một bản ghi metadata nhẹ vào bảng `support_attachments (conversation_id, uploader_user_id, attachment_url, original_filename, size_bytes, created_at)` ngay sau khi `StorageGateway.upload(...)` thành công. Khi client gửi frame STOMP `/app/support/send` có `attachmentUrl`, server xác minh `attachmentUrl` tồn tại trong `support_attachments` thuộc đúng `conversationId` đó (và thuộc `uploader_user_id == sender.id`), đồng thời chỉ chấp nhận URL khớp mẫu hợp lệ của `StorageGateway` (không chấp nhận URL ngoài, `..`, `javascript:`, `data:`). Ảnh vẫn phục vụ trực tiếp qua URL của `StorageGateway` theo đúng đánh đổi đã chốt ở Q2-B.
- Mỗi tin nhắn hợp lệ phải có ít nhất `content` (sau `trim()`, `1..2000` ký tự) hoặc `attachmentUrl` hợp lệ (hoặc cả hai -> `messageType = TEXT_IMAGE`).

### 5.3 WebSocket thuần, Presence phía Admin & Xử lý ngoại tuyến *(Tác giả chốt Q3-A, Q4-A, Admin WS Phương án A)*
- **Giao thức WebSocket/STOMP:**
  - Endpoint WebSocket thuần: `/ws/support` (không `.withSockJS()`).
  - Thư viện client: đóng gói cục bộ `src/main/resources/static/js/vendor/stomp.umd.min.js` (`@stomp/stompjs` v7 UMD), không CDN.
  - Allowed origin patterns: origin của `agritrace.base-url` (bổ sung `http://localhost:*`, `http://127.0.0.1:*` cho phát triển cục bộ), không mở `*` vô điều kiện.
  - Broker: `enableSimpleBroker("/topic", "/queue")` kèm heartbeat `10000, 10000` qua `ThreadPoolTaskScheduler`; `setApplicationDestinationPrefixes("/app")`; `setUserDestinationPrefix("/user")`.
- **Phạm vi kết nối WebSocket phía Admin *(Tác giả chốt Phương án A)*:**
  - Chỉ mở kết nối WebSocket Admin trên trang `/admin/ho-tro` (`admin-support.js` tải `stomp.umd.min.js` riêng cho trang này).
  - `adminOnline = true` nghĩa là đang có ít nhất 1 phiên WebSocket hợp lệ của tài khoản `ROLE_ADMIN` đang mở `/admin/ho-tro`.
  - Mọi đường dẫn từ panel ngữ cảnh sang `/admin/don-hang/{id}` và `/admin/lo-hang?...` dùng `target="_blank" rel="noopener"` để Admin đối chiếu đơn/lô mà không ngắt phiên trực hộp thư.
  - **[Đề xuất đã tự chốt — Badge sidebar ở 10 trang Admin khác]:** `GlobalModelAdvice` cung cấp `adminSupportUnreadCount` chỉ khi `isAdmin() == true` và `activePath` bắt đầu bằng `/admin` (trả `0` và không truy vấn DB trên mọi trang Storefront/Guest).
- **Presence tổng hợp & Tin nhắn hệ thống ngoại tuyến *(Tác giả chốt Q4-A)*:**
  - `SupportPresenceService` chỉ đếm tập `sessionId` của `ROLE_ADMIN`. Khi cờ `adminOnline` đổi trạng thái (`false <-> true`), broadcast `{ "adminOnline": boolean, "supportHours": "07:00–21:00" }` lên `/topic/support/presence`. Tuyệt đối không đưa email, userId hay danh sách online vào payload.
  - Khi khách gửi tin lúc `adminOnline == false` và `conversation.offlineNoticeSent == false`: trong cùng luồng xử lý, server tự chèn thêm 1 `SupportMessage` (`senderRole = SYSTEM`, `messageType = SYSTEM_NOTICE`, `senderDisplayName = "Hệ thống AgriTrace"`) báo hiện chưa có nhân viên trực và khung giờ hỗ trợ `07:00–21:00`, đồng thời đặt `offlineNoticeSent = true` (reset về `false` ngay khi có bất kỳ Admin nào gửi tin nhắn phản hồi để tránh lặp thông báo khi khách gửi nhiều câu liên tiếp).
- **Nhãn phân loại sự cố (`SupportIssueCategory` trên `support_conversations`):**
  - Giá trị: `GENERAL` (*Tư vấn chung*), `ORDER_PAYMENT` (*Đơn hàng & Thanh toán VNPay*), `DELIVERY_FRESH` (*Giao hàng & Vùng FRESH*), `QUALITY_DAMAGE` (*Chất lượng / Hàng dập hỏng*), `TRACE_QR` (*Truy xuất QR & Hạn sử dụng*).
  - Mặc định khi mở ca mới theo ngữ cảnh (`ORDER -> ORDER_PAYMENT`, `BATCH -> TRACE_QR`, `PRODUCT`/`GENERAL -> GENERAL`); Admin phân loại lại được qua `PATCH /api/admin/support/conversations/{id}/category` (ghi `AuditLog` action `UPDATE_CATEGORY`). Không tạo bảng khiếu nại `FR-083` riêng.

### 5.4 Kiến trúc bảo mật, Thu hồi phiên & Bất biến Guest
- **HTTP (`SecurityConfig`):**
  - `/ws/support` và `/api/support/**` yêu cầu `.authenticated()` (giữ nguyên CSRF, không thêm vào `csrf.ignoringRequestMatchers`).
  - `/admin/ho-tro`, `/admin/ho-tro/**`, `/api/admin/support/**` nằm sẵn dưới `.requestMatchers("/admin/**", "/api/admin/**").hasRole("ADMIN")`.
- **Giữ đường dẫn quay lại an toàn khi đăng nhập (CUJ 3)** *(chi tiết bảo toàn khi lỗi & auto-open là đề xuất đã tự chốt)*:
  - Nút *"Đăng nhập để chat với AgriTrace"* (và nút hỗ trợ gắn ngữ cảnh khi Guest bấm) dẫn tới `/dang-nhap?next=<encodedPathAndQuery>`.
  - **[Đề xuất đã tự chốt]:**
    - `AuthController.loginPage(@RequestParam(required = false) String next, Model model)` chỉ giữ `next` khi vượt qua kiểm tra `SafeRedirectUtil.sanitize(next)`: bắt đầu bằng đúng một dấu `/` (không `//`), không chứa `\`, `\r`, `\n`, không trỏ về `/dang-nhap` hoặc `/dang-xuat`, độ dài `<= 500`. Giá trị hợp lệ được đặt vào `<input type="hidden" name="next">` trong `storefront/login.html`.
    - `SecurityConfig.loginFailureHandler` giữ lại `?next=...` khi redirect về `/dang-nhap?error&next=...` để khách không mất trang quay lại nếu gõ nhầm mật khẩu một lần.
    - `SecurityConfig.roleBasedSuccessHandler`: với `ROLE_USER`, nếu `next` hợp lệ và **không** bắt đầu bằng `/admin` -> redirect về `next`, ngược lại về `/`. Với `ROLE_ADMIN`, nếu `next` hợp lệ và bắt đầu bằng `/admin` -> redirect về `next`, ngược lại về `/admin/dashboard`.
    - Khi Guest bấm nút hỗ trợ gắn ngữ cảnh trên trang Sản phẩm (`/san-pham/{slug}`) hoặc Hộ chiếu QR (`/truy-xuat/{qrToken}`), `next` mang thêm query `?openSupport=1&supportContext=<TYPE>`; khi quay lại trang sau đăng nhập thành công, `support-widget.js` nhận thấy `openSupport=1` (và `supportContext`) sẽ tự mở widget với ngữ cảnh tương ứng của trang đó và xóa tham số khỏi URL bằng `history.replaceState`.
- **Bất biến Guest (`request.getSession(false) == null`):**
  - Template `layout/storefront.html` chỉ đọc `isAuthenticated` / `isAdmin` từ `GlobalModelAdvice` (không truy cập `HttpSession` hay `CsrfToken`).
  - `support-widget.js` kiểm tra `document.body.dataset.authenticated === 'true'`; khi `false` tuyệt đối không gọi `/api/csrf`, không gọi `/api/support/**`, không mở WebSocket.
  - `SupportHandshakeInterceptor` chỉ gọi `servletRequest.getSession(false)` để lấy thuộc tính `CsrfToken` đã có của phiên đã đăng nhập, không bao giờ gọi `getSession(true)`.
- **STOMP `SupportStompChannelInterceptor` (đăng ký ở `configureClientInboundChannel`):**
  - Mọi frame `CONNECT`, `STOMP` (STOMP 1.2), `SUBSCRIBE`, `SEND` đều đọc `CustomUserDetails` từ `StompHeaderAccessor.getUser()` (nếu thiếu -> ghi `STOMP_UNAUTHENTICATED` mức `WARNING` và chặn) và **truy vấn trực tiếp `UserRepository.findById(principal.getId())`** để kiểm tra: tồn tại, `!user.isLocked()`, và `user.getSessionVersion() == principal.getSessionVersion()`.
  - Nếu phiên bị thu hồi/khóa: ghi `AuditLog` (`module="SUPPORT_WS"`, `action="STOMP_SESSION_REVOKED"`, `severity=WARNING`), gọi `SupportWebSocketSessionRegistry.closeSessionsForUser(userId, CloseStatus.POLICY_VIOLATION)` và ném ngoại lệ chặn frame.
  - **`CONNECT` / `STOMP`:** Xác thực CSRF header từ `connectHeaders` khớp với `CsrfToken` của phiên (hỗ trợ cả token đã mask XOR của Spring Security 7 thông qua `XorCsrfTokenRequestAttributeHandler`). Thiếu hoặc sai -> từ chối kết nối + ghi `AuditLog` (`action="STOMP_CSRF_DENIED"`, `WARNING`). **Admin presence chỉ được kích hoạt (`activateAdminPresence`) sau khi frame `CONNECT`/`STOMP` hợp lệ qua hết các bước kiểm tra CSRF & DB.**
  - **`SUBSCRIBE` (default-deny):**
    - `ROLE_USER` chỉ được đăng ký: `/user/queue/support`, `/user/queue/support/errors`, `/topic/support/presence`.
    - `ROLE_ADMIN` chỉ được đăng ký: `/topic/admin/support`, `/user/queue/support`, `/user/queue/support/errors`, `/topic/support/presence`.
    - Mọi đích khác (đặc biệt `/topic/admin/**` từ `ROLE_USER`, `/user/<người-khác>/**`, wildcard không hợp lệ) -> từ chối + ghi `AuditLog` (`module="SUPPORT_WS"`, `action="STOMP_SUBSCRIBE_DENIED"`, `severity=WARNING`).
  - **`SEND` (default-deny):**
    - Chỉ chấp nhận đích `/app/support/send` và `/app/support/read`. Mọi đích khác -> từ chối + ghi `AuditLog` (`action="STOMP_SEND_DENIED"`, `WARNING`).
    - Quyền sở hữu `conversationId`: với `ROLE_USER`, bắt buộc `conversation.customer.id == principal.id`; nếu vi phạm -> ghi `AuditLog` (`module="SUPPORT_WS"`, `action="STOMP_IDOR_DENIED"`, `severity=WARNING`), đẩy lỗi `{ code: "FORBIDDEN", message: "...", conversationId }` về `/user/queue/support/errors`, và ném `AccessDeniedException`.
- **Chủ động ngắt WebSocket khi thu hồi phiên (Proactive Revocation):**
  - `AuthService` phát `UserSessionRevokedEvent(Long userId)` (qua `ApplicationEventPublisher`) trong `setUserLocked(..., true)`, `changeUserRole`, `changePassword`, `resetPassword` (chạy sau khi commit giao dịch qua `@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)` hoặc listener trực tiếp để bảo đảm DB đã cập nhật).
  - `SupportWebSocketSessionRegistry` (thu thập `WebSocketSession` qua `WebSocketHandlerDecoratorFactory`) đóng toàn bộ socket đang mở của `userId` bằng `CloseStatus.POLICY_VIOLATION` và cập nhật lại `adminOnline` nếu user là Admin.

### 5.5 Mô hình dữ liệu & Đồng thời (ERD, Data Dictionary & Concurrency)

```mermaid
erDiagram
    users ||--o{ support_conversations : "customer_id"
    users ||--o{ support_conversations : "last_admin_responder_id"
    users ||--o{ support_conversations : "resolved_by_admin_id"
    orders ||--o{ support_conversations : "order_id"
    products ||--o{ support_conversations : "product_id"
    product_batches ||--o{ support_conversations : "batch_id"
    support_conversations ||--o{ support_messages : "conversation_id"
    users ||--o{ support_messages : "sender_user_id"
    support_conversations ||--o{ support_attachments : "conversation_id"
    users ||--o{ support_attachments : "uploader_user_id"

    support_conversations {
        BIGINT id PK
        VARCHAR_32 conversation_code UK
        BIGINT customer_id FK
        VARCHAR_20 context_type
        BIGINT order_id FK
        BIGINT product_id FK
        BIGINT batch_id FK
        VARCHAR_64 active_context_key
        VARCHAR_30 issue_category
        VARCHAR_24 status
        BIGINT last_message_id
        VARCHAR_200 last_message_preview
        DATETIME last_message_at
        BIGINT last_admin_responder_id FK
        VARCHAR_120 last_admin_responder_name
        INT customer_unread_count
        INT admin_unread_count
        BIGINT customer_last_read_message_id
        BIGINT admin_last_read_message_id
        BOOLEAN offline_notice_sent
        DATETIME resolved_at
        BIGINT resolved_by_admin_id FK
        DATETIME created_at
        DATETIME updated_at
    }

    support_messages {
        BIGINT id PK
        BIGINT conversation_id FK
        BIGINT sender_user_id FK
        VARCHAR_20 sender_role
        VARCHAR_120 sender_display_name
        VARCHAR_20 message_type
        VARCHAR_2000 content
        VARCHAR_500 attachment_url
        VARCHAR_255 attachment_name
        VARCHAR_64 client_message_id
        DATETIME created_at
    }

    support_attachments {
        BIGINT id PK
        BIGINT conversation_id FK
        BIGINT uploader_user_id FK
        VARCHAR_500 attachment_url
        VARCHAR_255 original_filename
        BIGINT size_bytes
        DATETIME created_at
    }
```

#### Ràng buộc & Index chính
- **`support_conversations`:**
  - `uk_support_conv_code (conversation_code)`
  - `uk_support_conv_customer_active_ctx (customer_id, active_context_key)`
  - `idx_support_conv_status_last_msg (status, last_message_at)`
  - `idx_support_conv_customer_last_msg (customer_id, last_message_at)`
  - `idx_support_conv_category_last_msg (issue_category, last_message_at)`
- **`support_messages`:**
  - `idx_support_msg_conv_id (conversation_id, id)` — phục vụ phân trang keyset (`beforeId` / `afterId`) và đếm chưa đọc nhanh, không truy vấn toàn bảng.
  - `uk_support_msg_conv_client_id (conversation_id, client_message_id)` — chống lưu trùng tin nhắn khi client gửi lại lúc mạng chập chờn.
- **`support_attachments`:**
  - `idx_support_att_conv_url (conversation_id, attachment_url)` — xác minh quyền sử dụng `attachmentUrl` khi gửi tin.

#### Quy tắc đồng thời & tính nhất quán
- **Khóa dòng hội thoại khi gửi tin (`PESSIMISTIC_WRITE`):** Trong transaction gửi tin (`SupportChatService.sendMessage`), lấy `SupportConversation` bằng `findByIdForUpdate(conversationId)` trước khi kiểm tra trạng thái, chèn `SupportMessage` (và `SYSTEM_NOTICE` nếu ngoại tuyến), cập nhật `last_message_id` (lấy `systemNotice.getId()` nếu có tin hệ thống chèn cùng transaction để không tụt sau `markRead`), `last_message_preview`, `last_message_at`, `status` (`WAITING_CUSTOMER -> OPEN` khi khách nhắn), `last_admin_responder_*` và tăng `admin_unread_count` / `customer_unread_count`. Cách này loại bỏ hoàn toàn mất cập nhật (lost update) trên bộ đếm và preview khi 2 bên hoặc 2 Admin thao tác đồng thời.
- **Đánh dấu đã đọc tiến tịnh (`markRead`):** Khóa dòng hội thoại `findByIdForUpdate(conversationId)`, nâng `last_read_message_id = max(hiện tại, requestedLastReadId)` (không bao giờ lùi ngược), rồi tính lại chính xác `unread_count = countByConversationIdAndIdGreaterThanAndSenderRole(conversationId, newLastReadId, oppositeRole)`. Sau khi commit, đẩy sự kiện `READ_SYNC` (lên `/topic/admin/support` để các Admin khác đồng bộ về 0 ngay lập tức, và lên `/user/queue/support` để đồng bộ badge đa tab của khách).
- **Đồng bộ sau reconnect (CUJ 5):** STOMP client cấu hình `reconnectDelay: 3000`. Ngay trong callback `onConnect`, client gọi `GET .../messages?afterId=<lastKnownId>&limit=50` cho hội thoại đang mở và tải lại danh sách/badge, hợp nhất tin nhắn theo `Map<id, message>` sắp xếp tăng dần theo `id` (loại trùng hoàn toàn).

### 5.6 Hợp đồng REST API & STOMP

#### REST — Phía Khách hàng (`/api/support/**`, yêu cầu đăng nhập)
| Method & Path | Mục đích | Ghi chú chính |
|---|---|---|
| `GET /api/support/bootstrap` | Khởi tạo widget khi khách đã đăng nhập | Trả `{ adminOnline, supportHours, totalUnread, conversations (20 ca mới nhất) }` |
| `POST /api/support/conversations` | Mở hoặc tái sử dụng ca hỗ trợ gắn ngữ cảnh | Body `{ contextType, orderId?, orderCode?, productId?, batchId?, qrToken?, issueCategory? }`; kiểm tra chủ sở hữu đơn hàng |
| `GET /api/support/conversations?page=0&size=20` | Danh sách hội thoại phân trang của khách | Chỉ trả hội thoại thuộc `currentUser.id`, sắp theo `lastMessageAt DESC, id DESC` |
| `GET /api/support/conversations/{id}/messages?beforeId=&afterId=&limit=30` | Tải lịch sử phân trang & đồng bộ tin bị lỡ | Kiểm tra chủ sở hữu; `limit` kẹp trong `[1, 50]`; mặc định trả 30 tin gần nhất theo thứ tự `id ASC` kèm `hasMore` |
| `POST /api/support/conversations/{id}/attachments` | Upload ảnh minh chứng `<= 5MB` | Gọi `StorageGateway.upload(file, "support")` + lưu metadata `support_attachments` |

#### REST & MVC — Phía Quản trị (`/admin/ho-tro`, `/api/admin/support/**`, yêu cầu `ROLE_ADMIN`)
| Method & Path | Mục đích | Ghi chú chính |
|---|---|---|
| `GET /admin/ho-tro` | Trang hộp thư CSKH (Thymeleaf) | Hỗ trợ `?conversationId=...` để mở thẳng hội thoại |
| `GET /api/admin/support/conversations?status=&issueCategory=&q=&page=0&size=20` | Danh sách hộp thư phân trang + bộ lọc | Hỗ trợ lọc `status`, `issueCategory` *(giữ alias tương thích ngược `category`)*, tìm theo mã ca / tên khách / email khách / mã đơn / mã lô; trả kèm `totalUnread` |
| `GET /api/admin/support/conversations/{id}` | Chi tiết hội thoại + Panel ngữ cảnh vận hành | `ORDER`: 3 trạng thái, tổng tiền, danh sách item (`items`) & lô FEFO (`allocations`) kèm `BatchStatus` thực tế từ `BatchStatusResolver`, link `/admin/don-hang/{id}`. `BATCH`: mã lô, nông trại, HSD, trạng thái thực tế, link `/admin/lo-hang?tab=batches&batchId=...` và `/truy-xuat/{qrToken}`. `PRODUCT`: tên, nhóm `FRESH`/`STANDARD`, link `/san-pham/{slug}` |
| `GET /api/admin/support/conversations/{id}/messages?beforeId=&afterId=&limit=30` | Lịch sử & đồng bộ tin nhắn | Giống endpoint khách, cho phép mọi `ROLE_ADMIN` |
| `POST /api/admin/support/conversations/{id}/attachments` | Upload ảnh minh chứng phía Admin `<= 5MB` | Giống endpoint khách, khóa bởi `ROLE_ADMIN` |
| `PATCH /api/admin/support/conversations/{id}/status` | Chuyển trạng thái `OPEN` / `WAITING_CUSTOMER` / `RESOLVED` | Chặn `RESOLVED -> WAITING_CUSTOMER` (`400 INVALID_STATUS_TRANSITION`); ghi `AuditLog` (`INFO`), broadcast `CONVERSATION_UPDATED` lên `/topic/admin/support` và `/user/queue/support` của khách |
| `PATCH /api/admin/support/conversations/{id}/category` | Đổi nhãn phân loại sự cố (`issueCategory`) | Ghi `AuditLog` (`UPDATE_CATEGORY`), broadcast `CONVERSATION_UPDATED` lên `/topic/admin/support` |
| `GET /api/admin/support/canned-replies` | Danh sách mẫu trả lời nhanh | Bộ mẫu cố định tiếng Việt cho nghiệp vụ AgriTrace |

#### Kênh STOMP (`/ws/support`)
- **Client -> Server:**
  - `/app/support/send`: `{ conversationId, content?, attachmentUrl?, attachmentName?, clientMessageId? }`
  - `/app/support/read`: `{ conversationId, lastReadMessageId }`
- **Server -> Client:**
  - `/user/queue/support`: `{ eventType: "MESSAGE_CREATED" | "CONVERSATION_UPDATED" | "READ_SYNC", conversation, message?, systemNotice?, totalUnread }`
  - `/topic/admin/support`: `{ eventType: "CONVERSATION_CREATED" | "MESSAGE_CREATED" | "CONVERSATION_UPDATED" | "READ_SYNC", conversation, message?, systemNotice?, totalUnread }`
  - `/topic/support/presence`: `{ adminOnline: boolean, supportHours: "07:00–21:00" }`
  - `/user/queue/support/errors`: `{ code, message, conversationId? }`

### 5.7 Bề mặt giao diện (UI/UX)
- **Storefront (`layout/storefront.html` + `support-widget.js`):**
  - Nút chat nổi góc dưới phải (`#support-chat-fab`) kèm badge tổng tin chưa đọc (ẩn khi 0 hoặc Guest).
  - **Guest:** hiển thị khung chào kèm giờ trực `07:00–21:00` và nút *"Đăng nhập để bắt đầu trò chuyện"* trỏ `/dang-nhap?next=<currentUrl>`.
  - **`ROLE_ADMIN` đang xem Storefront** *(đề xuất đã tự chốt)*: hiển thị hộp nhắc chuyển sang `/admin/ho-tro` thay vì tự mở ca hỗ trợ như khách hàng.
  - **`ROLE_USER`:** Khởi tạo `/api/support/bootstrap` + kết nối STOMP ngay khi tải trang (giữ `panel.hidden = true`) để badge chưa đọc cập nhật realtime; gồm 2 màn hình gọn trong widget: (1) Danh sách ca hỗ trợ + nút *"Hỗ trợ mới"* (mở ca `GENERAL`, chưa thêm selector chọn `issueCategory`), (2) Khung chat chi tiết có thẻ ngữ cảnh ghim đầu khung, chấm trạng thái `Trực tuyến` / `Ngoại tuyến`, nút *"Tải tin nhắn cũ hơn"*, preview ảnh trước khi gửi, nhấn ảnh mở tab mới (`target="_blank"`).
  - **3 nút khởi tạo gắn ngữ cảnh:** *(nhãn CTA thực tế hiển thị trên Storefront, hỗ trợ `data-support-context`)*
    - `storefront/order-detail.html` (`data-support-context="ORDER"`, `data-order-id`, `data-order-code`).
    - `storefront/product-detail.html` (`data-support-context="PRODUCT"`, `data-product-id`).
    - `storefront/trace-passport.html` (`data-support-context="BATCH"`, `data-batch-id`, `data-batch-code`, `data-qr-token`).
- **Admin Portal (`layout/admin.html` + `admin/support.html` + `admin-support.js`):**
  - Thêm mục *"Hỗ trợ khách hàng"* (`/admin/ho-tro`) vào nhóm *"Bán hàng & Vận hành"* trên sidebar kèm badge tổng số tin chưa đọc. *(Ghi chú: layout dùng chung `layout/admin.html` vẫn nạp `chart.js@4.4.7` từ `cdn.jsdelivr.net` và Google Fonts từ CSS.)*
  - `admin-support.js` subscribe `/topic/admin/support` và `/user/queue/support/errors` (không subscribe `/topic/support/presence`).
  - Bố cục 3 cột trên desktop (thu gọn responsive trên màn nhỏ):
    1. Cột trái: lọc trạng thái (`Tất cả`, `OPEN`, `WAITING_CUSTOMER`, `RESOLVED`), lọc `issueCategory`, ô tìm kiếm (server tìm mã ca/tên/email/mã đơn/mã lô), danh sách hội thoại thời gian thực (preview, tên Admin phản hồi gần nhất `lastAdminResponderName`, badge chưa đọc, chip ngữ cảnh).
    2. Cột giữa: thanh tiêu đề hội thoại + bộ đổi trạng thái + bộ đổi `issueCategory`, luồng tin nhắn thời gian thực (cuộn lên tải cũ hơn, xem ảnh), dải chip mẫu trả lời nhanh, ô nhập + nút chọn ảnh.
    3. Cột phải: **Panel ngữ cảnh vận hành** hiển thị thông tin khách + tóm tắt Đơn hàng (3 badge trạng thái + danh sách sản phẩm `items` + bảng lô FEFO `allocations`) / Lô QR / Sản phẩm kèm link mở tab mới (`target="_blank"`) sang `/admin/don-hang/{id}` hoặc `/admin/lo-hang`.

---

## 6. Critical User Journeys (CUJs)

### CUJ 1: Khách mở chat có ngữ cảnh từ Đơn hàng hoặc Hộ chiếu QR và gửi ảnh minh chứng
- **Given:** Khách hàng (`ROLE_USER`) đã đăng nhập, đang xem chi tiết đơn hàng của chính mình tại `/tai-khoan/don-hang/{orderCode}` (hoặc hộ chiếu lô tại `/truy-xuat/{qrToken}`), trình duyệt chưa mở WebSocket.
- **When:** Khách bấm nút *"Cần hỗ trợ về đơn/lô này"*. Khung chat nổi mở ra, lấy CSRF token từ `/api/csrf`, mở kết nối STOMP và tạo/mở lại hội thoại gắn sẵn `orderCode` (hoặc `batchCode`). Khách nhập nội dung, chọn 1 ảnh JPG (`<= 5MB`) rồi gửi.
- **Then:** Backend xác minh quyền sở hữu đơn hàng (nếu `orderId` của người khác -> `403` + `AuditLog`), kiểm tra/lưu ảnh qua `StorageGateway` + metadata `support_attachments`, lưu tin nhắn theo `Clock` UTC+7 và đẩy thời gian thực tới khung chat khách và `/admin/ho-tro` của mọi `ROLE_ADMIN` đang mở hộp thư; `admin_unread_count` tăng nguyên tử thêm 1.

### CUJ 2: Nhiều Admin cùng xử lý tại `/admin/ho-tro` với ngữ cảnh FEFO và phản hồi khách
- **Given:** Hai quản trị viên (`ROLE_ADMIN`) cùng mở `/admin/ho-tro`; có một hội thoại `OPEN` gắn đơn hàng chứa lô FEFO vừa được khách gửi tin kèm ảnh.
- **When:** Admin 1 mở hội thoại, xem ảnh minh chứng và panel ngữ cảnh bên phải (3 trạng thái Đơn/Thanh toán/Vận chuyển + mã lô FEFO), chọn mẫu trả lời nhanh hoặc nhập câu trả lời gửi khách, rồi chuyển trạng thái sang `WAITING_CUSTOMER` (hoặc `RESOLVED`).
- **Then:** Tin nhắn đẩy ngay tới khách (cập nhật badge trên nút chat nổi nếu khung đang thu gọn); hộp thư Admin 2 tự động cập nhật preview, tên Admin đã trả lời, trạng thái hội thoại và đồng bộ số tin chưa đọc về 0 theo `admin_last_read_message_id` mà không cần tải lại trang.

### CUJ 3: Khách vãng lai (Guest) truy cập Storefront và Quét QR không phát sinh phiên ảo
- **Given:** Người dùng chưa đăng nhập truy cập `GET /`, `/san-pham`, hoặc `/truy-xuat/{qrToken}`.
- **When:** Trang tải xong và người dùng bấm vào nút chat hỗ trợ hoặc nút hỗ trợ gắn ngữ cảnh.
- **Then:** Không có kết nối WebSocket hay lời gọi `/api/csrf` nào khi tải trang (`request.getSession(false) == null` tiếp tục đúng). Khung chat hiển thị giờ hỗ trợ (`07:00–21:00`) và nút *"Đăng nhập để chat với AgriTrace"* dẫn tới `/dang-nhap?next=...`; sau khi đăng nhập thành công quay lại đúng trang trước đó (và tự mở khung chat nếu đến từ nút hỗ trợ gắn ngữ cảnh).

### CUJ 4: Phòng thủ bảo mật STOMP — Chặn đọc trộm và thu hồi phiên khi khóa tài khoản
- **Given:** Khách A (`ROLE_USER`) đang có phiên WebSocket hoạt động; Khách B có một hội thoại riêng với Admin.
- **When:** (1) Khách A gửi frame STOMP `SUBSCRIBE` vào `/topic/admin/**` hoặc `SEND` tin nhắn trỏ vào `conversationId` của Khách B; (2) Admin khóa tài khoản Khách A tại `/admin/nguoi-dung` (`locked = true`, tăng `session_version`), sau đó Khách A tiếp tục gửi tin trên phiên WebSocket cũ.
- **Then:** (1) `SupportStompChannelInterceptor` từ chối frame trái phép, không rò rỉ dữ liệu Khách B và ghi `AuditLog` mức `WARNING`; (2) Socket của Khách A bị ngắt kết nối (chủ động ngay khi khóa qua `UserSessionRevokedEvent` và chặn triệt để tại interceptor nếu có frame lọt đến).

### CUJ 5: Phục hồi sau mất mạng & Trải nghiệm khi không có Admin trực
- **Given:** Khách đang mở khung chat và mất kết nối mạng 10 giây (trong thời gian đó Admin gửi 2 tin phản hồi); hoặc khách nhắn tin khi không có `ROLE_ADMIN` nào mở `/admin/ho-tro` (`adminOnline == false`).
- **When:** Mạng phục hồi và STOMP tự động reconnect; hoặc khách gửi tin lúc `adminOnline == false`.
- **Then:** Sau `onConnect`, client gọi `GET .../messages?afterId=<lastId>`, hợp nhất và loại trùng theo `id` để hiển thị đủ tin đúng thứ tự; khi `adminOnline == false`, giao diện hiển thị trạng thái ngoại tuyến rõ ràng và chèn 1 tin nhắn hệ thống thông báo giờ trực (`07:00–21:00`), không lộ email hay danh tính tài khoản nào.

---

## 7. Phần giao lại cho bước Lập kế hoạch & Triển khai (Left to Builder)

- Chi tiết bố cục CSS, spacing, responsive breakpoints và SVG icons (phải kế thừa đúng design tokens của `storefront.css`/`admin.css`, hỗ trợ `aria-*`, không dùng CDN).
- Nội dung chi tiết 6–8 mẫu câu trả lời nhanh tiếng Việt sát nghiệp vụ AgriTrace (`FRESH` nội thành TP.HCM, đơn VNPay chờ đối soát, tra cứu QR/FEFO, xử lý hàng dập hỏng, cảm ơn & đóng ca).
- Cách chia lớp cụ thể trong package `iostar.vn.support` và cấu trúc chi tiết các test case cho 5 CUJ, bảo mật STOMP, đồng thời (chống trùng hội thoại & atomic unread), upload ảnh và chạy hồi quy toàn bộ test suite hiện có.

---

## 8. Danh sách liên kết mã nguồn triển khai (Source File Map)

### 8.1 Tài liệu liên quan
- Kế hoạch triển khai: [2026-12-26-contextual-support-chat.md](../plans/2026-12-26-contextual-support-chat.md)
- Cấu hình dependency (`spring-boot-starter-websocket`): [pom.xml](../../../pom.xml)

### 8.2 Backend — Package `iostar.vn.support`
- **Entities & Enums:**
  - [SupportConversation.java](../../../src/main/java/iostar/vn/support/SupportConversation.java)
  - [SupportMessage.java](../../../src/main/java/iostar/vn/support/SupportMessage.java)
  - [SupportAttachment.java](../../../src/main/java/iostar/vn/support/SupportAttachment.java)
  - [SupportContextType.java](../../../src/main/java/iostar/vn/support/SupportContextType.java)
  - [SupportConversationStatus.java](../../../src/main/java/iostar/vn/support/SupportConversationStatus.java)
  - [SupportIssueCategory.java](../../../src/main/java/iostar/vn/support/SupportIssueCategory.java)
  - [SupportMessageType.java](../../../src/main/java/iostar/vn/support/SupportMessageType.java)
  - [SupportSenderRole.java](../../../src/main/java/iostar/vn/support/SupportSenderRole.java)
- **Repositories:**
  - [SupportConversationRepository.java](../../../src/main/java/iostar/vn/support/SupportConversationRepository.java)
  - [SupportMessageRepository.java](../../../src/main/java/iostar/vn/support/SupportMessageRepository.java)
  - [SupportAttachmentRepository.java](../../../src/main/java/iostar/vn/support/SupportAttachmentRepository.java)
- **Service, Presence & DTOs:**
  - [SupportChatService.java](../../../src/main/java/iostar/vn/support/SupportChatService.java)
  - [SupportPresenceService.java](../../../src/main/java/iostar/vn/support/SupportPresenceService.java)
  - [SupportDtos.java](../../../src/main/java/iostar/vn/support/SupportDtos.java)
- **WebSocket / STOMP Security & Controllers:**
  - [SupportWebSocketConfig.java](../../../src/main/java/iostar/vn/support/SupportWebSocketConfig.java)
  - [SupportHandshakeInterceptor.java](../../../src/main/java/iostar/vn/support/SupportHandshakeInterceptor.java)
  - [SupportCsrfValidator.java](../../../src/main/java/iostar/vn/support/SupportCsrfValidator.java)
  - [SupportStompChannelInterceptor.java](../../../src/main/java/iostar/vn/support/SupportStompChannelInterceptor.java)
  - [SupportWebSocketSessionRegistry.java](../../../src/main/java/iostar/vn/support/SupportWebSocketSessionRegistry.java)
  - [SupportStompController.java](../../../src/main/java/iostar/vn/support/SupportStompController.java)
- **REST API Controllers:**
  - [SupportCustomerApiController.java](../../../src/main/java/iostar/vn/support/SupportCustomerApiController.java)
  - [SupportAdminApiController.java](../../../src/main/java/iostar/vn/support/SupportAdminApiController.java)

### 8.3 Backend — Tích hợp Auth, Config & MVC
- [AdminSupportController.java](../../../src/main/java/iostar/vn/web/AdminSupportController.java)
- [SafeRedirectUtil.java](../../../src/main/java/iostar/vn/auth/SafeRedirectUtil.java)
- [UserSessionRevokedEvent.java](../../../src/main/java/iostar/vn/auth/UserSessionRevokedEvent.java)
- [AuthService.java](../../../src/main/java/iostar/vn/auth/AuthService.java)
- [AuthController.java](../../../src/main/java/iostar/vn/web/AuthController.java)
- [SecurityConfig.java](../../../src/main/java/iostar/vn/config/SecurityConfig.java)
- [GlobalModelAdvice.java](../../../src/main/java/iostar/vn/config/GlobalModelAdvice.java)

### 8.4 Frontend — Templates, JS & CSS
- **Templates (Thymeleaf):**
  - [layout/storefront.html](../../../src/main/resources/templates/layout/storefront.html)
  - [layout/admin.html](../../../src/main/resources/templates/layout/admin.html)
  - [admin/support.html](../../../src/main/resources/templates/admin/support.html)
  - [storefront/login.html](../../../src/main/resources/templates/storefront/login.html)
  - [storefront/order-detail.html](../../../src/main/resources/templates/storefront/order-detail.html)
  - [storefront/product-detail.html](../../../src/main/resources/templates/storefront/product-detail.html)
  - [storefront/trace-passport.html](../../../src/main/resources/templates/storefront/trace-passport.html)
- **JavaScript & CSS:**
  - [stomp.umd.min.js](../../../src/main/resources/static/js/vendor/stomp.umd.min.js)
  - [support-widget.js](../../../src/main/resources/static/js/support-widget.js)
  - [admin-support.js](../../../src/main/resources/static/js/admin-support.js)
  - [storefront.css](../../../src/main/resources/static/css/storefront.css)
  - [admin.css](../../../src/main/resources/static/css/admin.css)

### 8.5 Kiểm thử tự động
- [SafeRedirectAndRevocationTests.java](../../../src/test/java/iostar/vn/auth/SafeRedirectAndRevocationTests.java)
- [SupportPersistenceAndConcurrencyTests.java](../../../src/test/java/iostar/vn/support/SupportPersistenceAndConcurrencyTests.java)
- [SupportStompSecurityTests.java](../../../src/test/java/iostar/vn/support/SupportStompSecurityTests.java)
- [SupportApiAndWebMvcTests.java](../../../src/test/java/iostar/vn/support/SupportApiAndWebMvcTests.java)
- [SupportWebSocketIntegrationTests.java](../../../src/test/java/iostar/vn/support/SupportWebSocketIntegrationTests.java)
