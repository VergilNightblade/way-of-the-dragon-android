package com.vergil.wayofthedragon;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.provider.MediaStore;
import android.view.Gravity;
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
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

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
    private static java.lang.ref.WeakReference<MainActivity> live;

    /** Dữ liệu trên máy vừa đổi từ bên ngoài (nút Hoàn thành ở thông báo): bảo trang đang mở nạp lại. */
    static void notifyDataChanged() {
        MainActivity a = live == null ? null : live.get();
        if (a == null) return;
        a.ui.post(() -> { if (a.web != null) a.web.evaluateJavascript("window.__wotdPull&&window.__wotdPull()", null); });
    }
    private View statusPad, navPad;
    private ValueCallback<Uri[]> fileCallback;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private long lastUpdateCheck = 0, lastApkCheck = 0;
    private FrameLayout splash;
    private UpdateBar bar;
    private TextView pct;
    private boolean splashDone = false;
    private boolean edge = false;                        // trang đã tự chừa mép: vẽ tràn toàn màn hình
    private int insTop, insBottom, insIme;

    @Override
    protected void onCreate(Bundle saved) {
        live = new java.lang.ref.WeakReference<>(this);
        super.onCreate(saved);
        getWindow().setStatusBarColor(TEAL);
        getWindow().setNavigationBarColor(Color.BLACK);
        if (Build.VERSION.SDK_INT >= 30) fullScreen();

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
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(Color.BLACK);
        frame.addView(root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(frame);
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

        if (saved != null) {
            web.restoreState(saved);
        } else if (online()) {
            buildSplash(frame);                    // có mạng: màn hình "Đang cập nhật" trước khi vào app
            startupUpdate();
        } else {
            web.loadUrl(START_URL);
        }
    }

    /** Vẽ tràn cả vùng camera và thanh điều hướng; thanh trạng thái trong suốt, chữ/biểu tượng màu trắng. */
    @android.annotation.TargetApi(30)
    @SuppressWarnings("deprecation")
    private void fullScreen() {
        android.view.Window w = getWindow();
        w.setDecorFitsSystemWindows(false);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        w.setStatusBarContrastEnforced(false);
        w.setNavigationBarContrastEnforced(false);
        android.view.WindowManager.LayoutParams lp = w.getAttributes();
        lp.layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        w.setAttributes(lp);
        android.view.WindowInsetsController ic = w.getDecorView().getWindowInsetsController();
        if (ic != null) ic.setSystemBarsAppearance(0, android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
    }

    /** Trang cũ: chừa dải màu trên/dưới. Trang mới: bỏ dải, gửi chiều cao mép cho trang tự chừa. */
    private void layoutBars() {
        if (edge && Build.VERSION.SDK_INT >= 30) {
            setH(statusPad, 0);
            boolean kb = insIme > insBottom;
            setH(navPad, kb ? insIme : 0);                                 // bàn phím mở: vẫn chừa chỗ
            float d = getResources().getDisplayMetrics().density;
            web.evaluateJavascript("(function(e){e.classList.add('edge');e.style.setProperty('--nsat','" + Math.round(insTop / d)
                    + "px');e.style.setProperty('--nsab','" + (kb ? 0 : Math.round(insBottom / d)) + "px')})(document.documentElement)", null);
        } else {
            setH(statusPad, insTop);
            setH(navPad, Math.max(insBottom, insIme));
        }
    }

    private boolean online() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            NetworkCapabilities nc = cm == null ? null : cm.getNetworkCapabilities(cm.getActiveNetwork());
            return nc != null && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Exception e) { return false; }
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    /** Thanh tiến độ: nền teal đậm của theme, phần đã tải sáng dần từ trái sang phải. */
    private static final class UpdateBar extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private int percent = 0;
        UpdateBar(android.content.Context c) { super(c); track.setColor(Color.rgb(0, 77, 64)); }
        void setPercent(int p) { percent = Math.max(0, Math.min(100, p)); invalidate(); }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(), rad = h / 2f;
            r.set(0, 0, w, h);
            cv.drawRoundRect(r, rad, rad, track);
            float fw = w * percent / 100f;
            if (fw < 1f) return;
            fill.setShader(new LinearGradient(0, 0, Math.max(fw, 1f), 0, Color.rgb(38, 166, 154), Color.rgb(178, 223, 219), Shader.TileMode.CLAMP));
            r.set(0, 0, fw, h);
            cv.drawRoundRect(r, rad, rad, fill);
        }
    }

    private void buildSplash(FrameLayout frame) {
        splash = new FrameLayout(this);
        splash.setBackgroundColor(Color.BLACK);          // đúng nền đen của trang chính
        splash.setClickable(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView label = new TextView(this);
        label.setText("Đang cập nhật");
        label.setTextColor(Color.rgb(224, 242, 241));
        label.setTextSize(18);
        label.setLetterSpacing(0.04f);
        label.setGravity(Gravity.CENTER);
        bar = new UpdateBar(this);
        pct = new TextView(this);
        pct.setText("0%");
        pct.setTextColor(Color.rgb(127, 163, 158));
        pct.setTypeface(Typeface.MONOSPACE);
        pct.setTextSize(15);
        pct.setGravity(Gravity.CENTER);
        col.addView(label, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(dp(240), dp(10));
        bp.topMargin = dp(16);
        col.addView(bar, bp);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pp.topMargin = dp(12);
        col.addView(pct, pp);
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        splash.addView(col, cp);
        frame.addView(splash, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void showUpdatePercent(int p) {
        if (bar != null) bar.setPercent(p);
        if (pct != null) pct.setText(p + "%");
    }

    /** Tải bản giao diện mới nhất trong khi hiện màn hình cập nhật; xong (hoặc lỗi / quá 15 giây) thì vào app. */
    private void startupUpdate() {
        lastUpdateCheck = System.currentTimeMillis();
        ui.postDelayed(this::finishSplash, 15000);
        io.execute(() -> {
            boolean fresh = false;
            try { fresh = Updater.check(getApplicationContext(), p -> ui.post(() -> { if (!splashDone) showUpdatePercent(p); })); }
            catch (Exception ignored) { }
            final boolean isNew = fresh;
            ui.post(() -> {
                if (splashDone) {                            // tải xong sau khi đã vào app (mạng chậm): báo trang tự tải lại khi rảnh
                    if (isNew && web != null) web.evaluateJavascript("window.__wotdUpdate&&window.__wotdUpdate()", null);
                    return;
                }
                showUpdatePercent(100);
                ui.postDelayed(this::finishSplash, 350);
            });
        });
    }

    private void finishSplash() {
        if (splashDone || web == null) return;
        splashDone = true;
        web.loadUrl(START_URL);                              // bản đã tải (nếu có) được dùng ngay khi trang mở
        if (splash != null) {
            final View s = splash;
            s.animate().alpha(0f).setStartDelay(250).setDuration(250).withEndAction(() -> {
                ViewGroup parent = (ViewGroup) s.getParent();
                if (parent != null) parent.removeView(s);
            }).start();
            splash = null;
        }
    }

    /** Kiểm tra bản giao diện mới trên mạng (nền); có bản mới thì báo cho trang tự tải lại khi rảnh. */
    private void checkUpdate() {
        long now = System.currentTimeMillis();
        if (now - lastUpdateCheck < 20 * 1000L) return;
        lastUpdateCheck = now;
        final boolean apkToo = now - lastApkCheck > 10 * 60 * 1000L;
        if (apkToo) lastApkCheck = now;
        io.execute(() -> {
            if (Updater.check(getApplicationContext())) {
                ui.post(() -> { if (web != null) web.evaluateJavascript("window.__wotdUpdate&&window.__wotdUpdate()", null); });
            }
            if (apkToo) Updater.checkApk(getApplicationContext());
        });
    }

    /** Khi app đang mở: cứ 45 giây hỏi GitHub một lần (gửi ETag nên khi chưa đổi gần như không tốn dữ liệu). */
    private final Runnable pollUpdate = new Runnable() {
        @Override public void run() {
            checkUpdate();
            ui.postDelayed(this, 45 * 1000L);
        }
    };

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(pollUpdate);
    }

    @Override
    protected void onResume() {
        super.onResume();
        ui.removeCallbacks(pollUpdate);
        ui.post(pollUpdate);
        BgSync.arm(getApplicationContext(), false);
        DailyWidget.refreshAll(getApplicationContext());
        ui.postDelayed(MainActivity::notifyDataChanged, 400);      // nạp các thay đổi vừa làm từ widget/thông báo
        io.execute(() -> { try { BgSync.flushPendingAsync(getApplicationContext()); } catch (Exception ignored) { } });
    }

    /** Chừa chỗ cho thanh trạng thái, thanh điều hướng và bàn phím (Android 15 vẽ tràn viền). */
    private void applyInsets(View root) {
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                insTop = bars.top;
                insBottom = bars.bottom;
                insIme = insets.getInsets(WindowInsets.Type.ime()).bottom;
                v.setPadding(bars.left, 0, bars.right, 0);
            } else {
                insTop = insets.getSystemWindowInsetTop();
                insBottom = insets.getSystemWindowInsetBottom();
            }
            layoutBars();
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
        if (live != null && live.get() == this) live = null;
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
        DailyWidget.refreshAll(getApplicationContext());                       // widget "Công việc hàng ngày" theo dữ liệu mới
    }

    /** Các hàm mà trang app gọi qua window.AndroidApp */
    private class Bridge {

        /** Trang báo đã tự chừa mép màn hình (gọi lại mỗi lần trang nạp lại). */
        @JavascriptInterface
        public void edgeReady() {
            ui.post(() -> { if (web != null) { edge = true; layoutBars(); } });
        }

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
                try {
                    boolean[] newer = {false};
                    synchronized (BgSync.LOCK) { writeAtomic(BgSync.keepNewer(getApplicationContext(), json, newer)); }
                    if (newer[0]) notifyDataChanged();      // có thay đổi mới hơn từ widget/thông báo: trang nạp lại
                } catch (Exception ignored) { }
            });
        }

        /** Menu mở: hỏi GitHub có bản mới chưa áp dụng không; kết quả trả về trang qua window.__wotdUpd(json). */
        @JavascriptInterface
        public void probeUpdate() {
            io.execute(() -> {
                final String j = Updater.probe(getApplicationContext());
                ui.post(() -> { if (web != null) web.evaluateJavascript("window.__wotdUpd&&window.__wotdUpd(" + org.json.JSONObject.quote(j) + ")", null); });
            });
        }

        /** Nút "Cập nhật ngay": tải giao diện mới và tải lại trang ngay; có APK mới thì mở trang tải. */
        @JavascriptInterface
        public void updateNow() {
            io.execute(() -> {
                final Context a = getApplicationContext();
                final boolean fresh = Updater.check(a);
                final String apk = Updater.apkUrl(a);
                ui.post(() -> {
                    if (web == null) return;
                    if (fresh) { web.evaluateJavascript("window.__wotdUpdate&&window.__wotdUpdate(true)", null); return; }
                    web.evaluateJavascript("window.__wotdUpd&&window.__wotdUpd({web:false,apk:" + org.json.JSONObject.quote(apk) + "})", null);
                    if (!apk.isEmpty()) {
                        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(apk))); } catch (Exception ignored) { }
                    } else {
                        web.evaluateJavascript("(function(){var m=document.getElementById('updMsg');if(m)m.textContent='Đã là bản mới nhất.';})()", null);
                    }
                });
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

        /** Trang app gửi cấu hình GitHub để đồng bộ ngầm (rỗng = tắt). */
        @JavascriptInterface
        public void setSyncConfig(final String repo, final String path, final String token) {
            io.execute(() -> {
                try { BgSync.configure(getApplicationContext(), repo, path, token); } catch (Exception ignored) { }
            });
        }

        /** Hỏi GitHub hạn của token (trang web không được phép đọc header này). Trả về window.__wotdTok(ngày | "never"). */
        @JavascriptInterface
        public void checkTokenExpiry(final String token) {
            if (token == null || token.isEmpty()) return;
            new Thread(() -> {
                java.net.HttpURLConnection h = null;
                try {
                    h = (java.net.HttpURLConnection) new java.net.URL("https://api.github.com/rate_limit").openConnection();
                    h.setInstanceFollowRedirects(false);
                    h.setConnectTimeout(8000);
                    h.setReadTimeout(8000);
                    h.setRequestProperty("Authorization", "Bearer " + token);
                    h.setRequestProperty("Accept", "application/vnd.github+json");
                    h.setRequestProperty("User-Agent", "WayOfTheDragon-Android");
                    if (h.getResponseCode() != 200) return;
                    String v = h.getHeaderField("github-authentication-token-expiration");
                    final String js = "window.__wotdTok&&window.__wotdTok(" + JSONObject.quote(v == null ? "never" : v) + ")";
                    runOnUiThread(() -> { if (web != null) web.evaluateJavascript(js, null); });
                } catch (Exception ignored) {
                } finally {
                    if (h != null) h.disconnect();
                }
            }).start();
        }

        /** JSON {notif, exact, battery}: true khi mỗi điều kiện chạy ngầm đã đạt. */
        @JavascriptInterface
        public String bgStatus() {
            try {
                JSONObject o = new JSONObject();
                o.put("notif", "granted".equals(notifStatus()));
                android.app.AlarmManager am = (android.app.AlarmManager) getSystemService(ALARM_SERVICE);
                o.put("exact", Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms());
                android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
                o.put("battery", pm.isIgnoringBatteryOptimizations(getPackageName()));
                return o.toString();
            } catch (Exception e) {
                return "{}";
            }
        }

        /** Mở màn hình cho phép chạy ngầm: báo thức chính xác trước, rồi miễn tối ưu pin. */
        @JavascriptInterface
        public void requestBackground() {
            ui.post(() -> {
                try {
                    android.app.AlarmManager am = (android.app.AlarmManager) getSystemService(ALARM_SERVICE);
                    if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
                        startActivity(new android.content.Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                Uri.parse("package:" + getPackageName())));
                        return;
                    }
                    android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
                    if (!pm.isIgnoringBatteryOptimizations(getPackageName())) {
                        startActivity(new android.content.Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                Uri.parse("package:" + getPackageName())));
                        return;
                    }
                    startActivity(new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + getPackageName())));
                } catch (Exception e) {
                    try { startActivity(new android.content.Intent(android.provider.Settings.ACTION_SETTINGS)); } catch (Exception ignored) { }
                }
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
