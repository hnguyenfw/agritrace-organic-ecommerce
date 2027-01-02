# [BE-03] Blog Management & Technical SEO — API Contract bàn giao FE-03

- **Issue:** `#14` (`BE-03`) | **Package:** `iostar.vn.blog` | **Branch:** `feature/BE-03-blog-management-seo`
- **Tái sử dụng:** `BlogCategoryRepository`, `BlogPostRepository`, `BlogPostProductRepository` (DB-03), `StorageGateway` (`upload(file, "blog")`), `InventoryService.getRegularAvailableMapForSkus(...)`, `SlugUtil`, `AuditService`.
- **Mã nguồn triển khai:**
  - [BlogService.java](../src/main/java/iostar/vn/blog/BlogService.java)
  - [BlogHtmlSanitizer.java](../src/main/java/iostar/vn/blog/BlogHtmlSanitizer.java)
  - [TechnicalSeoService.java](../src/main/java/iostar/vn/blog/TechnicalSeoService.java)
  - [BlogPublicApiController.java](../src/main/java/iostar/vn/blog/BlogPublicApiController.java)
  - [BlogAdminApiController.java](../src/main/java/iostar/vn/blog/BlogAdminApiController.java)
  - [BlogDtos.java](../src/main/java/iostar/vn/blog/BlogDtos.java)
  - [StorefrontBlogController.java](../src/main/java/iostar/vn/web/StorefrontBlogController.java)
  - [AdminBlogViewController.java](../src/main/java/iostar/vn/web/AdminBlogViewController.java)
- **Không dùng Scheduler:** Bài hẹn giờ tự động ẩn/hiện dựa trên truy vấn `status = PUBLISHED AND published_at IS NOT NULL AND published_at <= now`.

---

## 1. Public Blog API (`/api/blog/**` — `permitAll`)

| Endpoint | Tham số | Mô tả |
|---|---|---|
| `GET /api/blog/categories` | *(none)* | Danh sách chuyên mục `active = true`, sắp xếp theo tên tăng dần. |
| `GET /api/blog/posts` | `categorySlug`, `postType` (`ARTICLE`/`RECIPE`), `page` (`0`), `size` (`10`, tối đa `50`) | Danh sách phân trang bài công khai (`PUBLISHED` & `publishedAt <= now`), sắp xếp ổn định `publishedAt DESC, id DESC`. Khi `categorySlug` không tồn tại hoặc không `active`, trả danh sách rỗng nhưng vẫn giữ nguyên `page`/`size` đã chuẩn hóa từ request. |
| `GET /api/blog/posts/{slug}` | `slug` | Chi tiết bài công khai kèm `seo` (title, description, canonicalUrl, Open Graph, `jsonLd` chuẩn `BlogPosting` hoặc `Recipe`) và `relatedProducts` đã lọc. Trả `404` nếu là `DRAFT`, `ARCHIVED` hoặc `publishedAt > now`. |
| `GET /api/blog/products/{productId}/posts` | `productId` | Danh sách bài viết/công thức công khai liên quan đến sản phẩm (dùng gắn trên trang chi tiết sản phẩm). |

### Quy tắc hiển thị `relatedProducts` cho FE-03
- Sản phẩm **`INACTIVE`**: **không xuất hiện** trong API công khai.
- Sản phẩm **`ACTIVE` hết hàng** (`availableQty == 0`): **vẫn hiển thị** kèm `outOfStock: true`, `stockLabel: "Tạm hết hàng"`, `purchasable: false` (FE-03 giữ link `/san-pham/{slug}`, gắn nhãn `Tạm hết hàng` và khóa nút mua nhanh).
- Sản phẩm **`ACTIVE` còn hàng**: `outOfStock: false`, `stockLabel: "Còn hàng"`, `purchasable: true`, `minPriceVnd` là giá SKU thấp nhất.

---

## 2. Admin Blog API (`/api/admin/blog/**` — `@PreAuthorize("hasRole('ADMIN')")`)

| Endpoint | Method | Mô tả |
|---|---|---|
| `/api/admin/blog/categories` | `GET`, `POST` | Danh sách tất cả chuyên mục / Tạo chuyên mục mới (auto-slug duy nhất). |
| `/api/admin/blog/categories/{id}` | `PUT`, `DELETE` | Cập nhật / Xóa chuyên mục (`409` nếu đang có bài viết tham chiếu). |
| `/api/admin/blog/posts` | `GET`, `POST` | Lọc phân trang theo `status`, `categoryId`, `postType` / Tạo bài viết mới (`ARTICLE` hoặc `RECIPE`). |
| `/api/admin/blog/posts/{id}` | `GET`, `PUT` | Xem chi tiết (kể cả `DRAFT`/`ARCHIVED`, kèm sản phẩm `INACTIVE` với `stockLabel: "Ngừng kinh doanh"` để Admin quản lý) / Cập nhật bài viết & danh sách `relatedProducts`. |
| `/api/admin/blog/posts/{id}/publish` | `POST` | Xuất bản bài viết (kiểm tra ràng buộc `RECIPE`, tự đặt `publishedAt = now` nếu đang trống). |
| `/api/admin/blog/posts/{id}/archive` | `POST` | Lưu trữ/ẩn bài viết (`ARCHIVED`). |
| `/api/admin/blog/upload-cover` | `POST` (`multipart/form-data`, field `file`) | Tải ảnh đại diện qua `StorageGateway.upload(file, "blog")`, trả về `{"url": "..."}`. |

### Quy tắc validate & bảo mật
- **Stored XSS:** [BlogHtmlSanitizer.java](../src/main/java/iostar/vn/blog/BlogHtmlSanitizer.java) tự động loại bỏ các thẻ nguy hiểm `<script>`, `<style>`, `<iframe>`, `<object>`, `<embed>`, `<form>`, `<svg>`, `<math>`, `<noscript>`, `<input>`, `<button>`, `<textarea>`, `<select>`, `<meta>`, `<link>`, `<base>`, thuộc tính `on*=` và **viết lại** giao thức nguy hiểm (`javascript:`, `vbscript:`, `data:text/html`) trong `href`/`src`/`action` thành `#blocked:` trước khi lưu DB.
- **`ARTICLE`:** luôn ép `recipeData = null`.
- **`RECIPE` khi xuất bản (`PUBLISHED`):** bắt buộc `servings > 0`, `prepTimeMinutes >= 0`, `cookTimeMinutes >= 0`, `ingredients` & `instructions` không rỗng, và có `coverImageUrl` hợp lệ.
- **Audit Log:** mọi thao tác tạo/sửa/xóa/xuất bản/ẩn/upload ảnh đều ghi `AuditService` (`module = "BLOG"`).

---

## 3. Technical SEO Endpoints (`permitAll`)
- **`GET /sitemap.xml`** (`application/xml`): gồm trang công khai tĩnh (bao gồm `/blog`), danh mục `active`, sản phẩm `ACTIVE` thuộc danh mục `active` (giữ cả sản phẩm hết hàng, loại `INACTIVE` và loại sản phẩm thuộc danh mục `inactive`) và bài Blog `PUBLISHED` có `publishedAt <= now` (loại `DRAFT`/`ARCHIVED`/hẹn giờ).
- **`GET /robots.txt`** (`text/plain`): `Allow: /`, chặn `/admin/`, `/api/`, `/tai-khoan/`, `/thanh-toan/`, `/gio-hang/`, `/dang-nhap`, `/dang-ky`, `/h2-console/`, và khai báo `Sitemap: {baseUrl}/sitemap.xml`.
- **Product Technical SEO (`TechnicalSeoService.buildProductSeo(...)`):** sinh metadata SEO, canonical URL, Open Graph và JSON-LD (`Product` + `BreadcrumbList` + `AggregateRating`) cho trang chi tiết sản phẩm (`/san-pham/{slug}`).
