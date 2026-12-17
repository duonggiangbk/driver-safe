# DriverSafe – Trợ lý an toàn khi lái xe

DriverSafe cảnh báo **tốc độ giới hạn**, **camera phạt nguội** và **biển báo phía trước**. Ứng dụng đọc cảnh báo bằng giọng nói tiếng Việt, hiển thị trên điện thoại (màn hình chính và cửa sổ nổi PiP) và trên **Android Auto**.

## Tính năng chính

| Tính năng | Mô tả |
|---|---|
| Đồng hồ tốc độ | Tốc độ GPS thời gian thực, đổi màu khi vượt giới hạn |
| Biển giới hạn tốc độ | Lấy theo đoạn đường đang đi (dữ liệu navbridge) |
| Cảnh báo camera | Camera tốc độ, vượt đèn đỏ… kèm khoảng cách còn lại |
| Biển báo tiếp theo | Loại biển và khoảng cách tới biển |
| Đọc cảnh báo (TTS) | Ví dụ: “Phía trước 500 mét, camera phạt vượt đèn đỏ” |
| Cửa sổ nổi PiP | Khi thoát ra màn hình chính vẫn thấy tốc độ và biển giới hạn |
| Popup cảnh báo | Hiện cảnh báo camera đè lên ứng dụng khác (Maps…) |
| Độ dốc / nghiêng | Hiển thị độ nghiêng xe, có nút hiệu chỉnh |
| Nhắc nghỉ ngơi | Nhắc dừng nghỉ khi lái xe liên tục lâu |
| Android Auto | Lưới ô hình ảnh lớn: giới hạn, tốc độ, camera, biển tiếp theo; tự xuống dòng khi màn hình nhỏ |
| Dữ liệu offline, tự cập nhật | Dữ liệu camera/biển báo lưu sẵn trong máy, tự tải bản mới khi có cập nhật |
| Chế độ toàn màn hình | Ẩn thanh trạng thái khi mở app, hiện lại khi thoát |

Trên điện thoại, thanh điều khiển luôn nằm dưới cùng. Bảng đồng hồ và cài đặt chuyển sang hai cột khi vùng hiển thị rộng từ 600 dp. Khi chưa có tín hiệu GPS, `--` biểu thị chưa có số đo, khác với tốc độ 0 km/h.

Trên Android Auto, đồng hồ hiển thị đơn vị km/h ngay trong ô tốc độ. Khoảng cách nằm trong ô cảnh báo và biển kế tiếp; thanh bên dưới đầy dần khi xe đến gần trong phạm vi 1 km.

## Ảnh chụp phiên bản 1.4

| Điện thoại – đang lái | Điện thoại – điều khiển |
|---|---|
| ![Đang lái](docs/playstore/screenshots/01_phone_dashboard.png) | ![Điều khiển](docs/playstore/screenshots/02_phone_controls.png) |

| Android Auto (1) | Android Auto (2) |
|---|---|
| ![Android Auto 1](docs/playstore/screenshots/03_android_auto_1.png) | ![Android Auto 2](docs/playstore/screenshots/04_android_auto_2.png) |

Nội dung giới thiệu trên Google Play (tiếng Việt và tiếng Anh): [docs/playstore/listing.md](docs/playstore/listing.md).

## Có gì mới trong 1.4

- Giao diện Android Auto mới dạng lưới ô hình ảnh lớn, ít chữ, dễ nhìn khi lái.
- Tự động cập nhật dữ liệu camera phạt nguội và biển báo mới (chạy nền, không cần mở app).
- Giảm dung lượng APK (R8/ProGuard, rút gọn tài nguyên).
- Sửa lỗi cửa sổ nổi và chế độ hình-trong-hình (PiP).

## Ảnh chụp trên điện thoại

| Đang lái | Có cảnh báo camera | Cửa sổ nổi PiP |
|---|---|---|
| ![Đang lái](docs/screenshots/s25_main.png) | ![Cảnh báo camera](docs/screenshots/s25_alert.png) | ![Cửa sổ nổi PiP](docs/screenshots/s25_pip.png) |

- **Đang lái:** đồng hồ tốc độ lớn, biển giới hạn, thẻ camera và biển tiếp theo.
- **Cảnh báo:** khung cảnh báo màu đỏ/cam hiện kèm khoảng cách, đồng thời đọc thành tiếng.
- **PiP:** khi về màn hình chính, cửa sổ nổi hiển thị tốc độ hiện tại và biển giới hạn.

## Android Auto

![Android Auto](docs/playstore/screenshots/03_android_auto_1.png)

Màn hình DriverSafe trên xe là lưới các ô hình ảnh lớn, chủ yếu truyền tải bằng hình:

- Biển giới hạn tốc độ và tốc độ hiện tại.
- Camera phạt nguội phía trước kèm khoảng cách.
- Biển báo tiếp theo.
- Nút Bắt đầu/Dừng.

Chữ trong ô được rút gọn và tự xuống dòng khi màn hình nhỏ. Cảnh báo được đọc qua loa xe.

## Nguồn dữ liệu

Toàn bộ dữ liệu về giới hạn tốc độ, camera và biển báo lấy từ **navbridge** và được lưu offline trong máy. Vị trí và tốc độ lấy từ GPS của điện thoại.

Ứng dụng định kỳ kiểm tra dữ liệu mới bằng `DataUpdater` (chạy nền qua JobService). Khi có dữ liệu camera phạt nguội hoặc biển báo mới, ứng dụng tự tải về và thay thế dữ liệu cũ.

## Giả lập để kiểm thử (chỉ bản debug)

Trước tiên mở app và bấm **Bắt đầu**, sau đó chạy:

```bash
# Bắt đầu chạy giả lập theo lộ trình, tốc độ 55 km/h
adb shell am broadcast -a com.example.driversafe.SIM_START \
  --es route '21.0170,105.7860;21.0125,105.7914;21.0080,105.7990' \
  --es speed 55 -p com.duonggiangbk.driversafe

# Đổi tốc độ (ví dụ 90 km/h để thử cảnh báo vượt tốc độ)
adb shell am broadcast -a com.example.driversafe.SIM_SPEED --es speed 90 -p com.duonggiangbk.driversafe

# Dừng giả lập
adb shell am broadcast -a com.example.driversafe.SIM_STOP -p com.duonggiangbk.driversafe
```
