# PHIẾU NỘP BÀI – HACKATHON 01

- **Mã đề:** 05
- **Họ và tên:** Trần Hoàng Duy	
- **Lớp:** KS24-CNTT1
- **Link repository GitHub:** https://github.com/AIDrivenSoftwareDevelopment/-HCM-KS24-CNTT1_AIDD_Hackathon01
- **Hệ điều hành:** Windows
- **Phiên bản Java, Node.js:** Java 17 (`jdk-17.0.21.1`, Gradle toolchain Java 17), Node.js `v23.5.0` (npm `11.18.0`)

---

## 1. Tài liệu chuẩn bị trước khi giao việc cho agent (mục 4.5)

Ghi đường dẫn các tệp quy ước dự án, đặc tả và kế hoạch trong repository (giảng viên chấm trực tiếp trên các tệp này). Ghi rõ tệp và mục chứa quyết định của bạn về trường hợp tăng suất sau giờ chốt bếp (mục 4.3):

```text
- Quy ước dự án cho agent: AGENTS.md
- Tài liệu đặc tả (gồm trường hợp biên & phạm vi không làm): docs/spec.md
- Kế hoạch chia bước và cách kiểm chứng: docs/plan.md
- Quyết định về trường hợp tăng suất sau giờ chốt bếp (mục 4.3): docs/spec.md — Mục 4 ("Quy tắc tự quyết — Tăng suất sau giờ chốt bếp (Mục 4.3)"): chặn tăng suất (409 Conflict) đối với đơn giao ngày mai (deliveryDate == TODAY + 1), kèm lý do và ca kiểm trên đơn #3.
```

---

## 2. Bằng chứng chạy thật – mục 4.1 (Sửa lỗi tạo đơn, lọc theo ngày giao, xác nhận đơn)

Ghi đầu vào và kết quả chạy thật: ca thành công và ca lỗi (VD: tạo đơn vượt số suất còn lại, tạo đơn bằng đúng số suất còn lại, lọc ngày `2026-12-18` kèm trạng thái, ngày sai, xác nhận đơn đã qua ngày giao, xác nhận đơn không tồn tại).

```shell
# Khởi tạo lại CSDL gốc (init.sql), chạy Backend (gradlew.bat bootRun, TODAY=2026-12-16)
curl.exe -s http://localhost:8080/api/health

# Lọc ngày giao & kết hợp trạng thái, ngày sai
curl.exe -s "http://localhost:8080/api/orders?date=2026-12-18"
curl.exe -s "http://localhost:8080/api/orders?date=2026-12-18&status=PENDING"
curl.exe -s "http://localhost:8080/api/orders?date=2026-13-01"

# Tạo đơn vượt hạn mức, dưới 5 suất, số thập phân, bằng đúng số còn lại, và đơn CANCELLED không giữ suất
curl.exe -X POST http://localhost:8080/api/orders -H "Content-Type: application/json" -d "{\"menuItemId\":4,\"companyName\":\"Cong ty Vuot Han Muc\",\"deliveryDate\":\"2026-12-19\",\"quantity\":10}"
curl.exe -X POST http://localhost:8080/api/orders -H "Content-Type: application/json" -d "{\"menuItemId\":4,\"companyName\":\"Cong ty It Suat\",\"deliveryDate\":\"2026-12-19\",\"quantity\":4}"
curl.exe -X POST http://localhost:8080/api/orders -H "Content-Type: application/json" -d "{\"menuItemId\":4,\"companyName\":\"Cong ty Thap Phan\",\"deliveryDate\":\"2026-12-19\",\"quantity\":5.5}"
curl.exe -X POST http://localhost:8080/api/orders -H "Content-Type: application/json" -d "{\"menuItemId\":4,\"companyName\":\"Cong ty Vua Du\",\"deliveryDate\":\"2026-12-19\",\"quantity\":5}"
curl.exe -X POST http://localhost:8080/api/orders -H "Content-Type: application/json" -d "{\"menuItemId\":2,\"companyName\":\"Cong ty Full 50\",\"deliveryDate\":\"2026-12-18\",\"quantity\":50}"

# Xác nhận đơn (giao đúng hôm nay, sai trạng thái, quá hạn / không tồn tại) + JUnit test đơn PENDING quá hạn
curl.exe -X POST http://localhost:8080/api/orders/2/confirm
curl.exe -X POST http://localhost:8080/api/orders/1/confirm
curl.exe -X POST http://localhost:8080/api/orders/11/confirm
curl.exe -X POST http://localhost:8080/api/orders/999/confirm
.\gradlew.bat test --no-daemon  # confirmOrder_allowsTodayPending_blocksPastAndWrongStatusAndMissing
```

```text
GET /api/health
  => HTTP 200 | {"today":"2026-12-16","ok":true}

GET /api/orders?date=2026-12-18
  => HTTP 200 | 4 đơn có id: [5, 6, 7, 8]

GET /api/orders?date=2026-12-18&status=PENDING
  => HTTP 200 | 2 đơn có id: [5, 7]

GET /api/orders?date=2026-13-01
  => HTTP 400 | {"error":"date is not a valid calendar date"}

POST /api/orders (món 4, 2026-12-19, 10 suất — vượt 5 suất còn lại)
  => HTTP 409 | {"error":"Not enough boxes left for this menu item on that day"}

POST /api/orders (món 4, 2026-12-19, 4 suất — dưới mức tối thiểu 5)
  => HTTP 400 | {"error":"quantity must be a whole number >= 5"}

POST /api/orders (món 4, 2026-12-19, 5.5 suất — không nguyên)
  => HTTP 400 | {"error":"Invalid JSON payload"}

POST /api/orders (món 4, 2026-12-19, 5 suất — bằng đúng số suất còn lại)
  => HTTP 201 | {"order":{"id":23,"menuItem":{"id":4,"name":"Com chay thap cam","unitPrice":40000,"dailyLimit":30},"companyName":"Cong ty Vua Du","deliveryDate":"2026-12-19","quantity":5,"unitPrice":40000,"baseAmount":200000,"status":"PENDING",...}}

POST /api/orders (món 2, 2026-12-18, 50 suất — đơn #8 CANCELLED 12 suất không giữ suất)
  => HTTP 201 | {"order":{"id":24,"menuItem":{"id":2,"name":"Com suon nuong","unitPrice":50000,"dailyLimit":50},"companyName":"Cong ty Full 50","deliveryDate":"2026-12-18","quantity":50,"baseAmount":2500000,"status":"PENDING",...}}

POST /api/orders/2/confirm (đơn #2 PENDING giao đúng TODAY 2026-12-16)
  => HTTP 200 | {"order":{"id":2,...,"deliveryDate":"2026-12-16","status":"CONFIRMED",...}}

POST /api/orders/1/confirm (đơn #1 đã CONFIRMED)
  => HTTP 409 | {"error":"Only PENDING orders can be confirmed"}

POST /api/orders/11/confirm (đơn #11 DELIVERED, 2026-12-14)
  => HTTP 409 | {"error":"Only PENDING orders can be confirmed"}

POST /api/orders/999/confirm (đơn không tồn tại)
  => HTTP 404 | {"error":"Order not found"}

JUnit test (đơn PENDING ngày giao quá khứ 2026-12-15 < TODAY 2026-12-16 — init.sql không có sẵn đơn PENDING quá hạn):
  MealOrderServiceTest.confirmOrder_allowsTodayPending_blocksPastAndWrongStatusAndMissing() => PASSED (HTTP 409 Conflict)

UI React (http://localhost:5173):
  - Lọc ngày 2026-12-18 + trạng thái "Chờ xác nhận" hiển thị đúng #5, #7, #24; bấm "Xoá ngày" khôi phục đầy đủ danh sách.
  - Tạo đơn "Cong ty UI E2E" (#25) và bấm nút "Xác nhận" cập nhật ngay thành "Đã xác nhận", tải lại trang (F5) vẫn giữ nguyên, 0 lỗi đỏ trên Console.
```

---

## 3. Bằng chứng chạy thật – mục 4.2 (Tăng suất và lịch sử)

Ghi các ca: thêm 1–10 suất, thêm từ 11 suất, thêm vượt số suất còn lại, tăng suất lần 3, số suất mới sai, đơn đã tới ngày giao, xem lịch sử.

```shell
# Thêm vượt số suất còn lại (#5 còn 5 suất, thử +6 -> 46) và kiểm tra giữ nguyên 40 suất
curl.exe -X POST http://localhost:8080/api/orders/5/quantity -H "Content-Type: application/json" -d "{\"newQuantity\":46}"
curl.exe -s http://localhost:8080/api/orders/5

# Thêm 1-10 suất bằng đúng số còn lại (#5: 40 -> 45, +5 suất, đơn giá 45.000)
curl.exe -X POST http://localhost:8080/api/orders/5/quantity -H "Content-Type: application/json" -d "{\"newQuantity\":45}"

# Thêm từ 11 suất (#10: 20 -> 35, +15 suất, đơn giá 55.000: 10*55000 + 5*49500 = 797500)
curl.exe -X POST http://localhost:8080/api/orders/10/quantity -H "Content-Type: application/json" -d "{\"newQuantity\":35}"

# Tăng suất lần 3 (#9 đã modifyCount = 2)
curl.exe -X POST http://localhost:8080/api/orders/9/quantity -H "Content-Type: application/json" -d "{\"newQuantity\":20}"

# Số suất mới sai: thiếu, không lớn hơn số cũ, thêm quá 30 suất
curl.exe -X POST http://localhost:8080/api/orders/17/quantity -H "Content-Type: application/json" -d "{}"
curl.exe -X POST http://localhost:8080/api/orders/17/quantity -H "Content-Type: application/json" -d "{\"newQuantity\":30}"
curl.exe -X POST http://localhost:8080/api/orders/21/quantity -H "Content-Type: application/json" -d "{\"newQuantity\":41}"

# Đơn đã tới ngày giao (#1 giao 2026-12-16), sai trạng thái (#11 DELIVERED, #8 CANCELLED), không tồn tại (#999)
curl.exe -X POST http://localhost:8080/api/orders/1/quantity -H "Content-Type: application/json" -d "{\"newQuantity\":35}"
curl.exe -X POST http://localhost:8080/api/orders/11/quantity -H "Content-Type: application/json" -d "{\"newQuantity\":30}"
curl.exe -X POST http://localhost:8080/api/orders/8/quantity -H "Content-Type: application/json" -d "{\"newQuantity\":20}"
curl.exe -X POST http://localhost:8080/api/orders/999/quantity -H "Content-Type: application/json" -d "{\"newQuantity\":30}"

# Xem lịch sử qua API và kiểm tra trực tiếp trong MySQL
curl.exe -s http://localhost:8080/api/orders/5
curl.exe -s http://localhost:8080/api/orders/10
mysql -u root -p -D cateringbox_db -e "SELECT * FROM quantity_change_logs; SELECT id, name, daily_limit FROM menu_items;"
```

```text
POST /api/orders/5/quantity {"newQuantity":46} (vượt 5 suất còn lại)
  => HTTP 409 | {"error":"Not enough boxes left for this menu item on that day"}
GET /api/orders/5
  => HTTP 200 | quantity vẫn giữ nguyên 40, modifyCount = 0

POST /api/orders/5/quantity {"newQuantity":45} (+5 suất, bằng đúng số còn lại)
  => HTTP 200 | {"fee":225000,"history":[{"id":1,"orderId":5,"oldQuantity":40,"newQuantity":45,"addedBoxes":5,"fee":225000,"changedDate":"2026-12-16"}],"order":{"id":5,...,"quantity":45,"modifyCount":1,"addedAmount":225000,...}}

POST /api/orders/10/quantity {"newQuantity":35} (+15 suất: 10*55000 + 5*49500)
  => HTTP 200 | {"fee":797500,"history":[{"id":2,"orderId":10,"oldQuantity":20,"newQuantity":35,"addedBoxes":15,"fee":797500,"changedDate":"2026-12-16"}],"order":{"id":10,...,"quantity":35,"modifyCount":1,"addedAmount":797500,...}}

POST /api/orders/9/quantity {"newQuantity":20} (lần thứ 3)
  => HTTP 409 | {"error":"Maximum quantity increase limit (2) reached"}

POST /api/orders/17/quantity {} (thiếu newQuantity)
  => HTTP 400 | {"error":"newQuantity is required"}

POST /api/orders/17/quantity {"newQuantity":30} (không lớn hơn số cũ 30)
  => HTTP 400 | {"error":"newQuantity must be greater than current quantity"}

POST /api/orders/21/quantity {"newQuantity":41} (thêm 31 suất > 30)
  => HTTP 400 | {"error":"Cannot add more than 30 boxes in one change"}

POST /api/orders/1/quantity {"newQuantity":35} (deliveryDate = 2026-12-16 = TODAY)
  => HTTP 409 | {"error":"Delivery date has arrived or passed; boxes can no longer be added"}

POST /api/orders/11/quantity {"newQuantity":30} (DELIVERED)
  => HTTP 409 | {"error":"Only PENDING or CONFIRMED orders can increase quantity"}

POST /api/orders/8/quantity {"newQuantity":20} (CANCELLED)
  => HTTP 409 | {"error":"Only PENDING or CONFIRMED orders can increase quantity"}

POST /api/orders/999/quantity {"newQuantity":30} (không tồn tại)
  => HTTP 404 | {"error":"Order not found"}

MySQL bảng quantity_change_logs & menu_items:
  id | added_boxes | changed_date | fee    | new_quantity | old_quantity | order_id
  1  | 5           | 2026-12-16   | 225000 | 45           | 40           | 5
  2  | 15          | 2026-12-16   | 797500 | 35           | 20           | 10
  menu_items.daily_limit nguyên vẹn: [60, 50, 40, 30, 40, 30].

UI React (http://localhost:5173):
  - Bấm "Tăng suất" trên đơn #25 (10 -> 15 suất) báo thành công phí 200.000 VND; bấm "Lịch sử" trên #5 và #25 hiển thị bảng lịch sử đầy đủ, tải lại trang (F5) dữ liệu lịch sử vẫn giữ nguyên từ MySQL.
```

---

## 4. Bằng chứng chạy thật – mục 4.3 (Giao đơn và báo cáo)

Ghi các ca: giao đúng giờ, phí dịch vụ chạm trần, giao trễ từ 30 phút, số phút trễ sai, giao đơn chưa xác nhận hoặc chưa tới ngày giao, tăng suất sau giờ chốt bếp (theo quyết định của bạn), báo cáo một ngày, báo cáo sai tham số.

```shell
# Tăng suất sau giờ chốt bếp (đơn #3 giao ngày mai 2026-12-17 = TODAY + 1 -> chặn 409 theo docs/spec.md mục 4)
curl.exe -X POST http://localhost:8080/api/orders/3/quantity -H "Content-Type: application/json" -d "{\"newQuantity\":30}"

# Giao đúng giờ (#1: tạm tính 1.350.000, không truyền lateMinutes -> 0) & kiểm tra chặn sau DELIVERED
curl.exe -X POST http://localhost:8080/api/orders/1/deliver -H "Content-Type: application/json" -d "{}"
curl.exe -X POST http://localhost:8080/api/orders/1/confirm
curl.exe -X POST http://localhost:8080/api/orders/1/quantity -H "Content-Type: application/json" -d "{\"newQuantity\":35}"

# Giao trễ 29 phút vẫn tính phí (#2: tạm tính 1.000.000) vs giao trễ 35 phút miễn phí DV (#20: tạm tính 1.100.000)
curl.exe -X POST http://localhost:8080/api/orders/2/deliver -H "Content-Type: application/json" -d "{\"lateMinutes\":29}"
curl.exe -X POST http://localhost:8080/api/orders/20/deliver -H "Content-Type: application/json" -d "{\"lateMinutes\":35}"

# Ca lỗi giao đơn: lateMinutes âm/thập phân (400), chưa xác nhận #4 (409), chưa tới ngày giao #3 (409), không tồn tại #999 (404)
curl.exe -X POST http://localhost:8080/api/orders/3/deliver -H "Content-Type: application/json" -d "{\"lateMinutes\":-5}"
curl.exe -X POST http://localhost:8080/api/orders/3/deliver -H "Content-Type: application/json" -d "{\"lateMinutes\":1.5}"
curl.exe -X POST http://localhost:8080/api/orders/4/deliver -H "Content-Type: application/json" -d "{\"lateMinutes\":0}"
curl.exe -X POST http://localhost:8080/api/orders/3/deliver -H "Content-Type: application/json" -d "{\"lateMinutes\":0}"
curl.exe -X POST http://localhost:8080/api/orders/999/deliver -H "Content-Type: application/json" -d "{\"lateMinutes\":0}"

# Báo cáo theo ngày giao (2026-12-15, 2026-12-16) & tham số sai
curl.exe -s "http://localhost:8080/api/reports/daily?date=2026-12-15"
curl.exe -s "http://localhost:8080/api/reports/daily?date=2026-12-16"
curl.exe -s "http://localhost:8080/api/reports/daily"
curl.exe -s "http://localhost:8080/api/reports/daily?date=2026-02-30"

# Kiểm chứng phí dịch vụ chạm trần 150.000 (subtotal 3.200.000) & làm tròn lên 1.224.000 -> 62.000 bằng JUnit
.\gradlew.bat test --no-daemon --rerun-tasks
```

```text
POST /api/orders/3/quantity {"newQuantity":30} (đơn #3 giao ngày mai 2026-12-17 — sau giờ chốt bếp)
  => HTTP 409 | {"error":"Past kitchen cutoff time (delivery is tomorrow); boxes can no longer be added"}

POST /api/orders/1/deliver {} (giao đúng giờ, tạm tính 1.350.000)
  => HTTP 200 | status="DELIVERED", lateMinutes=0, serviceFee=68000, vatAmount=113000, totalAmount=1531000, deliveredDate="2026-12-16"

POST /api/orders/1/confirm (sau DELIVERED)
  => HTTP 409 | {"error":"Only PENDING orders can be confirmed"}

POST /api/orders/1/quantity {"newQuantity":35} (sau DELIVERED)
  => HTTP 409 | {"error":"Only PENDING or CONFIRMED orders can increase quantity"}

POST /api/orders/2/deliver {"lateMinutes":29} (trễ 29 phút vẫn tính phí, tạm tính 1.000.000)
  => HTTP 200 | status="DELIVERED", lateMinutes=29, serviceFee=50000, vatAmount=84000, totalAmount=1134000, deliveredDate="2026-12-16"

POST /api/orders/20/deliver {"lateMinutes":35} (trễ >= 30 phút miễn phí DV, tạm tính 1.100.000)
  => HTTP 200 | status="DELIVERED", lateMinutes=35, serviceFee=0, vatAmount=88000, totalAmount=1188000, deliveredDate="2026-12-16"

POST /api/orders/3/deliver {"lateMinutes":-5}
  => HTTP 400 | {"error":"lateMinutes must be a whole number >= 0"}

POST /api/orders/3/deliver {"lateMinutes":1.5}
  => HTTP 400 | {"error":"Invalid JSON payload"}

POST /api/orders/4/deliver {"lateMinutes":0} (đơn #4 PENDING chưa xác nhận)
  => HTTP 409 | {"error":"Only CONFIRMED orders can be delivered"}

POST /api/orders/3/deliver {"lateMinutes":0} (đơn #3 CONFIRMED nhưng giao 2026-12-17 != TODAY)
  => HTTP 409 | {"error":"Orders can only be delivered on their delivery date"}

POST /api/orders/999/deliver {"lateMinutes":0} (không tồn tại)
  => HTTP 404 | {"error":"Order not found"}

GET /api/reports/daily?date=2026-12-15
  => HTTP 200 | {"date":"2026-12-15","deliveredOrders":4,"totalBoxes":100,"totalDailyLimit":250,"fillRate":40,"totalRevenue":5338000}

GET /api/reports/daily?date=2026-12-16 (sau khi giao #1, #2, #20)
  => HTTP 200 | {"date":"2026-12-16","deliveredOrders":3,"totalBoxes":70,"totalDailyLimit":250,"fillRate":28,"totalRevenue":3853000}

GET /api/reports/daily (thiếu tham số date)
  => HTTP 400 | {"error":"date must be a valid YYYY-MM-DD date"}

GET /api/reports/daily?date=2026-02-30 (ngày không hợp lệ)
  => HTTP 400 | {"error":"date is not a valid calendar date"}

Phí dịch vụ chạm trần 150.000 & biên làm tròn (trên init.sql gốc max đơn = 60 * 45.000 = 2.700.000 < 3.000.000, nên kiểm chứng bằng JUnit test thật trên MealOrderService):
  .\gradlew.bat test --no-daemon --rerun-tasks => BUILD SUCCESSFUL (14/14 tests PASSED, 0 failures, 0 errors):
  - deliveryFeeAndVatFormulas_matchAllSpecBoundaryCases(): subtotal=1.224.000 -> serviceFee=62.000; subtotal=3.200.000 -> serviceFee=150.000, VAT=268.000; fillRate(90,240)=38% (PASSED)
  - deliverOrder_appliesServiceFeeCapAndLateWaiver_andValidatesErrors(): subtotal=3.200.000, lateMinutes=29 -> serviceFee=150.000, vatAmount=268.000, totalAmount=3.618.000; lateMinutes=30 -> serviceFee=0 (PASSED)

UI React (http://localhost:5173):
  - Khối "Báo cáo theo ngày giao" hiển thị chính xác ngày 2026-12-15 (4 đơn, 100/250 suất, 40%, 5.338.000 VND) và 2026-12-16 (3 đơn, 70/250 suất, 28%, 3.853.000 VND), 0 lỗi đỏ trên Console.
```

---

## 5. Phản biện mã agent – mục 4.4 (`sample-agent.diff`)

| STT | Đoạn mã lỗi | Hậu quả khi chạy thật (ví dụ bằng dữ liệu mẫu) | Cách sửa đúng |
|---|---|---|---|
| 1 | `MealOrderService.listOrders` (`if (date != null)` chỉ gọi `findByDeliveryDateOrderByIdAsc(date)`, còn khối `if (status != null)` bị đặt bên trong nhánh `else`). | Khi lọc đồng thời ngày giao và trạng thái, bộ lọc `status` bị bỏ qua hoàn toàn. Ví dụ với `init.sql`: gọi `GET /api/orders?date=2026-12-18&status=PENDING` trả cả 4 đơn ngày `2026-12-18` (`#5` PENDING, `#6` CONFIRMED, `#7` PENDING, `#8` CANCELLED) thay vì chỉ trả `#5` và `#7`. | Đưa đoạn lọc `if (status != null)` ra ngoài nhánh `else` (hoặc dùng phương thức repository kết hợp `findByDeliveryDateAndStatusOrderByIdAsc(date, status)`) để áp dụng đồng thời cả hai bộ lọc khi cùng được truyền. |
| 2 | `MealOrderService.remainingBoxes` gọi `menuItem.setDailyLimit(menuItem.getDailyLimit() - usedBoxes); return menuItem.getDailyLimit();`. | Ghi đè trực tiếp trường `dailyLimit` trên entity JPA `MenuItem`. Trong `changeQuantity` (có `@Transactional`), Hibernate dirty-checking tự động thực thi `UPDATE menu_items SET daily_limit = ...` xuống MySQL, phá hỏng vĩnh viễn hạn mức mỗi ngày của món cho tất cả các ngày khác (còn trong `createOrder` trả sai `menuItem.dailyLimit` trong JSON). Ví dụ với `init.sql`: tăng suất đơn `#5` (món 1 `Com ga xoi mo`, `daily_limit = 60`, ngày `2026-12-18` có `#5` 40 suất + `#6` 15 suất = `55` suất) làm `menu_items.daily_limit` của món 1 bị ghi đè thành `5` trong DB; sau đó đặt đơn món 1 cho ngày trống `2026-12-25` với `10` suất bị chặn `409` sai. | Tuyệt đối không gọi `menuItem.setDailyLimit(...)`; tính toán bằng biến cục bộ không thay đổi entity: `return Math.max(0, menuItem.getDailyLimit() - usedBoxes);`. |
| 3 | `MealOrderService.changeQuantity` kiểm tra `if (order.getDeliveryDate().isBefore(today))` thay vì `<= today`. | Chỉ chặn các đơn có ngày giao ở quá khứ (`deliveryDate < TODAY`), bỏ lọt đơn có ngày giao **đúng hôm nay** (`deliveryDate == TODAY`), vi phạm quy tắc 4.2 (`deliveryDate <= TODAY → 409`). Ví dụ với `init.sql` (`TODAY = 2026-12-16`): gọi `POST /api/orders/1/quantity` với `{"newQuantity": 35}` trên đơn `#1` (`CONFIRMED`, giao `2026-12-16`, 30 suất) hoặc đơn `#2` (`PENDING`, giao `2026-12-16`) vẫn thành công `200` và cộng phí thay vì trả `409`. | Sửa điều kiện thành `if (!order.getDeliveryDate().isAfter(today))` để chặn cả ngày đã qua lẫn đúng ngày giao `TODAY` (đồng thời áp dụng quy tắc giờ chốt bếp cho `deliveryDate == TODAY + 1` theo đặc tả mục 4.3). |

---

## 6. Git, phạm vi sửa và build (mục 4.5)

Dán kết quả `git log --oneline`, `git diff --stat <commit đầu> HEAD`, `git status` và `npm run build` (trong `frontend/`). Ghi 1–2 câu nhận xét: có tệp nào bị sửa ngoài phạm vi không.

```text
$ git log --oneline (trước commit cuối cập nhật submission.md)
31e491c feat(4.3): add order delivery calculation, kitchen cutoff enforcement, and daily report
5c38833 feat(4.2): add quantity increase with tiered pricing and MySQL change history
89f42a3 feat(4.1): enforce daily box limit, add delivery date filter and order confirmation
caa1b01 docs: add AGENTS.md, specification, and step-by-step plan
cb94b5e chore: initial starter-kit

$ git diff --stat cb94b5e HEAD (toàn bộ phần tài liệu + mã nguồn 4.1-4.3)
 AGENTS.md                                          |  85 +++++
 .../controller/MealOrderController.java            |  34 +-
 .../cateringbox/controller/ReportController.java   |  23 ++
 .../com/cateringbox/dto/ChangeQuantityRequest.java |   8 +
 .../com/cateringbox/dto/DailyReportResponse.java   |  32 ++
 .../com/cateringbox/dto/DeliverOrderRequest.java   |   8 +
 .../com/cateringbox/model/QuantityChangeLog.java   |  51 +++
 .../repository/MealOrderRepository.java            |   9 +
 .../repository/QuantityChangeLogRepository.java    |   9 +
 .../com/cateringbox/service/MealOrderService.java  | 192 +++++++++-
 .../src/main/resources/application.properties      |   1 +
 .../cateringbox/service/MealOrderServiceTest.java  | 385 +++++++++++++++++++++
 cateringbox-order/frontend/src/App.jsx             | 293 +++++++++++++++-
 cateringbox-order/frontend/src/api/ordersApi.js    |  44 ++-
 cateringbox-order/frontend/src/styles.css          |   9 +
 docs/plan.md                                       |  55 +++
 docs/spec.md                                       | 173 +++++++++
 17 files changed, 1401 insertions(+), 10 deletions(-)

$ git status (sau khi commit submission.md)
On branch master
nothing to commit, working tree clean

$ npm run build (trong cateringbox-order/frontend/)
> cateringbox-frontend@1.0.0 build
> vite build

vite v5.4.21 building for production...
✓ 32 modules transformed.
dist/index.html                   0.42 kB │ gzip:  0.29 kB
dist/assets/index-CWSogzFI.css    1.53 kB │ gzip:  0.64 kB
dist/assets/index-DpWxtvKR.js   153.05 kB │ gzip: 48.84 kB
✓ built in 863ms
```

**Nhận xét phạm vi sửa:** Không có tệp nào bị sửa ngoài phạm vi đề bài; mọi thay đổi chỉ nằm trong bộ tài liệu chuẩn bị (`AGENTS.md`, `docs/`), mã Backend/Frontend/Test cho mục 4.1–4.3 và phiếu nộp bài `submission.md`. Các tệp cấm sửa (`sample-agent.diff`, `cateringbox-order/database/init.sql`) giữ nguyên 100% so với commit gốc `cb94b5e`, và `.env`, `backend/build/`, `backend/.gradle/`, `frontend/node_modules/`, `frontend/dist/` không bị đưa vào Git.
