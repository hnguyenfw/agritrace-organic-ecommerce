# Frontend Redesign Audit & FE-03 Preparation (`AgriTrace`)

> **Mục tiêu giai đoạn chuẩn bị:** Kiểm kê toàn bộ màn hình, modal, drawer, trạng thái UI, component dùng chung, CSS/JS hiện tại và hoàn thiện lớp logic MVC cho `FE-03` **trước khi duyệt bản thiết kế và viết CSS redesign theo phong cách Ocado**. Không thay đổi nghiệp vụ Backend, Database hay kiến trúc hiện tại.

---

## 1. Tổng quan tài sản Frontend hiện có

| Nhóm | Số file | Chi tiết |
|---|---:|---|
| **Layouts dùng chung** | 2 | `templates/layout/storefront.html` (8.5 KB), `templates/layout/admin.html` (14.3 KB) |
| **Fragments dùng chung** | 1 | `templates/fragments/icons.html` (1 SVG `fieldscape` + 19 icon 24×24 dùng `th:replace`) |
| **Storefront templates (hiện có)** | 18 | `templates/storefront/*.html` (Home, Catalog, Product Detail, Flash Sale, Farms, Trace, Cart, Checkout, Orders, Profile, Auth, VNPay) |
| **Storefront templates (FE-03 skeleton)** | 2 | `templates/storefront/blog-list.html`, `templates/storefront/blog-detail.html` *(mới thêm, chưa áp CSS redesign)* |
| **Admin templates (hiện có)** | 11 | `templates/admin/*.html` (Dashboard, Categories, Products, Farms, Batches, Flash Sales, Orders, Order Detail, Reconciliation, Settings, Users) |
| **Admin templates (FE-03 skeleton)** | 1 | `templates/admin/blog.html` *(mới thêm, chưa áp CSS redesign)* |
| **CSS tự chủ** | 2 | `static/css/storefront.css` (39.3 KB, 217 class), `static/css/admin.css` (25.5 KB, 145 class) |
| **Vanilla JS** | 2 | `static/js/storefront.js` (43.2 KB), `static/js/admin.js` (20.5 KB) |
| **Thư viện ngoài (CDN)** | 2 | `Chart.js 4.4.7` (`layout/admin.html`), `Leaflet` (trang bản đồ nông trại / QR passport) |

---

## 2. Thống kê toàn bộ màn hình & trạng thái giao diện

### 2.1 Storefront (20 màn hình — 18 hiện có + 2 FE-03)

| # | Màn hình / Template | Route | Controller | Trạng thái UI cần thiết kế khi redesign |
|---:|---|---|---|---|
| 1 | `storefront/home.html` | `/` | `StorefrontCatalogController` | Hero banner, Flash Sale countdown/empty, Featured products, Out-of-stock badge (`Tạm hết hàng`), Farm showcase |
| 2 | `storefront/catalog.html` | `/san-pham`, `/danh-muc/{slug}` | `StorefrontCatalogController` | Search/filter bar (`FRESH`/`STANDARD`, giá, còn hàng), Grid sản phẩm, Empty state (`Không tìm thấy`), Out-of-stock card (giữ URL, xếp cuối) |
| 3 | `storefront/product-detail.html` | `/san-pham/{slug}` | `StorefrontCatalogController` | Gallery ảnh, Bộ chọn SKU (mờ SKU hết hàng), Tách thẻ **Giá thường** vs **Flash Sale cận hạn**, Bộ đếm `"Còn có thể chọn thêm: X gói"`, Khóa nút `+`, Nguồn cung theo lô, Toast thêm giỏ |
| 4 | `storefront/flash-sale.html` | `/flash-sale` | `StorefrontFlashSaleController` | Countdown khung giờ, Progress bar suất còn lại, Hạn dùng từng lô, Empty state khi chưa có chiến dịch |
| 5 | `storefront/farms.html` | `/nong-trai` | `StorefrontFarmController` | Danh sách nông trại đối tác, Chứng nhận hợp lệ, Tọa độ/bản đồ, Empty state |
| 6 | `storefront/trace-search.html` | `/truy-xuat` | `PublicTraceController` | Form tra cứu mã lô/QR, Error state khi mã không tồn tại |
| 7 | `storefront/trace-passport.html` | `/truy-xuat/{qrToken}` | `PublicTraceController` | Mobile-first 360px: Status card (`SAFE`/`NEAR_EXPIRY`/`EXPIRED`/`RECALLED` banner đỏ), Nhãn nguồn dữ liệu, Chứng nhận hợp lệ, Bản đồ Leaflet (fallback địa chỉ text), Timeline nhật ký append-only + lịch sử đính chính v1→v2, CTA `"Mua lại sản phẩm này"` / `"Xem sản phẩm tương tự"` (khi `INACTIVE`) |
| 8 | `storefront/cart.html` | `/gio-hang` | `CartController` | Loading state, Empty cart, Dòng thường vs Flash Sale tách riêng, Dòng hết hàng/hết ưu đãi làm mờ + bỏ chọn, Dòng đổi giá kèm nút `"Đồng ý giá mới"`, Summary tạm tính & khối lượng |
| 9 | `storefront/checkout.html` | `/thanh-toan` | `CheckoutController` | Địa chỉ GHN 3 cấp (loading/error), Cảnh báo vùng `FRESH` ngoài nội thành TP.HCM, Chọn `FRESH_SAME_DAY`/`STANDARD_GHN`/`WAREHOUSE_PICKUP`, Lỗi `BR-175`, Chọn COD/VNPay (lưu ý 15 phút), Khóa nút chống nhấn đúp (`idempotency_key`) |
| 10 | `storefront/orders.html` | `/tai-khoan/don-hang` | `CustomerOrderController` | Tabs/lọc trạng thái đơn, 3 badge trạng thái độc lập (Đơn / Thanh toán / Giao hàng), Empty state |
| 11 | `storefront/order-detail.html` | `/tai-khoan/don-hang/{orderCode}` | `CustomerOrderController` | 3 trạng thái độc lập, Timeline lịch sử đơn, Danh sách dòng & lô, Form hủy đơn `PENDING COD` có lý do, Cảnh báo thanh toán đang xác minh |
| 12 | `storefront/profile.html` | `/tai-khoan/ho-so` | `AccountController` | Cập nhật họ tên/SĐT, Đổi mật khẩu, Flash success/error validation |
| 13 | `storefront/login.html` | `/dang-nhap` | `AuthController` | Lỗi sai mật khẩu (`?error`), Tài khoản bị khóa (`?locked`), Đã đăng xuất (`?logout`) |
| 14 | `storefront/register.html` | `/dang-ky` | `AuthController` | Validation inline, Lỗi trùng email, Giữ dữ liệu form khi lỗi |
| 15 | `storefront/forgot-password.html` | `/quen-mat-khau` | `AuthController` | Thông báo chung chống dò email, Validation |
| 16 | `storefront/reset-password.html` | `/dat-lai-mat-khau` | `AuthController` | Token hợp lệ / hết hạn / đã dùng, Validation mật khẩu mới |
| 17 | `storefront/vnpay-return.html` | `/thanh-toan/vnpay-return` | `VnpayCallbackController` | Trạng thái `"Đang xác minh thanh toán"`, Thành công, Thất bại |
| 18 | `storefront/vnpay-sandbox.html` | `/sandbox/vnpay/**` | `VnpaySimulatorController` | 5 nút kịch bản giả lập VNPay (IPN thành công, trễ IPN, hủy, bỏ dở, lệch tiền) |
| 19 | `storefront/blog-list.html` *(FE-03)* | `/blog` | `StorefrontBlogController` | Lọc loại (`ARTICLE`/`RECIPE`) & chuyên mục, Grid bài viết, Phân trang, Empty state |
| 20 | `storefront/blog-detail.html` *(FE-03)* | `/blog/{slug}` | `StorefrontBlogController` | Breadcrumb, Nội dung bài viết, Khối `RecipeData` (khẩu phần, thời gian, nguyên liệu, các bước), Grid sản phẩm liên quan (`Còn hàng` vs `Tạm hết hàng`, ẩn `INACTIVE`), SEO meta/OG/JSON-LD |

### 2.2 Admin Portal (12 màn hình — giữ kiến trúc hiện tại, ngoài phạm vi redesign Ocado Storefront trừ khi duyệt mở rộng)
`admin/dashboard.html`, `admin/categories.html`, `admin/products.html`, `admin/farms.html`, `admin/batches.html`, `admin/flash-sales.html`, `admin/orders.html`, `admin/order-detail.html`, `admin/reconciliation.html`, `admin/settings.html`, `admin/users.html`, và `admin/blog.html` *(FE-03 skeleton)*.

---

## 3. Thống kê toàn bộ Modal, Drawer, Popup, Toast & Banner

| Loại | ID DOM | Vị trí file | Vai trò & JS Hook cần bảo toàn |
|---|---|---|---|
| **Mobile Nav Dialog** | `#mobile-menu-dialog` | `layout/storefront.html` | Mở qua `#open-mobile-menu`, đóng qua `#close-mobile-menu` (`storefront.js`) |
| **Cart Drawer** | `#cart-drawer-backdrop` | `layout/storefront.html` | Mở qua `#open-cart-drawer`, đóng qua `#close-cart-drawer`; body `#cart-drawer-body`, badge `#header-cart-count`, `#drawer-cart-count`, subtotal `#drawer-cart-subtotal` |
| **Storefront Toast** | `#app-toast` | `layout/storefront.html` | Thông báo nhanh (`role="status"`, `aria-live="polite"`) |
| **Admin Sidebar Drawer** | `#admin-sidebar`, `#admin-drawer-overlay` | `layout/admin.html` | Mở qua `#open-admin-drawer`, đóng qua `#close-admin-drawer` (`admin.js`) |
| **Admin Toast & Flash Banners** | `#admin-toast`, `.flash-banner` | `layout/admin.html` | 3 biến thể `flash-success`, `flash-error`, `flash-warn` |
| **Admin Modals (7 `<dialog>`)** | `#recall-batch-modal`, `#correct-log-modal` (`batches.html`); `#revoke-cert-modal` (`farms.html`); `#damage-swap-modal`, `#cancel-order-modal`, `#fail-delivery-modal` (`order-detail.html`); `#refund-modal` (`reconciliation.html`) | `templates/admin/*.html` | Dùng native HTML `<dialog class="admin-modal">`, mở/đóng qua `admin.js` |

---

## 4. Component dùng chung, CSS trùng lặp & Phụ thuộc giữa các trang

### 4.1 Component dùng chung hiện có & đề xuất tách Fragment khi redesign
- **Đã có:** `layout/storefront.html` (topbar, header, footer, mobile nav, cart drawer, toast), `layout/admin.html`, `fragments/icons.html`.
- **Chưa tách fragment (đang lặp HTML giữa nhiều trang — nên tách khi redesign):**
  - **Product Card** (lặp ở `home.html`, `catalog.html`, `flash-sale.html`, và sắp tới `blog-detail.html`).
  - **Pagination Bar** (dùng ở `catalog.html`, `blog-list.html`, `orders.html`).
  - **Status Badge** (`SAFE`/`NEAR_EXPIRY`/`EXPIRED`/`RECALLED`, trạng thái đơn/thanh toán/vận chuyển).
  - **Breadcrumb & Empty State** (lặp ở hầu hết trang storefront).

### 4.2 CSS trùng lặp & điểm yếu cần xử lý khi redesign
1. **39 tên class định nghĩa trùng** giữa `storefront.css` và `admin.css`: `btn`, `btn-primary`, `btn-outline`, `btn-danger`, `btn-sm`, `btn-block`, `card`, `badge`, `badge-*`, `data-table`, `filter-bar`, `breadcrumb`, `field`, `timeline`, `status-box`, `text-muted/soft/danger/sm/xs`, `mt-1..4`, `mb-2..4`, `sr-only`. *(Hai file tách biệt theo layout nên không đè nhau ở runtime, nhưng khó bảo trì đồng bộ token.)*
2. **Inline `style="..."` rải rác trên toàn bộ 31 template (~220+ thuộc tính inline):** nhiều nhất tại `trace-passport.html` (21), `home.html` (18), `order-detail.html` (17), `layout/storefront.html` (13), `checkout.html` (10), `vnpay-return.html` (10) — khi redesign Ocado cần chuyển toàn bộ sang CSS utility/component class để dễ đổi theme.
3. **Breakpoints chưa thống nhất trong `storefront.css`:** đang dùng tới **9 mức `@media`** khác nhau (`480px`, `560px`, `640px`, `700px`, `768px`, `900px`, `960px`, `1024px`, `1200px`). Khi redesign nên gom về 3–4 breakpoint chuẩn (`360px` base, `640px`, `960px`, `1200px`).
4. **Design tokens hiện tại (chưa đổi — chờ duyệt Ocado design):**
   - Storefront: `#fbfdf9` canvas, `#edf7f1` mint-soft, `#174b3b` forest, `#2c9c71` emerald, `#f29b65` peach; Font `Be Vietnam Pro` + `Lora`.
   - Admin: `#F7F9F7` canvas, `#166534` accent; Font `Plus Jakarta Sans` + `Manrope` + `IBM Plex Mono`.

### 4.3 Phụ thuộc JS ↔ DOM bắt buộc phải giữ nguyên khi redesign
- **`storefront.js` (43 KB)** gắn trực tiếp với:
  - `body[data-authenticated]`, `body[data-user-id]` (đồng bộ giỏ Guest `localStorage` → `/api/cart/sync/merge` khi đăng nhập).
  - Header & Cart Drawer: `#open-mobile-menu`, `#close-mobile-menu`, `#mobile-menu-dialog`, `#open-cart-drawer`, `#close-cart-drawer`, `#cart-drawer-backdrop`, `#cart-drawer-body`, `#header-cart-count`, `#drawer-cart-count`, `#drawer-cart-subtotal`, `#app-toast`.
  - Cart & Product Detail: `/api/cart`, `/api/cart/items`, `/api/cart/items/{id}/select`, `/api/cart/items/{id}/acknowledge-price`, `/api/products/{id}/availability` cùng các `data-cart-*` attributes.
  - Checkout: `/api/shipping/provinces`, `/api/shipping/districts`, `/api/shipping/wards`, `/api/shipping/quote`, `/api/checkout/orders` (kèm `idempotency_key` & CSRF từ `/api/csrf`).
- **`admin.js` (20 KB)** gắn với `/api/csrf`, `/api/admin/dashboard/{summary,charts,alerts}`, `#admin-sidebar`, `#admin-drawer-overlay`, `#open-admin-drawer`, `#close-admin-drawer`, `#admin-toast`, và 7 `<dialog class="admin-modal">`.

---

## 5. Phần logic FE-03 đã chuẩn bị sẵn (chưa redesign CSS)

- **MVC Controllers mới:**
  - `StorefrontBlogController` (`GET /blog`, `GET /blog/{slug}`): binding chuyên mục, lọc `category` & `type` (`ARTICLE`/`RECIPE`), phân trang `PostPageDto`, chi tiết bài viết + `RecipeData` (`totalTimeMinutes`), `relatedProducts` (`ACTIVE` còn hàng / `ACTIVE` hết hàng `"Tạm hết hàng"` / ẩn `INACTIVE`), metadata SEO và chuỗi JSON-LD `jsonLdScript`.
  - `AdminBlogViewController` (`GET /admin/blog`, `GET /admin/blog/{id}` — `@PreAuthorize("hasRole('ADMIN')")`): binding danh sách bài viết phân trang/lọc, danh mục, danh sách sản phẩm liên kết và bài viết đang sửa.
- **SEO `<head>` trong `layout/storefront.html`:** bổ sung có điều kiện `<meta name="description">`, `<link rel="canonical">`, `<meta property="og:*">`, và `<script type="application/ld+json">` (chỉ render khi trang truyền `seo`/`jsonLdScript`, không ảnh hưởng 18 trang hiện có).
- **Templates skeleton chức năng:** `storefront/blog-list.html`, `storefront/blog-detail.html`, `admin/blog.html` — sẵn sàng để áp giao diện chính thức ngay khi bản thiết kế Ocado được duyệt.

---

## 6. Checklist đề xuất trước khi bắt đầu CSS Redesign (chờ duyệt)
- [ ] Duyệt bộ Design Tokens phong cách Ocado (bảng màu, typography, spacing, radius, 4 breakpoint chuẩn).
- [ ] Duyệt wireframe/layout mới cho Header (có link `Blog`), Footer, Product Card, Cart Drawer, Blog List & Blog Detail (kèm Recipe Card).
- [ ] Quyết định phạm vi redesign: chỉ **Storefront (20 trang)** hay bao gồm cả **Admin Blog UI** (`/admin/blog`).
- [ ] Bật lại link `Blog` trên menu `layout/storefront.html` và `layout/admin.html` sau khi hoàn thiện giao diện chính thức của `FE-03`.
