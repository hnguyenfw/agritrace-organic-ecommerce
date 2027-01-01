# DB-02: Review & Complaint Database Specification (`#9`)

> Đặc tả tầng Cơ sở dữ liệu cho chuỗi Hậu mãi (**Đánh giá sản phẩm — FR-044** & **Khiếu nại đơn hàng — FR-083**) theo chuẩn SRS v1.3. Package triển khai: `iostar.vn.postpurchase` (Java 17, Spring Boot JPA, MySQL 8 & H2 `MODE=MySQL`).
>
> **Mã nguồn Entities, Repositories & Service/API:**
> - [ProductReview.java](../src/main/java/iostar/vn/postpurchase/ProductReview.java), [ProductReviewRepository.java](../src/main/java/iostar/vn/postpurchase/ProductReviewRepository.java)
> - [OrderComplaint.java](../src/main/java/iostar/vn/postpurchase/OrderComplaint.java), [OrderComplaintRepository.java](../src/main/java/iostar/vn/postpurchase/OrderComplaintRepository.java)
> - [ComplaintBatch.java](../src/main/java/iostar/vn/postpurchase/ComplaintBatch.java), [ComplaintBatchId.java](../src/main/java/iostar/vn/postpurchase/ComplaintBatchId.java), [ComplaintBatchRepository.java](../src/main/java/iostar/vn/postpurchase/ComplaintBatchRepository.java)
> - [ComplaintImage.java](../src/main/java/iostar/vn/postpurchase/ComplaintImage.java), [ComplaintImageRepository.java](../src/main/java/iostar/vn/postpurchase/ComplaintImageRepository.java)
> - [ReviewService.java](../src/main/java/iostar/vn/postpurchase/ReviewService.java), [ComplaintService.java](../src/main/java/iostar/vn/postpurchase/ComplaintService.java), [PostPurchaseApiController.java](../src/main/java/iostar/vn/postpurchase/PostPurchaseApiController.java), [AdminPostPurchaseApiController.java](../src/main/java/iostar/vn/postpurchase/AdminPostPurchaseApiController.java)

---

## 1. Entity Relationship Diagram (ERD)

```mermaid
erDiagram
    users ||--o{ product_reviews : "writes (customer_id)"
    users ||--o{ product_reviews : "hides (hidden_by_id)"
    products ||--o{ product_reviews : "receives (product_id)"
    order_items ||--o{ product_reviews : "verified_by (order_item_id)"

    order_items ||--o{ order_complaints : "has (order_item_id)"
    users ||--o{ order_complaints : "handles (handled_by_id)"
    order_complaints ||--o{ complaint_batches : "traces (complaint_id)"
    order_batch_allocations ||--o{ complaint_batches : "allocated_in (allocation_id)"
    order_complaints ||--o{ complaint_images : "evidences (complaint_id)"

    product_reviews {
        BIGINT id PK
        BIGINT customer_id FK "NOT NULL, UK(customer_id, product_id)"
        BIGINT product_id FK "NOT NULL, UK(customer_id, product_id)"
        BIGINT order_item_id FK "NOT NULL"
        INT rating "NOT NULL, CHECK 1..5"
        TEXT content "NULL"
        VARCHAR status "VISIBLE | HIDDEN | DELETED"
        INT edit_count "NOT NULL, DEFAULT 0, CHECK IN (0,1)"
        DATETIME edited_at "NULL"
        VARCHAR hidden_reason "NULL"
        BIGINT hidden_by_id FK "NULL"
        DATETIME hidden_at "NULL"
        DATETIME created_at "NOT NULL"
        DATETIME updated_at "NOT NULL"
    }

    order_complaints {
        BIGINT id PK
        VARCHAR complaint_code UK "NOT NULL"
        BIGINT order_item_id FK "NOT NULL"
        VARCHAR reason "NOT NULL"
        TEXT description "NOT NULL"
        VARCHAR status "OPEN | IN_REVIEW | RESOLVED | REJECTED"
        TEXT admin_note "NULL"
        BIGINT handled_by_id FK "NULL"
        DATETIME resolved_at "NULL"
        DATETIME created_at "NOT NULL"
        DATETIME updated_at "NOT NULL"
    }

    complaint_batches {
        BIGINT complaint_id PK,FK "NOT NULL"
        BIGINT allocation_id PK,FK "NOT NULL"
    }

    complaint_images {
        BIGINT id PK
        BIGINT complaint_id FK "NOT NULL, UK(complaint_id, display_order)"
        VARCHAR image_url "NOT NULL"
        VARCHAR public_id "NOT NULL (Cloudinary / LocalStorage)"
        INT display_order "NOT NULL, CHECK 1..3"
        DATETIME created_at "NOT NULL"
    }
```

---

## 2. Data Dictionary

### 2.1 `product_reviews` (`ProductReview`)

| Cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|
| `id` | `BIGINT` | `PK`, `AUTO_INCREMENT` | Định danh đánh giá |
| `customer_id` | `BIGINT` | `NOT NULL`, `FK → users(id)`, `UK(customer_id, product_id)` | Khách hàng viết đánh giá |
| `product_id` | `BIGINT` | `NOT NULL`, `FK → products(id)`, `UK(customer_id, product_id)` | Sản phẩm được đánh giá |
| `order_item_id` | `BIGINT` | `NOT NULL`, `FK → order_items(id)` | Dòng đơn đã mua (`COMPLETED`) chứng minh mua hàng hợp lệ |
| `rating` | `INT` | `NOT NULL`, `CHECK (rating >= 1 AND rating <= 5)` | Điểm sao từ 1 đến 5 |
| `content` | `TEXT` | `NULL` | Nội dung nhận xét (không bắt buộc) |
| `status` | `VARCHAR(16)` | `NOT NULL`, mặc định Java `VISIBLE` (`@Builder.Default`) | `VISIBLE`, `HIDDEN` (Admin ẩn), `DELETED` (khách xóa mềm). *Lưu ý: không khai báo `DEFAULT` ở mức DDL SQL.* |
| `edit_count` | `INT` | `NOT NULL`, mặc định Java `0` (`@Builder.Default`), `CHECK (edit_count IN (0, 1))` | Số lần khách chỉnh sửa (tối đa 1 lần). *Lưu ý: không khai báo `DEFAULT` ở mức DDL SQL.* |
| `edited_at` | `DATETIME` | `NULL` | Thời điểm khách chỉnh sửa lần duy nhất |
| `hidden_reason` | `VARCHAR(500)` | `NULL` | Lý do Admin ẩn đánh giá |
| `hidden_by_id` | `BIGINT` | `NULL`, `FK → users(id)` | Admin thực hiện ẩn |
| `hidden_at` | `DATETIME` | `NULL` | Thời điểm Admin ẩn |
| `created_at` | `DATETIME` | `NOT NULL` | Thời điểm tạo |
| `updated_at` | `DATETIME` | `NOT NULL` | Thời điểm cập nhật gần nhất |

**Indexes:**
- `uk_product_reviews_customer_product (customer_id, product_id)` *(đã phủ luôn tra cứu theo `customer_id` nhờ leftmost prefix)*
- `idx_product_reviews_product_status_created (product_id, status, created_at)`
- `idx_product_reviews_order_item (order_item_id)`

---

### 2.2 `order_complaints` (`OrderComplaint`)

> Không lưu `customer_id` và `order_id` để tránh dư thừa và lệch chuẩn (truy xuất trực tiếp qua `order_item.order.user` và `order_item.order`).

| Cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|
| `id` | `BIGINT` | `PK`, `AUTO_INCREMENT` | Định danh khiếu nại |
| `complaint_code` | `VARCHAR(40)` | `NOT NULL`, `UNIQUE` | Mã khiếu nại hiển thị cho khách/Admin |
| `order_item_id` | `BIGINT` | `NOT NULL`, `FK → order_items(id)` | Dòng đơn hàng bị khiếu nại |
| `reason` | `VARCHAR(160)` | `NOT NULL` | Lý do khiếu nại ngắn gọn |
| `description` | `TEXT` | `NOT NULL` | Mô tả chi tiết vấn đề |
| `status` | `VARCHAR(16)` | `NOT NULL`, mặc định Java `OPEN` (`@Builder.Default`) | `OPEN`, `IN_REVIEW`, `RESOLVED`, `REJECTED`. *Lưu ý: không khai báo `DEFAULT` ở mức DDL SQL.* |
| `admin_note` | `TEXT` | `NULL` | Phản hồi của Admin hiển thị cho khách hàng (không dùng lưu ghi chú nội bộ bí mật) |
| `handled_by_id` | `BIGINT` | `NULL`, `FK → users(id)` | Admin tiếp nhận / xử lý |
| `resolved_at` | `DATETIME` | `NULL` | Thời điểm hoàn tất xử lý (`RESOLVED`/`REJECTED`) |
| `created_at` | `DATETIME` | `NOT NULL` | Thời điểm gửi khiếu nại |
| `updated_at` | `DATETIME` | `NOT NULL` | Thời điểm cập nhật gần nhất |

**Indexes:**
- `uk_order_complaints_code (complaint_code)`
- `idx_order_complaints_order_item (order_item_id)`
- `idx_order_complaints_status_created (status, created_at)`

---

### 2.3 `complaint_batches` (`ComplaintBatch` + `ComplaintBatchId`)

> Khóa chính kết hợp `(complaint_id, allocation_id)`. Không lưu `batch_id` dư thừa; truy xuất lô thực sự đã xuất (`AllocationStatus.ISSUED`) thông qua `allocation.batch`.

| Cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|
| `complaint_id` | `BIGINT` | `PK`, `FK → order_complaints(id)` | Khiếu nại tương ứng |
| `allocation_id` | `BIGINT` | `PK`, `FK → order_batch_allocations(id)` | Dòng phân bổ lô (`ISSUED`) thuộc đúng `order_item` |

**Indexes:**
- `PK (complaint_id, allocation_id)`
- `idx_complaint_batches_allocation (allocation_id)`

---

### 2.4 `complaint_images` (`ComplaintImage`)

| Cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|
| `id` | `BIGINT` | `PK`, `AUTO_INCREMENT` | Định danh ảnh bằng chứng |
| `complaint_id` | `BIGINT` | `NOT NULL`, `FK → order_complaints(id)`, `UK(complaint_id, display_order)` | Khiếu nại sở hữu ảnh |
| `image_url` | `VARCHAR(500)` | `NOT NULL` | Đường dẫn ảnh hiển thị |
| `public_id` | `VARCHAR(255)` | `NOT NULL` | Định danh ảnh thực tế của Cloudinary (`public_id`) hoặc `LocalStorageGateway`, phục vụ quản lý/dọn ảnh |
| `display_order` | `INT` | `NOT NULL`, `CHECK (display_order >= 1 AND display_order <= 3)` | Thứ tự hiển thị `1..3` (giới hạn tối đa 3 ảnh/khiếu nại) |
| `created_at` | `DATETIME` | `NOT NULL` | Thời điểm tải ảnh |

**Indexes:**
- `uk_complaint_images_complaint_order (complaint_id, display_order)` *(đã phủ luôn tra cứu theo `complaint_id` nhờ leftmost prefix)*

---

## 3. Quy tắc nghiệp vụ bàn giao cho BE-02 (`#13`)

> **Trạng thái triển khai:** Toàn bộ tầng Service/API (`BE-02`) đã được triển khai tại [ReviewService.java](../src/main/java/iostar/vn/postpurchase/ReviewService.java), [ComplaintService.java](../src/main/java/iostar/vn/postpurchase/ComplaintService.java), [PostPurchaseApiController.java](../src/main/java/iostar/vn/postpurchase/PostPurchaseApiController.java) và [AdminPostPurchaseApiController.java](../src/main/java/iostar/vn/postpurchase/AdminPostPurchaseApiController.java).

### 3.1 Đánh giá sản phẩm (FR-044)
- Khách hàng chỉ được đánh giá sản phẩm thuộc đơn hàng **`COMPLETED`** của chính mình (`order_item.order.orderStatus == COMPLETED` và `order_item.order.user.id == customerId`).
- **`product_id` của đánh giá phải khớp chính xác với sản phẩm thuộc `order_item`** (`order_item.sku.product.id == product_id`), không cho phép gắn `order_item` của sản phẩm này để đánh giá sản phẩm khác.
- Mỗi khách hàng chỉ được đánh giá **một lần cho mỗi sản phẩm, không phân biệt SKU** (đã khóa cứng ở tầng DB bằng `UNIQUE(customer_id, product_id)`).
- Khách hàng chỉ được **chỉnh sửa đánh giá khi đang ở trạng thái `VISIBLE`** và **tối đa một lần** (`edit_count`: `0 → 1`, kèm cập nhật `edited_at`; khóa DB `CHECK (edit_count IN (0, 1))`).
- Khách hàng được **xóa mềm đánh giá ở trạng thái `VISIBLE` hoặc `HIDDEN` (`status = DELETED`)** và **không được tạo lại đánh giá sau khi xóa** (bản ghi vẫn giữ trong `product_reviews` dưới ràng buộc `UNIQUE(customer_id, product_id)`).
- Admin **chỉ được ẩn đánh giá kèm lý do** (`status = HIDDEN`, lưu `hidden_reason`, `hidden_by_id`, `hidden_at`), **tuyệt đối không được sửa số sao (`rating`) hoặc nội dung (`content`)** đánh giá của khách hàng.
- Admin **chỉ được khôi phục đánh giá từ trạng thái `HIDDEN → VISIBLE`**, **tuyệt đối không được khôi phục đánh giá đã bị khách xóa mềm (`DELETED`)**.
- **Chỉ đánh giá `VISIBLE`** được hiển thị công khai trên Storefront và sử dụng để tính điểm trung bình (`ProductReviewRepository.findAverageRatingByProductIdAndStatus(productId, ReviewStatus.VISIBLE)`).

### 3.2 Khiếu nại đơn hàng (FR-083)
- Khách hàng chỉ được khiếu nại **dòng sản phẩm (`order_item`) thuộc đơn hàng `COMPLETED` có `completed_at != null` của chính mình** (xác minh quyền sở hữu qua `order_item.order.user.id == customerId`).
- **Không bổ sung `UNIQUE(order_item_id)`**: mỗi `order_item` chỉ được tồn tại **tối đa 1 khiếu nại đang xử lý (`OPEN` hoặc `IN_REVIEW`)**. Khách hàng được tạo khiếu nại mới nếu khiếu nại trước đó đã kết thúc (`RESOLVED` hoặc `REJECTED`) và vẫn còn trong thời hạn khiếu nại ban đầu.
- **Thời hạn khiếu nại** tính từ `order_item.order.completed_at` dựa trên `order_item.delivery_group_snapshot`:
  - **`FRESH`:** tối đa **48 giờ** kể từ `completed_at`.
  - **`STANDARD`:** tối đa **7 ngày** kể từ `completed_at`.
- Hệ thống **tự động liên kết khiếu nại với toàn bộ các allocation `ISSUED`** thuộc đúng `order_item` thông qua bảng `complaint_batches (complaint_id, allocation_id)` (hỗ trợ nhiều lô xuất kho trên cùng 1 dòng đơn, truy xuất lô qua `ComplaintBatchRepository.findByComplaintIdWithAllocationAndBatch`).
- Mỗi khiếu nại được đính kèm **tối đa 3 ảnh** (`complaint_images.display_order` thuộc `1..3`, khóa `UNIQUE(complaint_id, display_order)` và `CHECK (display_order >= 1 AND display_order <= 3)`).
- Admin xử lý khiếu nại theo đúng luồng nghiêm ngặt: **`OPEN → IN_REVIEW → RESOLVED`** hoặc **`REJECTED`** (không cho nhảy cóc, không cho mở lại khiếu nại đã kết thúc). Bắt buộc nhập phản hồi (`admin_note`) khi chuyển sang `RESOLVED` hoặc `REJECTED`.
- Trường **`admin_note`** dùng để lưu phản hồi hiển thị cho khách hàng, không lưu thông tin nội bộ bí mật.
- Lưu định danh ảnh thực tế trong `complaint_images.public_id` (Cloudinary `public_id` hoặc khóa tương đối thực tế của `LocalStorageGateway`).
