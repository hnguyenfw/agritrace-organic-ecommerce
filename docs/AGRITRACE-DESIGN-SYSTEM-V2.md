# AgriTrace Design System v2 (Ocado Inspired)

> Tài liệu chuẩn hóa Design Tokens, kiến trúc CSS, bộ component dùng chung, DOM Contract và hướng dẫn tái sử dụng cho `FE-03` (Blog & Recipe) và các giai đoạn redesign tiếp theo.

---

## 1. Kiến trúc CSS & Quy ước đặt tên

Để đảm bảo **không làm hỏng các trang Storefront chưa migrate** (Catalog, Product Detail, Cart, Checkout, Trace Passport, Orders...), CSS v2 được nạp **sau** `storefront.css` và dùng tiền tố `.at-*` (AgriTrace v2) tách biệt hoàn toàn với class cũ:

| File | Vai trò |
|---|---|
| [static/css/storefront.css](../src/main/resources/static/css/storefront.css) | CSS kế thừa cho các trang Storefront chưa redesign *(không xóa hàng loạt)* |
| [static/css/v2/tokens.css](../src/main/resources/static/css/v2/tokens.css) | Toàn bộ CSS Custom Properties (`--at-*`), `.at-container` (max `1440px`), `.at-editorial-font` |
| [static/css/v2/components.css](../src/main/resources/static/css/v2/components.css) | Button, Input/Select, Badge, Responsive Grids, Product Card, Category Card, Blog Card, Breadcrumb, Pagination, Empty/Error/Loading States |
| [static/css/v2/layout.css](../src/main/resources/static/css/v2/layout.css) | Global Header 3 tầng, Global Footer, Mobile Navigation Dialog, Cart Drawer, Toast |
| [static/css/v2/home.css](../src/main/resources/static/css/v2/home.css) | Các section đặc thù của Homepage (Hero, Flash Sale strip, Farm/QR section) |
| [static/css/v2/blog.css](../src/main/resources/static/css/v2/blog.css) | Editorial Blog Home (`/blog`), Recipe Magazine Hub (`/blog?type=RECIPE`), Article Listing, Recipe/Article Detail (`/blog/{slug}`), Admin Preview Banner, Share Bar và dải Sản phẩm liên quan (`#related-products`) |
| [static/css/v2/post-purchase.css](../src/main/resources/static/css/v2/post-purchase.css) | Styles cho Đánh giá sản phẩm, Khiếu nại đơn hàng và modal hậu mãi trên Storefront (1300+ dòng, nạp tại [layout/storefront.html](../src/main/resources/templates/layout/storefront.html)) |

### Quy ước BEM rút gọn
- Block: `.at-<component>` (ví dụ `.at-product-card`, `.at-btn`, `.at-badge`).
- Element: `.at-<component>-<part>` (ví dụ `.at-product-title`, `.at-product-pricing`).
- Modifier: `.at-<component>--<state>` (ví dụ `.at-btn--primary`, `.at-badge--sale`, `.at-product-card--oos`).
- **Hạn chế tuyệt đối `style="..."` inline** trong các template đã migrate.

---

## 2. Design Tokens (`css/v2/tokens.css`)

### 2.1 Bảng màu

| Token | Giá trị | Mục đích |
|---|---|---|
| `--at-primary` | `#174B3B` | Thương hiệu chính, nút Primary, Announcement Bar, Footer |
| `--at-primary-hover` | `#123B2E` | Trạng thái hover của nút/liên kết Primary |
| `--at-secondary` | `#2C9C71` | Nút Secondary, điểm nhấn thương hiệu, icon xác nhận |
| `--at-secondary-hover` | `#23815D` | Trạng thái hover của nút/liên kết Secondary |
| `--at-soft-green` | `#EDF7F1` | Nền nhẹ danh mục, trạng thái hover, badge còn hàng |
| `--at-surface` | `#FFFFFF` | Nền thẻ, header, drawer, modal |
| `--at-canvas` | `#F7F8F5` | Nền trang chính |
| `--at-text` | `#202820` | Chữ chính (độ tương phản cao trên `#FFFFFF` và `#F7F8F5`) |
| `--at-text-muted` | `#526056` | Chữ phụ, metadata, mô tả ngắn |
| `--at-text-soft` | `#6A786E` | Chữ phụ nhẹ, placeholder, caption |
| `--at-border` | `#DDE4DD` | Viền thẻ và đường chia nhẹ |
| `--at-border-strong` | `#B9C7BC` | Viền nhấn khi focus/hover hoặc phân tách rõ |
| `--at-sale` | `#C62828` | Giá Flash Sale, badge giảm giá, trạng thái hết hàng/lỗi |
| `--at-sale-bg` | `#FDECEC` | Nền nhẹ cho badge giảm giá / hết hàng / cảnh báo lỗi |
| `--at-warning-bg` | `#FFF1D6` | Nền khu vực Flash Sale cận hạn, badge cận hạn, banner xem trước & công thức |
| `--at-warning-text` | `#7A4B00` | Chữ tương phản trên nền `--at-warning-bg` |
| `--at-warning-border` | `#F2D29B` | Viền khu vực/banner cảnh báo `--at-warning-bg` |

### 2.2 Typography & Layout

- **Font chính (`--at-font-sans`):** `Be Vietnam Pro`
- **Font editorial cho Blog (`--at-font-editorial`):** `Lora` (dùng class `.at-editorial-font` hoặc tự động áp cho `.at-blog-title`)
- **Scale chữ:**
  - Hero Heading: `clamp(2.25rem, 3.2vw, 2.75rem)` (`36–44px`)
  - Page Heading: `clamp(1.75rem, 2.4vw, 2rem)` (`28–32px`)
  - Section Heading: `clamp(1.375rem, 1.8vw, 1.5rem)` (`22–24px`)
  - Product Name: `15px` (`--at-text-product`)
  - Product Price: `clamp(1.125rem, 1.4vw, 1.375rem)` (`18–22px`)
  - Body: `15px` (`--at-text-body`)
  - Caption: `12px` (`--at-text-caption`)
- **Spacing scale:** `4px`, `8px`, `12px`, `16px`, `24px`, `32px`, `48px` (`--at-space-1` đến `--at-space-12`).
- **Radii & Controls:** Card `8px`, Button/Input `6px`, chiều cao control chính tối thiểu `44px`, khoảng cách thẻ `16px`, container tối đa `1440px`.
- **Elevation (Shadow tokens):** `--at-shadow-xs` (`0 1px 2px rgba(23, 75, 59, 0.06)`), `--at-shadow-sm` (`0 4px 12px rgba(23, 75, 59, 0.08)`), `--at-shadow-md` (`0 10px 28px rgba(23, 75, 59, 0.14)`).
- **Z-index layers:** `--at-z-header: 40`, `--at-z-dropdown: 50`, `--at-z-drawer: 80`, `--at-z-toast: 100`.

### 2.3 Responsive Breakpoints

| Viewport | `.at-product-grid` | `.at-blog-grid` | `.at-cat-grid` |
|---|---|---|---|
| Dưới `640px` (Mobile baseline `360px`) | 2 cột | 1 cột | 2 cột |
| `640px – 959px` | 3 cột | 2 cột | 3 cột |
| `960px – 1199px` | 4 cột | 3 cột | 5 cột |
| Từ `1200px` | 5 cột | 3 cột | 6 cột |

---

## 3. Bộ Component dùng chung

| Component | Class / Fragment | Trạng thái hỗ trợ |
|---|---|---|
| **Button** | `.at-btn`, `--primary`, `--secondary`, `--outline`, `--sale`, `--sm`, `--block` | Default, Hover, Focus-visible, `:disabled` |
| **Form Controls** | `.at-input`, `.at-select`, `.at-search-form` | Focus ring, placeholder, chiều cao `>= 44px` |
| **Badge** | `.at-badge`, `--sale`, `--near-expiry`, `--in-stock`, `--out-of-stock`, `--fresh`, `--recipe`, `--article` | Giá sốc, cận hạn, tồn kho, loại bài viết |
| **Product Card** | [fragments/product-card.html](../src/main/resources/templates/fragments/product-card.html) `:: standardCard(p, skuMeta)` & `flashSaleCard(fs, saleAvailable)` | Thường, Flash Sale cận hạn, Tạm hết hàng, thiếu ảnh (fallback SVG), tên dài (2-line clamp), 1 SKU (quick-add) vs nhiều SKU (`Chọn quy cách`) |
| **Category Card** | `.at-category-card` | Có ảnh / fallback icon lá |
| **Blog Card** | `.at-blog-card` | `ARTICLE` / `RECIPE`, font tiêu đề `Lora`, excerpt 2 dòng |
| **Navigation Helpers** | `.at-breadcrumb`, `.at-pagination` | Dùng cho Catalog, Blog List, Blog Detail |
| **System States** | `.at-state-box`, `.at-state-box--error`, `.at-skeleton` | Loading, Empty State, Error State |

---

## 4. DOM Contract bắt buộc (tương thích `storefront.js`)

Khi xây dựng hoặc mở rộng bất kỳ trang nào sử dụng [layout/storefront.html](../src/main/resources/templates/layout/storefront.html), **phải giữ nguyên** các hook sau:
- `body[data-authenticated]`, `body[data-user-id]`, `body[data-is-admin]` *(dùng cho [support-widget.js](../src/main/resources/static/js/support-widget.js) phân nhánh Guest / Customer / Admin)*
- `#open-mobile-menu`, `#close-mobile-menu`, `#mobile-menu-dialog`
- `#open-cart-drawer`, `#close-cart-drawer`, `#cart-drawer-backdrop`, `#cart-drawer-body`
- `#header-cart-count`, `#drawer-cart-count`, `#drawer-cart-subtotal`
- `#app-toast`
- Các nút quick-add dùng `data-quick-add="1"` kèm `data-sku-id`, `data-sale-type`, `data-flash-sale-id`, `data-qty`, `data-price`, `data-product-name`, `data-variant-name`, `data-unit`, `data-image-url`, `data-product-slug`, `data-delivery-group`, `data-weight-grams`.

---

## 5. Kiến trúc giao diện `FE-03` (Blog & Recipe) đã triển khai

1. **Blog Home (`/blog` — `viewMode = BLOG_HOME`):**
   - Khối khám phá chủ đề `.at-blog-discovery` (cột trái giới thiệu `Công thức nấu ăn` kèm ảnh bìa động + cột phải lưới 2×2 các chuyên mục Blog động).
   - Khối `Bài viết mới nhất` (`.at-blog-latest-band` + `.at-blog-row-card` 2 cột desktop, 1 cột mobile) có phân trang `.at-pagination`.
2. **Recipe Magazine Hub (`/blog?type=RECIPE` — `viewMode = RECIPE_HUB`):**
   - Banner tạp chí `.at-recipe-banner` kèm thanh lọc chuyên mục con `.at-recipe-subnav`.
   - 5 section linh hoạt hoàn toàn từ dữ liệu thật: `Hôm nay nấu gì?` (`.at-recipe-quick-grid`), `Món ngon từ nông sản Việt` (`.at-recipe-story`), `Những món chúng tôi yêu thích` (`.at-recipe-fav-grid`), `Ăn theo mùa` (`.at-recipe-seasonal-grid` từ danh mục sản phẩm thật), và `Công thức mới nhất` (`.at-recipe-latest-grid` + phân trang).
3. **Article / Category Listing (`/blog?category=...` hoặc `/blog?type=ARTICLE` — `viewMode = ARTICLE_LIST`):**
   - Tái sử dụng `.at-blog-filter-bar`, `.at-blog-latest-grid`, `.at-blog-row-card`, `.at-state-box` và `.at-pagination`.
4. **Recipe Detail & Article Detail (`/blog/{slug}`):**
   - **Recipe:** Hero 2 cột `.at-detail-hero` (ảnh món ăn + hộp thông tin `.at-recipe-info-box` nền `--at-soft-green` chứa mô tả, `prepTimeMinutes`, `cookTimeMinutes`, `servings`, CTA `Xem nguyên liệu có tại AgriTrace` cuộn tới `#related-products`), 2 cột `Nguyên liệu` & `Cách thực hiện` (`.at-recipe-columns`, số bước `.at-step-num`).
   - **Article:** Cột đọc `.at-article-wrap` tối đa `820px`, font tiêu đề `Lora`, nội dung HTML an toàn `.at-article-content`.
   - **Sản phẩm liên quan (`#related-products`):** `.at-related-band` + `.at-related-grid` (3 cột desktop, 1 cột mobile), phân biệt `Còn hàng` và `Tạm hết hàng`, ẩn sản phẩm `INACTIVE`.
5. **Admin Blog (`/admin/blog`, `/admin/blog/{id}`, `/admin/blog/{id}/preview`):**
   - Dùng 100% Admin Design System ([layout/admin.html](../src/main/resources/templates/layout/admin.html), [admin.css](../src/main/resources/static/css/admin.css)) + [admin-blog.js](../src/main/resources/static/js/admin-blog.js) gọi trực tiếp API BE-03 (`/api/admin/blog/**`).
   - Template [storefront/blog-detail.html](../src/main/resources/templates/storefront/blog-detail.html) dùng hoàn toàn class `.at-*` (`.at-preview-banner`, `.at-share-bar`, `.at-share-bar__label`, `.at-btn`) — không còn inline `style="..."` hoặc class cũ `.btn`/`.text-xs`.
