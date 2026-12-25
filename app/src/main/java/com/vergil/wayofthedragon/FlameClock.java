package com.vergil.wayofthedragon;

import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.appwidget.AppWidgetManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.PowerManager;
import android.widget.RemoteViews;

import java.util.Calendar;
import java.util.Locale;

/**
 * Đồng hồ viền lửa trên widget. Widget không nạp được phông riêng của app, nên app tự vẽ giờ/ngày thành ảnh
 * (6 khung viền lửa, widget tự lật) và đẩy lên mỗi giây. Chỉ vẽ khi màn hình sáng và đã mở khoá.
 * Khi dịch vụ không chạy, widget hiện đồng hồ chữ thường.
 */
public class FlameClock extends Service {
    private static final String ACT_OFF = "com.vergil.wayofthedragon.FLAME_OFF";
    private static final String PREFS = "flameclock", KEY_ON = "on", CHANNEL = "clockfx";
    private static final int NID = 0x0F1A3E;
    private static final int[] TIME = {R.id.timg0, R.id.timg1, R.id.timg2, R.id.timg3, R.id.timg4, R.id.timg5};
    private static final int[] DATE = {R.id.dimg0, R.id.dimg1, R.id.dimg2, R.id.dimg3, R.id.dimg4, R.id.dimg5};
    private static final int[] FONT_T = {R.font.flame_t0, R.font.flame_t1, R.font.flame_t2, R.font.flame_t3, R.font.flame_t4, R.font.flame_t5};
    private static final int[] FONT_D = {R.font.flame_d0, R.font.flame_d1, R.font.flame_d2, R.font.flame_d3, R.font.flame_d4, R.font.flame_d5};

    private static volatile boolean running = false;

    private HandlerThread thread;
    private Handler handler;
    private BroadcastReceiver screen;
    private String lastDate = "";

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!visible()) return;                              // tắt màn hình / đang khoá: dừng, chờ tín hiệu mở lại
            try { push(); } catch (Throwable ignored) { }
            handler.postDelayed(this, 1000 - System.currentTimeMillis() % 1000 + 10);
        }
    };

    static boolean enabled(Context c) { return c.getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_ON, true); }

    static void setEnabled(Context c, boolean on) { c.getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(KEY_ON, on).apply(); }

    /** Bật đồng hồ viền lửa nếu có widget và máy cho phép (không được thì widget giữ đồng hồ thường). */
    static void start(Context c) {
        if (Build.VERSION.SDK_INT < 26 || !enabled(c)) return;
        try {
            int[] ids = AppWidgetManager.getInstance(c).getAppWidgetIds(new ComponentName(c, DailyWidget.class));
            if (ids == null || ids.length == 0) return;
            c.startForegroundService(new Intent(c, FlameClock.class));
        } catch (Exception ignored) { }
    }

    static void stop(Context c) {
        try { c.stopService(new Intent(c, FlameClock.class)); } catch (Exception ignored) { }
    }

    /** Gọi khi vẽ lại cả widget: chọn đồng hồ lửa hay đồng hồ thường. */
    static void apply(Context c, RemoteViews rv) {
        boolean fx = running && Build.VERSION.SDK_INT >= 26;
        if (fx) {
            try {
                drawInto(c, rv, TIME, FONT_T, timeText(), 132, 108f);
                drawInto(c, rv, DATE, FONT_D, dateText(), 48, 34f);
            } catch (Throwable e) { fx = false; }
        }
        rv.setViewVisibility(R.id.clock_fx, fx ? android.view.View.VISIBLE : android.view.View.GONE);
        rv.setViewVisibility(R.id.clock_plain, fx ? android.view.View.GONE : android.view.View.VISIBLE);
    }

    static String dateText() {
        Calendar k = Calendar.getInstance();
        int w = k.get(Calendar.DAY_OF_WEEK);
        return String.format(Locale.US, "%s, %02d/%02d/%04d", w == Calendar.SUNDAY ? "CHỦ NHẬT" : "THỨ " + w,
                k.get(Calendar.DAY_OF_MONTH), k.get(Calendar.MONTH) + 1, k.get(Calendar.YEAR));
    }

    private static String timeText() {
        Calendar k = Calendar.getInstance();
        return String.format(Locale.US, "%02d:%02d:%02d", k.get(Calendar.HOUR_OF_DAY), k.get(Calendar.MINUTE), k.get(Calendar.SECOND));
    }

    /** Vẽ 6 khung: màu theme #4DB6AC (trong suốt 40%), dải sáng trôi trong nét chữ, viền lửa theo phông từng khung. */
    private static void drawInto(Context c, RemoteViews rv, int[] views, int[] fonts, String text, int h, float size) {
        final int w = 480;
        for (int k = 0; k < views.length; k++) {
            Typeface tf = c.getResources().getFont(fonts[k]);
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
            p.setTypeface(tf);
            p.setTextSize(size);
            p.setTextAlign(Paint.Align.CENTER);
            float shift = h * k / (float) views.length;
            p.setShader(new LinearGradient(0, h - shift, 0, -shift, new int[]{0xFF4DB6AC, 0xFFA8E6DE, 0xFF4DB6AC},
                    null, Shader.TileMode.REPEAT));
            p.setAlpha(153);
            p.setShadowLayer(4f, 0, 0, 0x664DB6AC);
            Paint.FontMetrics m = p.getFontMetrics();
            new Canvas(b).drawText(text, w / 2f, h / 2f - (m.ascent + m.descent) / 2f, p);
            rv.setImageViewBitmap(views[k], b);
        }
    }

    private void push() {
        AppWidgetManager am = AppWidgetManager.getInstance(this);
        int[] ids = am.getAppWidgetIds(new ComponentName(this, DailyWidget.class));
        if (ids == null || ids.length == 0) { stopSelf(); return; }
        RemoteViews rv = new RemoteViews(getPackageName(), R.layout.widget_daily);
        drawInto(this, rv, TIME, FONT_T, timeText(), 132, 108f);
        String d = dateText();
        if (!d.equals(lastDate)) {                                  // lần đầu hoặc sang ngày mới: vẽ ngày, hiện đồng hồ lửa
            drawInto(this, rv, DATE, FONT_D, d, 48, 34f);
            rv.setViewVisibility(R.id.clock_fx, android.view.View.VISIBLE);
            rv.setViewVisibility(R.id.clock_plain, android.view.View.GONE);
            lastDate = d;
        }
        am.partiallyUpdateAppWidget(ids, rv);
    }

    private boolean visible() {
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        KeyguardManager km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        return pm.isInteractive() && !km.isKeyguardLocked();
    }

    private void wake() {
        if (handler == null) return;
        handler.removeCallbacks(tick);
        handler.post(() -> lastDate = "");
        handler.post(tick);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        thread = new HandlerThread("flameclock");
        thread.start();
        handler = new Handler(thread.getLooper());
        screen = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) handler.removeCallbacks(tick); else wake();
            }
        };
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_USER_PRESENT);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screen, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(screen, f);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(NID, notice(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            else startForeground(NID, notice());
        } catch (Exception e) { stopSelf(); return START_NOT_STICKY; }
        if (intent != null && ACT_OFF.equals(intent.getAction())) setEnabled(this, false);
        if (!enabled(this)) { stopSelf(); return START_NOT_STICKY; }
        running = true;
        wake();
        return START_STICKY;
    }

    @SuppressWarnings("deprecation")
    private Notification notice() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Đồng hồ viền lửa trên widget", NotificationManager.IMPORTANCE_MIN);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        Intent off = new Intent(this, FlameClock.class).setAction(ACT_OFF);
        PendingIntent po = PendingIntent.getService(this, 5, off, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        return b.setSmallIcon(R.drawable.ic_stat_logo).setColor(0xFF004D40)
                .setContentTitle("Đồng hồ viền lửa đang chạy")
                .addAction(new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_stat_logo), "Tắt hiệu ứng", po).build())
                .setOngoing(true).build();
    }

    @Override
    public void onDestroy() {
        running = false;
        try { unregisterReceiver(screen); } catch (Exception ignored) { }
        handler.removeCallbacksAndMessages(null);
        thread.quitSafely();
        try { thread.join(500); } catch (InterruptedException ignored) { }
        DailyWidget.refreshAll(this);                               // trả về đồng hồ chữ thường
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
