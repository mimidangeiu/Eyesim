# Product Requirements Document (PRD): VisionShift / EyeSim

## 1. Tổng quan sản phẩm
* **Tên dự án:** VisionShift / EyeSim
* **Nền tảng mục tiêu:** Android (Native Kotlin)
* **Mô hình trải nghiệm:** Camera thời gian thực (Real-time AR/Filter Camera) kết hợp thông tin giáo dục khoa học.
* **Giá trị mang lại:**
  * **Giải trí:** Chụp ảnh, quay video với góc nhìn sinh học độc đáo để chia sẻ mạng xã hội.
  * **Giáo dục & Thấu cảm:** Trải nghiệm trực quan sự khác biệt của tật khúc xạ (Cận/Viễn thị) và cơ chế thị giác của các loài vật.

---

## 2. Danh sách các chế độ mô phỏng (Vision Modes)

### 2.1. Nhóm mặc định & Tật khúc xạ (Human & Refractive Errors)

| ID | Tên Mode | Mô tả hiệu ứng thị giác | Tương tác Slider đa năng | Nội dung giáo dục (Tab Info) & Ghi chú |
| :--- | :--- | :--- | :--- | :--- |
| `normal` | **Mắt người (Bình thường)** | Hình ảnh gốc chuẩn từ camera, không biến đổi màu hoặc độ mờ. | Ẩn Slider | **Info:** *"Mắt người bình thường có 3 loại tế bào nón (đỏ, xanh lá, xanh dương), phân biệt hàng triệu sắc thái màu với thị lực chuẩn 20/20."* Dùng làm mốc đối chiếu hoặc trong Split-View. |
| `myopia` | **Cận thị (Myopia)** | **Nhìn gần rõ, nhìn xa mờ nhòe.** Độ mờ tăng dần theo khoảng cách từ vật thể tới camera. | Chỉnh mức độ cận từ `-0.5` đến `-8.0 Diop` (bước nhảy `0.5D`). | **Info:** *"Ở mắt cận thị, hình ảnh hội tụ trước võng mạc thay vì đúng trên võng mạc, khiến vật ở xa bị nhòe trong khi vật gần vẫn rõ."* **Kỹ thuật:** Dùng Depth-aware Blur (TFLite monocular depth) để giữ tiền cảnh nét và làm mờ hậu cảnh. |
| `hyperopia` | **Viễn thị (Hyperopia)** | **Nhìn xa rõ, nhìn gần mờ nhòe** (đặc biệt khi đưa vật thể hoặc chữ viết lại gần ống kính). | Chỉnh mức độ viễn từ `+0.5` đến `+6.0 Diop` (bước nhảy `0.5D`). | **Info:** *"Ở mắt viễn thị, hình ảnh hội tụ sau võng mạc. Người bị viễn thị phải điều tiết mạnh khi nhìn gần, dễ mỏi mắt và thấy chữ gần bị nhòe."* **Kỹ thuật:** Làm mờ vùng cận cảnh dựa trên Depth map / khoảng cách lấy nét, giữ hậu cảnh nét. |

### 2.2. Nhóm Sinh học Động vật (Animal Vision)

| ID | Tên Mode | Đặc điểm sinh học & Hiệu ứng | Tương tác Slider đa năng | Nội dung giáo dục (Tab Info) |
| :--- | :--- | :--- | :--- | :--- |
| `dog` | **Mắt Chó (Dog)** | Thị giác **lưỡng sắc (dichromatic)**: loại bỏ/dịch chuyển dải đỏ & xanh lá, thế giới chủ yếu mang sắc **vàng và xanh dương**, hơi giảm nhẹ độ sắc nét chi tiết so với người. | Ẩn Slider (hoặc chỉnh tỷ lệ pha trộn so sánh). | *"Chó chỉ có 2 loại tế bào nón (xanh dương và vàng), nên không phân biệt được đỏ và xanh lá. Chúng nhìn bãi cỏ màu xanh như sắc vàng xám."* |
| `fly` | **Mắt Ruồi (Fly)** | Thị giác **mắt kép (compound eye)**: chia khung hình thành lưới lục giác/đa giác phân mảnh dạng **Mosaic**, mỗi ô nhỏ tái lập một phần hình ảnh lân cận kèm hiệu ứng lồi nhẹ. | Chỉnh mật độ/kích thước lưới mắt kép (`Thưa` ↔ `Dày`). | *"Mắt ruồi gồm hàng nghìn mắt đơn (ommatidia) ghép lại, độ phân giải thấp nhưng góc nhìn cực rộng và phản ứng chuyển động siêu nhanh."* |
| `eagle` | **Mắt Đại bàng (Eagle)** | Thị giác **siêu sắc nét & tầm xa**: Zoom quang/kỹ thuật số mạnh, tăng cường độ nét cạnh (edge sharpening), tăng tương phản nhẹ và **khung đỏ nhấp nháy bám theo vật thể chuyển động nhỏ**. | Chỉnh mức **Zoom** (`2.0x` – `8.0x`). | *"Đại bàng có mật độ tế bào cảm quang cao gấp nhiều lần người, giúp nhìn rõ con mồi nhỏ từ khoảng cách hàng km."* |

### 2.3. Tính năng & Chế độ mở rộng (Phase 2 — Đề xuất sau tinh chỉnh)
* **Split-View (So sánh Trước / Sau):** Thanh trượt dọc chia đôi màn hình: một bên là *Mắt người*, bên kia là *Mode đang chọn*. Tăng mạnh giá trị giáo dục và khả năng lan truyền khi quay video.
* **Loạn thị (Astigmatism):** Mô phỏng ánh sáng kéo vệt (starburst/glare) tại các nguồn sáng mạnh, đặc biệt ấn tượng vào ban đêm.
* **Mù màu ở người (Deuteranopia / Protanopia):** Mô phỏng thiếu hụt sắc tố nón ở người để hỗ trợ giáo dục và kiểm tra thiết kế thân thiện người dùng.
* **Watermark chia sẻ (tùy chọn):** Khi Share ảnh/video, cho phép gắn nhãn nhỏ tên chế độ (VD: *"Dog Vision • EyeSim"*) để người xem hiểu ngay ngữ cảnh.

---

## 3. Các chức năng cốt lõi (Core Features)

1. **Xem trước Camera thời gian thực (Real-time Preview):**
   * Chạy ổn định ở tối thiểu `30 fps` (mục tiêu `60 fps` trên thiết bị tầm trung trở lên).
   * Đổi mode mượt mà không làm khựng hoặc khởi động lại luồng camera.
2. **Chụp ảnh & Quay video đúng hiệu ứng đang thấy (WYSIWYG):**
   * Nhấn 1 lần nút Shutter: chụp ảnh tĩnh đã áp shader.
   * Nhấn giữ nút Shutter: quay video có âm thanh (nếu bật mic; nếu người dùng từ chối quyền mic vẫn tự động quay video không tiếng thay vì báo lỗi chặn) và giữ nguyên bộ lọc thời gian thực, hiển thị vòng tiến trình chạy quanh nút Shutter (tối đa `60s`).
3. **Xem lại & Quản lý nhanh (In-app Preview):**
   * Khi chụp/quay xong: lưu tạm vào bộ nhớ đệm ứng dụng (`cacheDir`). Nếu bật *"Tự động mở Preview"*, mở ngay màn hình Preview; nếu tắt, chỉ cập nhật Thumbnail góc dưới trái (hoặc lưu thẳng vào thư viện nếu bật chế độ lưu nhanh).
   * Trong màn hình Preview hỗ trợ: **Save** (lưu chính thức vào `MediaStore`), **Share** (qua `FileProvider` + Android Share Sheet), **Delete** (xóa file nháp và quay lại camera). Nếu nhấn **Back** khi chưa Save, file nháp vẫn giữ ở Thumbnail hiện tại đến khi có tác phẩm mới hoặc đóng app thì dọn dẹp cache.
4. **Kiến thức & Cài đặt liền mạch:**
   * Bấm biểu tượng `"i"` cạnh tên mode → mở Bottom Sheet đúng tab **Info** của mode đang chọn.
   * Bấm biểu tượng bánh răng trên Top Bar → mở Bottom Sheet ở tab **Settings** (Độ phân giải `720p`/`1080p`, Âm thanh chụp ảnh, Lưới tọa độ `Grid lines`, Tùy chọn Watermark).

---

## 4. Yêu cầu phi chức năng (Non-Functional Requirements)

* **Hiệu năng:** Không tràn bộ nhớ (memory leak) khi chuyển mode liên tục; xử lý shader trên GPU qua OpenGL ES để CPU rảnh cho UI và tracking.
* **Pin & Nhiệt độ:** Thuật toán motion tracking của mode Đại bàng chạy trên frame độ phân giải thấp (`320x240`) ở tần suất `10–15 fps` để tránh nóng máy.
* **Quyền riêng tư & Xin quyền (Permissions):**
  * Chỉ xin quyền `CAMERA` khi vào màn hình chính (có màn hình giải thích lịch sự nếu bị từ chối); xin `RECORD_AUDIO` khi người dùng lần đầu nhấn giữ quay video (từ chối vẫn cho phép quay video không tiếng).
  * Sử dụng `MediaStore` chuẩn Android 10+ (Scoped Storage) — không cần quyền lưu trữ trên API 29+; chỉ khai báo `WRITE_EXTERNAL_STORAGE` với `maxSdkVersion="28"` cho Android 8–9.
  * Chia sẻ file tạm an toàn qua `FileProvider`.
* **Quản lý vòng đời & Màn hình:** Giữ màn hình sáng (`FLAG_KEEP_SCREEN_ON`) khi camera đang hoạt động; tự động hoàn tất và lưu an toàn file video nếu ứng dụng bị đưa xuống nền (`onPause`) khi đang quay.
* **Khả năng tương thích:** Android 8.0 (API 26) trở lên (mục tiêu API 34/35).
