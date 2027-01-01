# Way of the Dragon

App kế hoạch theo giờ, gồm **bản web** (GitHub Pages) và **bản Android (APK)**, dùng chung dữ liệu
trong file `data.json` của một **repo GitHub riêng (Private)**. Sửa trên laptop thì điện thoại nhận được
sau khoảng 30 giây (hoặc ngay khi mở app / bấm *Đồng bộ ngay*), và ngược lại.
Mất mạng vẫn dùng được; khi có mạng lại, app tự gửi phần thay đổi lên.

```
web/   ← mã nguồn app, dùng chung cho cả web và APK
app/   ← vỏ Android (WebView) đọc thẳng thư mục web/
```

## Cài đặt lần đầu

### 1. Tạo repo dữ liệu
https://github.com/new → Repository name: `wotd-data` → chọn **Private** → **Create repository**.

### 2. Tạo mã truy cập (chỉ dùng được cho repo dữ liệu)
https://github.com/settings/personal-access-tokens/new
- Token name: `Way of the Dragon` · Expiration: 1 năm (hoặc tuỳ chọn)
- Repository access: **Only select repositories** → chọn `wotd-data`
- Permissions → Repository permissions → **Contents: Read and write**
- **Generate token** → copy mã `github_pat_…` (chỉ hiện 1 lần; lưu vào trình quản lý mật khẩu nếu cần).

### 3. Bật GitHub Pages cho repo này
Settings → Pages → Source: **GitHub Actions** → Actions → *Deploy web (GitHub Pages)* → Run workflow.
Web: https://vergilnightblade.github.io/way-of-the-dragon-android/

### 4. Kết nối trên từng thiết bị
Mở web hoặc APK → màn **Kết nối** → repo `VergilNightblade/wotd-data` → dán mã truy cập → **Kết nối**.
Mã chỉ lưu trên thiết bị đó. Không gửi mã cho ai. Mã hết hạn thì tạo mã mới và kết nối lại.

## Nối với app Mộc (APK 4.17+)
Trong Mộc: **Cài đặt → Điện thoại → Công việc Way of the Dragon** → bấm **Cho phép** ở hộp hỏi. Mộc chỉ đọc
tên, ngày giờ, trạng thái công việc (không đọc ghi chú, mua sắm, chi tiêu, mã GitHub) và không sửa dữ liệu.
Muốn thu hồi: gỡ app Mộc, hoặc xoá dữ liệu của Way of the Dragon.

## APK
Mỗi thay đổi trên nhánh `main` → workflow **Build APK** tự build và đăng ở **Releases**.

## Menu ≡
- **Đồng bộ cloud**: trạng thái, *Đồng bộ ngay*, *Ngắt kết nối*.
- **Sao lưu**: tải file JSON dự phòng / khôi phục từ file.
