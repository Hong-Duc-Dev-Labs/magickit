<div align="center">
  <img src="docs/logo.svg" alt="Biểu tượng ứng dụng MagicKit" width="128" />
  <h1>MagicKit</h1>
  <p><b>Bộ công cụ tối ưu Honor MagicOS: Circle to Search (không dùng Trợ năng), gọi Google Assistant bằng phím tắt, Wireless ADB tích hợp và Quick Share không cần GMS</b></p>
  <p>
    <a href="https://github.com/Hong-Duc-Dev-Labs/magickit/releases/latest"><img src="https://img.shields.io/github/v/release/Hong-Duc-Dev-Labs/magickit?style=for-the-badge&color=389BFF&label=Phi%C3%AAn%20b%E1%BA%A3n" alt="Phiên bản mới nhất" /></a>
    <a href="https://github.com/Hong-Duc-Dev-Labs/magickit/releases"><img src="https://img.shields.io/github/downloads/Hong-Duc-Dev-Labs/magickit/total?style=for-the-badge&color=1B49C8&label=L%C6%B0%E1%BB%A3t%20t%E1%BA%A3i" alt="Tổng số lượt tải" /></a>
    <img src="https://img.shields.io/badge/Android-11%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 11 trở lên" />
    <img src="https://img.shields.io/badge/Tr%E1%BB%A3%20n%C4%83ng-Kh%C3%B4ng%20c%E1%BA%A7n-0F766E?style=for-the-badge" alt="Không cần Trợ năng" />
    <a href="LICENSE"><img src="https://img.shields.io/badge/License-Apache%202.0-7C3AED?style=for-the-badge" alt="Giấy phép Apache 2.0" /></a>
  </p>
</div>

---

**MagicKit** là ứng dụng Android viết thuần **Kotlin** (Jetpack Compose & Material 3 Expressive), thiết kế dành riêng cho người dùng **Honor MagicOS** (đặc biệt là máy nội địa China ROM). Ứng dụng giúp thay thế YOYO sang Google Assistant / Circle to Search mà **không cần bật Trợ năng (Accessibility)** — an toàn với các ứng dụng ngân hàng — đồng thời cho phép **gán Google Assistant vào phím tắt hệ thống** và tích hợp **Quick Share LAN/BLE không cần Google Play Services (GMS)**.

## ✨ Tính năng nổi bật

### 🔌 Wireless ADB tích hợp sẵn

- Ghép nối **Gỡ lỗi không dây (Wireless Debugging)** trực tiếp trên máy qua thông báo nhập mã 6 số hoặc nhập cổng thủ công (`libadb-android` + Conscrypt TLS).
- Tự động quét mDNS và kết nối lại chỉ với một chạm, không cần cắm cáp máy tính hay cài thêm ứng dụng bên thứ ba.

### 🌟 Thay thế YOYO & Google Circle to Search

- **Tắt/bật lại YOYO AI Agent** (`com.hihonor.magicvoice`) an toàn, giữ nguyên dữ liệu và có thể khôi phục mặc định Honor bất cứ lúc nào.
- **Chuyển trợ lý sang Google & Circle to Search** chỉ với một công tắc.
- **Giữ thanh điều hướng kiểu YOYO (AGSL Glow):** Lớp phủ vùng chạm đáy tùy chỉnh độ rộng, thời gian nhấn giữ và bảng màu ánh sáng viền, hoạt động bằng quyền lớp phủ thay vì Trợ năng để không bị các ứng dụng ngân hàng chặn. Vùng chạm tự nhường chỗ cho nút ở đáy ứng dụng: khi ứng dụng toàn màn hình ẩn thanh điều hướng (game, video) vùng chạm ngừng nhận chạm, còn chạm nhanh lên vùng này được chuyển cho ứng dụng (chuyển tiếp ngay khi Wireless ADB đã kết nối, nếu không thì lần chạm kế tiếp sẽ tới ứng dụng).
- Hỗ trợ **Quick Settings Tile** để kích hoạt Circle to Search từ thanh điều khiển nhanh.

### 🎙️ Gọi Google Assistant bằng phím tắt

- MagicKit thêm mục **"Trợ lý Google"** vào danh sách ứng dụng. Mở mục này sẽ bật thẳng Google Assistant / Gemini ở chế độ nghe giọng nói, kể cả khi màn hình đang khóa. Mục này không tự đổi trợ lý hệ thống: nếu Google chưa là trợ lý mặc định (ví dụ sau khi khôi phục YOYO), nó chỉ mở ứng dụng Google và nhắc bật **"Trợ lý Google & CTS"**.
- **Gán cho nhấn đúp nút nguồn chỉ với một chạm** ngay trong MagicKit (cần quyền `WRITE_SECURE_SETTINGS`, cấp qua Wireless ADB). MagicKit lưu lại thiết lập nút nguồn trước đó; chạm lần nữa (hoặc **Khôi phục mặc định Honor**) sẽ bỏ gán và trả nút nguồn về thiết lập cũ. Hãy bỏ gán trước khi gỡ MagicKit, nếu không nhấn đúp nút nguồn sẽ không làm gì. MagicOS khoá các trang "Lối tắt & cử chỉ" bằng quyền hệ thống nên ứng dụng bên thứ ba không mở thẳng được; khi chưa có quyền, MagicKit mở Cài đặt kèm đường dẫn: **Tính năng Trợ năng → Lối tắt & cử chỉ → Nhấn đúp nút nguồn → Mở một ứng dụng cụ thể → Trợ lý Google**. Nhấn đúp giảm âm lượng và AI button (trên máy có phím này) chọn mục này theo cùng cách.
- Công tắc **"Hiện shortcut Trợ lý Google"** ẩn/hiện mục này khỏi danh sách ứng dụng. Khi ẩn, phím tắt đã gán sẽ không mở được trợ lý cho tới khi hiện lại.
- Ứng dụng launcher hoặc ứng dụng cử chỉ bên thứ ba nào cho chọn "mở ứng dụng" cũng gán được mục này.

### 📡 Quick Share không cần GMS (Core Bada)

- Gửi và nhận tệp / cả thư mục tốc độ cao qua **Wi-Fi LAN & Wi-Fi Direct** tương thích với Android Quick Share, Windows Quick Share và NearDrop.
- Chia sẻ trực tiếp từ menu Chia sẻ hệ thống của mọi ứng dụng, tùy chọn thư mục lưu, bật chế độ luôn hiển thị mDNS và điều khiển nhanh bằng **Quick Settings Tile**.

### 🎨 Material 3 Expressive, Onboarding & Cập nhật từ GitHub

- Giao diện tối ưu cho màn hình OLED với font **Google Sans Flex**, thanh điều hướng nổi và phản hồi rung Haptics tùy chỉnh.
- **Màn hình Welcome & Trình hướng dẫn cấp quyền** tập trung giúp cấp đủ quyền ngay lần đầu mở app (có thể mở lại trong **Cài đặt**).
- **Trình cập nhật tích hợp từ GitHub Releases:** Tự kiểm tra bản mới định kỳ (hoặc thủ công trong Cài đặt), tải xuống trực tiếp, kiểm tra toàn vẹn mã băm **SHA-256** và cài đặt ngay trong ứng dụng.

## 📥 Tải xuống & Cập nhật

- **Tải trực tiếp:** Mở trang [Releases](https://github.com/Hong-Duc-Dev-Labs/magickit/releases/latest), tải tệp `MagicKit-v*.apk` và cài đặt trên thiết bị chạy **Android 11 (API 30)** trở lên. Bạn có thể kiểm tra toàn vẹn tệp bằng `SHA256SUMS.txt` đi kèm.
- **Cập nhật trong ứng dụng:** Vào **Cài đặt → Ứng dụng & Cập nhật → Kiểm tra cập nhật** *(ứng dụng tự tải và xác thực SHA-256 trước khi cài)*.
- **Obtainium:** Dán đường dẫn `https://github.com/Hong-Duc-Dev-Labs/magickit` vào Obtainium để theo dõi và cập nhật bản mới tự động.

## ⚡ Hướng dẫn thiết lập nhanh trên Honor MagicOS

1. Mở **MagicKit** lần đầu và hoàn tất các mục trong **Trình hướng dẫn cấp quyền** (Lớp phủ, Thông báo, Bỏ qua tối ưu hóa pin, Khởi chạy ứng dụng MagicOS, Quick Share và Cài đặt bản cập nhật).
2. Trong mục **Khởi chạy ứng dụng MagicOS** *(App Launch)*, tắt **Quản lý tự động** cho **MagicKit** và bật đủ 3 tùy chọn:
   - **Tự khởi chạy** *(Auto-launch)*
   - **Khởi chạy liên kết** *(Secondary launch)*
   - **Chạy ngầm** *(Run in background)*
3. Để dùng các tính năng tắt YOYO / chuyển trợ lý Google: bật **Tùy chọn nhà phát triển → Gỡ lỗi không dây**, sau đó chọn **Ghép nối Gỡ lỗi không dây** ngay trên màn hình chính của MagicKit.
   - Cần Gỡ lỗi không dây: tắt/bật YOYO, tắt chế độ Google (bật lại YOYO), lần bật chế độ Google đầu tiên (cấp quyền `WRITE_SECURE_SETTINGS`) và **Khôi phục mặc định Honor**.
   - Không cần: trạng thái các công tắc luôn được đọc trực tiếp trên máy; bật lại chế độ Google khi YOYO đã tắt và quyền đã được cấp; giữ thanh điều hướng, Circle to Search, gọi Google Assistant. Gỡ lỗi không dây chỉ là đường dự phòng cho chụp màn hình Google Lens, phím trợ lý và chuyển tiếp chạm nhanh trên vùng giữ.

## 🔐 Quyền ứng dụng yêu cầu

- **Hiển thị trên ứng dụng khác** (`SYSTEM_ALERT_WINDOW`): tạo vùng nhấn giữ thanh điều hướng và hiệu ứng ánh sáng viền AGSL mà không cần Trợ năng.
- **Thông báo** (`POST_NOTIFICATIONS`): nhập mã ghép nối Wireless ADB trực tiếp trên thông báo và hiển thị trạng thái dịch vụ chạy nền / Quick Share.
- **Bỏ qua tối ưu hóa pin & Khởi động cùng hệ thống** (`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, `RECEIVE_BOOT_COMPLETED`): chống Honor PowerGenie đóng băng dịch vụ nền.
- **Thiết bị Wi-Fi lân cận & Bluetooth** (`NEARBY_WIFI_DEVICES`, `BLUETOOTH_*`, `ACCESS_FINE_LOCATION` trên Android 11): tìm và truyền tệp qua Quick Share.
- **Internet & trạng thái mạng** (`INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`): kiểm tra cập nhật từ GitHub và truyền tệp Quick Share qua mạng LAN.
- **Cài đặt gói ứng dụng** (`REQUEST_INSTALL_PACKAGES`): cài đặt bản cập nhật APK tải về trực tiếp trong ứng dụng.

## 🛠️ Xây dựng từ mã nguồn

Yêu cầu **JDK 17** và **Android SDK (compileSdk 35)**:

```bash
# Chạy unit test & build bản debug
./gradlew :app:testDebugUnitTest :app:assembleDebug

# Build bản release (hỗ trợ biến môi trường RELEASE_STORE_FILE nếu ký bằng keystore riêng)
./gradlew :app:assembleRelease
```

## 📄 Giấy phép

Dự án được phát hành theo giấy phép **Apache License 2.0** — xem chi tiết tại tệp [LICENSE](LICENSE).

Các thư viện và thành phần bên thứ ba (Google Sans Flex OFL, Bada Apache-2.0, libadb-android, Conscrypt) được liệt kê tại [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md).
