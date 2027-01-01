# BE-02: Post-Purchase API Contract (Bàn giao cho FE-02)

> Tài liệu mô tả đầy đủ **14 REST API endpoints** cho **Đánh giá sản phẩm (FR-044)** và **Khiếu nại đơn hàng (FR-083)**, định dạng request/response chuẩn `ApiResponse<T>`, phân quyền và bảng mã lỗi nghiệp vụ.
>
> **Mã nguồn triển khai:**
> - [PostPurchaseApiController.java](../src/main/java/iostar/vn/postpurchase/PostPurchaseApiController.java)
> - [AdminPostPurchaseApiController.java](../src/main/java/iostar/vn/postpurchase/AdminPostPurchaseApiController.java)
> - [ReviewService.java](../src/main/java/iostar/vn/postpurchase/ReviewService.java)
> - [ComplaintService.java](../src/main/java/iostar/vn/postpurchase/ComplaintService.java)
> - [PostPurchaseDtos.java](../src/main/java/iostar/vn/postpurchase/PostPurchaseDtos.java)

---

## 1. Quy ước chung
- Mọi response đều bọc theo cấu trúc `ApiResponse`:
  - Thành công: `{ "success": true, "code": "OK", "message": "Thành công", "data": ... }`
  - Lỗi nghiệp vụ: `{ "success": false, "code": "<ERROR_CODE>", "message": "<Thông báo tiếng Việt>", "data": null }`
- Các request thay đổi dữ liệu (`POST`, `PUT`, `PATCH`, `DELETE`) yêu cầu CSRF token từ `GET /api/csrf`.
- **Phân trang (clamping):** Tất cả API phân trang (`ReviewService`, `ComplaintService`) ép `page < 0` hoặc `null` về `0`, ép `size <= 0` hoặc `null` về mặc định (`10`), và giới hạn tối đa **`MAX_PAGE_SIZE = 50`**.
- **Audit Log (`module = "POST_PURCHASE"`):** Các thao tác quản trị ghi `AuditService` gồm `REVIEW_HIDE`, `REVIEW_RESTORE` ([ReviewService.java](../src/main/java/iostar/vn/postpurchase/ReviewService.java)) và `COMPLAINT_STATUS_UPDATE` ([ComplaintService.java](../src/main/java/iostar/vn/postpurchase/ComplaintService.java)).

---

## 2. Danh sách 14 API Endpoints

### 2.1 Public (Không cần đăng nhập)
| Method | Endpoint | Query / Body | Response `data` |
|---|---|---|---|
| `GET` | `/api/products/{productId}/reviews` | `?page=0&size=10` | `PublicReviewPageDto` (`productId`, `averageRating`, `totalReviews`, `items` gồm `PublicReviewDto` chỉ các đánh giá `VISIBLE`, phân trang). *Lưu ý: không kiểm tra sản phẩm tồn tại — `productId` không tồn tại vẫn trả `200 OK` với `averageRating = 0.0`, `totalReviews = 0`, `items = []`.* |

### 2.2 Customer (Yêu cầu đăng nhập `authenticated`)
| Method | Endpoint | Content-Type / Body | Response `data` |
|---|---|---|---|
| `POST` | `/api/reviews` | `application/json`: `{ "productId": 1, "orderItemId": 10, "rating": 5, "content": "Tươi ngon" }` (`content` optional) | `ReviewDto` (`status = VISIBLE`, `editCount = 0`) |
| `PUT` | `/api/reviews/{id}` | `application/json`: `{ "rating": 4, "content": "Cập nhật nhận xét" }` (chỉ sửa khi `VISIBLE` & tối đa 1 lần) | `ReviewDto` (`editCount = 1`, có `editedAt`) |
| `DELETE` | `/api/reviews/{id}` | — (xóa mềm `VISIBLE` hoặc `HIDDEN` → `DELETED`) | `ReviewDto` (`status = DELETED`) |
| `GET` | `/api/reviews/me` | — | `List<ReviewDto>` của chính khách hàng — chỉ trả đánh giá `VISIBLE` và `HIDDEN` (ẩn bản ghi `DELETED`, nhưng DB vẫn giữ để chặn tạo lại; FE-02 cần xử lý thông báo khi nhận `409 REVIEW_ALREADY_EXISTS`) |
| `POST` | `/api/complaints` | `multipart/form-data`: `orderItemId`, `reason` (tối đa 160 ký tự), `description`, `images` (0..3 file `jpg/jpeg/png/webp`, ≤ 5MB/file) | `ComplaintDto` (`status = OPEN`, kèm `batches` đã xuất `ISSUED` và `images` có `imageUrl` + `publicId`) |
| `GET` | `/api/complaints/me` | `?page=0&size=10` | `ComplaintPageDto` của chính khách hàng |
| `GET` | `/api/complaints/{id}` | — | `ComplaintDto` (chỉ chủ sở hữu xem được) |

### 2.3 Admin (Yêu cầu `ROLE_ADMIN`)
| Method | Endpoint | Query / Body | Response `data` |
|---|---|---|---|
| `GET` | `/api/admin/reviews` | `?status=VISIBLE\|HIDDEN\|DELETED&productId={id}&page=0&size=10` (`status` và `productId` đều optional, kết hợp được) | `ReviewPageDto` |
| `POST` | `/api/admin/reviews/{id}/hide` | `application/json`: `{ "reason": "Lý do ẩn đánh giá" }` (bắt buộc, tối đa 500 ký tự) | `ReviewDto` (`status = HIDDEN`, giữ nguyên `rating` & `content`) |
| `POST` | `/api/admin/reviews/{id}/restore` | — (chỉ khôi phục `HIDDEN → VISIBLE`, chặn `DELETED`) | `ReviewDto` (`status = VISIBLE`) |
| `GET` | `/api/admin/complaints` | `?status=OPEN\|IN_REVIEW\|RESOLVED\|REJECTED&page=0&size=10` | `ComplaintPageDto` |
| `GET` | `/api/admin/complaints/{id}` | — | `ComplaintDto` (đầy đủ `batches` gồm `batchCode`, `qrToken`, `expiryDate`, `allocatedQty` và `images`) |
| `PATCH` | `/api/admin/complaints/{id}/status` | `application/json`: `{ "status": "IN_REVIEW\|RESOLVED\|REJECTED", "adminNote": "Phản hồi cho khách hàng" }` (`adminNote` bắt buộc khi `RESOLVED`/`REJECTED`) | `ComplaintDto` |

---

## 3. Cấu trúc Response chính

### `PublicReviewPageDto` & `PublicReviewDto` (Public Storefront)
> Chỉ trả thông tin hiển thị công khai; **không** lộ `customerId`, `orderItemId`, `orderCode` hay thông tin kiểm duyệt nội bộ. `customerName` được rút gọn bởi `ReviewService.shortenCustomerName`: trả `"Khách hàng"` nếu tên rỗng/null, giữ nguyên nếu chỉ có 1 từ, và viết tắt mọi từ từ từ thứ 2 trở đi (ví dụ `"Nguyễn Minh Anh"` → `"Nguyễn M. A."`).
```json
{
  "productId": 5,
  "averageRating": 4.8,
  "totalReviews": 12,
  "items": [
    {
      "id": 1,
      "customerName": "Nguyễn M. A.",
      "variantName": "Khay 1kg",
      "rating": 5,
      "content": "Xoài rất tươi và ngọt",
      "createdAt": "2026-12-28T15:00:00",
      "editedAt": null
    }
  ],
  "page": 0,
  "size": 10,
  "totalPages": 2,
  "hasNext": true,
  "hasPrevious": false
}
```

### `ReviewDto` (Customer `/api/reviews/**` & Admin `/api/admin/reviews/**`)
```json
{
  "id": 1,
  "customerId": 2,
  "customerName": "Nguyễn Minh Anh",
  "productId": 5,
  "productName": "Xoài cát Chu Cao Lãnh",
  "productImageUrl": "/images/products/xoai.jpg",
  "variantName": "Túi 1kg",
  "orderItemId": 12,
  "orderCode": "ORD-20261228-001",
  "rating": 5,
  "content": "Xoài rất tươi và ngọt",
  "status": "VISIBLE",
  "editCount": 0,
  "editedAt": null,
  "hiddenReason": null,
  "hiddenAt": null,
  "createdAt": "2026-12-28T15:00:00",
  "updatedAt": "2026-12-28T15:00:00"
}
```

### `ComplaintDto`
```json
{
  "id": 1,
  "complaintCode": "KN-20261228-A1B2C3",
  "orderId": 10,
  "orderCode": "ORD-20261228-001",
  "orderItemId": 12,
  "productName": "Xoài cát Chu Cao Lãnh",
  "productImageUrl": "/images/products/xoai.jpg",
  "variantName": "Túi 1kg",
  "deliveryGroup": "FRESH",
  "customerId": 2,
  "customerName": "Nguyễn Minh Anh",
  "reason": "Sản phẩm bị dập khi giao",
  "description": "Hai trái xoài bị dập vỏ",
  "status": "IN_REVIEW",
  "adminNote": "AgriTrace đã tiếp nhận và đang kiểm tra lô hàng",
  "handledByName": "Quản trị viên",
  "resolvedAt": null,
  "createdAt": "2026-12-28T15:10:00",
  "updatedAt": "2026-12-28T15:20:00",
  "batches": [
    {
      "allocationId": 21,
      "batchId": 8,
      "batchCode": "AT-20261225-01",
      "qrToken": "QR-AT-20261225-01",
      "expiryDate": "2027-01-05",
      "allocatedQty": 1
    }
  ],
  "images": [
    {
      "id": 1,
      "imageUrl": "/uploads/complaints/uuid.png",
      "publicId": "complaints/uuid.png",
      "displayOrder": 1,
      "createdAt": "2026-12-28T15:10:00"
    }
  ]
}
```

---

## 4. Bảng mã lỗi nghiệp vụ (Error Codes)

| HTTP | Code | Ngữ cảnh |
|---|---|---|
| `400` | `INVALID_REVIEW_REQUEST` | Thiếu `productId` / `orderItemId` / body cập nhật |
| `400` | `INVALID_RATING` | `rating` nằm ngoài `1..5` |
| `400` | `ORDER_NOT_COMPLETED` | Đơn hàng chưa ở trạng thái `COMPLETED` (hoặc `order.completedAt == null` khi gửi khiếu nại) |
| `400` | `REVIEW_PRODUCT_MISMATCH` | `productId` không khớp với sản phẩm thuộc `orderItemId` |
| `400` | `REVIEW_NOT_EDITABLE` | Khách cố sửa đánh giá đang `HIDDEN` hoặc `DELETED` |
| `400` | `REVIEW_EDIT_LIMIT_EXCEEDED` | Đánh giá đã được chỉnh sửa 1 lần (`editCount >= 1`) |
| `400` | `REVIEW_ALREADY_DELETED` | Đánh giá đã ở trạng thái `DELETED` |
| `400` | `HIDDEN_REASON_REQUIRED` | Admin ẩn đánh giá nhưng không nhập lý do |
| `400` | `HIDDEN_REASON_TOO_LONG` | Lý do ẩn đánh giá vượt quá 500 ký tự |
| `400` | `CANNOT_RESTORE_DELETED_REVIEW` | Admin cố khôi phục đánh giá đã bị khách xóa mềm (`DELETED`) |
| `400` | `REVIEW_STATUS_INVALID` | Trạng thái hiện tại không hợp lệ cho thao tác ẩn/khôi phục |
| `403` | `REVIEW_FORBIDDEN` | Khách thao tác trên đơn hàng/đánh giá của người khác |
| `404` | `REVIEW_NOT_FOUND` / `ORDER_ITEM_NOT_FOUND` | Không tìm thấy đánh giá hoặc dòng đơn hàng |
| `409` | `REVIEW_ALREADY_EXISTS` | Khách đã đánh giá sản phẩm này (kể cả khi đã xóa mềm `DELETED`) |
| `400` | `INVALID_COMPLAINT_REQUEST` / `COMPLAINT_REASON_REQUIRED` / `COMPLAINT_DESCRIPTION_REQUIRED` | Thiếu `orderItemId`, lý do hoặc mô tả khiếu nại |
| `400` | `COMPLAINT_REASON_TOO_LONG` | Lý do khiếu nại vượt quá 160 ký tự |
| `400` | `COMPLAINT_WINDOW_EXPIRED` | Quá hạn 48 giờ (`FRESH`) hoặc 7 ngày (`STANDARD`) từ `completed_at` |
| `400` | `TOO_MANY_COMPLAINT_IMAGES` | Đính kèm quá 3 ảnh |
| `400` | *(từ `StorageGateway.uploadWithMeta`)* | File ảnh sai định dạng (`jpg/jpeg/png/webp`), magic bytes không hợp lệ hoặc vượt dung lượng `5MB`/ảnh |
| `400` | `NO_ISSUED_BATCH_FOR_ITEM` | Không có allocation `ISSUED` cho dòng đơn hàng |
| `400` | `INVALID_COMPLAINT_STATUS` / `INVALID_COMPLAINT_TRANSITION` | Chuyển sai luồng `OPEN → IN_REVIEW → RESOLVED/REJECTED` hoặc mở lại khiếu nại đã đóng |
| `400` | `ADMIN_NOTE_REQUIRED` | Admin chốt `RESOLVED` hoặc `REJECTED` nhưng không nhập phản hồi cho khách |
| `403` | `COMPLAINT_FORBIDDEN` | Khách tạo hoặc xem khiếu nại của người khác |
| `404` | `COMPLAINT_NOT_FOUND` | Không tìm thấy khiếu nại |
| `409` | `ACTIVE_COMPLAINT_EXISTS` | Dòng sản phẩm đang có khiếu nại chưa kết thúc (`OPEN` hoặc `IN_REVIEW`) |
