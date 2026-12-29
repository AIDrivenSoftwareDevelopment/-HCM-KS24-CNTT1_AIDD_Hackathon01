# Kế Hoạch Chia Bước Thực Hiện & Kiểm Chứng — CateringBox

Kế hoạch chia nhỏ theo từng bước, mỗi bước kèm danh sách tệp tác động, commit tiến độ và cách kiểm chứng cụ thể.

---

## Bước 0: Baseline Git & Môi trường
- **Việc làm:** Khởi tạo Git tại `starter-kit/`, xác minh `.env` bị ignore bởi `cateringbox-order/.gitignore`, tạo Commit 1 nguyên bản starter-kit, xác minh JDK 17 compile và `npm install`.
- **Cách kiểm chứng:** `git log --oneline`, `git ls-files` không có `.env`, `.\gradlew.bat compileJava` pass, `npm install` pass.

## Bước 1: Tài liệu chuẩn bị trước khi code (Mục 4.5)
- **Tệp tạo mới:** `AGENTS.md`, `docs/spec.md`, `docs/plan.md`.
- **Cách kiểm chứng:** Đối chiếu chéo với thang điểm mục 4.5 và 4.3 (đủ quy ước kiểm chứng được, đặc tả có đủ trường hợp biên, phạm vi không làm và quy tắc tự quyết giờ chốt bếp `TODAY + 1`, kế hoạch có cách kiểm từng bước).
- **Commit 2:** `docs: add AGENTS.md, specification, and step-by-step plan`.

## Bước 2: Nghiệp vụ 4.1 — Hạn mức tạo đơn, lọc ngày giao & xác nhận đơn
- **Tệp chỉnh sửa:**
  - Backend: `application.properties`, `MealOrderRepository.java`, `MealOrderService.java`, `MealOrderController.java`.
  - Test: `backend/src/test/java/com/cateringbox/service/MealOrderServiceTest.java`.
  - Frontend: `frontend/src/api/ordersApi.js`, `frontend/src/App.jsx`, `frontend/src/styles.css`.
- **Cách kiểm chứng:**
  - Chạy `.\gradlew.bat test` kiểm tra: tạo vượt suất còn lại (`409`), tạo bằng đúng suất còn lại (`201`), đơn `CANCELLED` không giữ suất, tạo `< 5` suất (`400`), lọc `date` + `status`, ngày sai (`400`), xác nhận `PENDING` giao hôm nay (`200`), chặn `< TODAY` / sai trạng thái (`409`), không tồn tại (`404`).
  - Chạy `npm run build` sạch.
- **Commit 3:** `feat(4.1): enforce daily box limit, add delivery date filter and order confirmation`.

## Bước 3: Nghiệp vụ 4.2 — Tăng số suất tính phí & Lịch sử MySQL
- **Tệp tạo/sửa:**
  - Backend: thêm `QuantityChangeLog.java`, `QuantityChangeLogRepository.java`, `ChangeQuantityRequest.java`; cập nhật `MealOrderService.java`, `MealOrderController.java`, `MealOrderServiceTest.java`.
  - Frontend: cập nhật `ordersApi.js`, `App.jsx`, `styles.css` (nút Tăng suất, hộp xem lịch sử tăng suất tải từ API).
- **Cách kiểm chứng:**
  - Chạy `.\gradlew.bat test` kiểm tra: phí 1–10 suất, phí ≥ 11 suất (`45.000 × +15 = 652.500`), chặn vượt suất còn lại & không đổi số suất, bằng đúng suất còn lại vẫn được, chặn lần 3 (`409`), chặn sai trạng thái / `<= TODAY` (`409`), chặn `newQuantity` thiếu / `<= cũ` / `+31` (`400`), không tồn tại (`404`), lưu log lịch sử đúng trường.
  - Chạy `npm run build` sạch.
- **Commit 4:** `feat(4.2): add quantity increase with tiered pricing and MySQL change history`.

## Bước 4: Nghiệp vụ 4.3 — Giao đơn, phí dịch vụ/VAT, giờ chốt bếp & Báo cáo ngày
- **Tệp tạo/sửa:**
  - Backend: thêm `DeliverOrderRequest.java`, `DailyReportResponse.java`, `ReportController.java`; cập nhật `MealOrderRepository.java`, `MealOrderService.java`, `MealOrderController.java`, `MealOrderServiceTest.java`.
  - Frontend: cập nhật `ordersApi.js`, `App.jsx`, `styles.css` (nút Giao đơn kèm `lateMinutes`, hiển thị phí DV/VAT/tổng tiền, khối Báo cáo theo ngày giao).
- **Cách kiểm chứng:**
  - Chạy `.\gradlew.bat test` kiểm tra: làm tròn lên `serviceFee` (`1.224.000 → 62.000`), trần `150.000` (`3.200.000 → 150.000, VAT 268.000, total 3.618.000`), trễ `29` vs `30` phút, `lateMinutes` mặc định `0` / âm `400`, chặn sai trạng thái / `!= TODAY` (`409`), chặn confirm & tăng suất sau `DELIVERED` (`409`), chặn tăng suất đơn giao `TODAY + 1` (`409` đúng đặc tả), báo cáo `2026-12-15` (`4` đơn, `100` suất, `40%`, `5.338.000`), làm tròn half-up `90/240 → 38%`, tham số báo cáo thiếu/sai (`400`).
  - Chạy `npm run build` sạch.
- **Commit 5:** `feat(4.3): add order delivery calculation, kitchen cutoff enforcement, and daily report`.

## Bước 5: Phản biện mã agent — Mục 4.4 (`sample-agent.diff`)
- **Tệp cập nhật:** Chỉ cập nhật Mục 5 của `submission.md` (tuyệt đối không sửa `sample-agent.diff`).
- **Cách kiểm chứng:** Đối chiếu từng lỗi với mã gốc `sample-agent.diff` và dữ liệu mẫu trong `init.sql` (đủ 3 lỗi × 3 cột: đoạn mã lỗi, hậu quả + ví dụ dữ liệu mẫu, cách sửa đúng).

## Bước 6: Kiểm thử E2E trên hệ thống thật, Bằng chứng & Bàn giao (Mục 4.5)
- **Việc làm:**
  1. Dừng Backend, nạp lại `database/init.sql` gốc, bật Backend (`.\gradlew.bat bootRun`) và Frontend (`npm run dev`).
  2. Chạy thật các lệnh kiểm thử API (`curl.exe` / PowerShell) cho ca thành công và ca lỗi của 4.1, 4.2, 4.3 + `.\gradlew.bat test` cho các ca biên vượt trần `init.sql`.
  3. Kiểm thử trình duyệt E2E trọn luồng 4.1–4.3, F5 xác nhận dữ liệu bền vững, DevTools Console 0 lỗi đỏ.
  4. Chạy `npm run build`, hoàn thiện `submission.md` với kết quả chạy thật, `git log --oneline`, `git diff --stat <commit-1> HEAD`, `git status` và nhận xét phạm vi sửa.
- **Commit 6:** `docs(submission): add sample-agent.diff critique and verified execution evidence`.
- **Cách kiểm chứng cuối:** `git status` sạch, `git ls-files` không có `.env`/build/`node_modules`, `sample-agent.diff` và `database/init.sql` không thay đổi so với Commit 1.
