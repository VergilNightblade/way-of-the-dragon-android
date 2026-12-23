package com.vergil.wayofthedragon;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Tự cập nhật giao diện: tải index.html mới nhất từ GitHub Pages của chính repo này,
 * lưu vào bộ nhớ app. Trang trong APK sẽ dùng bản này (xem đoạn khởi động đầu index.html).
 * Chỉ nhận https, đúng miền github.io; bản tải về phải đủ lớn và đúng dấu hiệu của app.
 * Không cần cài lại APK khi chỉ đổi giao diện; thay đổi phần Java/quyền vẫn cần APK mới.
 */
final class Updater {
    static final String URL = "https://vergilnightblade.github.io/way-of-the-dragon-android/index.html";

    /** Báo tiến độ tải (0–100). */
    interface Progress { void on(int percent); }

    private Updater() { }

    private static File file(Context c) { return new File(new File(c.getFilesDir(), "update"), "index.html"); }

    private static long apkVersion(Context c) {
        try {
            PackageInfo p = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return android.os.Build.VERSION.SDK_INT >= 28 ? p.getLongVersionCode() : p.versionCode;
        } catch (Exception e) { return -1; }
    }

    private static SharedPreferences prefs(Context c) {
        SharedPreferences sp = c.getSharedPreferences("update", Context.MODE_PRIVATE);
        long v = apkVersion(c);
        if (sp.getLong("apk", -2) != v) {               // APK mới được cài: bỏ bản cập nhật cũ, dùng bản đóng gói
            file(c).delete();
            sp.edit().clear().putLong("apk", v).apply();
        }
        return sp;
    }

    /** Nội dung bản cập nhật đã tải, hoặc "" nếu chưa có. */
    static String stored(Context c) {
        try {
            prefs(c);
            File f = file(c);
            if (!f.exists()) return "";
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            try (InputStream in = new FileInputStream(f)) {
                byte[] buf = new byte[16384]; int n;
                while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            }
            return b.toString("UTF-8");
        } catch (Exception e) { return ""; }
    }

    static final String RELEASE_API = "https://api.github.com/repos/VergilNightblade/way-of-the-dragon-android/releases/latest";

    /**
     * Có APK mới (phần Java/quyền thay đổi) trên GitHub Releases không? Nếu có và chưa báo cho bản đó
     * thì hiện một thông báo; bấm vào sẽ mở trình duyệt tải APK để cài. Gọi trong luồng nền.
     */
    static void checkApk(Context c) {
        HttpURLConnection h = null;
        try {
            h = (HttpURLConnection) new URL(RELEASE_API).openConnection();
            h.setConnectTimeout(8000); h.setReadTimeout(8000);
            h.setRequestProperty("Accept", "application/vnd.github+json");
            if (h.getResponseCode() != 200) return;
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            try (InputStream in = h.getInputStream()) { byte[] buf = new byte[8192]; int n; while ((n = in.read(buf)) > 0) b.write(buf, 0, n); }
            org.json.JSONObject j = new org.json.JSONObject(b.toString("UTF-8"));
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("versionCode:\\s*(\\d+)(?:\\s*versionName:\\s*([\\w.]+))?").matcher(j.optString("body", ""));
            if (!m.find()) return;
            long remote = Long.parseLong(m.group(1));
            if (remote <= apkVersion(c)) return;
            SharedPreferences sp = c.getSharedPreferences("update", Context.MODE_PRIVATE);
            if (sp.getLong("apkNotified", 0) >= remote) return;
            String url = "";
            org.json.JSONArray as = j.optJSONArray("assets");
            if (as != null && as.length() > 0) url = as.getJSONObject(0).optString("browser_download_url", "");
            if (url.isEmpty()) url = j.optString("html_url", "");
            if (!url.startsWith("https://github.com/")) return;
            android.app.NotificationManager nm = (android.app.NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (android.os.Build.VERSION.SDK_INT >= 26)
                nm.createNotificationChannel(new android.app.NotificationChannel("appupdate", "Cập nhật ứng dụng", android.app.NotificationManager.IMPORTANCE_DEFAULT));
            android.content.Intent view = new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url));
            android.app.PendingIntent pi = android.app.PendingIntent.getActivity(c, 5, view, android.app.PendingIntent.FLAG_UPDATE_CURRENT | android.app.PendingIntent.FLAG_IMMUTABLE);
            android.app.Notification.Builder nb = android.os.Build.VERSION.SDK_INT >= 26
                    ? new android.app.Notification.Builder(c, "appupdate") : new android.app.Notification.Builder(c);
            nb.setSmallIcon(R.drawable.ic_stat_logo).setColor(0xFF004D40)
                    .setContentTitle("Có bản APK mới")
                    .setContentText("Bấm để tải về rồi mở file để cài đè (dữ liệu được giữ nguyên).")
                    .setAutoCancel(true).setContentIntent(pi);
            nm.notify(7002, nb.build());
            sp.edit().putLong("apkNotified", remote).apply();
        } catch (Exception ignored) {
        } finally {
            if (h != null) h.disconnect();
        }
    }


    /** Địa chỉ tải APK mới nếu trên GitHub Releases có bản APK mới hơn bản đang cài, ngược lại "". Gọi trong luồng nền. */
    static String apkUrl(Context c) {
        HttpURLConnection h = null;
        try {
            h = (HttpURLConnection) new URL(RELEASE_API).openConnection();
            h.setConnectTimeout(8000); h.setReadTimeout(8000);
            h.setRequestProperty("Accept", "application/vnd.github+json");
            if (h.getResponseCode() != 200) return "";
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            try (InputStream in = h.getInputStream()) { byte[] buf = new byte[8192]; int n; while ((n = in.read(buf)) > 0) b.write(buf, 0, n); }
            org.json.JSONObject j = new org.json.JSONObject(b.toString("UTF-8"));
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("versionCode:\\s*(\\d+)").matcher(j.optString("body", ""));
            if (!m.find() || Long.parseLong(m.group(1)) <= apkVersion(c)) return "";
            String url = "";
            org.json.JSONArray as = j.optJSONArray("assets");
            if (as != null && as.length() > 0) url = as.getJSONObject(0).optString("browser_download_url", "");
            if (url.isEmpty()) url = j.optString("html_url", "");
            return url.startsWith("https://github.com/") ? url : "";
        } catch (Exception e) { return ""; }
        finally { if (h != null) h.disconnect(); }
    }

    /** Hỏi GitHub xem có bản giao diện/APK mới chưa áp dụng không (không tải nội dung). Trả JSON {"web":bool,"apk":"url"}. */
    static String probe(Context c) {
        boolean web = false;
        HttpURLConnection h = null;
        try {
            SharedPreferences sp = prefs(c);
            String etag = sp.getString("etag", "");
            if (!etag.isEmpty() && file(c).exists()) {
                h = (HttpURLConnection) new URL(URL + "?t=" + System.currentTimeMillis()).openConnection();
                h.setUseCaches(false); h.setConnectTimeout(8000); h.setReadTimeout(8000);
                h.setRequestProperty("Cache-Control", "no-cache");
                h.setRequestProperty("If-None-Match", etag);
                h.setRequestProperty("Accept-Encoding", "identity");
                web = h.getResponseCode() == 200;               // 304 = vẫn là bản đã tải
            }
        } catch (Exception ignored) {
        } finally { if (h != null) h.disconnect(); }
        String apk = apkUrl(c);
        try { return new org.json.JSONObject().put("web", web).put("apk", apk).toString(); } catch (Exception e) { return "{}"; }
    }

    /** Tải bản mới nhất; trả về true nếu có bản KHÁC bản đang lưu. Gọi trong luồng nền. */
    static boolean check(Context c) { return check(c, null); }

    static boolean check(Context c, Progress pg) {
        HttpURLConnection h = null;
        try {
            SharedPreferences sp = prefs(c);
            h = (HttpURLConnection) new URL(URL + "?t=" + System.currentTimeMillis()).openConnection();
            h.setUseCaches(false);
            h.setConnectTimeout(12000);
            h.setReadTimeout(20000);
            h.setRequestProperty("Cache-Control", "no-cache");
            String etag = sp.getString("etag", "");
            if (!etag.isEmpty() && file(c).exists()) h.setRequestProperty("If-None-Match", etag);   // chưa đổi: GitHub trả 304, gần như không tốn dữ liệu
            h.setRequestProperty("Accept-Encoding", "identity");   // để Content-Length đúng với số byte đọc, tính % chính xác
            if (pg != null) pg.on(0);
            int code = h.getResponseCode();
            if (code == 304) return false;
            if (code != 200) return false;
            String newEtag = h.getHeaderField("ETag");
            String host = h.getURL().getHost();
            if (!"https".equals(h.getURL().getProtocol()) || !host.endsWith(".github.io")) return false;
            long total = h.getContentLengthLong();
            if (total <= 0) total = sp.getLong("len", 200000);
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            try (InputStream in = h.getInputStream()) {
                byte[] buf = new byte[8192]; int n;
                while ((n = in.read(buf)) > 0) {
                    b.write(buf, 0, n);
                    if (b.size() > 4_000_000) return false;
                    if (pg != null) pg.on((int) Math.min(99, b.size() * 100L / total));
                }
            }
            byte[] body = b.toByteArray();
            String text = new String(body, StandardCharsets.UTF_8);
            if (body.length < 20000 || !text.contains("</html>") || !text.contains("Way of the Dragon")) return false;
            StringBuilder sha = new StringBuilder();
            for (byte x : MessageDigest.getInstance("SHA-256").digest(body)) sha.append(String.format("%02x", x));
            sp.edit().putLong("len", body.length).apply();
            if (pg != null) pg.on(100);
            if (sha.toString().equals(sp.getString("sha", "")) && file(c).exists()) { if (newEtag != null) sp.edit().putString("etag", newEtag).apply(); return false; }
            File f = file(c);
            f.getParentFile().mkdirs();
            File tmp = new File(f.getParentFile(), "index.html.tmp");
            try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(body); o.getFD().sync(); }
            if (!tmp.renameTo(f)) return false;
            sp.edit().putString("sha", sha.toString()).putString("etag", newEtag == null ? "" : newEtag).apply();
            return true;
        } catch (Exception e) {
            return false;                                  // mất mạng hoặc lỗi: giữ nguyên bản đang dùng
        } finally {
            if (h != null) h.disconnect();
        }
    }
}
