# Dragon Launcher

Launcher (màn hình chính) cho Android/Samsung, viết bằng Java thuần, không thư viện ngoài.

- Màn hình chính: đồng hồ, ngày dương lịch và âm lịch, lưới ứng dụng ghim (4 cột × 5 hàng), dock 5 ứng dụng.
- Vuốt lên: menu ứng dụng có ô tìm kiếm (gõ không dấu vẫn tìm được). Vuốt xuống: mở bảng thông báo.
- Nhấn giữ ứng dụng: lối tắt của app, thêm vào màn hình chính/dock, ẩn, thông tin, gỡ cài đặt.
- Nhấn giữ chỗ trống hoặc bấm ⋮ trong menu: Cài đặt (5 chủ đề, hình nền hệ thống, số cột, cỡ biểu tượng…).
- Chỉ dùng 2 quyền thường: EXPAND_STATUS_BAR và REQUEST_DELETE_PACKAGES.

Build: GitHub Actions (`.github/workflows/launcher-build.yml`) trên nhánh `launcher`; APK nằm ở nhánh `launcher-apk`.
