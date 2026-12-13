# Đặc tả Kỹ thuật & Lộ trình Triển khai (Technical Spec): VisionShift / EyeSim

## 1. Tech Stack đề xuất

| Thành phần | Công nghệ lựa chọn | Lý do lựa chọn |
| :--- | :--- | :--- |
| **Ngôn ngữ** | **Kotlin** | Ngôn ngữ chuẩn cho Android hiện đại, hỗ trợ Coroutines/Flow tốt cho xử lý bất đồng bộ. |
| **Kiến trúc UI** | **Single-Activity + MVVM** | `MainActivity` giữ camera sống xuyên suốt; `ViewModel` + `StateFlow` quản lý Mode hiện tại, giá trị Slider, trạng thái Flash/Settings. |
| **Camera API** | **CameraX** (`Preview`, `ImageAnalysis`, `CameraControl`) | Quản lý lifecycle ổn định trên nhiều dòng máy Android, dễ điều khiển Flash, Flip Camera và Zoom phần cứng/phần mềm. |
| **Xử lý ảnh thời gian thực** | **OpenGL ES 2.0 / 3.0** (`GLSurfaceView` + GLSL Fragment Shaders) | Xử lý song song trên GPU đạt `30–60 fps`, tránh nghẽn CPU khi chạy blur/mosaic/color-matrix. |
| **Quay Video WYSIWYG** | **EGL Shared Context + `MediaCodec` / `MediaRecorder`** | Ghi trực tiếp khung hình đã áp OpenGL Shader từ cùng nguồn texture hiển thị, đảm bảo ảnh/video xuất ra **giống 100% những gì thấy trên màn hình**. |
| **Tracking (Mode Đại bàng)** | **CameraX `ImageAnalysis` (`320x240`) + Frame Differencing / Lightweight Optical Flow** | Phát hiện vùng chuyển động nhỏ trên ảnh độ phân giải thấp (`10–15 fps`), giảm tải CPU và hạn chế nóng máy. |
| **Media & Preview** | **Coil / Glide** (Thumbnail) + **Media3 ExoPlayer** (Video Preview) + **MediaStore API** | Chuẩn Scoped Storage cho Android 10+, không cần xin quyền storage cũ phức tạp. |

---

## 2. Kiến trúc Pipeline Camera & Shader (Điểm cốt lõi)

```text
[CameraX Preview Surface]
         │
         ▼ (OesTexture / SurfaceTexture)
[OpenGL ES Renderer (GPU)]
   ├── Pass 1: Chuyển đổi OES Texture → 2D Texture
   ├── Pass 2: Áp dụng Shader theo ModeState:
   │     ├── Normal      : Pass-through
   │     ├── Dog         : Color Matrix LMS/Dichromatic (giảm kênh đỏ/lục, giữ vàng/lam)
   │     ├── Fly         : Hexagonal / Square Mosaic UV remapping + slight barrel distortion
   │     ├── Myopia      : Multi-pass Gaussian/Kawase Blur (tăng dần theo vùng xa hoặc Diop)
   │     ├── Hyperopia   : Blur vùng gần (kết hợp Focus Distance / Depth map nếu máy hỗ trợ)
   │     └── Eagle       : Digital Zoom crop + Unsharp Mask / Laplacian Edge Sharpening
   │
   ├──► Output A: Render lên [GLSurfaceView] (Màn hình người dùng thấy)
   ├──► Output B: ReadPixels / FBO Snapshot ──► Lưu JPEG (Khi nhấn Shutter chụp)
   └──► Output C: EGLSurface ──► [MediaCodec / MediaRecorder] (Khi giữ Shutter quay video)
```

### Lưu ý kỹ thuật quan trọng cho từng Mode & Pipeline
1. **Tại sao không dùng `ImageCapture` mặc định của CameraX?**
   * `ImageCapture` mặc định chụp trực tiếp từ cảm biến camera, **không đi qua shader OpenGL**, dẫn đến ảnh lưu ra bị mất bộ lọc.
   * **Giải pháp:** Render từ cùng FBO (Framebuffer Object) của OpenGL ra ảnh độ phân giải cấu hình (`720p`/`1080p`) khi chụp, và đẩy trực tiếp surface OpenGL vào bộ mã hóa video khi quay.
2. **Xử lý Hướng xoay (Orientation), Tỷ lệ khung hình & Lật gương Camera trước:**
   * Cảm biến camera Android thường xoay `90°` hoặc `270°` so với màn hình dọc. Pipeline phải áp dụng `SurfaceTexture.getTransformMatrix(stMatrix)` kết hợp ma trận **Center-Crop** theo tỷ lệ giữa khung hình camera và `GLSurfaceView` để hình ảnh không bị méo (stretch).
   * Với **Camera trước**: lật gương ngang (`mirrorX`) ở bước render Preview; khi xuất ảnh/video lưu file có thể giữ nguyên hoặc bỏ lật gương tùy cài đặt để người dùng không bị ngược chữ.
3. **Xử lý Cận thị & Viễn thị (Depth-aware Blur — Tránh xung đột với CameraX):**
   * *Lưu ý kiến trúc:* Không dùng **ARCore Depth API** song song với CameraX `Preview` vì ARCore chiếm quyền điều khiển luồng camera riêng, gây xung đột session.
   * *Phương án ưu tiên (tương thích 100% với CameraX):* Chạy mô hình ước lượng độ sâu đơn ảnh nhẹ (**TFLite MiDaS / Depth Anything quantized**) trên luồng `ImageAnalysis` độ phân giải thấp (`256x192`, `10–15 fps`, dùng GPU/NNAPI delegate), xuất ra `depthTexture` gửi vào OpenGL shader:
     * **Cận thị:** `blurAmount = smoothstep(nearLimit, farLimit, depth) * diopFactor` (xa mờ, gần nét).
     * **Viễn thị:** `blurAmount = (1.0 - smoothstep(nearLimit, farLimit, depth)) * diopFactor` (gần mờ, xa nét).
   * *Phương án dự phòng (Fallback cho thiết bị cấu hình thấp):* Dùng vùng chuyển nét giả lập kết hợp khoảng cách lấy nét (Touch-to-Focus) để vẫn thể hiện rõ sự đối lập gần–xa giữa Cận thị và Viễn thị.
4. **Chi tiết thuật toán 3 Mode Động vật (Animal Vision):**
   * **Mắt Chó (`ColorBlindShader`):** Mô phỏng thị giác lưỡng sắc theo chuẩn **Brettel/Viénot** (giảm độ nhạy dải Đỏ–Xanh lá, giữ kênh Xanh dương–Vàng) kết hợp giảm nhẹ độ nét chi tiết (thị lực chó ~20/75 so với 20/20 ở người).
   * **Mắt Ruồi (`MosaicShader`):** Chia lưới lục giác theo hệ tọa độ **Axial Hexagonal Coordinates** trong GLSL; mỗi ô mắt đơn (ommatidium) lấy mẫu màu tại tâm lục giác kết hợp biến dạng lồi nhẹ và viền tối mỏng giữa các ô.
   * **Mắt Đại bàng (`SharpenShader` + `CameraControl`):** Ưu tiên tận dụng **Zoom phần cứng (`cameraControl.setZoomRatio`)** tới ngưỡng zoom tối đa của cảm biến trước khi thực hiện crop số trên OpenGL để giữ chi tiết sắc nét nhất, sau đó áp dụng **Unsharp Mask** tăng nét cạnh.
5. **Tối ưu Blur & Đồng bộ tọa độ Target Box (Mode Đại bàng):**
   * **Dual Kawase Blur:** Thay vì Gaussian Blur 1 pass bán kính lớn (gây tụt FPS khi Diop cao), dùng kỹ thuật downscale → blur nhẹ nhiều tầng → upscale để đạt độ mờ mịn ở `60 fps`.
   * **Motion Tracking & Ánh xạ tọa độ:** `MotionAnalyzer` lấy kênh độ sáng `Y` (grayscale) từ `ImageAnalysis` (`320x240`, `10–15 fps`), dùng Frame Differencing gom cụm vùng chuyển động. Tọa độ bounding box phải đi qua ma trận biến đổi khớp với góc xoay cảm biến, tỷ lệ Center-Crop và trạng thái lật gương Camera trước trước khi vẽ lên `TargetOverlayView` (kèm nội suy mượt `lerp`).

---

## 3. Cấu trúc thư mục mã nguồn dự kiến (Package Structure)

```text
app/src/main/java/com/eyesim/visionshift/
├── MainActivity.kt               # Single-Activity host
├── data/
│   ├── model/VisionMode.kt       # Enum/Data class cấu hình từng mode, slider, thông tin khoa học
│   ├── repository/ModeRepository.kt
│   └── prefs/SettingsManager.kt  # DataStore lưu cấu hình (720p/1080p, âm thanh, lưới, watermark)
├── camera/
│   ├── CameraController.kt       # Quản lý CameraX (bind lifecycle, flash, flip, zoom, analysis)
│   └── MotionAnalyzer.kt         # ImageAnalysis cho mode Đại bàng
├── gl/
│   ├── CameraGLSurfaceView.kt    # GLSurfaceView custom
│   ├── VisionRenderer.kt         # Quản lý FBO, render preview & capture/record
│   ├── VideoEncoderHelper.kt     # EGL surface + MediaRecorder/MediaCodec ghi video có filter
│   └── shaders/
│       ├── ShaderProgram.kt
│       ├── ColorBlindShader.kt   # Mắt Chó (và mở rộng mù màu)
│       ├── BlurShader.kt         # Dual Kawase Blur cho Cận/Viễn thị
│       ├── MosaicShader.kt       # Mắt Ruồi (mắt kép)
│       └── SharpenShader.kt      # Mắt Đại bàng (Zoom + Edge sharpen)
├── ui/
│   ├── camera/
│   │   ├── CameraViewModel.kt
│   │   ├── ModeCarouselAdapter.kt
│   │   └── TargetOverlayView.kt  # Vẽ khung đỏ tracking + Grid lines 3x3
│   ├── preview/
│   │   └── PreviewFragment.kt    # Xem lại ảnh/video, Save/Share/Delete
│   └── sheet/
│       └── InfoSettingsBottomSheet.kt # BottomSheet 2 tab Info & Settings
```

---

## 4. Lộ trình triển khai từng bước (Phased Roadmap)

### Giai đoạn 1: Tài liệu & Thiết kế kiến trúc (Hiện tại — Hoàn thành)
* Chốt đặc tả sản phẩm (`PRD.md`), giao diện (`UI_UX_SPEC.md`) và pipeline kỹ thuật (`TECHNICAL_SPEC.md`).

### Giai đoạn 2: Dựng khung Project & Core Camera + OpenGL Pipeline
* Khởi tạo project Android (Kotlin, Min SDK 26, Target SDK 34/35).
* Kết nối CameraX `Preview` → `SurfaceTexture` → `GLSurfaceView` chạy mượt toàn màn hình.
* Xây dựng cơ chế chụp ảnh từ OpenGL FBO (đảm bảo ảnh lưu ra giữ nguyên filter).

### Giai đoạn 3: Giao diện màn hình chính & 3 Mode MVP
* Dựng `MainActivity` với Top Bar, Adaptive Slider, Carousel (`RecyclerView` + `LinearSnapHelper`), Shutter button.
* Implement 3 shader đại diện cho 3 kỹ thuật khác nhau:
  1. **Mắt Chó** (Color Matrix)
  2. **Cận thị** (Kawase Blur + Slider Diop)
  3. **Mắt Ruồi** (Mosaic UV Shader + Slider mật độ)

### Giai đoạn 4: Hoàn thiện toàn bộ tính năng cốt lõi
* Bổ sung **Viễn thị** (Depth-aware / Focus-based Blur) và **Mắt Đại bàng** (Zoom + Sharpen + `MotionAnalyzer` vẽ Target Box đỏ).
* Tích hợp **Quay video WYSIWYG** (giữ nút Shutter + vòng tròn progress).
* Xây dựng **Preview Fragment** (Save/Share/Delete) và **Info & Settings BottomSheet**.

### Giai đoạn 5: Tính năng nâng cao & Tối ưu (Phase 2)
* **Split-View** so sánh Mắt người vs. Mode hiện tại.
* Thêm mode **Loạn thị ban đêm** và **Mù màu ở người**.
* Watermark tùy chọn khi chia sẻ + kiểm thử hiệu năng trên nhiều dòng máy (FPS, nhiệt độ, bộ nhớ).

---

## 5. Chiến lược Kiểm thử & Tiêu chí Nghiệm thu (Testing & Acceptance)

| Hạng mục | Phương pháp kiểm thử | Tiêu chí đạt |
| :--- | :--- | :--- |
| **Logic & State** | Unit Test (`JUnit5` / `Turbine`) cho `CameraViewModel`, `SettingsManager`, thuật toán gom cụm `MotionAnalyzer` và ma trận chuyển đổi tọa độ. | 100% pass cho state chuyển mode, Diop bounds, và ánh xạ tọa độ box. |
| **Shader & WYSIWYG** | Kiểm thử trên thiết bị thật: chụp ảnh & quay video ở tất cả 5 mode (Camera sau & Camera trước). | Ảnh/video lưu ra có đúng filter, đúng hướng xoay, không bị méo tỷ lệ hay mất âm thanh. |
| **Hiệu năng & Bộ nhớ** | Android Studio Profiler + GPU Rendering Profile khi chuyển qua lại liên tục giữa các mode và giữ quay `30s`. | Duy trì `≥ 30 fps` (mục tiêu `60 fps`), không tăng dần RAM (no texture/FBO leak), không crash khi `onPause` giữa lúc quay. |
| **Quyền & Tương thích** | Test từ chối `CAMERA`, từ chối `RECORD_AUDIO`, test Android 8/10/13/14+. | Hiển thị màn hình xin quyền hợp lý; từ chối mic vẫn quay được video không tiếng. |
