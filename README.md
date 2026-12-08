# Way of the Dragon – bản Android (APK)

App kế hoạch theo giờ chạy offline trên điện thoại. Dữ liệu lưu trong bộ nhớ của app
(file `tasks.json`), sao lưu ra `Download/WayOfTheDragon`.

## Cách 1 – Build bằng GitHub (không cần cài gì)
1. Tạo repo mới trên GitHub (để Private), tải toàn bộ thư mục này lên (giữ nguyên thư mục `.github`).
2. Vào tab **Actions** → **Build APK** → **Run workflow** (hoặc chỉ cần push lên nhánh `main`).
3. Chờ khoảng 3–5 phút → mở lần chạy → mục **Artifacts** → tải `WayOfTheDragon-apk` (file zip chứa `WayOfTheDragon.apk`).

## Cách 2 – Build bằng Android Studio
File → Open → chọn thư mục này → chờ Gradle sync → Build → Build App Bundle(s) / APK(s) → Build APK(s).
File nằm ở `app/build/outputs/apk/`.

## Cài lên điện thoại
Chép file APK vào máy → mở → cho phép "Cài ứng dụng không rõ nguồn gốc" khi được hỏi → Cài đặt.
Khi cập nhật bản mới, cài đè lên bản cũ; dữ liệu được giữ nguyên.
(Gỡ cài đặt app sẽ xoá dữ liệu – hãy "Sao lưu ra file" trước.)

## Trợ lý AI
Bấm ⚙ trong cửa sổ Trợ lý AI, tự nhập API key Claude (console.anthropic.com) hoặc OpenAI
(platform.openai.com). Key chỉ lưu trên máy; app chỉ gửi tới api.anthropic.com / api.openai.com.
