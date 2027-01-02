# [DB-03] Blog & SEO Database — Data Dictionary, ERD & BE-03 Handoff

- **Issue:** `#10` (`DB-03`) | **Package:** `iostar.vn.blog` | **Branch:** `feature/DB-03-blog-seo-database`
- **Cơ chế quản lý schema:** JPA/Hibernate (`spring.jpa.hibernate.ddl-auto=update` trên MySQL 8, `create-drop` trên H2 `MODE=MySQL`), dùng `Long` ID với `GenerationType.IDENTITY` đồng nhất với toàn bộ entity hiện có (`User`, `Product`, `Category`, `Order`).
- **Mã nguồn Entities & Repositories:**
  - [BlogCategory.java](../src/main/java/iostar/vn/blog/BlogCategory.java), [BlogCategoryRepository.java](../src/main/java/iostar/vn/blog/BlogCategoryRepository.java)
  - [BlogPost.java](../src/main/java/iostar/vn/blog/BlogPost.java), [BlogPostRepository.java](../src/main/java/iostar/vn/blog/BlogPostRepository.java)
  - [BlogPostProduct.java](../src/main/java/iostar/vn/blog/BlogPostProduct.java), [BlogPostProductRepository.java](../src/main/java/iostar/vn/blog/BlogPostProductRepository.java)
  - [RecipeData.java](../src/main/java/iostar/vn/blog/RecipeData.java), [BlogPostType.java](../src/main/java/iostar/vn/blog/BlogPostType.java), [BlogPostStatus.java](../src/main/java/iostar/vn/blog/BlogPostStatus.java)

---

## 1. Sơ đồ quan hệ (ERD)

```mermaid
erDiagram
    users ||--o{ blog_posts : "authors (author_id)"
    blog_categories ||--o{ blog_posts : "categorizes (category_id)"
    blog_posts ||--o{ blog_post_products : "links (post_id)"
    products ||--o{ blog_post_products : "referenced_by (product_id)"

    blog_categories {
        BIGINT id PK
        VARCHAR_100 name
        VARCHAR_150 slug UK
        VARCHAR_500 description
        BOOLEAN active
        DATETIME created_at
        DATETIME updated_at
    }

    blog_posts {
        BIGINT id PK
        BIGINT author_id FK
        BIGINT category_id FK
        VARCHAR_255 title
        VARCHAR_255 slug UK
        VARCHAR_500 excerpt
        LONGTEXT content
        VARCHAR_500 cover_image_url
        VARCHAR_255 cover_image_alt
        VARCHAR_20 post_type
        JSON recipe_data
        VARCHAR_20 status
        VARCHAR_255 seo_title
        VARCHAR_320 meta_description
        DATETIME created_at
        DATETIME updated_at
        DATETIME published_at
    }

    blog_post_products {
        BIGINT id PK
        BIGINT post_id FK
        BIGINT product_id FK
        INT display_order
    }
```

---

## 2. Data Dictionary

### 2.1 Bảng `blog_categories` (`BlogCategory`)
| Cột | Kiểu SQL (MySQL 8 / H2) | Null | Ràng buộc / Ghi chú |
|---|---|---|---|
| `id` | `BIGINT AUTO_INCREMENT` | NO | PK (`GenerationType.IDENTITY`) |
| `name` | `VARCHAR(100)` | NO | Tên chuyên mục Blog |
| `slug` | `VARCHAR(150)` | NO | `UNIQUE` (`uk_blog_categories_slug`) |
| `description` | `VARCHAR(500)` | YES | Mô tả ngắn chuyên mục |
| `active` | `BOOLEAN` | NO | Mặc định `true` |
| `created_at` | `DATETIME` | NO | Thời điểm tạo (UTC+7) |
| `updated_at` | `DATETIME` | NO | Thời điểm cập nhật gần nhất |

### 2.2 Bảng `blog_posts` (`BlogPost`)
| Cột | Kiểu SQL (MySQL 8 / H2) | Null | Ràng buộc / Ghi chú |
|---|---|---|---|
| `id` | `BIGINT AUTO_INCREMENT` | NO | PK (`GenerationType.IDENTITY`) |
| `author_id` | `BIGINT` | NO | FK → `users(id)`, index `idx_blog_posts_author`, **không cascade REMOVE** |
| `category_id` | `BIGINT` | NO | FK → `blog_categories(id)`, **không cascade REMOVE** |
| `title` | `VARCHAR(255)` | NO | Tiêu đề bài viết / công thức |
| `slug` | `VARCHAR(255)` | NO | `UNIQUE` (`uk_blog_posts_slug`) |
| `excerpt` | `VARCHAR(500)` | YES | Tóm tắt hiển thị ở danh sách / fallback meta description |
| `content` | `LONGTEXT` | NO | Nội dung chính (hoặc phần giới thiệu cho `RECIPE`) |
| `cover_image_url` | `VARCHAR(500)` | YES | Ảnh đại diện / Open Graph / Recipe rich results |
| `cover_image_alt` | `VARCHAR(255)` | YES | Alt text hỗ trợ SEO & accessibility |
| `post_type` | `VARCHAR(20)` | NO | Enum STRING: `ARTICLE`, `RECIPE` |
| `recipe_data` | `JSON` | YES | Ánh xạ `@JdbcTypeCode(SqlTypes.JSON)` → `RecipeData`; `NULL` với `ARTICLE` và `RECIPE DRAFT` |
| `status` | `VARCHAR(20)` | NO | Enum STRING: `DRAFT`, `PUBLISHED`, `ARCHIVED` |
| `seo_title` | `VARCHAR(255)` | YES | Tiêu đề SEO tùy chỉnh (fallback về `title`) |
| `meta_description` | `VARCHAR(320)` | YES | Mô tả SEO tùy chỉnh (fallback về `excerpt`) |
| `created_at` | `DATETIME` | NO | Thời điểm tạo |
| `updated_at` | `DATETIME` | NO | Thời điểm cập nhật |
| `published_at` | `DATETIME` | YES | Thời điểm xuất bản; công khai khi `status = PUBLISHED AND published_at IS NOT NULL AND published_at <= now` |

**Indexes trên `blog_posts`:**
- `uk_blog_posts_slug (slug)`
- `idx_blog_posts_status_published (status, published_at)`
- `idx_blog_posts_cat_status_pub (category_id, status, published_at)`
- `idx_blog_posts_author (author_id)`

### 2.3 Bảng `blog_post_products` (`BlogPostProduct`)
| Cột | Kiểu SQL (MySQL 8 / H2) | Null | Ràng buộc / Ghi chú |
|---|---|---|---|
| `id` | `BIGINT AUTO_INCREMENT` | NO | PK (`GenerationType.IDENTITY`) |
| `post_id` | `BIGINT` | NO | FK → `blog_posts(id)`, **không cascade REMOVE** |
| `product_id` | `BIGINT` | NO | FK → `products(id)` (không liên kết `ProductSku`, không sao chép giá/tồn), index `idx_blog_post_products_product` |
| `display_order` | `INT` | NO | Thứ tự hiển thị sản phẩm trên bài viết (mặc định `0`) |

**Unique & Index trên `blog_post_products`:**
- `uk_blog_post_products_post_product (post_id, product_id)`
- `idx_blog_post_products_product (product_id)`

---

## 3. Hợp đồng JSON `recipe_data` (`RecipeData`)

`RecipeData` là POJO thuần (`iostar.vn.blog.RecipeData`), không phải JPA Entity, được Hibernate 7 serialize/deserialize trực tiếp sang cột `JSON` qua Jackson 3:

```json
{
  "servings": 2,
  "prepTimeMinutes": 10,
  "cookTimeMinutes": 0,
  "ingredients": [
    "200g xà lách hữu cơ",
    "150g cà chua bi",
    "100g dưa leo",
    "2 thìa dầu olive"
  ],
  "instructions": [
    "Rửa sạch rau củ.",
    "Cắt nguyên liệu thành miếng vừa ăn.",
    "Trộn đều với dầu olive và gia vị."
  ]
}
```

- `totalTimeMinutes()` tính động `prepTimeMinutes + cookTimeMinutes` (không lưu thừa vào JSON).
- **Quy tắc bàn giao cho BE-03:**
  - `ARTICLE`: ép `recipeData = null`.
  - `RECIPE` ở `DRAFT`: cho phép `recipeData = null` hoặc chưa hoàn chỉnh.
  - `RECIPE` khi xuất bản (`PUBLISHED`): [BlogService.java](../src/main/java/iostar/vn/blog/BlogService.java) tự động làm sạch và loại bỏ phần tử trắng trong `ingredients`/`instructions` qua `cleanStringList(...)`, rồi kiểm tra `servings > 0`, `prepTimeMinutes >= 0`, `cookTimeMinutes >= 0`, `ingredients` & `instructions` sau làm sạch khác rỗng, và **bắt buộc** có `coverImageUrl` hợp lệ (`400 INVALID_RECIPE_COVER`) để sinh JSON-LD `schema.org/Recipe`.

---

## 4. Hợp đồng Repository bàn giao cho BE-03

- **`BlogCategoryRepository`:** `findBySlug`, `existsBySlugIgnoreCase`, `existsBySlugIgnoreCaseAndIdNot`, `findByActiveTrueOrderByNameAsc`, `findAllByOrderByNameAsc`.
- **`BlogPostRepository`:**
  - `findBySlug`, `existsBySlugIgnoreCase`, `existsBySlugIgnoreCaseAndIdNot`, `existsByCategoryId`, `existsByAuthorId`
  - `findPublicBySlug(slug, PUBLISHED, now)` — chặn hoàn toàn `DRAFT`/`ARCHIVED`/chưa tới giờ xuất bản.
  - `findPublicPosts(PUBLISHED, now, categoryId, postType, pageable)` — phân trang công khai sắp xếp ổn định `published_at DESC, id DESC`.
  - `findByFilters(status, categoryId, postType, pageable)` — lọc quản trị cho BE-03.
  - `findAllPublicForSitemap(PUBLISHED, now)` — xuất `sitemap.xml`.
  - `findPublicPostsByProductId(productId, PUBLISHED, now)` — truy vấn ngược bài viết/công thức gắn với 1 sản phẩm.
- **`BlogPostProductRepository`:**
  - `findByPostIdWithProductOrdered(postId)` — `JOIN FETCH product`, sắp xếp `display_order ASC, id ASC`.
  - `findByProductIdOrderByIdAsc(productId)`, `existsByPostIdAndProductId`, `existsByProductId`, `deleteByPostIdAndProductId`, `deleteByPostId`.
