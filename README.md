# Dragon Launcher

Launcher (màn hình chính) cho Android/Samsung, viết bằng Java thuần, không thư viện ngoài.

- Màn hình chính: đồng hồ, ngày dương lịch và âm lịch, lưới ứng dụng ghim (4 cột × 5 hàng), dock 5 ứng dụng.
- Vuốt lên: menu ứng dụng có ô tìm kiếm (gõ không dấu vẫn tìm được). Vuốt xuống: mở bảng thông báo.
- Nhấn giữ ứng dụng: lối tắt của app, thêm vào màn hình chính/dock, ẩn, thông tin, gỡ cài đặt.
- Nhấn giữ chỗ trống hoặc bấm ⋮ trong menu: Cài đặt (5 chủ đề, hình nền hệ thống, số cột, cỡ biểu tượng…).
- Màn hình khoá Dragon (bản 1.1): nền đen, giờ 24h chữ điện tử, thứ + ngày dương, ngày âm (AL), thanh sáng chia khu vực, vòng năng lượng khi sạc (ngược chiều kim đồng hồ từ 12 giờ, tia sét ở giữa), vân tay đặt trùng cảm biến với hiệu ứng quét và nháy đỏ khi lỗi. Là lớp phủ lên màn hình khoá Samsung; mở khoá thật vẫn do hệ thống kiểm tra. Bật/tắt và chỉnh vị trí vân tay trong Cài đặt.
- Thay launcher hiện tại (bản 1.2): lần đầu mở Dragon sẽ hỏi có muốn thay launcher đang dùng (vd. One UI Home) không, dùng hộp thoại chuẩn của Android. Trong Cài đặt → Hệ thống có thể thay hoặc quay lại launcher cũ bất cứ lúc nào.
- AOD Dragon (bản 1.3): khi Dragon là launcher mặc định, tắt màn hình sẽ hiện AOD Dragon (giờ, ngày, vòng sạc, vân tay ở độ sáng rất thấp, tự chỉnh theo ánh sáng, dịch điểm ảnh mỗi phút chống lưu ảnh). Chạm để sang màn hình khoá Dragon; bấm nút nguồn lúc đang AOD cũng vậy. Úp vào túi hoặc hết thời gian AOD thì màn hình tắt hẳn. Không che màn hình cuộc gọi. Cần tắt Always On Display của Samsung.
- Bản 1.4: dịch vụ nền nhỏ + quyền "Hiện trên ứng dụng khác" để AOD/màn hình khoá Dragon luôn tự bật khi tắt màn hình; chạm vân tay là xin Samsung xác thực ngay; Theme máy (hình nền chính theo chủ đề, hình nền khoá đen, biểu tượng app theo chủ đề, bảng màu One UI theo hình nền).
- Bản 1.6: dùng được khi tắt khoá Samsung (Kiểu khoá: Không có / Vuốt). Dragon tự giữ khoá: giữ biểu tượng vân tay đủ 0,9 s (hiệu ứng, không kiểm tra vân tay thật) rồi nhập Mã Dragon (tuỳ chọn, 4–8 số, lưu băm SHA-256 có muối, sai 5 lần chờ 30 s). Bấm Home / Đa nhiệm / kéo thanh thông báo khi đang khoá thì màn hình khoá Dragon hiện lại.
- Phông chữ điện tử: DSEG7/DSEG14 Classic của Keshikan, giấy phép SIL OFL 1.1 (app/src/main/assets/fonts/DSEG-LICENSE.txt).
- Quyền: EXPAND_STATUS_BAR, REQUEST_DELETE_PACKAGES; từ 1.4 thêm dịch vụ nền (FOREGROUND_SERVICE), SYSTEM_ALERT_WINDOW (người dùng tự cấp), SET_WALLPAPER, POST_NOTIFICATIONS.

Build: GitHub Actions (`.github/workflows/launcher-build.yml`) trên nhánh `launcher`; APK nằm ở nhánh `launcher-apk`.
