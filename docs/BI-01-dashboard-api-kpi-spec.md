# [BI-01] Dashboard API & KPI Enhancement — Công thức, API & Đối soát

## 1. Phạm vi & Đầu ra
- **Issue:** `#3` — `[BI-01] Dashboard API & KPI Enhancement`
- **Controller:** [AdminDashboardApiController.java](../src/main/java/iostar/vn/dashboard/AdminDashboardApiController.java) (`@PreAuthorize("hasRole('ADMIN')")`)
- **Service / DTO:** [AdminDashboardService.java](../src/main/java/iostar/vn/dashboard/AdminDashboardService.java), [DashboardDtos.java](../src/main/java/iostar/vn/dashboard/DashboardDtos.java)
- **Kiểm thử tự động:** [AdminDashboardServiceTests.java](../src/test/java/iostar/vn/dashboard/AdminDashboardServiceTests.java) và [Bi01DashboardApiEnhancementTests.java](../src/test/java/iostar/vn/dashboard/Bi01DashboardApiEnhancementTests.java) (chạy trên tập dữ liệu chuẩn 6 tháng của `DATA-01`).

---

## 2. Danh mục 10 Endpoint `/api/admin/dashboard/*`

| Endpoint | Tham số lọc | Mục đích & Ghi chú |
|---|---|---|
| `GET /api/admin/dashboard/summary` | `from`, `to`, `categoryId`, `paymentMethod`, `deliveryMode`, `provinceName` | 6 KPI cốt lõi (`KPI-001`..`KPI-006`). `KPI-004` luôn lấy snapshot hiện tại, **không lọc theo `from`/`to`**. *Phạm vi lọc:* `paymentMethod`, `deliveryMode`, `provinceName` chỉ áp dụng cho `KPI-001`, `KPI-002`, `KPI-003` (bỏ qua ở `KPI-004`, `KPI-005`, `KPI-006`). |
| `GET /api/admin/dashboard/charts` | `from`, `to`, `granularity` (`DAY`/`MONTH`), `categoryId`, `provinceName` | Chuỗi thời gian doanh thu thuần, số đơn tạo và phân bổ trạng thái lô hiện tại. |
| `GET /api/admin/dashboard/alerts` | *(không lọc thời gian)* | Top 10 lô cận hạn chưa có Flash Sale, lô hết hạn chưa tiêu hủy, giao dịch VNPay `NEEDS_RECONCILIATION` và `REFUND_PENDING`. |
| `GET /api/admin/dashboard/filters` | *(none)* | Danh mục bộ lọc động từ DB: categories, farms, provinces, deliveryGroups, paymentMethods, deliveryModes, orderStatuses, batchStatuses, auditModules, auditSeverities. |
| `GET /api/admin/dashboard/lifecycle` | `from`, `to`, `categoryId`, `deliveryGroup` | Vòng đời đơn hàng (theo `OrderStatus`, `PaymentMethod`, `DeliveryMode`, thời gian hoàn tất trung bình `averageFulfillmentHours`) và vòng đời lô + phân tầng tuổi hạn dùng (`EXPIRED`, `0_2_DAYS`, `3_7_DAYS`, `8_30_DAYS`, `OVER_30_DAYS` — snapshot hiện tại). |
| `GET /api/admin/dashboard/geography` | `from`, `to`, `categoryId` | Địa lý cầu (đơn, tỷ trọng doanh thu theo `Order.provinceName`) và địa lý cung (số farm, lô hoạt động, tồn `H`/`F`, cận hạn/hết hạn theo `Farm.province`). |
| `GET /api/admin/dashboard/funnel` | `from`, `to`, `categoryId` | Phễu đơn hàng giao dịch (`ORDERS_CREATED -> ORDERS_CONFIRMED -> ORDERS_SHIPPED -> ORDERS_COMPLETED`), tỷ lệ chuyển đổi theo phương thức thanh toán và cơ cấu `REGULAR` vs `FLASH_SALE`. Luôn trả `behavioralDataAvailable: false` (phễu hành vi người dùng nằm tại `/api/admin/dashboard/marketing`). |
| `GET /api/admin/dashboard/marketing` | `from`, `to`, `utmSource`, `dataScope` (`ALL`/`REAL`/`SIMULATED`) | Phễu hành vi 5 bước theo phiên duy nhất (`PAGE_VIEW -> PRODUCT_VIEW -> ADD_TO_CART -> BEGIN_CHECKOUT -> PURCHASE`) và thống kê doanh thu thuần theo nguồn UTM từ `analytics_events`. |
| `GET /api/admin/dashboard/blog` | `from`, `to` | Đã tích hợp `BE-03` (`moduleAvailable: true`): tổng hợp bài viết, lượt xem `/blog`, đơn hàng & doanh thu quy chiếu (Last-touch Blog / UTM `blog`) và top 8 bài viết. *Lưu ý phân bổ:* với `PAGE_VIEW` tại `/blog` (không có slug cụ thể) hoặc đơn `utmSource = "blog"` không có `lastPostBySession`, lượt xem/đơn được phân bổ ổn định qua `Math.abs(hashCode()) % publishedPostsList.size()`. |
| `GET /api/admin/dashboard/monitoring` | `from`, `to`, `module`, `severity`, `limit` | Giám sát hệ thống từ `AuditLog` (`extendedSecurityAuditReady: true`, `targetRef` & `details` được sanitize lại khi đọc qua `AuditService.sanitize`) kết hợp hàng đợi đối soát VNPay, hoàn tiền và lô thu hồi (`RECALLED`). *Phạm vi lọc:* `module` và `severity` chỉ lọc danh sách `recentLogs`, không lọc `totalAuditEvents`, `criticalCount`, `warnCount`, `infoCount`, `eventsByModule`, `eventsBySeverity`. |

---

## 3. Công thức 6 KPI & Đối soát DB (tập dữ liệu 6 tháng `DATA-01`)

> *Lưu ý:* Các con số ở cột phải là **mốc đối soát minh họa từ một lần chạy tại thời điểm cố định** (70 SP / 180 lô / 400 đơn trước khi nâng lên 88 SP / 220 lô / 480 đơn). Trong runtime thực tế, `DataSeeder` sinh mốc thời gian động theo `Clock` hiện tại nên giá trị tuyệt đối thay đổi theo ngày chạy; công thức đối soát luôn khớp 100% DB.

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
