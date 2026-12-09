package com.vergil.wayofthedragon;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.provider.MediaStore;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Way of the Dragon – bản Android.
 * Trang app (thư mục web/, dùng chung với bản GitHub Pages) chạy trong WebView.
 * Dữ liệu lưu trên máy (tasks.json) và đồng bộ với Supabase khi có mạng.
 */
public class MainActivity extends Activity {

    private static final String START_URL = "file:///android_asset/index.html";
    private static final int REQ_FILE = 41, REQ_NOTIF = 42;
    private static final int TEAL = Color.rgb(0, 77, 64);

    private WebView web;
    private View statusPad, navPad;
    private ValueCallback<Uri[]> fileCallback;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private long lastUpdateCheck = 0;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().setStatusBarColor(TEAL);
        getWindow().setNavigationBarColor(Color.BLACK);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        statusPad = new View(this);
        statusPad.setBackgroundColor(TEAL);
        navPad = new View(this);
        navPad.setBackgroundColor(Color.BLACK);
        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        root.addView(statusPad, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0));
        root.addView(web, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(navPad, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0));
        setContentView(root);
        applyInsets(root);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);          // localStorage lưu trên máy
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setTextZoom(100);

        web.addJavascriptInterface(new Bridge(), "AndroidApp");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if ("file".equals(u.getScheme())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) { }
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = cb;
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                try {
                    startActivityForResult(Intent.createChooser(i, "Chọn file sao lưu"), REQ_FILE);
                } catch (Exception e) {
                    fileCallback = null;
                    return false;
                }
                return true;
            }
        });

        if (saved != null) web.restoreState(saved);
        else web.loadUrl(START_URL);
    }

    /** Kiểm tra bản giao diện mới trên mạng (nền); có bản mới thì báo cho trang tự tải lại khi rảnh. */
    private void checkUpdate() {
        long now = System.currentTimeMillis();
        if (now - lastUpdateCheck < 10 * 60 * 1000L) return;
        lastUpdateCheck = now;
        io.execute(() -> {
            if (Updater.check(getApplicationContext())) {
                ui.post(() -> { if (web != null) web.evaluateJavascript("window.__wotdUpdate&&window.__wotdUpdate()", null); });
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        checkUpdate();
    }

    /** Chừa chỗ cho thanh trạng thái, thanh điều hướng và bàn phím (Android 15 vẽ tràn viền). */
    private void applyInsets(View root) {
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int top, bottom;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                android.graphics.Insets ime = insets.getInsets(WindowInsets.Type.ime());
                top = bars.top;
                bottom = Math.max(bars.bottom, ime.bottom);
                v.setPadding(bars.left, 0, bars.right, 0);
            } else {
                top = insets.getSystemWindowInsetTop();
                bottom = insets.getSystemWindowInsetBottom();
            }
            setH(statusPad, top);
            setH(navPad, bottom);
            return insets;
        });
    }

    private static void setH(View v, int h) {
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp.height != h) { lp.height = h; v.setLayoutParams(lp); }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_FILE || fileCallback == null) return;
        Uri[] out = null;
        if (res == RESULT_OK && data != null && data.getData() != null) out = new Uri[]{data.getData()};
        fileCallback.onReceiveValue(out);
        fileCallback = null;
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (web != null) web.saveState(out);
    }

    @Override
    protected void onDestroy() {
        io.shutdown();
        if (web != null) { web.destroy(); web = null; }
        super.onDestroy();
    }

    // ---------- Lưu trữ ----------

    private File dataFile() { return new File(getFilesDir(), "tasks.json"); }

    private static String readAll(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        in.close();
        return b.toString("UTF-8");
    }

    private synchronized void writeAtomic(String json) throws Exception {
        File tmp = new File(getFilesDir(), "tasks.json.tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) {
            o.write(json.getBytes(StandardCharsets.UTF_8));
            o.getFD().sync();
        }
        if (!tmp.renameTo(dataFile())) throw new Exception("rename failed");
    }

    /** Các hàm mà trang app gọi qua window.AndroidApp */
    private class Bridge {

        @JavascriptInterface
        public String readData() {
            try {
                File f = dataFile();
                return f.exists() ? readAll(new FileInputStream(f)) : "";
            } catch (Exception e) {
                return "";
            }
        }

        /** Bản giao diện đã tải từ mạng (index.html), "" nếu chưa có. */
        @JavascriptInterface
        public String updateHtml() {
            return Updater.stored(getApplicationContext());
        }

        @JavascriptInterface
        public void writeData(final String json) {
            if (json == null) return;
            io.execute(() -> {
                try { writeAtomic(json); } catch (Exception ignored) { }
            });
        }

        /** Trang app gửi danh sách nhắc việc [{k, at, title, text}] để đặt báo thức hệ thống. */
        @JavascriptInterface
        public void scheduleReminders(final String json) {
            if (json == null) return;
            io.execute(() -> {
                try { Reminders.apply(getApplicationContext(), json); } catch (Exception ignored) { }
            });
        }

        /** "granted" nếu app được phép hiện thông báo, ngược lại "denied". */
        @JavascriptInterface
        public String notifStatus() {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            return nm != null && nm.areNotificationsEnabled() ? "granted" : "denied";
        }

        /** Android 13+: hỏi người dùng quyền hiện thông báo. */
        @JavascriptInterface
        public void requestNotifPermission() {
            ui.post(() -> {
                if (Build.VERSION.SDK_INT >= 33
                        && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
                }
            });
        }

        @JavascriptInterface
        public String testNotification() {
            if (!"granted".equals(notifStatus())) return "denied";
            Reminders.show(getApplicationContext(), 7001, "Way of the Dragon", "Thông báo nhắc việc đang hoạt động.");
            return "ok";
        }

        @JavascriptInterface
        public String storageInfo() {
            try {
                StatFs st = new StatFs(getFilesDir().getPath());
                JSONObject o = new JSONObject();
                o.put("dataBytes", dataFile().exists() ? dataFile().length() : 0);
                o.put("freeBytes", st.getAvailableBytes());
                o.put("totalBytes", st.getTotalBytes());
                return o.toString();
            } catch (Exception e) {
                return "{}";
            }
        }

        /** Ghi file sao lưu vào thư mục Download/WayOfTheDragon của điện thoại. */
        @JavascriptInterface
        public String saveBackup(String name, String body) {
            String safe = name == null ? "backup.json" : name.replaceAll("[^A-Za-z0-9._-]", "_");
            try {
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentResolver cr = getContentResolver();
                    ContentValues cv = new ContentValues();
                    cv.put(MediaStore.MediaColumns.DISPLAY_NAME, safe);
                    cv.put(MediaStore.MediaColumns.MIME_TYPE, "application/json");
                    cv.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/WayOfTheDragon");
                    Uri uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                    if (uri == null) return "ERR:không tạo được file";
                    try (OutputStream o = cr.openOutputStream(uri)) { o.write(bytes); }
                    return "Download/WayOfTheDragon";
                } else {
                    File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                    if (dir == null) dir = getFilesDir();
                    dir.mkdirs();
                    File f = new File(dir, safe);
                    try (FileOutputStream o = new FileOutputStream(f)) { o.write(bytes); }
                    return f.getParent();
                }
            } catch (Exception e) {
                return "ERR:" + e.getMessage();
            }
        }
    }
}
