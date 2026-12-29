# AGENTS.md — Quy ước dự án CateringBox (`cateringbox-order`)

Tài liệu quy ước bắt buộc dành cho lập trình viên và AI coding agent trước khi sửa mã trong kho `starter-kit/`.

---

## 1. Kiến trúc & Ngăn xếp công nghệ

- **Backend:** Java 17 (`build.gradle` toolchain), Spring Boot `3.3.5`, Spring Web, Spring Data JPA, MySQL Connector/J, cổng `8080`.
  - Nguồn mã: `cateringbox-order/backend/src/main/java/com/cateringbox/`
  - Cấu trúc gói:
    - `controller/` — định tuyến HTTP, trích xuất tham số, trả JSON; **không** chứa logic nghiệp vụ.
    - `service/` — toàn bộ quy tắc nghiệp vụ, kiểm tra hợp lệ, tính toán tiền, quản lý `@Transactional`.
    - `repository/` — truy vấn Spring Data JPA.
    - `model/` — thực thể JPA (`MenuItem`, `MealOrder`, `OrderStatus`, `QuantityChangeLog`).
    - `dto/` — đối tượng request/response (`CreateOrderRequest`, `ChangeQuantityRequest`, `DeliverOrderRequest`, `DailyReportResponse`, `ApiErrorResponse`).
    - `exception/` — `ApiException` và `GlobalExceptionHandler`.
- **Database:** MySQL 8 (`cateringbox_db`), `spring.jpa.hibernate.ddl-auto=update`, `spring.jpa.open-in-view=false`.
- **Frontend:** React `18.3.1` + Vite `5.4.10`, cổng `5173`, proxy `/api` → `http://localhost:8080`.
  - Nguồn mã: `cateringbox-order/frontend/src/` (`api/ordersApi.js`, `App.jsx`, `styles.css`).

---

## 2. Quy tắc viết mã kiểm chứng được

1. **Đặt tên tiếng Anh có nghĩa:** Mọi tệp, lớp, biến, hàm, bảng MySQL và cột mới phải dùng tiếng Anh rõ nghĩa (`QuantityChangeLog`, `quantity_change_logs`, `deliverOrder`, `getDailyReport`, ...).
2. **Hợp đồng lỗi thống nhất:**
   - Mọi lỗi nghiệp vụ ném `ApiException(HttpStatus, message)` để `GlobalExceptionHandler` trả JSON `{ "error": "..." }`.
   - Phân loại mã HTTP chặt chẽ:
     - `400 Bad Request`: thiếu/sai định dạng dữ liệu đầu vào (`date`, `status`, `quantity`, `newQuantity`, `lateMinutes`, JSON sai kiểu hoặc số thập phân cho trường số nguyên).
     - `404 Not Found`: `menuItemId` hoặc `orderId` không tồn tại.
     - `409 Conflict`: vi phạm trạng thái đơn, ngày giao, giờ chốt bếp, giới hạn số lần tăng suất hoặc vượt số suất còn lại.
3. **Chặn ép kiểu số thực sang số nguyên:** Bật `spring.jackson.deserialization.accept-float-as-int=false` trong `application.properties` để giá trị như `10.5` hoặc `5.2` trả `400` thay vì bị cắt phần thập phân.
4. **Không mutate entity đọc từ JPA:** Tuyệt đối không gọi setter (như `menuItem.setDailyLimit(...)`) để tính toán tạm trên entity được quản lý bởi Hibernate, tránh dirty-checking ghi đè dữ liệu trong MySQL.
5. **Toán học nguyên chính xác cho tiền VND và tỷ lệ:**
   - Mọi số tiền lưu và trả về dạng số nguyên `int` (VND).
   - Dùng số nguyên `long` cho phép nhân/chia/làm tròn (làm tròn lên hàng nghìn, làm tròn half-up hàng nghìn, làm tròn half-up phần trăm); không dùng `double` để tránh sai số dấu phẩy động.
6. **Không viết cứng dữ liệu mẫu (`init.sql`):**
   - Luôn đọc ngày hệ thống từ `cateringbox.today` (`getToday()`).
   - Luôn truy vấn động `menu_items` (đơn giá, `dailyLimit`, tổng `dailyLimit`) và `meal_orders` từ MySQL.
   - Kiểm tra số lần tăng suất theo `order.getModifyCount() >= 2` (tương thích với đơn mẫu đã có `modify_count > 0` như `#9`, `#14` dù bảng lịch sử khởi tạo trống).
7. **Tương thích `init.sql` gốc:** Mọi bảng mới khai báo bằng JPA `@Entity` để Hibernate `ddl-auto=update` tự tạo khi Backend khởi động sau khi nạp lại `database/init.sql`.

---

## 3. Tệp được bảo vệ & Phạm vi cấm sửa

- **KHÔNG sửa:**
  - `sample-agent.diff` (tệp đề bài cho mục 4.4).
  - `cateringbox-order/database/init.sql` (giảng viên chạy lại trên `init.sql` gốc và bộ dữ liệu khác).
  - `CATERINGBOX_TODAY=2026-12-16` trong `cateringbox-order/.env`.
- **KHÔNG thêm** thư viện bên ngoài không cần thiết (không thêm framework UI, không thêm auth/security layer).
- **KHÔNG commit** bí mật hoặc thư mục sinh tự động: `cateringbox-order/.env`, `backend/build/`, `backend/.gradle/`, `frontend/node_modules/`, `frontend/dist/`.

---

## 4. Lệnh kiểm chứng bắt buộc (Definition of Done)

Mỗi bước hoàn thành chỉ được coi là đạt khi chạy thật và vượt qua các kiểm tra tương ứng:

- **Backend unit/service tests (Windows PowerShell, dùng JDK 17):**
  ```powershell
  $env:JAVA_HOME = "C:\Program Files\Java\jdk-17.0.21.1"
  cd cateringbox-order/backend
  .\gradlew.bat test --no-daemon
  ```
- **Chạy Backend thật:**
  ```powershell
  $env:JAVA_HOME = "C:\Program Files\Java\jdk-17.0.21.1"
  cd cateringbox-order/backend
  .\gradlew.bat bootRun
  ```
  Xác minh `GET http://localhost:8080/api/health` trả `{"ok":true,"today":"2026-12-16"}`.
- **Build Frontend sạch:**
  ```powershell
  cd cateringbox-order/frontend
  npm run build
  ```
- **Kiểm tra Git sạch & đúng phạm vi trước khi commit:**
  ```powershell
  git status
  git diff --stat
  git ls-files | Select-String "(\.env$|node_modules|backend/build|backend/\.gradle)"
  ```
  Kết quả lọc bí mật/build phải hoàn toàn trống.
