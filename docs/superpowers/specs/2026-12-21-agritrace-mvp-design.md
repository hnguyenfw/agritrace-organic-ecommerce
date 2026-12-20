# AgriTrace MVP — Tài liệu Thiết kế Hệ thống (Design Specification)

**Ngày:** 2026-12-21  
**Phạm vi:** 100% nhóm **MUST-HAVE** theo SRS v1.3 (`d:\Dang hoc\E-Commerce\pro2\AgriTrace - Đặc tả Yêu cầu & Thiết kế Tinh gọn (SRS v1.3).docx`)  
**Project đích:** `d:\Dang hoc\E-Commerce\pro2\vn` (`groupId=iostar`, `artifactId=vn`, package `iostar.vn`)  
**Phương án kiến trúc:** **Hướng A** — Modular Monolith trên Spring Boot `4.2.2-SNAPSHOT` (Java 17) + Hybrid Thymeleaf Native Fragment SSR & JSON REST + 2 bộ CSS tự chủ  
**Trạng thái:** Đã duyệt (sẵn sàng chuyển sang kế hoạch triển khai)

---

## 1. Mục đích, Giá trị cốt lõi, Mục tiêu & Giới hạn Phạm vi

### 1.1 Ý định & Thông điệp giá trị
Xây dựng bản MVP thực tế của nền tảng **AgriTrace** — TMĐT bán lẻ trực tiếp cho người tiêu dùng (D2C) nông sản sạch và thực phẩm hữu cơ đóng gói sẵn theo quy cách SKU cố định từ một kho trung tâm tại TP. Hồ Chí Minh:

> **"Quét mã biết rõ nông trại — Đóng gói đúng quy cách — Giao tươi đúng hạn."**

Ưu tiên hàng đầu là giao diện mượt mà bám sát 2 bộ thiết kế mẫu (`phân trang/` cho khách hàng và `nôngtrực-qr-—-quản-lý-nông-sản-&-truy-xuất-nguồn-gốc/` cho quản trị), vận hành đầy đủ luồng nghiệp vụ lõi và bảo vệ các bất biến giao dịch bằng kiểm thử tự động.

### 1.2 Mục tiêu (Goals)
1. Hoàn thiện **100% nhóm MUST-HAVE** của SRS v1.3 trong một ứng dụng Spring Boot duy nhất chạy bằng 1 lệnh Maven Wrapper.
2. Bảo toàn tính toàn vẹn giao dịch kho & thanh toán: mô hình `H/R/F/A`, khóa bi quan `SELECT ... FOR UPDATE` theo `batch_id ASC` rồi `flash_sale_campaigns.id ASC`, kiểm tra biên hạn dùng `BR-175`, trừ kho đúng 1 lần khi bàn giao (`stock_deducted`), `Idempotency Key` + `cart_hash` trên canonical checkout payload, giới hạn đơn `PENDING`, và tự động đối soát `QueryDR` phút 16/25 nhả kho cho đơn VNPay bỏ dở.
3. Đảm bảo niềm tin truy xuất nguồn gốc QR: nhật ký canh tác **append-only / versioning**, khóa bất biến `farm_id`/`sku_id`/`harvest_date`/`expiry_date` khi `issued_qty > 0`, lọc chứng nhận theo `status = ACTIVE` + `issue_date <= harvest_date <= expiry_date` + `scope_type`, gắn nhãn nguồn dữ liệu minh bạch và nút **"Mua lại sản phẩm này"**.
4. Chế độ **Hybrid** cho 4 tích hợp ngoài (VNPay, GHN, Lưu trữ ảnh, Email): chạy trọn vẹn cục bộ bằng Simulator chuẩn giao thức ngay khi khởi động và chuyển sang API thật bằng cấu hình `application.properties`.
5. Vận hành trên **MySQL 8 local** (CSDL `agritrace`) kết hợp **H2 in-memory (`MODE=MySQL`)** cho bộ test tự động; nạp sẵn ~20 sản phẩm Việt Nam giàu ngữ cảnh và hỗ trợ profile `load-seed` (`70 SP / 180 lô / 400 đơn`).

### 1.3 Ngoài phạm vi MVP (Non-Goals — Đợt 2 / Mốc 3)
- Nhóm **SHOULD-HAVE**: Mã giảm giá (Voucher), chứng từ PDF (OpenPDF), Đánh giá sản phẩm sau mua, Ghi nhận khiếu nại (`FR-083`), Blog / Góc xanh (`/blog`, `/goc-xanh`), trang giao diện riêng cho Audit Log (`/admin/nhat-ky-bao-mat`), và quyền riêng tư xóa/ẩn danh tài khoản (`FR-084`). *(Hệ thống vẫn ghi dữ liệu vào bảng `audit_logs` trong CSDL cho các thao tác trọng yếu như đổi `D1–D6`, điều chỉnh tồn `FR-082`, đối soát VNPay, ghi hoàn tiền mô phỏng, bàn giao ngoại lệ lô cận hạn, khóa/mở khóa tài khoản.)*
- Nhóm **COULD-HAVE**: Cross-filter/drill-down đa tầng, Geo-map doanh thu, tracking 10 sự kiện/UTM, phễu chuyển đổi, biểu đồ Security Monitor, email nhắc giỏ bỏ quên 24h, trợ lý AI Gemini.
- Bỏ qua hoàn toàn file `food.parquet` (`7.88 GB`) trong thư mục gốc.

### 1.4 Ràng buộc Anti-Goals (Không được vi phạm)
- **Không dùng React, Node.js hay Tailwind Browser CDN.**
- **Không để liên kết chết / trang trống**: Toàn bộ mục menu thuộc SHOULD-HAVE (Voucher, Blog/Góc xanh, Đánh giá, Khiếu nại, Nhật ký bảo mật) được **ẩn khỏi thanh điều hướng** ở cả Storefront lẫn Admin trong Đợt 1.
- **Không tin VNPay Return URL** để cập nhật `PAID`; chỉ cập nhật từ xác minh server-side (IPN hoặc QueryDR).
- **Không xóa hoặc ghi đè** bản ghi `cultivation_logs` đã tạo; không trừ `on_hand_qty` trước bước bàn giao (`PACKING -> SHIPPING`).
- **Thống nhất thương hiệu `AgriTrace`** trên toàn bộ Storefront và Admin (thay toàn bộ chữ `"NôngTrực QR"` trong mẫu Admin).

### 1.5 So sánh Hướng kiến trúc (Approaches)
| Phương án | Mô tả | Quyết định |
|---|---|---|
| **Hướng A (Đã chọn)** | Modular Monolith + Hybrid Thymeleaf Native Fragment SSR & JSON REST + 2 file CSS tự chủ (`storefront.css`, `admin.css`) + Vanilla ES6 JS | **Chọn** — Tải tức thì, không chớp khung (FOUC), chạy được 100% offline không cần Node.js/CDN, trung thực với thẩm mỹ 2 folder mẫu và khớp kiến trúc Hybrid SRS 6.3. |
| Hướng B (Loại) | Thymeleaf + Tailwind v4 Browser CDN | Bắt buộc có internet, biên dịch CSS runtime bằng JS trên trình duyệt, chậm trên mobile 360px. |
| Hướng C (Loại) | Pure Spring MVC Form POST reload toàn trang | Trải nghiệm giật, không phù hợp giỏ tạm Guest `localStorage`, chọn SKU động hay đổi lô trực tiếp khi soạn hàng. |

---

## 2. Ràng buộc Nền tảng Spring Boot `4.2.2-SNAPSHOT` (Java 17)

Đã kiểm chứng thực tế trên `vn/pom.xml` và cache `.m2` (`JDK 17.0.12`, Spring Framework `7.1.1-SNAPSHOT`, Spring Security `7.2.1-SNAPSHOT`, Hibernate `7.4.18.Final`, Jackson 3 `3.1.9`, Thymeleaf `3.1.7.RELEASE`, JUnit Jupiter `6.1.3`, H2 `2.5.252`, `mysql-connector-j:26.10.0`):

1. **Giữ nguyên `spring-boot-starter-parent:4.2.2-SNAPSHOT` và `java.version:17`**, giữ các starter hiện có trong `vn/pom.xml` và bổ sung:
   - `org.springframework.boot:spring-boot-starter-security`
   - `org.springframework.boot:spring-boot-starter-security-test` (scope `test`)
   - `com.google.zxing:core:3.5.3`
   - `com.google.zxing:javase:3.5.3`
2. **Cô lập các starter sẵn có trong `vn/pom.xml`**:
   - `spring-data-rest-webmvc` vẫn ánh xạ `GET /` và `/profile` ngay cả khi đặt `detection-strategy=annotated`. Bắt buộc đặt `spring.data.rest.detection-strategy=annotated`, `spring.data.rest.base-path=/_internal/data-rest` **VÀ** loại trừ auto-configuration `RepositoryRestMvcAutoConfiguration` trong `application.properties` (`spring.autoconfigure.exclude=org.springframework.boot.data.rest.autoconfigure.DataRestMvcAutoConfiguration` — xác minh đúng class name trong jar `.m2` khi triển khai) để không chiếm `GET /` hay tự phơi bày JPA repository.
   - Tắt GraphQL HTTP endpoint: `spring.graphql.http.enabled=false`.
   - Khóa `/h2-console/**` ở profile mặc định; chỉ bật ở profile `test` hoặc `h2`.
3. **Jackson 3 mặc định**: Sử dụng `tools.jackson.databind.ObjectMapper` (và `tools.jackson.core.*`), không dùng gói Jackson 2 cũ.
4. **Thymeleaf Native Fragment Composition & Deferred CSRF (Spring Security 7)**:
   - Dùng `th:replace="~{layout/storefront :: layout(~{::title}, ~{::main})}"` và `layout/admin` (không thêm `thymeleaf-layout-dialect`).
   - Không phụ thuộc `thymeleaf-extras-springsecurity6` nếu xung đột Security 7; dùng `GlobalModelAdvice` bơm `currentUser`, `isAuthenticated`, `isAdmin`, `cartCount`, `activePath`.
   - Không gọi `CsrfToken.getToken()` sớm trong `@ControllerAdvice` đối với GET ẩn danh (tránh ép tạo HTTP session trên `/` và `/truy-xuat/{qrToken}`). Chỉ render meta/hidden `_csrf` khi Thymeleaf render form/layout cần token hoặc đọc qua endpoint JS đã bảo vệ.
5. **Test annotations & Môi trường Windows**:
   - Dùng `org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc` (và `WebMvcTest`), cùng `org.springframework.test.context.bean.override.mockito.MockitoBean`.
   - Mọi lệnh Maven chạy với `$env:JAVA_HOME='C:\Program Files\Java\jdk-17'` và `.\mvnw.cmd`.
   - Cố định múi giờ `Asia/Ho_Chi_Minh` (UTC+7) qua `TimeZone.setDefault(...)`, `Clock` Bean injectable (`TimeConfig`), và JDBC `serverTimezone=Asia/Ho_Chi_Minh`.

---

## 3. Mô hình Dữ liệu (20 Bảng CSDL + Composite Indexes)

Hệ thống gồm **20 bảng chính** (kèm 2 bảng nối phạm vi chứng nhận). Trên MySQL 8 dùng `ddl-auto=update`, trên H2 test dùng `ddl-auto=create-drop`.

| # | Bảng | Cột khóa & trường cốt lõi | Ràng buộc & Index bắt buộc |
|---|---|---|---|
| 1 | `users` | `id`, `email`, `password_hash`, `full_name`, `phone`, `role` (`ROLE_USER`/`ROLE_ADMIN`), `enabled`, `locked`, `session_version`, `created_at`, `updated_at` | `UNIQUE(email)` |
| 2 | `password_reset_tokens` | `id`, `user_id`, `token_hash`, `expires_at`, `used_at`, `created_at` | `UNIQUE(token_hash)`, FK -> `users` |
| 3 | `system_settings` | `setting_key` (PK), `setting_value`, `group_code` (`D1`–`D6`, `LIMIT`), `description`, `updated_by`, `updated_at` | Lưu toàn bộ 19 tham số mặc định D1–D6 + giới hạn PENDING |
| 4 | `categories` | `id`, `code`, `name`, `slug`, `storage_condition`, `default_delivery_group` (`FRESH`/`STANDARD`), `image_url`, `active`, `display_order` | `UNIQUE(code)`, `UNIQUE(slug)` |
| 5 | `products` | `id`, `category_id`, `name`, `slug`, `short_description`, `description`, `delivery_group`, `status` (`ACTIVE`/`INACTIVE`), `thumbnail_url`, `featured`, `created_at`, `updated_at` | `UNIQUE(slug)`, `INDEX(category_id, status)` |
| 6 | `product_images` | `id`, `product_id`, `image_url`, `alt_text`, `sort_order` | FK -> `products` |
| 7 | `product_skus` | `id`, `product_id`, `sku_code`, `label`, `weight_grams`, `price_vnd` (BIGINT), `near_expiry_days_override` (nullable), `active` | `UNIQUE(sku_code)`, FK -> `products` |
| 8 | `farms` | `id`, `code`, `name`, `region`, `province`, `address`, `latitude`, `longitude`, `area_hectares`, `agronomist`, `description`, `image_url`, `active` | `UNIQUE(code)` |
| 9 | `farm_certifications` | `id`, `farm_id`, `cert_type` (`ORGANIC_VN`/`VIETGAP`/`GLOBALGAP`/`OCOP`), `cert_code`, `issuer`, `issue_date`, `expiry_date`, `proof_image_url`, `scope_type` (`ALL_FARM`/`CATEGORY`/`PRODUCT`), `status` (`ACTIVE`/`REVOKED`), `applicable_scope_text` | Bảng nối: `farm_certification_categories(cert_id, category_id)` & `farm_certification_products(cert_id, product_id)` |
| 10 | `product_batches` | `id`, `batch_code`, `qr_token`, `sku_id`, `farm_id`, `harvest_date`, `received_date`, `expiry_date`, `initial_qty`, `on_hand_qty` (`H`), `reserved_qty` (`R`), `issued_qty`, `storage_location`, `status`, `data_source_label`, `notes`, `created_at`, `updated_at` | `UNIQUE(batch_code)`, `UNIQUE(qr_token)`, **Composite `INDEX idx_batches_sku_exp_qty (sku_id, expiry_date, on_hand_qty)`** |
| 11 | `cultivation_logs` | `id`, `batch_id`, `log_group_id`, `version`, `superseded_by_id`, `stage`, `title`, `event_date`, `actor_name`, `location`, `notes`, `evidence_image_url`, `created_by`, `created_at` | `INDEX(batch_id, superseded_by_id, event_date)` — Append-only |
| 12 | `inventory_adjustments` | `id`, `voucher_code`, `batch_id`, `reason` (`DAMAGED`/`EXPIRED_DISPOSED`/`LOST`/`STOCKTAKE_ADJUST`), `delta_qty`, `before_on_hand_qty`, `after_on_hand_qty`, `note`, `related_order_id`, `created_by`, `created_at` | `UNIQUE(voucher_code)`, **Composite `INDEX idx_inv_adj_reason_created (reason, created_at)`** |
| 13 | `flash_sale_campaigns` | `id`, `code`, `title`, `batch_id`, `sku_id`, `discount_percent`, `sale_price_vnd`, `quota_qty`, `reserved_qty`, `sold_qty`, `max_qty_per_user`, `start_at`, `end_at`, `active`, `template_tag`, `created_at` | `UNIQUE(code)`, `INDEX(batch_id, active)`, `INDEX(active, start_at, end_at)` |
| 14 | `cart_items` | `id`, `user_id`, `sku_id`, `sale_type` (`REGULAR`/`FLASH_SALE`), `flash_sale_id` (nullable), `line_key` (`SKU:{skuId}` hoặc `FS:{fsId}`), `quantity`, `unit_price_snapshot_vnd`, `price_change_acknowledged`, `selected`, `updated_at` | `UNIQUE(user_id, line_key)` |
| 15 | `orders` | `id`, `order_code`, `user_id`, `idempotency_key`, `cart_hash`, `order_status`, `payment_method`, `payment_status`, `shipment_status`, `delivery_mode`, `recipient_name`, `recipient_phone`, `province_id`, `province_name`, `district_id`, `district_name`, `ward_code`, `ward_name`, `address_detail`, `expected_delivery_at`, `subtotal_vnd`, `shipping_fee_vnd`, `total_vnd`, `stock_deducted`, `stock_released`, `cancel_reason`, `delivery_fail_reason`, `near_expiry_override_note`, `completed_at`, `created_at`, `updated_at` | `UNIQUE(order_code)`, `UNIQUE(user_id, idempotency_key)`, **Composite `INDEX idx_orders_status_completed (order_status, completed_at)`**, **`INDEX idx_orders_created (created_at)`** |
| 16 | `order_items` | `id`, `order_id`, `sku_id`, `product_name_snapshot`, `sku_label_snapshot`, `weight_grams_snapshot`, `delivery_group_snapshot`, `sale_type`, `flash_sale_id`, `quantity`, `unit_price_vnd`, `line_total_vnd` | FK -> `orders` |
| 17 | `order_batch_allocations` | `id`, `order_id`, `order_item_id`, `batch_id`, `allocated_qty`, `status` (`RESERVED`/`ISSUED`/`RELEASED`/`SWAPPED`), `created_at`, `updated_at` | `INDEX(order_id)`, `INDEX(batch_id, status)` |
| 18 | `payment_transactions` | `id`, `order_id`, `txn_ref`, `provider`, `amount_vnd`, `status` (`INITIATED`/`PAID`/`FAILED`/`NEEDS_RECONCILIATION`/`REFUND_PENDING`/`REFUNDED`), `expire_at`, `vnp_transaction_no`, `vnp_response_code`, `querydr_attempts`, `last_querydr_at`, `reconcile_reason`, `refund_reason`, `raw_payload`, `created_at`, `updated_at` | `UNIQUE(txn_ref)`, `INDEX(status, expire_at)` |
| 19 | `audit_logs` | `id`, `actor_user_id`, `actor_email`, `module`, `action`, `target_ref`, `severity` (`INFO`/`WARNING`/`CRITICAL`), `details`, `created_at` | `INDEX(module, created_at)` |
| 20 | `mail_logs` | `id`, `to_email`, `subject`, `body`, `mode` (`SIMULATOR`/`SMTP`), `status` (`LOGGED`/`SENT`/`FAILED`), `created_at` | Lưu preview email khi chạy Simulator |

### 3.1 Danh sách 19 tham số mặc định trong `system_settings` (`FR-081`)
- **D1:** `D1_VNPAY_EXPIRE_MINUTES=15`, `D1_QUERYDR_FIRST_MINUTE=16`, `D1_QUERYDR_RETRY_MINUTE=25`
- **D2:** `D2_FRESH_NEAR_EXPIRY_DAYS=2`, `D2_STANDARD_NEAR_EXPIRY_DAYS=7`
- **D3:** `D3_TIMEZONE=Asia/Ho_Chi_Minh`, `D3_EXPIRY_TIME=23:59:59`
- **D4:** `D4_WAREHOUSE_PROVINCE_ID=202`, `D4_WAREHOUSE_NAME=Kho trung tâm TP. Hồ Chí Minh`, `D4_FRESH_ALLOWED_DISTRICT_IDS=1442,1443,1444,1446,1447,1448,1449,1450,1451,1452,1453,1454,1455,1456,1457,1458,1461,1462,1463,1464,1465,1466,1467,3695`, `D4_FRESH_FREE_SHIP_THRESHOLD_VND=399000`, `D4_FRESH_CUTOFF_HOUR=18`
- **D5:** `D5_TEMPLATE_START_TIME=16:00`, `D5_TEMPLATE_END_TIME=20:00`, `D5_TEMPLATE_DISCOUNT_PERCENT=30`, `D5_TEMPLATE_MAX_QTY_PER_USER=2`
- **D6:** `D6_FRESH_BUFFER_MINUTES=240`, `D6_STANDARD_BUFFER_MINUTES=1440`, `D6_FRESH_LEAD_MINUTES=120`
- **LIMIT:** `LIMIT_MAX_PENDING_COD=2`, `LIMIT_MAX_PENDING_VNPAY=2` *(tổng 21 khóa gồm đủ thông số cấu hình hóa)*

---

## 4. Quy tắc Nghiệp vụ, Biên Toán học & Máy Trạng thái

### 4.1 Tồn kho `H/R/F/A`, Trạng thái Lô (`D2`/`D3`) & Điều chỉnh Tồn (`FR-082`)
- `H = on_hand_qty`, `R = reserved_qty`, `F = H - R` (`0 <= R <= H`).
- `A_regular = SUM(F)` trên các lô `status == SAFE` thuộc `sku_id`.
- `A_flash = max(0, min(batch.F, campaign.quota_qty - campaign.reserved_qty - campaign.sold_qty))` cho đúng lô `NEAR_EXPIRY` của chiến dịch đang hoạt động.
- Trên UI: `Có thể chọn thêm = max(0, A - số gói đã có trong giỏ dòng đó - số gói đang chọn)`, tự khóa nút `+` khi chạm `0`.
- **Biên trạng thái lô (`BatchStatusResolver`):**
  - Nếu `currentStatus` là `DISPOSED` hoặc `RECALLED` → giữ nguyên.
  - Else if `onHandQty == 0` → `SOLD_OUT`.
  - Else `daysRemaining = ChronoUnit.DAYS.between(todayUtc7, expiryDate)` với `threshold = sku.nearExpiryDaysOverride != null ? sku.nearExpiryDaysOverride : D2(deliveryGroup)`:
    - `daysRemaining < 0` → `EXPIRED` (từ `00:00:00` ngày `expiryDate + 1`).
    - `0 <= daysRemaining <= threshold` → `NEAR_EXPIRY`.
    - `daysRemaining > threshold` → `SAFE`.
  - Đồng bộ DB bằng `BatchStatusScheduler` (`00:00:05 UTC+7`) + khi Admin đổi `D2` trong `FR-081`; đồng thời Service luôn tính trực tiếp qua `BatchStatusResolver` với `Clock` bean để không bao giờ lệch thời gian thực hay test.
- **Điều chỉnh tồn kho `FR-082`:**
  - `STOCKTAKE_ADJUST`: cho phép `delta != 0` (`+` hoặc `-`).
  - `DAMAGED`, `EXPIRED_DISPOSED`, `LOST`: chỉ cho phép `delta < 0`.
  - Mọi điều chỉnh giảm phải thỏa `|delta| <= F`; vi phạm ném `BusinessException(400)`.
  - `EXPIRED_DISPOSED`: yêu cầu lô ở trạng thái `EXPIRED` và `reservedQty == 0`; đặt `onHandQty = 0`, `status = DISPOSED` (loại khỏi `KPI-004`, cộng vào `KPI-006`).

### 4.2 `BR-175`, FEFO Checkout, Idempotency & Flash Sale
- **Công thức `BR-175` (biên nghiêm ngặt `<`, bằng mốc bị loại):**
  - `batchExpiry = expiryDate.atTime(23, 59, 59)` theo `UTC+7`.
  - `WAREHOUSE_PICKUP`: phí `0đ`, `expectedDelivery = now`, kiểm tra `now.plusMinutes(D6_FRESH) < batchExpiry`.
  - `FRESH_SAME_DAY` (chỉ nội thành TP.HCM): nếu `now.toLocalTime().isAfter(LocalTime.of(cutoffHour, 0))` (sau `18:00`) → `expectedDelivery = today.plusDays(1).atTime(10, 0)`, ngược lại `now.plusMinutes(freshLeadMinutes)`; kiểm tra `expectedDelivery.plusMinutes(D6_FRESH) < batchExpiry`.
  - `STANDARD_GHN`: `expectedDelivery = ghExpectedDate.atTime(23, 59, 0)`; kiểm tra `expectedDelivery.plusMinutes(D6_STANDARD) < batchExpiry`.
  - **Giỏ hỗn hợp (`FRESH` + `STANDARD`)**: bắt buộc địa chỉ nội thành TP.HCM (`D4`) hoặc `WAREHOUSE_PICKUP`, toàn đơn giao nhanh/nhận tại kho, và từng dòng vẫn kiểm tra buffer theo `deliveryGroup` của dòng đó (`FRESH`: `240m`, `STANDARD`: `1440m`).
  - Áp dụng `BR-175` cho cả dòng Flash Sale; kiểm tra lại tại thời điểm bàn giao `PACKING -> SHIPPING` theo `Clock.now()`.
- **Idempotency & Canonical `cart_hash` (`T23`):**
  - Client gửi `idempotencyKey` (UUID tạo tại phiên `/thanh-toan`) kèm danh sách dòng mua, địa chỉ, phương thức giao và phương thức thanh toán.
  - Server chuẩn hóa payload (sắp dòng theo `lineKey ASC`) và băm `cart_hash = SHA-256(canonicalPayload)` **trước khi đọc/xóa `cart_items`**.
  - Trùng `(user_id, idempotency_key)` + trùng `cart_hash` → trả HTTP `200` với đúng đơn cũ (không tạo đơn mới, không giữ kho lần 2, kể cả khi `cart_items` đã bị xóa ở request 1).
  - Trùng key + lệch `cart_hash` → trả HTTP `409 Conflict`.
- **Giới hạn đơn chờ & Khóa bi quan FEFO:**
  - Tối đa `LIMIT_MAX_PENDING_COD` (`2`) đơn COD `PENDING` và `LIMIT_MAX_PENDING_VNPAY` (`2`) đơn VNPay `PENDING` trên mỗi tài khoản.
  - Thứ tự khóa bi quan cố định (`SELECT ... FOR UPDATE`): khóa mọi `product_batches` ứng viên theo `id ASC` **trước**, sau đó khóa mọi `flash_sale_campaigns` liên quan theo `id ASC`.
  - Dòng `REGULAR` lọc lô `SAFE` đạt `BR-175`, sắp theo `(expiry_date ASC, received_date ASC, id ASC)`.
- **Flash Sale cận hạn (`D5`):**
  - Quan hệ **1 chiến dịch = 1 lô `NEAR_EXPIRY`** (tối đa 1 chiến dịch `active` trên mỗi lô).
  - Tạo chiến dịch **không** trừ trước `batch.R`.
  - `max_qty_per_user` (mặc định `2`) đếm tổng `quantity` của user ở các đơn chưa `CANCELLED` và chưa `FAILED`.
  - Đơn giá ưu đãi làm tròn nửa lên đến đồng (`RoundingMode.HALF_UP`).

### 4.3 Máy Trạng thái 3 Trạng thái Độc lập & VNPay `QueryDR`
- `order_status`: `PENDING`, `CONFIRMED`, `PACKING`, `SHIPPING`, `COMPLETED`, `CANCELLED`, `FAILED`
- `payment_status`: `UNPAID`, `PENDING`, `PAID`, `FAILED`, `REFUND_PENDING`, `REFUNDED`
- `shipment_status`: `PENDING`, `IN_TRANSIT`, `DELIVERED`, `CANCELLED`, `FAILED`
- **Chuyển trạng thái chính (SRS 4.1):**
  - `Mới -> PENDING`: `shipment=PENDING`; `COD` → `payment=UNPAID`; `VNPAY` → `payment=PENDING` (hạn 15 phút).
  - `PENDING -> CONFIRMED`: Admin duyệt đơn `COD` (giữ `payment=UNPAID`), hoặc server xác minh VNPay IPN/QueryDR (`payment=PAID` → tự giải phóng slot giới hạn PENDING).
  - `CONFIRMED -> PACKING`: mở phiếu soạn hàng FEFO. Thao tác **"Báo gói dập / Đổi lô"** chạy trong 1 transaction: ghi `DAMAGED`, nhả `R` lô cũ, đánh dấu phân bổ cũ `SWAPPED`, tìm và giữ `R` lô bù đạt `BR-175` cùng SKU (`SAFE` cho dòng `REGULAR`; `NEAR_EXPIRY` hoặc `SAFE` cho dòng `FLASH_SALE` giữ nguyên giá ưu đãi). Nếu không còn lô bù → rollback toàn bộ thao tác đổi lô và báo lỗi để Admin liên hệ khách hủy/hoàn tiền.
  - `PACKING -> SHIPPING` (idempotent qua `order.stock_deducted`): tính lại `BR-175` theo `Clock.now()`. Chặn cứng nếu lô `RECALLED` (không cho override). Nếu lô của dòng `REGULAR` trượt sang `NEAR_EXPIRY`, chặn và yêu cầu đổi lô `SAFE` hoặc Admin tích xác nhận khách đồng ý kèm ghi chú `near_expiry_override_note` (ghi `audit_logs`). Trừ `H`, trừ `R`, tăng `issued_qty` (khóa bất biến thông số gốc!), chuyển `flash_sale.reserved_qty -> sold_qty`, đổi phân bổ sang `ISSUED`, đặt `shipment = IN_TRANSIT`, `stock_deducted = true`.
  - `shipment: IN_TRANSIT -> DELIVERED` (COD chưa thu tiền): `order` giữ `SHIPPING`, `payment` giữ `UNPAID`.
  - `SHIPPING -> COMPLETED`: chỉ khi `shipment == DELIVERED && payment == PAID`; ghi `completed_at`.
  - `Trước xuất -> CANCELLED`: Customer chỉ tự hủy `PENDING` khi `payment == UNPAID` (COD). Admin hủy `PENDING`/`CONFIRMED`/`PACKING` bắt buộc nhập `cancel_reason`. Nếu VNPay đã `PAID`: chuyển `payment = REFUND_PENDING`, chờ Admin xác nhận hoàn tiền mô phỏng `REFUND_PENDING -> REFUNDED` kèm lý do tại `/admin/doi-soat`; nhả `R` và suất Flash Sale đúng 1 lần (`stock_released = true`), `shipment = CANCELLED`.
  - `PENDING -> FAILED`: VNPay thất bại hoặc QueryDR xác nhận hết hạn/chưa thanh toán → `payment = FAILED`, `shipment = CANCELLED`, nhả `R` và suất Flash Sale đúng 1 lần (`stock_released = true`).
  - `SHIPPING -> FAILED`: Admin chọn `CUSTOMER_REFUSED` hoặc `CARRIER_STORE_FAULT`. `shipment = FAILED`, **không hoàn nhập lại tồn kho** (ghi vào `KPI-006`). Nếu đã trả VNPay → `payment = REFUND_PENDING`.
- **VNPay `QueryDR` Scheduler (mỗi 60s):**
  - Quét các `payment_transactions` trạng thái `INITIATED` có `created_at <= now - 16m` (`attempt == 0`) hoặc `attempt == 1 && created_at <= now - 25m`.
  - Xác nhận chưa thanh toán/hết hạn → thất bại ngay (kể cả ở phút 16), nhả kho đúng 1 lần.
  - Xác nhận đã thanh toán hợp lệ → `PAID` + `order: CONFIRMED`.
  - Lỗi mạng ở phút 16 → giữ `INITIATED` chờ phút 25. Lỗi mạng ở phút 25, sai chữ ký, lệch số tiền, hoặc IPN thành công đến muộn trên đơn đã `FAILED`/`CANCELLED` → `AuditLog(CRITICAL)`, trạng thái `NEEDS_RECONCILIATION` tại `/admin/doi-soat`, **tuyệt đối không tự mở lại đơn**.

### 4.4 Truy xuất Nguồn gốc QR (`/truy-xuat/{qrToken}`)
- Khi `batch.issued_qty > 0`, khóa cứng không cho sửa `farm_id`, `sku_id`, `harvest_date`, `expiry_date`.
- `cultivation_logs` append-only: đính chính tạo bản ghi mới `version = prev.version + 1` cùng `log_group_id`, gán `prev.superseded_by_id = newId`; trang QR hiển thị bản mới nhất kèm `"Đã chỉnh sửa lúc dd/MM/yyyy HH:mm — Xem lịch sử phiên bản"`.
- `farm_certifications`: chỉ hiển thị khi `status == ACTIVE` **VÀ** `issue_date <= batch.harvest_date <= expiry_date` **VÀ** khớp `scope_type` (`ALL_FARM`, `CATEGORY` chứa category của SP, hoặc `PRODUCT` chứa SP).
- Nhãn nguồn dữ liệu: mặc định `"Thông tin do AgriTrace ghi nhận"`, thêm `"Đã đính kèm bản sao chứng nhận"` khi có ít nhất 1 chứng nhận hợp lệ kèm `proof_image_url`.
- Băng rôn cảnh báo đỏ + icon khi `EXPIRED` hoặc `RECALLED`, bản đồ Leaflet kèm fallback địa chỉ văn bản, nút CTA **"Mua lại sản phẩm này"** dẫn về `/san-pham/{slug}` (đổi thành **"Xem sản phẩm tương tự"** nếu SP `INACTIVE`).

### 4.5 Công thức 6 KPI Dashboard (SRS 7.1)
- `KPI-001` (Doanh thu thuần, VND): `SUM(orders.subtotal_vnd)` của đơn `COMPLETED` theo `completed_at` (không gồm `shipping_fee_vnd`).
- `KPI-002` (Đơn hàng & Tỷ lệ hủy): Tổng đơn tạo trong kỳ (`created_at`), số đơn `COMPLETED` trong kỳ (`completed_at`), tỷ lệ hủy `= (số đơn CANCELLED thuộc tập đơn tạo trong kỳ / tổng đơn tạo trong kỳ) × 100`.
- `KPI-003` (AOV, VND/đơn): `KPI-001 / số đơn COMPLETED` (mẫu 0 → trả `"Không đủ dữ liệu"`).
- `KPI-004` (Tồn kho & Cảnh báo cận hạn — thời điểm hiện tại, không phụ thuộc bộ lọc ngày): tổng `F`, tổng `H` trên các lô chưa `DISPOSED`; số lô `NEAR_EXPIRY`; số lô `EXPIRED` chưa tiêu hủy.
- `KPI-005` (Tỷ lệ tiêu thụ Flash Sale, `%` & `kg`): `(SUM gói ưu đãi trong đơn COMPLETED / SUM quota_qty chiến dịch) × 100`, kèm tổng kg ưu đãi đã bán.
- `KPI-006` (Tỷ lệ hao hụt & thất thoát, gói / `kg` / `%`): Tổng gói (và kg) từ `inventory_adjustments` (`DAMAGED`, `LOST`, `EXPIRED_DISPOSED`, delta âm) + `order_items` của đơn `SHIPPING -> FAILED` chia cho tổng gói `initial_qty` nhập trong kỳ × 100 *(không cần cột giá vốn)*.

---

## 5. Tích hợp Hybrid, Tài nguyên Figma, Sitemap & Kiểm thử

### 5.1 Chế độ Hybrid (4 Tích hợp ngoài)
- **VNPay (`agritrace.vnpay.mode=simulator|sandbox`)**: Dùng chung `VnpaySignatureUtil` (HMAC-SHA512). Simulator cung cấp `/sandbox/vnpay/pay` với 5 nút: (1) Thành công IPN+Return, (2) Trễ IPN chỉ Return, (3) Hủy/Thất bại, (4) Bỏ dở không trả để test QueryDR, (5) Lỗi mạng/lệch tiền đối soát; `/admin/doi-soat` có nút **"Chạy quét QueryDR ngay"**.
- **GHN (`agritrace.ghn.mode=simulator|sandbox`)**: Biểu phí Simulator:
  - `WAREHOUSE_PICKUP`: `0đ`.
  - `FRESH_SAME_DAY` (chỉ nội thành TP.HCM): `25.000đ` (miễn phí `>= 399.000đ`).
  - `STANDARD_GHN`: nội thành HCM `22.000đ` (`+1 ngày`), ngoại thành HCM `28.000đ` (`+1 ngày`, chặn `FRESH`), Miền Nam & Tây Nguyên `32.000đ` (`+2 ngày`), Miền Trung & Bắc `42.000đ` (`+3 ngày`); phụ phí `+5.000đ` mỗi kg vượt `3kg`.
- **Storage (`agritrace.storage.mode=local|cloudinary`)**: Local lưu vào `./uploads/{folder}/` (chỉ chấp nhận `jpg/jpeg/png/webp`, `<= 5MB`, chống path traversal), phục vụ tại `/uploads/**`.
- **Mail (`agritrace.mail.mode=simulator|smtp`)**: Simulator ghi bảng `mail_logs` + log console (hiện link reset demo trên `/quen-mat-khau`).

### 5.2 Ánh xạ Thiết kế & Tài nguyên Tĩnh từ Figma Make / Admin
- **Từ `phân trang/`**: Copy `phân trang/public/favicon.png` -> `vn/src/main/resources/static/favicon.png`; port bảng màu `#fbfdf9`, `#edf7f1`, `#d7efdf`, `#174b3b`, `#143e32`, `#276b54`, `#2c9c71`, `#f29b65`, `#8ca99c`, font `Be Vietnam Pro` + `Lora`, SVG `Fieldscape` và 19 icon SVG `24×24` nguyên bản.
- **Từ `nôngtrực-qr-—-quản-lý-nông-sản-&-truy-xuất-nguồn-gốc/`**: Copy 5 ảnh sản phẩm thật:
  - `agri_dragonfruit_binhthuan_1797776546396.jpg`
  - `agri_mango_caolanh_1797776544924.jpg`
  - `agri_rice_st25_1797776546878.jpg`
  - `agri_strawberry_dalat_1797776545435.jpg`
  - `agri_tea_thainguyen_1797776548214.jpg`
  vào `vn/src/main/resources/static/images/products/`; port bảng màu `#F7F9F7`, `#FFFFFF`, `#F1F5F2`, `#E2E8E4`, `#141E18`, `#526358`, `#166534`, `#14532D`, font `Plus Jakarta Sans` + `Manrope` + `IBM Plex Mono` (`tabular-nums`), và CSS `@media print` cho in tem QR.

### 5.3 Sitemap MVP
- **Storefront (17 routes):** `/`, `/san-pham`, `/danh-muc/{slug}`, `/san-pham/{slug}`, `/flash-sale`, `/truy-xuat`, `/truy-xuat/{qrToken}`, `/qr/{qrToken}.png`, `/nong-trai`, `/gio-hang`, `/thanh-toan`, `/tai-khoan/don-hang`, `/tai-khoan/don-hang/{orderCode}`, `/tai-khoan/ho-so`, `/dang-nhap`, `/dang-ky`, `/quen-mat-khau`, `/dat-lai-mat-khau` (+ `/sandbox/vnpay/**`, `/payment/vnpay/return`, `/payment/vnpay/ipn`).
- **Admin (10 modules, 4 sidebar groups):**
  - *Tổng quan:* `/admin/dashboard` (REST `/api/admin/dashboard/{summary,charts,alerts}`)
  - *Dữ liệu nền & Kho:* `/admin/danh-muc`, `/admin/san-pham`, `/admin/nong-trai`, `/admin/lo-hang` (4 tab: Lô hàng `H/R/F`, Nhật ký Append-only, Cấp/In Tem QR, Điều chỉnh tồn `FR-082`)
  - *Bán hàng & Vận hành:* `/admin/flash-sale`, `/admin/don-hang`, `/admin/doi-soat`
  - *Hệ thống:* `/admin/cau-hinh`, `/admin/nguoi-dung`

### 5.4 Seed Data & Kiểm thử Tự động (H2)
- **Default seed**: `admin@agritrace.vn` / `Admin@123456`, `khachhang@agritrace.vn` / `User@123456`; 5 danh mục, 6 nông trại GPS thật kèm chứng nhận hợp lệ/hết hạn/sai phạm vi; ~20 nông sản Việt Nam, ~36 SKU, ~45 lô đủ trạng thái (`SAFE`, `NEAR_EXPIRY`, `EXPIRED`, `DISPOSED`, `SOLD_OUT`); nhật ký có `v1 -> v2`; 3–4 Flash Sale; đơn mẫu đủ trạng thái; 1 mục đối soát mẫu.
- **Profile `load-seed`**: Sinh xác định `70 sản phẩm / 180 lô / 400 đơn` rải đều 6 tháng.
- **7 nhóm kiểm thử tự động JUnit 5 + MockMvc trên H2**: (1) Tranh mua đồng thời FEFO, (2) Biên `BR-175` `FRESH` & `STANDARD`, (3) Niềm tin QR `T21`, (4) VNPay `QueryDR` & Đối soát `T22`, (5) `Idempotency` `cart_hash` & giới hạn `PENDING` `T23`, (6) Điều chỉnh tồn `FR-082` + Bàn giao 1 lần + `KPI-006` `T24`, (7) RBAC, IDOR & thu hồi phiên `session_version`.
