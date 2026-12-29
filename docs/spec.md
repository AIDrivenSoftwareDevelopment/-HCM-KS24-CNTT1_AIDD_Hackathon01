# Đặc Tả Nghiệp Vụ & Kỹ Thuật — CateringBox (`cateringbox-order`)

Tài liệu đặc tả cho đề thi AIDD Hackathon 01 – Mã đề 05, bao gồm quy tắc nền, hợp đồng API, lược đồ bảng lịch sử, quy tắc tự quyết giờ chốt bếp, bảng trường hợp biên và phạm vi không làm.

---

## 1. Quy tắc nền của hệ thống

1. **Ngày hệ thống (`TODAY`):** Đọc từ `CATERINGBOX_TODAY` (`cateringbox.today`, mặc định `2026-12-16`). Không viết cứng trong mã.
2. **Đơn giữ suất:**
   - Giữ suất: `PENDING`, `CONFIRMED`, `DELIVERED`.
   - Không giữ suất: `CANCELLED`.
3. **Số suất còn lại của một món `M` vào ngày giao `D`:**
   $$\text{remaining}(M, D) = \max\Big(0,\; M.\text{dailyLimit} - \sum_{\substack{o.\text{menuItem}=M \\ o.\text{deliveryDate}=D \\ o.\text{status} \in \{\text{PENDING},\text{CONFIRMED},\text{DELIVERED}\}}} o.\text{quantity}\Big)$$
4. **Đơn giá & tiền gốc:** `unitPrice` chốt tại thời điểm tạo đơn; `baseAmount = initialQuantity * unitPrice` (số nguyên VND).
5. **Giờ chốt bếp:** Bếp chốt số suất ngày giao `D` lúc 15:00 ngày `D - 1`. Vì hệ thống chỉ lưu ngày (không lưu giờ), mọi đơn có `deliveryDate == TODAY + 1` được coi là **đã qua giờ chốt bếp**. Giờ chốt bếp **chỉ** áp dụng cho nghiệp vụ tăng suất (không chặn tạo đơn hoặc xác nhận đơn ở mục 4.1).
6. **Định dạng lỗi:** `{ "error": "<thông báo rõ nguyên nhân>" }` với HTTP `400`, `404`, `409`.

---

## 2. Thiết kế bảng MySQL mới

Bảng `quantity_change_logs` (khai báo qua `@Entity QuantityChangeLog`, tự động tạo bởi Hibernate `ddl-auto=update`, không sửa `database/init.sql`):

| Cột | Kiểu MySQL | Ràng buộc | Ý nghĩa |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PRIMARY KEY AUTO_INCREMENT` | Mã bản ghi lịch sử |
| `order_id` | `BIGINT` | `NOT NULL` | Mã đơn (`meal_orders.id`) |
| `old_quantity` | `INT` | `NOT NULL` | Số suất trước khi tăng |
| `new_quantity` | `INT` | `NOT NULL` | Số suất sau khi tăng |
| `added_boxes` | `INT` | `NOT NULL` | Số suất thêm (`new_quantity - old_quantity`) |
| `fee` | `INT` | `NOT NULL` | Phí tăng suất của riêng lần này (VND) |
| `changed_date` | `DATE` | `NOT NULL` | Ngày thực hiện tăng suất (`TODAY`) |

---

## 3. Đặc tả chức năng & Hợp đồng API

### 3.1. Mục 4.1 — Sửa lỗi tạo đơn, lọc theo ngày giao và xác nhận đơn

1. **Tạo đơn — `POST /api/orders`:**
   - Giữ toàn bộ kiểm tra sẵn có: `companyName` không trống (`400`), `menuItemId` tồn tại (`400`/`404`), `deliveryDate` đúng `YYYY-MM-DD` và `> TODAY` (`400`), `quantity` là số nguyên `>= 5` (`400`).
   - **Bổ sung sửa lỗi:** Tính `remaining = remaining(menuItem, deliveryDate)`.
     - Nếu `quantity > remaining` → `409 Conflict`.
     - Nếu `quantity <= remaining` (bao gồm `quantity == remaining`) → tạo đơn `PENDING` (`201 Created`).
2. **Lọc danh sách đơn — `GET /api/orders?status=&date=`:**
   - `status` (tuỳ chọn): nếu có, phải thuộc `{PENDING, CONFIRMED, DELIVERED, CANCELLED}`, sai → `400`.
   - `date` (tuỳ chọn): nếu có, phải là ngày hợp lệ `YYYY-MM-DD`, sai (VD `2026-13-01`, `2026-02-30`, `abc`) → `400`.
   - Khi truyền đồng thời `status` và `date`, áp dụng **cả hai** điều kiện (giao tập kết quả), sắp xếp tăng dần theo `id`.
   - Giao diện React: thêm ô chọn ngày giao (`<input type="date">`) và nút xóa lọc, kết hợp với ô chọn trạng thái.
3. **Xác nhận đơn — `POST /api/orders/{id}/confirm`:**
   - Đơn không tồn tại → `404`.
   - `status != PENDING` → `409`.
   - `deliveryDate < TODAY` → `409`. Đơn có `deliveryDate == TODAY` **vẫn xác nhận được**.
   - Thành công: chuyển `status = CONFIRMED`, trả `200 { "order": ... }`.
   - Giao diện React: nút **Xác nhận** trên từng đơn ở trạng thái `PENDING`.

### 3.2. Mục 4.2 — Tăng số suất có tính phí và lưu lịch sử

1. **Tăng số suất — `POST /api/orders/{id}/quantity`:**
   - Body: `{ "newQuantity": <số nguyên> }`.
   - Thứ tự kiểm tra:
     1. `newQuantity == null` → `400`.
     2. Không tìm thấy đơn `id` → `404`.
     3. `status != PENDING && status != CONFIRMED` (`DELIVERED`, `CANCELLED`) → `409`.
     4. `newQuantity <= order.quantity` hoặc `addedBoxes = newQuantity - order.quantity > 30` → `400`.
     5. `deliveryDate <= TODAY` → `409`.
     6. `deliveryDate == TODAY + 1` → `409` (theo quy tắc tự quyết ở mục 5).
     7. `order.modifyCount >= 2` → `409`.
     8. `addedBoxes > remaining(order.menuItem, order.deliveryDate)` → `409` (không thay đổi số suất đơn).
   - **Công thức phí tăng suất** (tính riêng cho mỗi lần tăng, theo `order.unitPrice`):
     - `fullBoxes = min(addedBoxes, 10)` → tính `100%` đơn giá.
     - `discountedBoxes = max(addedBoxes - 10, 0)` → tính `90%` đơn giá.
     - `fee = unitPrice * fullBoxes + ((unitPrice * 9L * discountedBoxes + 5L) / 10L)`.
   - **Cập nhật (`@Transactional`):**
     - `order.quantity = newQuantity`
     - `order.modifyCount += 1`
     - `order.addedAmount += fee`
     - Lưu 1 bản ghi `QuantityChangeLog(orderId, oldQuantity, newQuantity, addedBoxes, fee, TODAY)` vào MySQL.
     - Trả `200 { "order": ..., "fee": fee, "history": [...] }` (`history` sắp xếp tăng dần theo `id`).
2. **Xem chi tiết & lịch sử đơn — `GET /api/orders/{id}`:**
   - Không tồn tại → `404`.
   - Trả `200 { "order": ..., "history": [...] }`.
3. **Giao diện React:** Nút **Tăng suất** (nhập `newQuantity`) và khu vực xem **Lịch sử tăng suất** cho từng đơn đọc từ API (tải lại trang vẫn còn dữ liệu từ MySQL).

### 3.3. Mục 4.3 — Giao đơn, phí dịch vụ, VAT và báo cáo theo ngày giao

1. **Giao đơn — `POST /api/orders/{id}/deliver`:**
   - Body (tuỳ chọn): `{ "lateMinutes": <số nguyên >= 0> }`. Không truyền hoặc `null` → mặc định `0`. Âm (`< 0`) hoặc không phải số nguyên → `400`.
   - Đơn không tồn tại → `404`.
   - `status != CONFIRMED` → `409`.
   - `!deliveryDate.equals(TODAY)` (quá khứ hoặc tương lai) → `409`.
   - **Công thức tính tiền (toán học nguyên `long`):**
     - `subtotal = baseAmount + addedAmount`.
     - **Phí dịch vụ (`serviceFee`):**
       - Nếu `lateMinutes >= 30` → `0`.
       - Nếu `0 <= lateMinutes <= 29`: làm tròn **lên** đến hàng nghìn của `5% × subtotal`, trần tối đa `150.000`:
         $$\text{rawService} = \left\lfloor \frac{\text{subtotal} \times 5 + 99\,999}{100\,000} \right\rfloor \times 1\,000,\quad \text{serviceFee} = \min(\text{rawService}, 150\,000)$$
     - **VAT (`vatAmount`):** `8% × (subtotal + serviceFee)`, làm tròn đến hàng nghìn gần nhất (phần lẻ `>= 500` làm tròn lên):
       $$\text{vatAmount} = \left\lfloor \frac{(\text{subtotal} + \text{serviceFee}) \times 8 + 50\,000}{100\,000} \right\rfloor \times 1\,000$$
     - **Tổng tiền (`totalAmount`):** `subtotal + serviceFee + vatAmount`.
   - **Cập nhật:** Lưu `lateMinutes`, `serviceFee`, `vatAmount`, `totalAmount`, `status = DELIVERED`, `deliveredDate = TODAY`. Trả `200 { "order": ... }`.
   - **Sau khi `DELIVERED`:** Mọi yêu cầu xác nhận hoặc tăng suất trên đơn đó đều trả `409`.
2. **Báo cáo theo ngày giao — `GET /api/reports/daily?date=YYYY-MM-DD`:**
   - Thiếu `date` hoặc `date` không hợp lệ → `400`.
   - Lọc các đơn có `status == DELIVERED` và `deliveryDate == date`.
   - Tính toán:
     - `deliveredOrders`: số đơn đã giao.
     - `totalBoxes`: tổng `quantity` của các đơn đó.
     - `totalDailyLimit`: tổng `dailyLimit` của **tất cả** món trong bảng `menu_items`.
     - `fillRate` (%): làm tròn half-up (`0.5` làm tròn lên) đến số nguyên:
       $$\text{fillRate} = \begin{cases} 0 & \text{nếu } \text{totalDailyLimit} = 0 \\ \left\lfloor \dfrac{\text{totalBoxes} \times 100 \times 2 + \text{totalDailyLimit}}{2 \times \text{totalDailyLimit}} \right\rfloor & \text{ngược lại} \end{cases}$$
     - `totalRevenue`: tổng `totalAmount` của các đơn đó.
   - Trả `200 { "date", "deliveredOrders", "totalBoxes", "totalDailyLimit", "fillRate", "totalRevenue" }`.
   - Giao diện React: Khu vực chọn ngày xem báo cáo và hiển thị đầy đủ 4 chỉ số (số đơn, số suất, tỷ lệ lấp đầy %, doanh thu).

---

## 4. Quy tắc tự quyết — Tăng suất sau giờ chốt bếp (Mục 4.3)

- **Câu hỏi đặt ra:** Đề quy định bếp chốt số suất cho ngày giao `D` lúc 15:00 ngày `D - 1`; vì hệ thống chỉ quản lý ngày nên mọi đơn giao ngày mai (`deliveryDate == TODAY + 1`) được xem là đã qua giờ chốt bếp. Đề không quy định xử lý khi khách yêu cầu tăng suất cho đơn giao ngày mai: hệ thống có cho tăng suất không, hay chặn; nếu cho tăng thì có điều kiện hoặc phụ phí gì?
- **Quyết định:** **Không cho phép tăng suất (`409 Conflict`)** đối với các đơn đã qua giờ chốt bếp (`deliveryDate == TODAY + 1`). Như vậy, đơn chỉ được tăng suất khi `deliveryDate >= TODAY + 2` (chặn mọi đơn có `deliveryDate <= TODAY + 1`).
- **Lý do nghiệp vụ & kỹ thuật:**
  1. Bếp công nghiệp đã chốt đơn nhập nguyên liệu và phân bổ ca nấu cho ngày mai vào lúc 15:00; việc nhận tăng suất đột xuất dễ gây thiếu nguyên liệu hoặc làm trễ toàn bộ lịch giao ngày hôm sau (kéo theo mất phí dịch vụ khi trễ từ 30 phút).
  2. Khách có nhu cầu phát sinh vẫn có thể tạo đơn mới nếu còn suất trong ngày (vì quy tắc nền ghi rõ giờ chốt bếp chỉ ảnh hưởng tăng suất, không ảnh hưởng tạo đơn và xác nhận ở mục 4.1).
  3. Quy tắc chặn rõ ràng, nhất quán, không tạo thêm nhánh tính phí ngoài biểu phí chuẩn mục 4.2.
- **Thông báo lỗi quy ước:** `409 Conflict` với `{ "error": "Past kitchen cutoff time (delivery is tomorrow); boxes can no longer be added" }`.
- **Ca kiểm chứng (dữ liệu mẫu `init.sql`, `TODAY = 2026-12-16`):**
  - Đơn `#3` (`Cong ty Sao Viet`, `Bun bo Hue`, `deliveryDate = 2026-12-17 = TODAY + 1`, `quantity = 25`, `status = CONFIRMED`, còn `15` suất trong ngày).
  - Gọi `POST /api/orders/3/quantity` với `{"newQuantity": 30}`.
  - Kỳ vọng: HTTP `409 Conflict`, body chứa thông báo lỗi giờ chốt bếp; đơn `#3` giữ nguyên `quantity = 25`, `modifyCount = 0`, `addedAmount = 0`, không phát sinh dòng mới trong `quantity_change_logs`.

---

## 5. Ma trận trường hợp biên (Edge & Boundary Cases)

| Nhóm | Trường hợp biên | Đầu vào minh hoạ | Kết quả kỳ vọng |
| :--- | :--- | :--- | :--- |
| 4.1 Tạo đơn | Vượt đúng 1 suất so với còn lại | Món 4 (`dailyLimit=30`), `2026-12-19` đã có `#4` (25 suất), tạo mới 6 suất | `409 Conflict` |
| 4.1 Tạo đơn | Bằng đúng số suất còn lại | Món 4, `2026-12-19`, tạo mới 5 suất | `201 Created` |
| 4.1 Tạo đơn | Đơn `CANCELLED` không giữ suất | Món 2 (`dailyLimit=50`), `2026-12-18` có `#8` (`CANCELLED`, 12 suất), tạo mới 50 suất | `201 Created` |
| 4.1 Tạo đơn | Số suất `< 5` hoặc số thập phân | `quantity = 4` hoặc `quantity = 5.5` | `400 Bad Request` |
| 4.1 Lọc đơn | Kết hợp `date` + `status` | `GET /api/orders?date=2026-12-18&status=PENDING` | `200`, chỉ trả `#5`, `#7` |
| 4.1 Lọc đơn | Ngày sai lịch / sai định dạng | `date=2026-13-01` hoặc `date=2026-02-30` | `400 Bad Request` |
| 4.1 Xác nhận | Đơn giao đúng hôm nay | `POST /api/orders/2/confirm` (`PENDING`, `2026-12-16`) | `200`, `status = CONFIRMED` |
| 4.1 Xác nhận | Đơn `PENDING` ngày giao `< TODAY` | `deliveryDate = 2026-12-15`, `status = PENDING` | `409 Conflict` |
| 4.1 Xác nhận | Đơn sai trạng thái / không tồn tại | `#1` (`CONFIRMED`) → `409`; `#999` → `404` | `409` / `404` |
| 4.2 Tăng suất | Thêm 10 suất vs 11 suất | `+10` → 100% giá; `+15` (`unitPrice=45.000`) → `652.500` | `200`, phí chính xác |
| 4.2 Tăng suất | Thêm đúng 30 suất vs 31 suất | `addedBoxes = 30` (nếu còn suất) → `200`; `addedBoxes = 31` → `400` | `200` / `400` |
| 4.2 Tăng suất | `newQuantity <= oldQuantity` hoặc thiếu | `newQuantity = oldQuantity`, `< oldQuantity`, `null` | `400 Bad Request` |
| 4.2 Tăng suất | Tăng bằng đúng số còn lại vs vượt 1 suất | `#5` (40/60, `#6` giữ 15 → còn 5): `newQuantity=45` (`200`), `46` (`409`, giữ nguyên 40) | `200` / `409` |
| 4.2 Tăng suất | Lần thứ 3 | `#9` (`modifyCount=2`) hoặc tăng 2 lần rồi tăng lần 3 | `409 Conflict` |
| 4.2 Tăng suất | Đúng ngày giao (`deliveryDate == TODAY`) | `#1` hoặc `#2` (`deliveryDate=2026-12-16`) | `409 Conflict` |
| 4.2 Tăng suất | Sau giờ chốt bếp (`deliveryDate == TODAY + 1`) | `#3` (`deliveryDate=2026-12-17`) | `409 Conflict` |
| 4.2 Tăng suất | Trạng thái `DELIVERED` / `CANCELLED` | `#11` (`DELIVERED`), `#8` (`CANCELLED`) | `409 Conflict` |
| 4.3 Giao đơn | Làm tròn lên phí dịch vụ | `subtotal = 1.224.000` (5% = `61.200`) | `serviceFee = 62.000` |
| 4.3 Giao đơn | Chạm trần phí dịch vụ | `subtotal = 3.200.000` (5% = `160.000`) | `serviceFee = 150.000`, `VAT = 268.000`, `total = 3.618.000` |
| 4.3 Giao đơn | Ranh giới giao trễ 29 vs 30 phút | `lateMinutes = 29` (có phí DV) vs `lateMinutes = 30` (`serviceFee = 0`) | Đúng theo biên |
| 4.3 Giao đơn | `lateMinutes` bỏ trống vs âm / thập phân | `{}` → `0`; `-1` hoặc `1.5` → `400` | `200` / `400` |
| 4.3 Giao đơn | Sai trạng thái hoặc `deliveryDate != TODAY` | `#2` (`PENDING`) → `409`; `#3` (`2026-12-17`) → `409` | `409 Conflict` |
| 4.3 Giao đơn | Bất biến sau `DELIVERED` | Sau khi giao `#1`, gọi `/confirm` hoặc `/quantity` | `409 Conflict` |
| 4.3 Báo cáo | Làm tròn half-up tỷ lệ lấp đầy | `100/250 → 40%`; `90/240 (37.5%) → 38%`; ngày không có đơn → `0%` | Đúng số nguyên |
| 4.3 Báo cáo | Thiếu `date` hoặc ngày sai | `/api/reports/daily`, `?date=2026-02-30` | `400 Bad Request` |

---

## 6. Phạm vi không làm (Out of Scope)

- Không xây dựng đăng nhập, phân quyền, JWT hay quản lý người dùng.
- Không thêm chức năng huỷ đơn (`CANCEL`), xoá đơn, sửa thông tin công ty hoặc sửa thực đơn/đơn giá.
- Không sửa `cateringbox-order/database/init.sql` hay `sample-agent.diff`.
- Không thay đổi cấu trúc cột hiện có của `menu_items` và `meal_orders`.
- Không thêm phụ thuộc/framework lớn (Redux, Tailwind, Spring Security, v.v.) ngoài các gói sẵn có trong `build.gradle` và `package.json`.
