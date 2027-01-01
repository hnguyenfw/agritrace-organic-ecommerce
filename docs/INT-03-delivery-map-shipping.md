# INT-03 — Delivery Map & Shipping Integration (Issue #2)

## 1. Tổng quan tích hợp

- **Vận chuyển (GHN):**
  - **Chế độ tích hợp chính:** GHN Sandbox v2 (`RealGhnClient`, kích hoạt khi `AGRITRACE_GHN_MODE=sandbox`).
  - **Chế độ dự phòng (Fallback / Local / Test):** `LocalGhnSimulator` (mặc định khi `AGRITRACE_GHN_MODE=simulator` hoặc không truyền biến môi trường).
  - Không hardcode `GHN_TOKEN` hay `GHN_SHOP_ID` trong mã nguồn.
- **Bản đồ (Leaflet + Esri):**
  - Dùng chung một bộ helper (`ensureLeafletLoaded`, `attachEsriBaseLayer`, `resolveVietnamCoords`) trong `storefront.js` cho cả 3 màn hình:
    1. **Checkout (`/thanh-toan`):** Bản đồ khoảng cách & ghim điểm giao, kết hợp đồng bộ 2 chiều với dropdown hành chính GHN (`Tỉnh/Thành → Quận/Huyện → Phường/Xã`) và ô nhập địa chỉ chi tiết.
    2. **QR Trace Passport (`/truy-xuat/{code}`):** Bản đồ định vị vùng trồng của lô hàng theo tỉnh/địa chỉ nông trại.
    3. **Nông trại liên kết (`/nong-trai`):** Bản đồ tổng quan vùng cung ứng ước tính của các nông trại đối tác, giữ nguyên danh sách nông trại bên dưới.
  - **Cơ chế fallback bản đồ:** Nền chính `Esri World Street Map` → tự động chuyển `Esri World Topo Map` khi `tileerror` → hiển thị thông báo dạng text thân thiện khi mất mạng/chặn CDN, không làm gián đoạn luồng đặt hàng.

## 2. Cấu hình môi trường GHN

Trong `src/main/resources/application.properties`:

```properties
agritrace.ghn.mode=${AGRITRACE_GHN_MODE:simulator}
agritrace.ghn.token=${GHN_TOKEN:}
agritrace.ghn.shop-id=${GHN_SHOP_ID:}
agritrace.ghn.base-url=${GHN_BASE_URL:https://dev-online-gateway.ghn.vn/shiip/public-api}
```

### Chạy với GHN Sandbox v2 (PowerShell)

```powershell
$env:AGRITRACE_GHN_MODE='sandbox'
$env:GHN_TOKEN='<token-ghn-sandbox>'
$env:GHN_SHOP_ID='<shop-id-ghn-sandbox>'
$env:AGRITRACE_DB_PASSWORD='1234'
.\mvnw.cmd -o spring-boot:run
```

### Chạy ở chế độ dự phòng (Simulator)

```powershell
$env:AGRITRACE_GHN_MODE='simulator'
$env:AGRITRACE_DB_PASSWORD='1234'
.\mvnw.cmd -o spring-boot:run
```

## 3. Quy tắc nghiệp vụ vận chuyển đã thống nhất

- **Vùng giao tươi sống (FRESH):** Thống nhất **D4 (`D4_ALLOWED_FRESH_DISTRICT_IDS`)** là nguồn xác định duy nhất cho cả `ShippingService` và `GoogleMapsDistanceService` (đã loại bỏ vòng tròn 15 km và điều kiện dựa trên bán kính).
- **Đơn hàng hỗn hợp (FRESH + STANDARD):** Không tự tách đơn; chặn `STANDARD_GHN` (`FRESH_REQUIRES_FAST_OR_PICKUP`), chỉ cho phép `FRESH_SAME_DAY` (trong vùng D4) hoặc `WAREHOUSE_PICKUP`.
- **Phân biệt thời gian:**
  - Trên khung bản đồ: hiển thị **khoảng cách ước tính & thời gian di chuyển tham khảo trên bản đồ** (ghi rõ không phải thời gian giao hàng dự kiến của GHN).
  - Trên khung báo giá vận chuyển: hiển thị **thời gian giao hàng dự kiến (UTC+7)** tính theo GHN / `Br175Evaluator` (D6/BR-175).
- **Tính lại phí & giữ phí đơn đã tạo:**
  - Frontend tự động gọi lại `POST /api/shipping/quote` khi đổi Tỉnh/Quận/Phường, chấm bản đồ hoặc đổi phương thức giao hàng.
  - Backend luôn tính lại phí từ `ShippingService.quote(...)` lúc tạo đơn và lưu cố định `shippingFeeVnd` vào bảng `orders`.

## 4. Kiểm thử

Bộ test tích hợp `Int03ShippingAndMapIntegrationTests` kiểm chứng:
- FRESH trong vùng D4 (có phí / miễn phí theo ngưỡng D4) và ngoài vùng D4 (`FRESH_DELIVERY_OUT_OF_ZONE`).
- Đơn hỗn hợp bị từ chối `STANDARD_GHN` (`FRESH_REQUIRES_FAST_OR_PICKUP`).
- `STANDARD_GHN` toàn quốc và `WAREHOUSE_PICKUP` (0đ).
- `GoogleMapsDistanceService.estimate(...)` tuân thủ tuyệt đối D4 (không dựa trên bán kính 15 km).
- `RealGhnClient` tích hợp GHN Sandbox v2 (mock `master-data/province`, `v2/shipping-order/fee`, `v2/shipping-order/leadtime`).
- Endpoint `/api/shipping/*` và bản đồ vùng cung ứng tại `/nong-trai`.
