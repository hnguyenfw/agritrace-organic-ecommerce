# Task 05 — Marketing Tracking & Analytics Backend

Tài liệu đặc tả ngắn phục vụ tích hợp Dashboard Frontend và viết báo cáo Chương 5, Chương 6.

**Mã nguồn triển khai:**
- [AnalyticsEvent.java](../src/main/java/iostar/vn/analytics/AnalyticsEvent.java)
- [AnalyticsEventRepository.java](../src/main/java/iostar/vn/analytics/AnalyticsEventRepository.java)
- [AnalyticsTrackingService.java](../src/main/java/iostar/vn/analytics/AnalyticsTrackingService.java)
- [AnalyticsWebInterceptor.java](../src/main/java/iostar/vn/analytics/AnalyticsWebInterceptor.java)
- [AnalyticsDataSeeder.java](../src/main/java/iostar/vn/analytics/AnalyticsDataSeeder.java)
- [AdminDashboardService.java](../src/main/java/iostar/vn/dashboard/AdminDashboardService.java)

## 1. Cấu trúc bảng `analytics_events`

Không bổ sung cột Marketing vào bảng `orders`. Toàn bộ sự kiện hành vi và nguồn Traffic (UTM) được lưu tập trung trong 1 bảng `analytics_events`:

| Cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|
| `id` | `BIGINT` | PK, AUTO_INCREMENT | Khóa chính |
| `event_type` | `VARCHAR(24)` | NOT NULL | `PAGE_VIEW`, `PRODUCT_VIEW`, `ADD_TO_CART`, `BEGIN_CHECKOUT`, `PURCHASE` |
| `session_id` | `VARCHAR(64)` | NOT NULL | UUID phiên khách truy cập lưu qua cookie `HttpOnly` `at_vid` (maxAge `86400s`), không tạo `HttpSession` cho khách vãng lai |
| `user_id` | `BIGINT` | NULL | ID khách hàng (nếu đã đăng nhập) |
| `product_id` | `BIGINT` | NULL | ID sản phẩm (`PRODUCT_VIEW`, `ADD_TO_CART`) |
| `order_id` | `BIGINT` | NULL | ID đơn hàng (`BEGIN_CHECKOUT` sau khi đặt đơn và `PURCHASE` khi đơn `COMPLETED`) |
| `page_path` | `VARCHAR(255)` | NULL | Đường dẫn trang / endpoint phát sinh sự kiện |
| `utm_source` | `VARCHAR(80)` | NOT NULL, mặc định Java `'direct'` (`@Builder.Default`) | Nguồn Traffic (`google`, `facebook`, `zalo`, `tiktok`, `blog`, `direct`...) |
| `utm_medium` | `VARCHAR(80)` | NOT NULL, mặc định Java `'none'` (`@Builder.Default`) | Kênh (`organic`, `cpc`, `social`, `referral`, `none`) |
| `utm_campaign` | `VARCHAR(120)` | NULL | Tên chiến dịch UTM (nếu có) |
| `referrer` | `VARCHAR(255)` | NULL | URL trang giới thiệu |
| `device_type` | `VARCHAR(20)` | NOT NULL, mặc định Java `'DESKTOP'` (`@Builder.Default`) | `MOBILE`, `TABLET`, `DESKTOP` (từ `User-Agent`) |
| `is_simulated` | `BOOLEAN` | NOT NULL, mặc định Java `FALSE` (`@Builder.Default`) | `true`: dữ liệu mô phỏng lịch sử; `false`: tương tác thực tế *(các default này đặt qua `@Builder.Default` phía Java, không khai báo DDL SQL `DEFAULT`)* |
| `created_at` | `DATETIME` | NOT NULL | Thời điểm phát sinh sự kiện (với `PURCHASE` = `orders.completed_at`, fallback `LocalDateTime.now(clock)` nếu null) |

**Index:**
- `idx_analytics_type_created (event_type, created_at)`
- `idx_analytics_session_created (session_id, created_at)`
- `idx_analytics_order_type (order_id, event_type)`
- `idx_analytics_utm_created (utm_source, created_at)`

---

## 2. Luồng Tracking & Attribution

1. **Định danh phiên (`session_id`):** [AnalyticsTrackingService.java](../src/main/java/iostar/vn/analytics/AnalyticsTrackingService.java) **không tạo `HttpSession` cho khách ẩn danh** (`request.getSession(false)`), mà lưu UUID và thông tin UTM vào 2 cookie `HttpOnly` (`at_vid`, `at_utm`, maxAge `86400s`), giúp chuỗi sự kiện bền vững qua bước đăng nhập mà vẫn giữ bất biến zero-session cho Guest.
2. **Last Non-Direct Attribution trong phiên:**
   - Nếu URL có `utm_source` → cập nhật `(utm_source, utm_medium, utm_campaign)` vào cookie `at_utm`.
   - Nếu URL không có UTM nhưng phiên đã có nguồn khác `direct` → giữ nguyên nguồn UTM hiện tại của phiên.
   - Nếu phiên chưa có UTM → suy diễn từ `Referer` (`google` → `google/organic`, `facebook/zalo/tiktok` → `social`, `/blog` **chỉ khi host trùng `serverName`** → `blog/referral`, mọi host ngoài khác → `(host, "referral")`), mặc định `direct/none`.
3. **5 điểm ghi nhận sự kiện (tái sử dụng kiến trúc hiện có):**
   - `PAGE_VIEW`: [AnalyticsWebInterceptor.java](../src/main/java/iostar/vn/analytics/AnalyticsWebInterceptor.java) cho các request `GET` trang Storefront (loại trừ `/admin`, `/api`, `/sitemap.xml`, `/robots.txt`, `/qr`, `/ws`, `/error`, `/h2-console`, `/payment`, `/sandbox`, static assets và các request `X-Requested-With: XMLHttpRequest`).
   - `PRODUCT_VIEW`: `StorefrontCatalogController.productDetail(...)`.
   - `ADD_TO_CART`: `CartRestController.addItem(...)`.
   - `BEGIN_CHECKOUT`: `CheckoutController.checkoutPage(...)`; khi `CheckoutController.placeOrder(...)` tạo đơn thành công sẽ gắn `order_id` vào bản ghi `BEGIN_CHECKOUT` chưa liên kết gần nhất của phiên (hoặc tạo bản ghi mới nếu phiên đặt nhiều đơn, không ghi đè đơn trước).
   - `PURCHASE`: `OrderLifecycleService` (`markDelivered` & `confirmCodCollected`) khi đơn chuyển sang `OrderStatus.COMPLETED`. Tra lại `BEGIN_CHECKOUT` theo `order_id` để giữ đúng `session_id` & UTM của khách (fallback `"order-" + order.getId()` nếu không tìm thấy `BEGIN_CHECKOUT`, fallback `LocalDateTime.now(clock)` nếu `completedAt == null`), ghi 1 lần duy nhất (chống trùng theo `(PURCHASE, order_id)`).

---

## 3. Dữ liệu mô phỏng (`AnalyticsDataSeeder`)

- Chỉ sinh dữ liệu lịch sử cho các đơn hàng mô phỏng (`ORD-DEMO-*`, `LOAD-ORD-*`), **không gán nguồn giả cho đơn hàng thực tế (`AT-*`)**.
- Gắn cờ `is_simulated = true` và chạy idempotent (`existsBySimulatedTrue()`).
- Phân bổ tự nhiên trên 5 nguồn (`google/organic`, `facebook/cpc`, `direct/none`, `zalo/social`, `blog/referral`) kèm các phiên duyệt trang không chuyển đổi ở tầng trên của phễu.

---

## 4. Công thức thống kê & API bàn giao cho Dashboard

### Endpoint
`GET /api/admin/dashboard/marketing` (yêu cầu `ROLE_ADMIN`)

**Query Parameters:**
- `from`, `to` (`YYYY-MM-DD`, mặc định 30 ngày gần nhất)
- `utmSource` (tùy chọn, lọc theo nguồn Traffic)
- `dataScope` (`ALL` | `REAL` | `SIMULATED`, mặc định `ALL`)

### Công thức tính
- **Phễu chuyển đổi 5 bước (`funnelStages`):** Đếm **số phiên duy nhất** đạt tuần tự từng mốc trong cùng phiên (`PAGE_VIEW` → `PRODUCT_VIEW` → `ADD_TO_CART` → `BEGIN_CHECKOUT` → `PURCHASE`), đảm bảo đơn điệu giảm và tỷ lệ chuyển đổi luôn nằm trong `[0%, 100%]`.
- **Thống kê theo nguồn Traffic (`trafficSources`):**
  - `sessions`: số phiên duy nhất có sự kiện thuộc `utm_source`.
  - `purchaseSessions`: số phiên duy nhất phát sinh `PURCHASE`.
  - `completedOrders`: số đơn `COMPLETED` duy nhất được quy cho `utm_source`.
  - `conversionRatePercent`: `(purchaseSessions / sessions) * 100` (làm tròn 2 chữ số thập phân).
  - `netRevenueVnd`: tổng `orders.subtotal_vnd` (doanh thu thuần **không bao gồm phí vận chuyển**) của các đơn `COMPLETED` thuộc nguồn đó, khớp với KPI-001.
