# [BE-06] Audit Log Management — API Contract & Bảo mật

## 1. Phạm vi & Nguyên tắc
- **Issue:** `#11` — `[BE-06] Audit Log Management` (SRS v1.3: FR-068–070, SHOULD-HAVE dạng bảng tra cứu).
- **Quyền truy cập:** Toàn bộ `/api/admin/audit-logs/**` khóa cứng bằng `@PreAuthorize("hasRole('ADMIN')")` và `SecurityConfig` (`ROLE_USER` nhận `403 Forbidden`, Guest nhận `401 Unauthorized`).
- **Append-only:** Chỉ mở các endpoint `GET` (không có `POST`/`PUT`/`PATCH`/`DELETE` để sửa hoặc xóa lịch sử).
- **Chống lộ bí mật:** `AuditService.sanitize(...)` tự động che bằng `[REDACTED]` các cặp key-value nhạy cảm (`password`, `passwd`, `secret`, `token`, `api_key`, `authorization`, `cookie`, `jsessionid`, `vnp_SecureHash`) và chuỗi `Bearer ...` trước khi lưu DB và khi trả DTO.
- **Sự kiện bảo mật tự động bổ sung:** `SecurityConfig` ghi `AUTH / LOGIN_FAIL` (mức `WARNING`, không ghi mật khẩu) khi đăng nhập sai/tài khoản bị khóa, và `AUTH / ACCESS_DENIED` (mức `WARNING`) khi phát sinh `403 Forbidden`.

---

## 2. Danh mục REST API (`/api/admin/audit-logs`)

| Endpoint | Tham số | Mô tả |
|---|---|---|
| `GET /api/admin/audit-logs` | `from`, `to` (`YYYY-MM-DD`), `module`, `action`, `actor`, `actorUserId`, `severity` (`INFO`/`WARNING`/`CRITICAL`), `paymentCategory` (`PAYMENT_FAILED`/`PAYMENT_RECONCILIATION`), `keyword`, `page` (mặc định `0`), `size` (mặc định `20`, tối đa `100`) | Tra cứu phân trang nhật ký mới nhất trước (`createdAt DESC, id DESC`). |
| `GET /api/admin/audit-logs/{id}` | `id` | Xem chi tiết 1 bản ghi nhật ký (`404` nếu không tồn tại). |
| `GET /api/admin/audit-logs/summary` | `from`, `to` (`YYYY-MM-DD`) | Tổng hợp theo `severity`, `module`, tách bạch `authFailureCount`, `settingsChangeCount`, `inventoryEventCount`, **`paymentFailedCount`** và **`paymentReconciliationCount`**. |
| `GET /api/admin/audit-logs/filters` | *(none)* | Trả danh sách `modules`, `actions`, `severities`, `paymentCategories` hiện có để hiển thị bộ lọc. |

---

## 3. Phân biệt `PAYMENT_FAILED` và `PAYMENT_RECONCILIATION`
- **`PAYMENT_FAILED`** (thanh toán thất bại thông thường, đã kết thúc/nhả kho): `VNPAY_IPN_FAILED`, `VNPAY_QUERYDR_FAILED_RELEASED`, `PAYMENT_FAILED`.
- **`PAYMENT_RECONCILIATION`** (cần đối soát/xử lý thủ công hoặc hoàn tiền): `VNPAY_IPN_AMOUNT_MISMATCH`, `VNPAY_LATE_SUCCESS_IPN`, `VNPAY_QUERYDR_RECONCILIATION`, `VNPAY_QUERYDR_RETRY_SCHEDULED`, `VNPAY_QUERYDR_BAD_SIGNATURE`, `VNPAY_QUERYDR_AMOUNT_MISMATCH`, `VNPAY_QUERYDR_LATE_PAID`, `VNPAY_SIMULATED_REFUND`.
