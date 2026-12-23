# [BI-01] Dashboard API & KPI Enhancement — Công thức, API & Đối soát

## 1. Phạm vi & Đầu ra
- **Issue:** `#3` — `[BI-01] Dashboard API & KPI Enhancement`
- **Controller:** `src/main/java/iostar/vn/dashboard/AdminDashboardApiController.java` (`@PreAuthorize("hasRole('ADMIN')")`)
- **Service / DTO:** `src/main/java/iostar/vn/dashboard/AdminDashboardService.java`, `src/main/java/iostar/vn/dashboard/DashboardDtos.java`
- **Kiểm thử tự động:** `src/test/java/iostar/vn/dashboard/AdminDashboardServiceTests.java` và `src/test/java/iostar/vn/dashboard/Bi01DashboardApiEnhancementTests.java` (chạy trên tập dữ liệu chuẩn 6 tháng của `DATA-01`).

---

## 2. Danh mục 9 Endpoint `/api/admin/dashboard/*`

| Endpoint | Tham số lọc | Mục đích & Ghi chú |
|---|---|---|
| `GET /api/admin/dashboard/summary` | `from`, `to`, `categoryId`, `paymentMethod`, `deliveryMode`, `provinceName` | 6 KPI cốt lõi (`KPI-001`..`KPI-006`). `KPI-004` luôn lấy snapshot hiện tại, **không lọc theo `from`/`to`**. |
| `GET /api/admin/dashboard/charts` | `from`, `to`, `granularity` (`DAY`/`MONTH`), `categoryId` | Chuỗi thời gian doanh thu thuần, số đơn tạo và phân bổ trạng thái lô hiện tại. |
| `GET /api/admin/dashboard/alerts` | *(không lọc thời gian)* | Top 10 lô cận hạn chưa có Flash Sale, lô hết hạn chưa tiêu hủy, giao dịch VNPay `NEEDS_RECONCILIATION` và `REFUND_PENDING`. |
| `GET /api/admin/dashboard/filters` | *(none)* | Danh mục bộ lọc động từ DB: categories, farms, provinces, deliveryGroups, paymentMethods, deliveryModes, orderStatuses, batchStatuses, auditModules, auditSeverities. |
| `GET /api/admin/dashboard/lifecycle` | `from`, `to`, `categoryId`, `deliveryGroup` | Vòng đời đơn hàng (theo `OrderStatus`, `PaymentMethod`, `DeliveryMode`, thời gian hoàn tất trung bình `averageFulfillmentHours`) và vòng đời lô + phân tầng tuổi hạn dùng (`EXPIRED`, `0_2_DAYS`, `3_7_DAYS`, `8_30_DAYS`, `OVER_30_DAYS` — snapshot hiện tại). |
| `GET /api/admin/dashboard/geography` | `from`, `to`, `categoryId` | Địa lý cầu (đơn, tỷ trọng doanh thu theo `Order.provinceName`) và địa lý cung (số farm, lô hoạt động, tồn `H`/`F`, cận hạn/hết hạn theo `Farm.province`). |
| `GET /api/admin/dashboard/funnel` | `from`, `to`, `categoryId` | Phễu đơn hàng giao dịch (`ORDERS_CREATED -> ORDERS_CONFIRMED -> ORDERS_SHIPPED -> ORDERS_COMPLETED`), tỷ lệ chuyển đổi theo phương thức thanh toán và cơ cấu `REGULAR` vs `FLASH_SALE`. Trả `behavioralDataAvailable: false` cho đến khi `BE-05 (#23)` merge. |
| `GET /api/admin/dashboard/blog` | `from`, `to` | Schema chuẩn cho thống kê Blog (`moduleAvailable: false` cho đến khi `BE-03 (#14)` merge). |
| `GET /api/admin/dashboard/monitoring` | `from`, `to`, `module`, `severity`, `limit` | Giám sát hệ thống từ `AuditLog` (tổng sự kiện, `CRITICAL`/`WARNING`/`INFO`, phân bổ theo module/severity, danh sách log gần nhất có lọc) kết hợp hàng đợi đối soát VNPay, hoàn tiền và lô thu hồi (`RECALLED`). Sẵn sàng mở rộng khi `BE-06 (#11)` merge. |

---

## 3. Công thức 6 KPI & Đối soát DB (tập dữ liệu 6 tháng `DATA-01`)

| KPI | Công thức chuẩn (DB-side JPQL) | Lọc thời gian | Giá trị đối soát 6 tháng (70 SP / 180 lô / 400 đơn) |
|---|---|---|---|
| **KPI-001** Doanh thu thuần | `SUM(o.subtotalVnd)` (hoặc `SUM(oi.lineTotalVnd)` khi lọc danh mục) với `o.orderStatus = COMPLETED`, `o.completedAt ∈ [from, to+1d)`. **Loại trừ `shippingFeeVnd`**. | Có (`completedAt`) | **79,648,000 VND** (khớp 100% DB) |
| **KPI-002** Đơn & Tỷ lệ hủy | `totalOrders = COUNT(createdAt ∈ window)`; `completedOrders = COUNT(COMPLETED, completedAt ∈ window)`; `cancelRate = ROUND(cancelledOrders * 100 / totalOrders, 2)` | Có (`createdAt` / `completedAt`) | **400** tổng / **276** hoàn tất / **9.75%** hủy |
| **KPI-003** AOV | `ROUND(kpi001NetRevenueVnd / kpi002CompletedOrders, 0)` (nếu `completedOrders == 0` trả `null` + nhãn `"Không đủ dữ liệu"`) | Có (kế thừa KPI-001/002) | **288,580 VND/đơn** |
| **KPI-004** Tồn `H/F` & Lô cận/hết hạn | Snapshot tại `today`: `onHand = SUM(b.onHandQty)` (`status <> DISPOSED`), `free = SUM(b.onHandQty - b.reservedQty)` (`status <> DISPOSED`), `nearExpiry` (`status NOT IN (DISPOSED, RECALLED)`, `onHand > 0`, `today <= expiry <= cutoff`), `expiredUndisposed` (`status NOT IN (DISPOSED, RECALLED)`, `onHand > 0`, `expiry < today`) | **KHÔNG lọc `from`/`to`** | `H = 6,179` / `F = 6,041` / Cận hạn = `17` / Hết hạn = `11` |
| **KPI-005** Flash Sale | `sellThrough = ROUND(fsSoldQty * 100 / fsQuotaOverlappingWindow, 2)`, `fsSoldKg = ROUND(fsSoldGrams / 1000, 3)` với `saleType = FLASH_SALE` trên đơn `COMPLETED` | Có (`completedAt` / window overlap) | **2.53%** (**0.500 kg**) |
| **KPI-006** Hao hụt kho | `lossQty = SUM(ABS(deltaQty))` từ `InventoryAdjustment` (`DAMAGED`, `LOST`, `EXPIRED_DISPOSED`, `deltaQty < 0`) + `SUM(oi.quantity)` từ đơn `FAILED` (`DELIVERY_FAILED`, `stockDeducted = true`); `lossRate = ROUND(lossQty * 100 / receivedQty, 2)` | Có (`createdAt` / `failedAt`) | **93** đơn vị (**58.200 kg**, **0.63%**) |

---

## 4. Kết quả kiểm thử hiệu năng p95 (6 tháng)

Đo trên `Bi01DashboardApiEnhancementTests` (27 request liên tiếp qua toàn bộ 9 endpoint trên cửa sổ 180 ngày với 70 SP / 180 lô / 400 đơn):
- **p50:** `13 ms`
- **p95:** **`18 ms`** (yêu cầu `< 2,000 ms` — **Đạt**)
- **max:** `18 ms`
