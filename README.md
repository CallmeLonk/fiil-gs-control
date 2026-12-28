# GS Control

App Android tiếng Việt và tiếng Anh cho tai nghe open-ear **FIIL GS** (bản nội địa Trung Quốc). [English](README.en.md)

App quốc tế của FIIL không nhận tai nghe này, còn app nhận được là `fiil+` thì chỉ có tiếng Trung. GS Control làm những việc dùng hằng ngày, không quảng cáo, không đăng nhập, không cần mạng.

> Đây là dự án cá nhân, không do FIIL làm, duyệt hay hỗ trợ. Tên "FIIL" và thiết kế sản phẩm thuộc về chủ sở hữu.

| Tai nghe | Âm thanh | Điều khiển |
|---|---|---|
| ![Pin hai tai và hộp sạc, âm thanh đang dùng, công tắc nhanh](docs/images/vi-home.webp) | ![EQ 10 dải](docs/images/vi-sound.webp) | ![Thao tác chạm](docs/images/vi-control.webp) |

## Làm được gì

- Xem pin tai trái, tai phải và hộp sạc
- 3 kiểu âm thanh của hãng và 12 kiểu có sẵn
- EQ 10 dải: nghe thử khi đang phát nhạc, hoặc lưu vào tai nghe để nối với máy nào cũng dùng được
- Chọn lệnh chạm cho từng tai: chạm 1, 2, 3 lần và giữ
- Kết nối 2 thiết bị, độ trễ thấp, âm lượng thông báo, khôi phục cài đặt gốc
- Nền sáng và nền tối, tiếng Việt và tiếng Anh

App không cập nhật firmware và không mở khoá LDAC.

## Cài đặt

1. Ghép đôi tai nghe trong phần Bluetooth của Android.
2. Tải `GS-Control.apk` ở mục [Releases](../../releases) rồi mở trên điện thoại (Android 8 trở lên).
3. Mở GS Control và cho phép quyền Bluetooth.

`fiil+` và GS Control không dùng tai nghe cùng lúc được. Nếu GS Control báo tai nghe đang bận, hãy tắt `fiil+`.

## Trước khi lưu EQ

Khi lưu, app ghi vào bộ nhớ của tai nghe. App chỉ ghi đúng ô của EQ tự chỉnh, đọc lại từ cả hai tai, và trả nội dung cũ nếu không khớp. Nếu bộ nhớ không giống dự kiến thì app dừng, không ghi.

App mới được thử trên một bộ FIIL GS với một điện thoại. Phần khôi phục cài đặt gốc chưa được thử. Bạn tự chịu rủi ro khi dùng.

Sau khi lưu ở đây, `fiil+` vẫn hiện các cột đã lưu lần cuối trong `fiil+`, dù tai nghe đang phát theo EQ mới.

## Tự đóng gói

Cần Windows, JDK và Android SDK có platform `android-37.0` cùng build-tools `37.0.0`. Không dùng Gradle.

```powershell
powershell -ExecutionPolicy Bypass -File build.ps1
```

Lệnh này chạy kiểm thử, đóng gói và tạo `dist/GS-Control.apk`. Lần đầu nó tạo khoá ký riêng của bạn trong `signing/`. Đừng chia sẻ thư mục này và nhớ giữ một bản sao: Android chỉ nhận bản cập nhật được ký bằng cùng một khoá.

| Thư mục | Nội dung |
|---|---|
| `app/src/.../proto` | Gói tin, phép tính EQ và phần lưu an toàn. Java thuần, không cần Android |
| `app/src/.../link` | Kết nối Bluetooth |
| `app/src/.../ui` | Các màn hình |
| `test` | Kiểm thử, dùng dữ liệu ghi từ tai nghe thật |

## Giấy phép

[MIT](LICENSE) cho mã nguồn và các icon. Giấy phép không áp dụng cho ảnh tai nghe và hộp sạc (`app/res/drawable-nodpi`, cũng có trong ảnh chụp màn hình): ảnh cắt từ ảnh sản phẩm của FIIL và thuộc về FIIL.
