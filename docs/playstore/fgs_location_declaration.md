# Khai báo FOREGROUND_SERVICE_LOCATION (Play Console)

Loại nhiệm vụ: **Hoạt động chia sẻ vị trí do người dùng thực hiện** (User-initiated location sharing)

## Mô tả (Tiếng Việt)

DriverSafe chỉ dùng dịch vụ nền trước (foreground service) loại location khi người dùng chủ động bấm "Bắt đầu lái xe" trong ứng dụng hoặc trên Android Auto. Khi đó ứng dụng hiển thị thông báo cố định và đọc GPS để hiển thị tốc độ, cảnh báo bằng giọng nói về giới hạn tốc độ, camera phạt nguội và biển báo theo thời gian thực, kể cả khi màn hình tắt, ở chế độ PiP hoặc trên Android Auto. Dịch vụ dừng ngay khi người dùng bấm "Dừng" trong ứng dụng hoặc trên thông báo. Ứng dụng không xin quyền vị trí nền, và vị trí chỉ được xử lý trên thiết bị, không gửi đi đâu.

## Description (English)

DriverSafe uses a location foreground service only after the user explicitly taps "Start driving" in the app or on Android Auto. While it runs, a persistent notification is shown and GPS is used to display the current speed and give real-time voice alerts for speed limits, speed/red-light cameras and road signs, even when the screen is off, the app is in picture-in-picture, or it is used on Android Auto. The service stops as soon as the user taps "Stop" in the app or in the notification. The app does not request background location, and location is processed only on the device. It is never uploaded or shared.

## Kịch bản video (30–60 giây)

1. Mở DriverSafe và cấp quyền vị trí ("Trong khi dùng ứng dụng").
2. Bấm **Bắt đầu lái xe**. Kéo thanh thông báo xuống để cho thấy thông báo cố định của dịch vụ.
3. Cho xe chạy (hoặc dùng GPS giả): tốc độ cập nhật và có cảnh báo giọng nói khi tới camera hoặc biển báo.
4. Bấm Home để vào PiP hoặc tắt màn hình: cảnh báo vẫn hoạt động.
5. (Tùy chọn) Mở ứng dụng trên Android Auto và bấm Bắt đầu.
6. Bấm **Dừng** trên thông báo: thông báo biến mất và dịch vụ dừng.

Tải video lên YouTube ở chế độ "Không công khai" (Unlisted) rồi dán link vào Play Console.