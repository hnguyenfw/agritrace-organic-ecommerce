# [DATA-01] Báo cáo Kiểm chứng Toàn vẹn Dữ liệu Giao dịch & Hướng dẫn Khởi tạo

## 1. Phạm vi kiểm chứng
- **Issue:** `#1` — `[DATA-01] Transactional Dataset Validation`
- **Seeder:** [DataSeeder.java](../src/main/java/iostar/vn/seed/DataSeeder.java) (kết hợp `blogAndPostPurchaseSeeder.seedIfEmpty()`, `analyticsDataSeeder.seedIfEmpty()` và `dataSeeder.seedVouchersIfNeeded()` trong `StartupRunner`)
- **Bộ kiểm thử tự động:** [DataSeederValidationTests.java](../src/test/java/iostar/vn/seed/DataSeederValidationTests.java) và [EndToEndMvpAcceptanceTests.java](../src/test/java/iostar/vn/EndToEndMvpAcceptanceTests.java)
- **Mục tiêu:** Đảm bảo tập dữ liệu giao dịch 6 tháng đạt quy mô **30 người dùng (phân quyền), 88 sản phẩm (172 SKU), 220 lô, 480 đơn trên 10 tỉnh/thành**, nhất quán SKU / chứng nhận / nhật ký canh tác / hạn dùng / `H/R/F/A` / trạng thái đơn–thanh toán–vận chuyển (`COMPLETED` phải `DELIVERED` và `PAID`), không quan hệ mồ côi, không ghi đè dữ liệu thực, có xu hướng tăng trưởng 6 tháng rõ rệt và đối soát được 6 KPI.

---

## 2. Thống kê tập dữ liệu chuẩn 6 tháng (`load-seed`)

### 2.1 Quy mô các bảng cốt lõi
| Thực thể | Số lượng | Mục tiêu DATA-01 | Kết quả |
|---|---:|---:|---|
| Users | **30** (3 `ROLE_ADMIN`, 27 `ROLE_USER` gồm 2 khóa) | >= 2 (đa người dùng, phân quyền) | Đạt |
| Categories | 5 | >= 5 | Đạt |
| Farms | 6 | >= 6 | Đạt |
| Farm Certifications | 9 (6 ACTIVE hợp lệ + 3 trạng thái kiểm thử T21) | Mỗi farm có >= 1 chứng nhận hợp lệ | Đạt |
| Products | **88** (20 mẫu + 68 nông sản Việt thực tế) | 50–100 | Đạt |
| Product SKUs | **172** | >= 1 SKU / sản phẩm | Đạt |
| Product Batches | **220** | 220 | Đạt |
| Cultivation Logs | **226** | >= 1 nhật ký / lô | Đạt |
| Flash Sale Campaigns | **12** (4 mặc định + 8 chiến dịch 6 tháng) | Có dữ liệu cho KPI-005 | Đạt |
| Orders (6 tháng) | **480** (phủ 10 tỉnh/thành, xu hướng tăng rõ) | 200–500 | Đạt |
| Payment Transactions (VNPay) | **218** (đa ngân hàng, gồm `REFUND_PENDING`/`REFUNDED`) | Khớp 100% đơn `VNPAY` | Đạt |
| Inventory Adjustments | **33** (`DAMAGED`, `LOST`, `EXPIRED_DISPOSED`, `STOCKTAKE_ADJUST`) | Khớp tiêu hủy / hao hụt kho | Đạt |
| Audit Logs | **10** (khi bảng trống) | Giám sát bảo mật & vận hành | Đạt |

### 2.2 Phân bổ trạng thái lô (`ProductBatch`)
| Trạng thái | Số lô | Ghi chú |
|---|---:|---|
| `SAFE` | 173 | Hạn dùng vượt ngưỡng cận hạn (`D2_FRESH` / `D2_STANDARD`) |
| `NEAR_EXPIRY` | 16 | Hạn dùng nằm trong `[today, cutoff]` |
| `EXPIRED` | 13 | `expiryDate < today`, `reservedQty = 0` |
| `DISPOSED` | 15 | `onHandQty = 0`, `reservedQty = 0`, có `disposedAt` & phiếu `EXPIRED_DISPOSED` |
| `SOLD_OUT` | 2 | `onHandQty = 0`, `reservedQty = 0` |
| `RECALLED` | 1 | `reservedQty = 0`, giữ phục vụ demo cảnh báo thu hồi |
| **Tổng** | **220** | **100% lô có `harvestDate < expiryDate` và >= 1 `CultivationLog`** |

### 2.3 Phân bổ trạng thái đơn (`Order`) & phân bố 6 tháng
| Trạng thái đơn | Số đơn | Trạng thái vận chuyển | Trạng thái thanh toán |
|---|---:|---|---|
| `COMPLETED` | 345 | 100% `DELIVERED` | 100% `PAID` |
| `CANCELLED` | 70 | 100% `CANCELLED` | `UNPAID` (COD) / `FAILED`, `REFUNDED`, `REFUND_PENDING` (VNPay) |
| `FAILED` | 41 | `DELIVERY_FAILED` / `CANCELLED` | `PAID` (VNPay đã xuất giao) / `UNPAID` (COD) / `FAILED` |
| `SHIPPING` | 9 | 100% `DELIVERING` | `PAID` (VNPay) / `UNPAID` (COD) |
| `CONFIRMED` | 8 | `NOT_CREATED` | `PAID` (VNPay) / `UNPAID` (COD) |
| `PACKING` | 4 | `NOT_CREATED` | `PAID` (VNPay) / `UNPAID` (COD) |
| `PACKED` | 1 | `READY_TO_PICK` | `UNPAID` (COD) |
| `PENDING` | 2 | `NOT_CREATED` | `UNPAID` (COD) / `PENDING` (VNPay QueryDR demo) |
| **Tổng** | **480** | **Xu hướng tăng rõ trong 6 tháng gần nhất** *(nhãn tháng động theo `LocalDateTime.now(clock)`, ví dụ lần chạy 2026-12: `2026-06` -> `2026-12`: 2, 37, 54, 68, 89, 108, 122)* | **100% nhất quán** |

---

## 3. Báo cáo toàn vẹn & các lỗi đã phát hiện, khắc phục

Trong quá trình kiểm chứng `DataSeeder.java`, đã phát hiện và khắc phục **7 vấn đề toàn vẹn**:

1. **Bảo vệ dữ liệu thực (`seedIfEmpty` & `seedLoadDatasetIfNeeded`):** `seedIfEmpty()` kiểm tra cả `userRepository`, `categoryRepository`, `productRepository`, `orderRepository`. `seedLoadDatasetIfNeeded()` kiểm tra trước xem DB đã có dữ liệu hay chưa và có marker demo (`ADMIN_EMAIL`) hay không — nếu DB đã có dữ liệu thực không phải demo thì bỏ qua hoàn toàn, không chèn dữ liệu `LOAD-*`.
2. **Ràng buộc `H/R/F/A` trên đơn `load-seed`:** Trước đây các đơn `CONFIRMED`/`PACKING` tạo `OrderBatchAllocation(RESERVED)` trên lô ngẫu nhiên (kể cả lô hết hạn/đã hủy) nhưng không cộng `batch.reservedQty`. Đã sửa chỉ phân bổ `RESERVED` từ lô `LOAD-LOT-*` còn khả dụng (`SAFE`/`NEAR_EXPIRY`, `freeQty >= qty`) và cập nhật `batch.reservedQty` khớp 100% tổng `RESERVED` allocation (`R == A`, `F = H - R >= 0`).
3. **Lỗi `issuedQty` âm:** Trước đây `received` sinh trong `[40, 99]` trong khi `onHand` sinh trong `[20, 54]` dẫn tới `issued = received - onHand` bị âm (`-4`). Đã nâng `received = 60 + rng.nextInt(60)` đảm bảo `issued >= 0` và `onHand + issued <= received`.
4. **Lỗi ngày thu hoạch sau ngày hết hạn (`harvestDate > expiryDate`):** Ở các lô `EXPIRED`/`DISPOSED` trong `seedLoadDatasetIfNeeded()`, `harvestDate` sinh ngẫu nhiên độc lập với `expiryDate`. Đã tính `harvestDate` lùi từ `expiryDate` để mọi lô luôn thỏa `harvestDate < expiryDate` và `disposedAt >= expiryDate`.
5. **Đủ nhật ký canh tác & phiếu tiêu hủy cho toàn bộ 180 lô:** Bổ sung `CultivationLog` (`HARVESTING`, version 1) cho 38 lô mặc định và 135 lô `load-seed` chưa có nhật ký; bổ sung `InventoryAdjustment(EXPIRED_DISPOSED)` cho 9 lô `DISPOSED` của `load-seed`.
6. **Nhất quán giao hàng tươi sống (`FRESH` vs `DeliveryMode`):** Sửa `ORD-DEMO-006` và các đơn `load-seed` chứa sản phẩm `FRESH` không dùng `STANDARD_GHN` mà tự động dùng `FRESH_SAME_DAY`.
7. **Nhất quán `PaymentTransaction` & `AllocationStatus`:** Tạo đầy đủ `PaymentTransaction` cho toàn bộ đơn `VNPAY` trong `load-seed` (`PAID`/`FAILED` khớp `order.paymentStatus` và `totalAmountVnd`); gán `AllocationStatus.DAMAGED_WRITTEN_OFF` cho các đơn `FAILED` (`DELIVERY_FAILED`) và đặt `payStatus = PAID` + `PaymentTransactionStatus.PAID` cho đơn `VNPAY` đã xuất giao nhưng giao thất bại. `DataSeederValidationTests` cũng lọc `KPI-006` theo `o.getFailedAt()` khớp đúng `OrderRepository`.

---

## 4. Kết quả đối soát 6 KPI (cửa sổ 180 ngày / 6 tháng)

Mọi KPI trả về từ `AdminDashboardService.getSummary(today - 179, today, null)` đều **khớp 100%** khi tính lại trực tiếp từ DB trong `DataSeederValidationTests`:

| KPI | Giá trị đối soát (6 tháng) | Ghi chú kiểm chứng |
|---|---:|---|
| `KPI-001` Doanh thu thuần (`COMPLETED`, không phí ship) | **143,303,000 VND** | Khớp `SUM(subtotal_vnd)` của 345 đơn `COMPLETED` |
| `KPI-002` Tổng đơn / Hoàn tất / Tỷ lệ hủy | **480** / **345** / **14.58%** | 70 đơn `CANCELLED` / 480 tổng đơn |
| `KPI-003` AOV | **415,371 VND** | `ROUND(143,303,000 / 345)` |
| `KPI-004` Tồn `H` / `F` / Cận hạn / Hết hạn chưa hủy | **8,169** / **8,118** / **16** / **13** | Không đổi khi đổi bộ lọc `from`/`to` |
| `KPI-005` Flash Sale sell-through / sản lượng | **26.65%** (**165.400 kg**) | Khớp đơn `COMPLETED` có item `FLASH_SALE` |
| `KPI-006` Hao hụt kho (SL / kg / tỷ lệ) | **284** (**265.150 kg**, **1.31%**) | Tổng `InventoryAdjustment` hao hụt + đơn `DELIVERY_FAILED` đã trừ kho |

---

## 5. Hướng dẫn khởi tạo & kiểm chứng

### 5.1 Khởi tạo dữ liệu mặc định (20 SP / 45 lô / 14 đơn)
Tự động chạy khi khởi động ứng dụng (`agritrace.seed.enabled=true` mặc định) nếu DB đang trống:
```powershell
# Chạy với MySQL (cấu hình mặc định trong application.properties)
.\mvnw.cmd spring-boot:run

# Hoặc chạy với H2 in-memory (demo nhanh không cần MySQL)
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=h2"
```

### 5.2 Khởi tạo tập dữ liệu chuẩn 6 tháng (30 users / 88 SP / 220 lô / 480 đơn)
Kích hoạt profile `load-seed` (idempotent — chạy lại nhiều lần không tạo trùng; tự bỏ qua nếu DB đã có dữ liệu thực không mang marker demo `admin@agritrace.vn`):
*(Ngoài ra `StartupRunner` còn gọi `blogAndPostPurchaseSeeder.seedIfEmpty()`, `analyticsDataSeeder.seedIfEmpty()` và `dataSeeder.seedVouchersIfNeeded()`.)*
```powershell
# Trên MySQL
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=load-seed"

# Trên H2 in-memory
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=h2,load-seed"
```

### 5.3 Tắt auto-seed khi triển khai production
```powershell
$env:AGRITRACE_SEED_ENABLED="false"
# hoặc truyền tham số: --agritrace.seed.enabled=false
```

### 5.4 Chạy bộ kiểm thử kiểm chứng `DATA-01`
```powershell
.\mvnw.cmd test "-Dtest=DataSeederValidationTests,EndToEndMvpAcceptanceTests"
```
