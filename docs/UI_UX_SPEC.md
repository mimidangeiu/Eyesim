# Đặc tả Giao diện & Trải nghiệm Người dùng (UI/UX Spec): VisionShift / EyeSim

## 1. Nguyên tắc thiết kế cốt lõi
* **Single-Activity Architecture:** Toàn bộ ứng dụng vận hành trong một `MainActivity` duy nhất để luồng Camera (`GLSurfaceView` + CameraX) không bị khởi tạo lại khi chuyển đổi chế độ hay mở xem trước/cài đặt.
* **Zero-Distraction Workspace:** Luồng hiển thị camera chiếm **100% diện tích màn hình** (Edge-to-Edge). Các thành phần điều khiển nổi bên trên dùng `ConstraintLayout`, icon màu trắng tối giản có đổ bóng nhẹ (*drop shadow*) hoặc nền đen mờ (`#4D000000` — opacity ~30%) để đảm bảo đọc rõ trên mọi bối cảnh sáng/tối.
* **Liền mạch (Seamless Transitions):** Màn hình phụ dùng `Fragment` trượt mượt hoặc `BottomSheetDialogFragment` kéo từ dưới lên, không cắt đứt cảm giác đang ở trong ống kính.

---

## 2. Cấu trúc màn hình & Luồng điều hướng

```text
[MainActivity: Main Camera Workspace (100% Screen)]
   ├── Bấm icon Settings (bánh răng) ──► [BottomSheet: Tab Settings]
   ├── Bấm icon Info ("i") cạnh tên Mode ──► [BottomSheet: Tab Info (theo Mode hiện tại)]
   └── Chụp xong / Bấm Thumbnail ──► [Preview Fragment (Overlay toàn màn hình)]
                                          ├── Back ──► Quay lại Camera ngay lập tức
                                          ├── Save ──► Lưu MediaStore + Toast xác nhận
                                          ├── Share ──► Android Share Sheet
                                          └── Delete ──► Xác nhận xóa & quay lại Camera
```

---

## 3. Chi tiết Màn hình chính (`Main Workspace`)

### 3.1. Lớp nền (Background Layer)
* **`GLSurfaceView` (Full-screen):** Hiển thị luồng camera đã áp dụng OpenGL Shader thời gian thực (áp dụng Center-Crop khớp tỷ lệ màn hình, tự động lật gương ngang khi dùng Camera trước ở chế độ Preview).
* **Grid Lines Overlay (Tùy chọn):** Lưới chia 3x3 (Rule of Thirds) nét mảnh trắng mờ (`alpha 0.35`), bật/tắt trong Settings.
* **Micro-tooltip (Gợi ý nhanh):** Khi chuyển sang mode mới, hiển thị 1 dòng mô tả ngắn (VD: *"Mắt chó chỉ phân biệt tốt màu vàng & xanh dương"*) phía trên khu vực Carousel trong 2.5 giây rồi tự mờ dần.
* **Trạng thái chưa cấp quyền Camera (Permission Empty State):** Nếu người dùng từ chối quyền `CAMERA`, hiển thị giao diện tối giản giải thích lý do cần camera kèm nút *"Cấp quyền Camera"* (và dẫn tới App Settings nếu người dùng chọn *"Không hỏi lại"*).

### 3.2. Khu vực trên cùng (Top Bar — Layer nổi)
* **Góc trên bên trái:** Nút **Settings** (biểu tượng bánh răng).
* **Chính giữa:** Nút **Flash** (chuyển vòng tròn 3 trạng thái: `Off` → `On` → `Auto`, icon cập nhật tương ứng; tự vô hiệu hóa mờ đi khi đang dùng Camera trước).
* **Góc trên bên phải:** Nút **Flip Camera** (đảo Camera sau / Camera trước).
* **Bổ sung đề xuất (Phase 2):** Nút toggle **Split-View** (chia đôi màn hình so sánh Mắt người vs. Mode hiện tại).

### 3.3. Khu vực giữa (Interaction Area)
* **Focus/Target Box (Chế độ Đại bàng):**
  * Khi kích hoạt mode `Đại bàng` và phát hiện vật thể di chuyển nhỏ, hiển thị khung viền đỏ (`#FF3B30`) dạng góc ngắm (*reticle/corner brackets*) bám mượt theo tọa độ đối tượng và nhấp nháy nhẹ.
* **Thanh trượt đa năng (Adaptive Slider):**
  * Đặt nằm ngang ở khoảng **1/3 phía dưới màn hình** (ngay phía trên Carousel chọn mode).
  * Hiển thị kèm nhãn giá trị trực tiếp ở đầu hoặc phía trên nút kéo (VD: `-3.5 Diop`, `Zoom 4.0x`, `Mật độ 60%`).
  * **Hành vi theo từng mode:**
    * *Cận thị:* `-0.5D` → `-8.0D`
    * *Viễn thị:* `+0.5D` → `+6.0D`
    * *Ruồi:* Kích thước/mật độ ô Mosaic
    * *Đại bàng:* Độ phóng đại Zoom (`2.0x` – `8.0x`)
    * *Mắt người / Chó:* Ẩn mượt (`fade out` + `slide down`) để giải phóng không gian nhìn.

### 3.4. Khu vực dưới cùng (Control Panel)
1. **Carousel chọn Mode (`RecyclerView` + `LinearSnapHelper`):**
   * Cuộn ngang; item nằm ở tâm màn hình tự động snap vào giữa, phóng to (~`1.25x`), sáng rõ viền trắng (`100% opacity`), các item hai bên thu nhỏ và mờ hơn (`alpha 0.6`).
   * Ngay bên dưới item trung tâm hiển thị **Tên Mode + thông số** (VD: `"Viễn thị • +3.0 Diop"`, `"Chó"`, `"Ruồi"`) kèm **icon chữ `"i"`** nhỏ nằm sát bên phải tên mode để mở nhanh Tab Info.
   * Có thể chạm trực tiếp vào một item bất kỳ để cuộn mượt item đó vào giữa, hoặc vuốt ngang cả vùng Carousel.
2. **Thanh tác vụ đáy (Bottom Row):**
   * **Góc dưới bên trái — Thumbnail Gallery:** Ô vuông bo góc (`48dp x 48dp`, viền trắng mảnh) hiển thị ảnh/video vừa chụp gần nhất. Nếu là video có biểu tượng play nhỏ ở góc. Nếu chưa có media nào, hiển thị icon placeholder mờ.
   * **Chính giữa — Nút Shutter (Chụp / Quay):** Hình tròn lớn (`76dp`), viền ngoài trắng, lõi trong đổi trạng thái:
     * *Nhấn 1 lần (`Tap`):* Hiệu ứng nháy sáng màn trập nhẹ + phát âm chụp (nếu bật trong Settings) → chụp ảnh và mở Preview (hoặc cập nhật Thumbnail tùy cấu hình).
     * *Nhấn giữ (`Long Press` > 300ms):* Bắt đầu quay video; lõi tròn chuyển sang hình vuông/chấm đỏ thu nhỏ, vòng tròn **Progress Bar** chạy quanh viền nút (giới hạn mặc định gợi ý `30s` hoặc `60s`), hiển thị timer đếm giây phía trên Top Bar. Thả tay ra để kết thúc quay.
   * **Góc dưới bên phải:** Chừa trống đối xứng hoặc đặt nút chuyển nhanh *Ảnh / Video* (nếu muốn hỗ trợ bấm quay không cần giữ tay ở bản nâng cao).

---

## 4. Màn hình Xem trước (`Preview Fragment`)
* **Hiệu ứng xuất hiện:** Slide từ phải sang (hoặc từ dưới lên) phủ lên `Main Workspace` nhưng **không destroy camera session** (tạm dừng render frame lên `GLSurfaceView` khi Preview đang che kín để tiết kiệm pin).
* **Nội dung chính:**
  * Ảnh hiển thị full-screen (hỗ trợ pinch-to-zoom).
  * Video tự động phát lặp (`Media3 ExoPlayer`) kèm nút Play/Pause khi chạm màn hình và nút tắt/bật tiếng.
* **Điều khiển & Vòng đời file nháp (Draft Lifecycle):**
  * Khi vừa chụp/quay xong, file được lưu tạm vào `cacheDir` và cập nhật lên Thumbnail.
  * **Góc trên bên trái — Back (`←`):** Quay lại camera ngay lập tức; nếu chưa nhấn Save, file nháp vẫn giữ ở Thumbnail hiện tại trong phiên làm việc (tự dọn cache khi thoát app).
  * **Thanh công cụ dưới cùng (3 nút đều nhau):**
    1. **Save:** Xuất bản chính thức vào `MediaStore` (`Pictures/EyeSim` hoặc `Movies/EyeSim`), đổi trạng thái nút thành *"Đã lưu"* (vô hiệu hóa bấm trùng).
    2. **Share:** Mở Android Share Sheet qua `FileProvider` (tự động chèn Watermark tên mode nếu bật trong Settings).
    3. **Delete:** Biểu tượng thùng rác; xóa file nháp (và hỏi xác nhận nhẹ nếu ảnh đã được Save vào thư viện) rồi quay về camera, cập nhật lại Thumbnail trước đó (hoặc về trạng thái trống).

---

## 5. Màn hình Kiến thức & Cài đặt (`Info & Settings BottomSheet`)
* Sử dụng `BottomSheetDialogFragment` với góc bo tròn phía trên (`24dp`), chiều cao tối đa ~`65%` màn hình để vẫn thấy mờ phần camera phía sau.
* Gồm 2 tab chuyển đổi ở phần đầu (`TabLayout` / Segmented Control):
  1. **Tab Thông tin (Info):**
     * Tự động hiển thị nội dung của Mode đang được chọn ở ngoài Carousel.
     * Cấu trúc thẻ gọn: **Tên loài / Tật khúc xạ** → **Cơ chế sinh học ngắn gọn** → **Sự thật thú vị (Fun Fact)** → **So sánh nhanh với mắt người**.
  2. **Tab Cài đặt (Settings):**
     * **Độ phân giải Camera:** `720p (HD — Nhẹ, mượt)` / `1080p (Full HD — Sắc nét)`.
     * **Âm thanh chụp ảnh:** Switch bật/tắt.
     * **Lưới tọa độ (Grid lines 3x3):** Switch bật/tắt.
     * **Tự động mở Preview sau khi chụp:** Switch bật/tắt (nếu tắt, ảnh lưu thẳng vào Thumbnail để người dùng chụp liên tiếp nhanh hơn).
     * **Hiển thị Watermark khi Share:** Switch bật/tắt.
