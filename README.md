# Way of the Dragon

App kế hoạch theo giờ, gồm **bản web** (GitHub Pages) và **bản Android (APK)**, dùng chung một kho dữ liệu cloud **Supabase**.
Sửa trên laptop thì điện thoại thấy ngay, và ngược lại. Mất mạng vẫn dùng được; khi có mạng lại, app tự gửi phần thay đổi lên.

```
web/                  ← mã nguồn app, dùng chung cho cả web và APK
  config.js           ← điền địa chỉ + khoá công khai của Supabase vào đây
app/                  ← vỏ Android (WebView) đọc thẳng thư mục web/
supabase/setup.sql    ← tạo bảng dữ liệu (chạy 1 lần)
```

## Cài đặt lần đầu

### 1. Tạo kho Supabase (miễn phí)
1. Vào https://supabase.com → **Start your project** → đăng nhập (GitHub hoặc email).
2. **New project** → đặt tên `way-of-the-dragon`, tạo mật khẩu database (lưu lại, app không cần), Region: **Singapore** → **Create new project**.
3. Khi project sẵn sàng: menu trái **SQL Editor** → **New query** → dán toàn bộ nội dung `supabase/setup.sql` → **Run**.
4. **Authentication → URL Configuration** → *Site URL* điền `https://vergilnightblade.github.io/way-of-the-dragon-android/` → Save.
   (Nếu không muốn xác nhận email khi tạo tài khoản: **Authentication → Sign In / Providers → Email** → tắt *Confirm email*.)
5. Nút **Connect** (hoặc **Project Settings → API**): lấy **Project URL** và **anon / publishable key**.

### 2. Điền cấu hình
Mở `web/config.js` trên GitHub → biểu tượng ✏️ → điền 2 giá trị vừa lấy → **Commit changes**.
Khoá *anon/publishable* là khoá công khai dành cho app; dữ liệu của bạn được khoá theo tài khoản đăng nhập (RLS).
**Không** dùng khoá `service_role` / `secret`.

### 3. Bật GitHub Pages
Repo → **Settings → Pages** → *Source*: **GitHub Actions**.
Sau đó **Actions → Deploy web (GitHub Pages) → Run workflow**.
Web chạy tại: https://vergilnightblade.github.io/way-of-the-dragon-android/

### 4. APK
Mỗi lần có thay đổi trên nhánh `main`, workflow **Build APK** tự build và đăng ở mục **Releases**.
Tải `WayOfTheDragon.apk` trên điện thoại → mở → cho phép cài.

## Sử dụng
- Lần đầu mở app: **Tạo tài khoản mới** (email + mật khẩu), các máy sau chỉ cần **Đăng nhập** cùng tài khoản.
- Menu ≡ → **Đồng bộ cloud**: xem trạng thái, *Đồng bộ ngay*, *Đăng xuất*.
- Menu ≡ → **Sao lưu**: tải file JSON dự phòng / khôi phục từ file.
