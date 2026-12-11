package com.vergil.dragonlauncher;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Calendar;

/**
 * Màn hình khoá của Dragon Launcher: nền đen, giờ 24h chữ điện tử, ngày dương, ngày âm,
 * thanh sáng chia khu vực, vòng năng lượng khi sạc và biểu tượng vân tay đặt trùng cảm biến.
 *
 * Đây là một lớp hiển thị phủ lên màn hình khoá của Samsung. Việc mở khoá thật (vân tay, mã PIN)
 * vẫn do hệ thống đảm nhiệm: launcher chỉ xin hệ thống mở khoá và chờ kết quả.
 */
public class LockActivity extends Activity implements FpView.Listener {

    static final String EXTRA_PREVIEW = "preview", EXTRA_CALIB = "calib";
    private static final String[] WD = {"SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT"};
    /** Màn S25 = 780 px dọc theo bản web; tâm cảm biến mặc định ở 640. */
    static final int FP_DEF = 640, FP_MIN = 420, FP_MAX = 740;

    static boolean visible;

    private final Handler h = new Handler(Looper.getMainLooper());
    private FrameLayout root;
    private LinearLayout clock;
    private TextView time, timeG, date, dateG, lunar, lunarG, leap;
    private GlowBar bar;
    private ChargeRing ring;
    private FpView fp;
    private KeyguardManager km;
    private BroadcastReceiver rx;
    private float k;
    private int screenH, col, clockTop = -1;
    private boolean preview, calib, finishing, wasCharging, firstBattery = true;

    // ------------------------------------------------------------------ vòng đời

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true);
        else getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
        km = getSystemService(KeyguardManager.class);
        readIntent(getIntent());
        setupWindow();

        Rect b = screenBounds();
        screenH = b.height();
        k = b.width() / 360f;
        col = lockColor(Theme.get(Prefs.theme(this)).accent);

        Typeface f7 = font("fonts/DSEG7Classic-Regular.ttf");
        Typeface f14 = font("fonts/DSEG14Classic-Regular.ttf");

        root = new FrameLayout(this) {
            @Override
            public boolean onInterceptTouchEvent(MotionEvent e) { return false; }
        };
        root.setBackgroundColor(Color.BLACK);
        root.setOnTouchListener((v, e) -> {
            // chạm ngoài vân tay: báo lỗi như bản web
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN && fp.state() == FpView.IDLE) fp.fail();
            return true;
        });

        // ---- cụm giờ, ngày dương, ngày âm, thanh chia
        clock = new LinearLayout(this);
        clock.setOrientation(LinearLayout.VERTICAL);
        clock.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView[] t1 = digits(clock, f7, 70, 0, .08f, 1f);
        time = t1[0];
        timeG = t1[1];
        TextView[] t2 = digits(clock, f14, 19, 20, .035f, .92f);
        date = t2[0];
        dateG = t2[1];
        TextView[] t3 = digits(clock, f14, 15, 12, .035f, .72f);
        lunar = t3[0];
        lunarG = t3[1];
        leap = new TextView(this);
        leap.setText("NHUẬN");
        leap.setTextColor(col);
        leap.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12 * k);
        leap.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        leap.setPadding(Math.round(8 * k), 0, 0, 0);
        leap.setVisibility(View.GONE);
        ((LinearLayout) lunar.getParent().getParent()).addView(leap);
        bar = new GlowBar(this);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(Math.round(290 * k), Math.round(30 * k));
        blp.topMargin = Math.round(-4 * k);   // vạch sáng cách dòng âm lịch 20 px
        clock.addView(bar, blp);
        root.addView(clock, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        // ---- vòng sạc
        int rs = ChargeRing.boxSize(k);
        ring = new ChargeRing(this, k);
        ring.setColor(col);
        root.addView(ring, new FrameLayout.LayoutParams(rs, rs, Gravity.TOP | Gravity.CENTER_HORIZONTAL));

        // ---- vân tay
        int fs = FpView.boxSize(k);
        fp = new FpView(this, k);
        fp.setColor(col);
        fp.setListener(this);
        root.addView(fp, new FrameLayout.LayoutParams(fs, fs, Gravity.TOP | Gravity.CENTER_HORIZONTAL));

        if (calib) addCalibration();

        root.setOnApplyWindowInsetsListener((v, ins) -> {
            clockTop = cutoutBottom(ins) + mm(2);
            place();
            return ins;
        });
        setContentView(root);
        root.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> place());

        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, () -> {
                        if (preview) finish();
                    });
        }
        updateClock();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        readIntent(intent);
        if (calibBox != null) calibBox.setVisibility(calib ? View.VISIBLE : View.GONE);
        finishing = false;
        if (fp != null && fp.state() != FpView.SCAN) fp.setState(FpView.IDLE);
    }

    @Override
    protected void onStart() {
        super.onStart();
        visible = true;
        rx = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                String a = i.getAction();
                if (a == null) return;
                switch (a) {
                    case Intent.ACTION_BATTERY_CHANGED:
                        onBattery(i);
                        break;
                    case Intent.ACTION_USER_PRESENT:
                        // hệ thống đã mở khoá (vân tay thật hoặc mã PIN): loé sáng rồi vào máy
                        if (!preview) success();
                        break;
                    case Intent.ACTION_SCREEN_OFF:
                        if (fp.state() != FpView.OK) fp.setState(FpView.IDLE);
                        break;
                    default:
                        updateClock();
                }
            }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        f.addAction(Intent.ACTION_DATE_CHANGED);
        f.addAction(Intent.ACTION_BATTERY_CHANGED);
        f.addAction(Intent.ACTION_USER_PRESENT);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        Intent sticky;
        if (Build.VERSION.SDK_INT >= 33) sticky = registerReceiver(rx, f, Context.RECEIVER_NOT_EXPORTED);
        else sticky = registerReceiver(rx, f);
        if (sticky != null) onBattery(sticky);
        updateClock();
    }

    @Override
    protected void onStop() {
        super.onStop();
        visible = false;
        if (rx != null) {
            try {
                unregisterReceiver(rx);
            } catch (Exception ignored) {
            }
            rx = null;
        }
        firstBattery = true;
    }

    @Override
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        if (preview) super.onBackPressed();
    }

    private void readIntent(Intent i) {
        preview = i != null && i.getBooleanExtra(EXTRA_PREVIEW, false);
        calib = i != null && i.getBooleanExtra(EXTRA_CALIB, false);
        if (calib) preview = true;
    }

    // ------------------------------------------------------------------ cửa sổ

    @SuppressWarnings("deprecation")
    private void setupWindow() {
        Window w = getWindow();
        w.setStatusBarColor(Color.BLACK);
        w.setNavigationBarColor(Color.BLACK);
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
                    ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            w.setAttributes(lp);
        }
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
            WindowInsetsController c = w.getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.systemBars());
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }

    @SuppressWarnings("deprecation")
    private Rect screenBounds() {
        if (Build.VERSION.SDK_INT >= 30) return getWindowManager().getCurrentWindowMetrics().getBounds();
        DisplayMetrics m = new DisplayMetrics();
        getWindowManager().getDefaultDisplay().getRealMetrics(m);
        return new Rect(0, 0, m.widthPixels, m.heightPixels);
    }

    private int cutoutBottom(WindowInsets ins) {
        int best = 0;
        if (Build.VERSION.SDK_INT >= 28) {
            DisplayCutout dc = ins.getDisplayCutout();
            if (dc != null) {
                for (Rect r : dc.getBoundingRects()) {
                    if (r.top < screenH / 4 && r.bottom > best) best = r.bottom;
                }
            }
        }
        // không đọc được camera: dùng vị trí của bản web (đáy camera ≈ 24 px)
        return best > 0 ? best : Math.round(24 * k);
    }

    /** Đổi mm ra px theo mật độ điểm ảnh thật của màn hình. */
    private int mm(float v) {
        float ydpi = getResources().getDisplayMetrics().ydpi;
        if (ydpi < 150 || ydpi > 900) return Math.round(v * 5.5f * k);
        return Math.round(v * ydpi / 25.4f);
    }

    private Typeface font(String path) {
        try {
            return Typeface.createFromAsset(getAssets(), path);
        } catch (Exception e) {
            return Typeface.MONOSPACE;
        }
    }

    /** Màu của màn hình khoá: màu nhấn của chủ đề, làm sáng nếu quá tối trên nền đen. */
    static int lockColor(int c) {
        int n = 0;
        while (lum(c) < .28 && n < 12) {
            int r = Color.red(c), g = Color.green(c), b = Color.blue(c);
            c = Color.rgb(Math.round(r + (255 - r) * .12f), Math.round(g + (255 - g) * .12f),
                    Math.round(b + (255 - b) * .12f));
            n++;
        }
        return c | 0xFF000000;
    }

    private static double lum(int c) {
        return .2126 * ch(Color.red(c)) + .7152 * ch(Color.green(c)) + .0722 * ch(Color.blue(c));
    }

    private static double ch(int x) {
        double v = x / 255.0;
        return v <= .03928 ? v / 12.92 : Math.pow((v + .055) / 1.055, 2.4);
    }

    private static int alpha(int c, float a) {
        return (c & 0x00FFFFFF) | (Math.round(255 * a) << 24);
    }

    // ------------------------------------------------------------------ bố cục

    /** Một dòng chữ điện tử: các đoạn tắt mờ phía sau, chữ sáng phía trước. */
    private TextView[] digits(LinearLayout parent, Typeface tf, float size, float marginTop, float ghost,
                              float lineAlpha) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setAlpha(lineAlpha);
        FrameLayout stack = new FrameLayout(this);
        TextView g = new TextView(this), t = new TextView(this);
        for (TextView v : new TextView[]{g, t}) {
            v.setTypeface(tf);
            v.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * k);
            v.setIncludeFontPadding(false);
            v.setSingleLine(true);
            v.setGravity(Gravity.CENTER);
            // chừa lề cho quầng sáng của chữ
            int pad = Math.round(10 * k);
            v.setPadding(pad, pad, pad, pad);
            stack.addView(v, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        }
        g.setTextColor(alpha(col, ghost));
        t.setTextColor(col);
        t.setShadowLayer(10 * k, 0, 0, alpha(col, .55f));
        row.addView(stack, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = Math.round((marginTop - 20) * k);   // trừ phần lề quầng sáng của 2 dòng
        if (marginTop == 0) lp.topMargin = 0;
        parent.addView(row, lp);
        return new TextView[]{t, g};
    }

    private int fpCenter() {
        int y = Prefs.integer(this, Prefs.FPY, FP_DEF);
        return Math.round(screenH * y / 780f);
    }

    private void place() {
        if (clock == null || root.getHeight() == 0) return;
        int top = clockTop >= 0 ? clockTop : Math.round(35 * k);
        // phần lề 10 px của dòng giờ nằm trên chữ: kéo lên để mép chữ cách camera đúng 2 mm
        clock.setY(top - 10 * k);
        int fc = fpCenter();
        fp.setY(fc - fp.getHeight() / 2f);
        float barLine = clock.getY() + clock.getHeight() - 15 * k;
        float fpTop = fc - 49.5f * k;
        float rc = (barLine + fpTop) / 2f;
        ring.setY(rc - ring.getHeight() / 2f);
        if (calibBox != null) calibBox.setY(fc + 70 * k);
    }

    private void updateClock() {
        if (time == null) return;
        Calendar c = Calendar.getInstance();
        int hh = c.get(Calendar.HOUR_OF_DAY), mi = c.get(Calendar.MINUTE);
        int d = c.get(Calendar.DAY_OF_MONTH), m = c.get(Calendar.MONTH) + 1, y = c.get(Calendar.YEAR);
        setDigits(time, timeG, p2(hh) + ":" + p2(mi), '8');
        setDigits(date, dateG, WD[c.get(Calendar.DAY_OF_WEEK) - 1] + ", " + p2(d) + "/" + p2(m) + "/" + y, '~');
        int[] l = LunarCal.solarToLunar(d, m, y, 7.0);
        setDigits(lunar, lunarG, "AL " + p2(l[0]) + "/" + p2(l[1]) + "/" + l[2], '~');
        leap.setVisibility(l[3] == 1 ? View.VISIBLE : View.GONE);
    }

    private static void setDigits(TextView t, TextView g, String s, char all) {
        t.setText(s);
        StringBuilder b = new StringBuilder(s.length());
        for (char ch : s.toCharArray()) b.append(Character.isDigit(ch) || (ch >= 'A' && ch <= 'Z') ? all : ch);
        g.setText(b);
    }

    private static String p2(int v) {
        return v < 10 ? "0" + v : String.valueOf(v);
    }

    // ------------------------------------------------------------------ sạc pin

    private void onBattery(Intent i) {
        int lv = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int sc = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int pct = lv < 0 || sc <= 0 ? 0 : Math.round(lv * 100f / sc);
        boolean chg = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
        boolean fresh = chg && !wasCharging && !firstBattery;
        ring.update(chg, pct, fresh);
        wasCharging = chg;
        firstBattery = false;
    }

    // ------------------------------------------------------------------ mở khoá

    @Override
    public void onScanComplete() {
        if (finishing) return;
        if (!preview && Build.VERSION.SDK_INT >= 26 && km != null && km.isKeyguardLocked()) {
            // xin hệ thống mở khoá: Samsung tự kiểm tra vân tay / mã PIN
            km.requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
                @Override
                public void onDismissSucceeded() { success(); }

                @Override
                public void onDismissCancelled() { fp.fail(); }

                @Override
                public void onDismissError() { fp.fail(); }
            });
        } else {
            success();
        }
    }

    @Override
    public void onScanAbort() {
        fp.fail();
    }

    private void success() {
        if (finishing) return;
        finishing = true;
        fp.ok();
        h.postDelayed(() -> {
            finish();
            overridePendingTransition(0, android.R.anim.fade_out);
        }, 420);
    }

    // ------------------------------------------------------------------ chỉnh vị trí vân tay

    private LinearLayout calibBox;

    private void addCalibration() {
        calibBox = new LinearLayout(this);
        calibBox.setOrientation(LinearLayout.HORIZONTAL);
        calibBox.setGravity(Gravity.CENTER);
        String[] lb = {"▲", "▼", "Xong"};
        for (int i = 0; i < lb.length; i++) {
            TextView b = new TextView(this);
            b.setText(lb[i]);
            b.setTextColor(col);
            b.setTextSize(TypedValue.COMPLEX_UNIT_PX, 16 * k);
            b.setGravity(Gravity.CENTER);
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setCornerRadius(20 * k);
            bg.setStroke(Math.round(k), alpha(col, .6f));
            b.setBackground(bg);
            b.setPadding(Math.round(18 * k), Math.round(8 * k), Math.round(18 * k), Math.round(8 * k));
            final int which = i;
            b.setOnClickListener(v -> {
                if (which == 2) {
                    finish();
                    return;
                }
                int y = Prefs.integer(this, Prefs.FPY, FP_DEF) + (which == 0 ? -2 : 2);
                Prefs.put(this, Prefs.FPY, Math.max(FP_MIN, Math.min(FP_MAX, y)));
                place();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMargins(Math.round(6 * k), 0, Math.round(6 * k), 0);
            calibBox.addView(b, lp);
        }
        root.addView(calibBox, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
    }

    // ------------------------------------------------------------------ thanh sáng chia khu vực

    private final class GlowBar extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        GlowBar(Context c) {
            super(c);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), cy = getHeight() / 2f, lw = 250 * k, x0 = (w - lw) / 2, x1 = x0 + lw;
            int mid = Color.rgb(Math.round(Color.red(col) * .4f + 255 * .6f),
                    Math.round(Color.green(col) * .4f + 255 * .6f), Math.round(Color.blue(col) * .4f + 255 * .6f));
            p.setShader(new LinearGradient(x0, 0, x1, 0, new int[]{0, col, mid, col, 0},
                    new float[]{0, .18f, .5f, .82f, 1}, Shader.TileMode.CLAMP));
            p.setShadowLayer(22 * k / 2, 0, 0, alpha(col, .5f));
            c.drawRoundRect(x0, cy - k, x1, cy + k, k, k, p);
            p.setShadowLayer(10 * k / 2, 0, 0, col);
            c.drawRoundRect(x0, cy - k, x1, cy + k, k, k, p);
        }
    }
}
