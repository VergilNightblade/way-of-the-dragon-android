// Cấu hình kho cloud Supabase (dùng chung cho web và APK).
// Lấy 2 giá trị ở Supabase → Project Settings → API (hoặc nút "Connect").
// "anon/publishable key" là khoá công khai dành cho app, dữ liệu được bảo vệ bằng đăng nhập + RLS.
window.WOTD_CONFIG = {
  supabaseUrl: "",      // ví dụ: "https://abcdxyz.supabase.co"
  supabaseAnonKey: ""   // ví dụ: "sb_publishable_..." hoặc "eyJhbGciOi..."
};
