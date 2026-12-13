# VisionShift / EyeSim — Tài liệu Dự án (`docs`)

**VisionShift (EyeSim)** là ứng dụng di động Android xử lý camera theo thời gian thực (*real-time*), mô phỏng góc nhìn của thế giới qua các lăng kính khác nhau: **Tật khúc xạ ở người** và **Thị giác sinh học của động vật**.

## Mục tiêu cốt lõi
* **Giải trí:** Tạo ảnh và video độc đáo từ góc nhìn động vật hoặc hiệu ứng thị giác đặc biệt.
* **Giáo dục & Thấu cảm:** Giúp người dùng trải nghiệm trực quan cảm giác của người mắc tật khúc xạ hoặc hiểu đặc tính sinh học của các loài vật thông qua thông tin khoa học tích hợp ngay trong lúc trải nghiệm.

## Danh sách tài liệu trong thư mục `docs/`

1. **[PRD.md](./PRD.md)** — *Product Requirements Document*: Đặc tả chi tiết mục tiêu, nhóm chế độ mô phỏng (Mắt người, Cận thị, Viễn thị, Chó, Ruồi, Đại bàng & các chế độ mở rộng), nội dung giáo dục đầy đủ cho Tab Info, vòng đời file nháp/lưu, và yêu cầu quyền/vòng đời hệ thống.
2. **[UI_UX_SPEC.md](./UI_UX_SPEC.md)** — *Đặc tả Giao diện & Trải nghiệm*: Kiến trúc Single-Activity, nguyên tắc Zero-Distraction, trạng thái khi từ chối quyền Camera, luồng 1 màn hình chính (`Main Workspace`) và 2 lớp phụ (`Preview Fragment` với vòng đời file nháp, `Info & Settings BottomSheet`).
3. **[TECHNICAL_SPEC.md](./TECHNICAL_SPEC.md)** — *Đặc tả Kỹ thuật & Lộ trình*: Tech stack (Kotlin, CameraX, OpenGL ES), pipeline WYSIWYG, xử lý hướng xoay/tỷ lệ/lật gương, giải pháp Depth-aware Blur tương thích CameraX, thuật toán chi tiết cho từng mode, chiến lược kiểm thử & lộ trình 5 giai đoạn.

---
*Trạng thái hiện tại: Giai đoạn 1 — Hoàn thiện bộ tài liệu đặc tả trước khi thiết kế chi tiết pipeline OpenGL/CameraX và khởi tạo mã nguồn Android.*
