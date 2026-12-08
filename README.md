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
| Android Auto | Thẻ hiển thị đồng hồ, biển giới hạn, camera, biển tiếp theo và dòng cảnh báo |
| Chế độ toàn màn hình | Ẩn thanh trạng thái khi mở app, hiện lại khi thoát |

## Ảnh chụp trên điện thoại (Galaxy S25 Ultra)

| Đang lái | Có cảnh báo camera | Cửa sổ nổi PiP |
|---|---|---|
| ![Đang lái](docs/screenshots/s25_main.png) | ![Cảnh báo camera](docs/screenshots/s25_alert.png) | ![Cửa sổ nổi PiP](docs/screenshots/s25_pip.png) |

- **Đang lái:** đồng hồ tốc độ lớn, biển giới hạn, thẻ camera và biển tiếp theo.
- **Cảnh báo:** khung cảnh báo màu đỏ/cam hiện kèm khoảng cách, đồng thời đọc thành tiếng.
- **PiP:** khi về màn hình chính, cửa sổ nổi hiển thị tốc độ hiện tại và biển giới hạn.

## Android Auto (head unit GM info 3.7)

![Android Auto](docs/screenshots/gminfo_normal.png)

Thẻ DriverSafe nằm cạnh Google Maps. Thẻ hiển thị:

- Biển giới hạn tốc độ và tốc độ hiện tại.
- Khoảng cách tới camera kèm thanh tiến trình.
- Biển báo tiếp theo.
- Nút Bắt đầu/Dừng và dòng thông báo cảnh báo bên phải nút.

Cảnh báo được đọc qua loa xe.

> **Lưu ý:** App đang đăng ký với Android Auto dưới dạng **ứng dụng media**. Host vẽ lớp phủ tối (scrim) lên ảnh bìa media nên thẻ trông hơi mờ hoặc xám. Khi phát hành lên Play Store, app sẽ chuyển sang loại ứng dụng khác (Car App Library – Navigation/POI). Khi đó giao diện sẽ sử dụng bản sắc riêng và không còn lỗi lớp phủ.

## Nguồn dữ liệu

Toàn bộ dữ liệu về giới hạn tốc độ, camera và biển báo lấy từ **navbridge**. Vị trí và tốc độ lấy từ GPS của điện thoại.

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
