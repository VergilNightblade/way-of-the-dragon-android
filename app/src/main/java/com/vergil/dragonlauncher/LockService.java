package com.vergil.dragonlauncher;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;

/**
 * Dịch vụ nền nhỏ giữ cho màn hình khoá / AOD Dragon luôn bật đúng lúc tắt màn hình,
 * kể cả khi launcher đang ở nền hay đã bị hệ thống thu hồi bộ nhớ.
 * Không làm gì khác ngoài nghe sự kiện tắt màn hình.
 */
public class LockService extends Service {

    private static final String CH = "dragon_lock", CH_FS = "dragon_aod_fs";
    static final int FS_ID = 2;
    static volatile boolean running;
    /** Thời điểm màn hình khoá Dragon được mở gần nhất (để biết lần mở thẳng có bị chặn không). */
    static volatile long lastShown;
    private BroadcastReceiver rx;

    /** Bật dịch vụ nếu màn hình khoá Dragon đang bật và Dragon là launcher mặc định; ngược lại tắt. */
    static void sync(Context c) {
        boolean want = Prefs.bool(c, Prefs.LOCK, true) && HomeRole.isDefault(c);
        Intent i = new Intent(c, LockService.class);
        try {
            if (want) {
                if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
                else c.startService(i);
            } else {
                c.stopService(i);
            }
        } catch (Exception ignored) {
        }
    }

    /** Có được phép bật màn hình khoá từ nền không (quyền "Hiện trên ứng dụng khác"). */
    static boolean canShow(Context c) {
        return Settings.canDrawOverlays(c);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        running = true;
        Diag.log(this, "Dịch vụ nền đã chạy");
        startFg();
        rx = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) onScreenOff(c);
            }
        };
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        f.setPriority(IntentFilter.SYSTEM_HIGH_PRIORITY - 1);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(rx, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(rx, f);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startFg();
        if (!Prefs.bool(this, Prefs.LOCK, true)) stopSelf();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        Diag.log(this, "Dịch vụ nền dừng");
        if (rx != null) {
            try {
                unregisterReceiver(rx);
            } catch (Exception ignored) {
            }
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    private void startFg() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 26 && nm != null && nm.getNotificationChannel(CH) == null) {
            NotificationChannel ch = new NotificationChannel(CH, "Màn hình khoá Dragon", NotificationManager.IMPORTANCE_MIN);
            ch.setDescription("Giữ AOD và màn hình khoá Dragon hoạt động. Có thể ẩn thông báo này.");
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(this, SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CH)
                : new Notification.Builder(this);
        b.setSmallIcon(android.R.drawable.ic_lock_idle_lock)
                .setContentTitle("Dragon đang giữ màn hình khoá")
                .setContentText("Chạm để mở cài đặt. Giữ thông báo để ẩn.")
                .setContentIntent(pi)
                .setOngoing(true)
                .setShowWhen(false);
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(1, b.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(1, b.build());
            }
        } catch (Exception ignored) {
        }
    }

    /**
     * Màn hình vừa tắt (nút nguồn hoặc hết giờ chờ):
     * - bật AOD Dragon (màn hình tối, vẫn hiện giờ) thay cho AOD của Samsung;
     * - đang ở AOD mà bấm nút nguồn → bật màn hình khoá Dragon;
     * - AOD đã tự tắt (hết giờ / trong túi) → để màn hình tắt hẳn, dựng sẵn màn hình khoá.
     */
    static void onScreenOff(Context c) {
        if (!Prefs.bool(c, Prefs.LOCK, true)) return;
        if (!HomeRole.isDefault(c)) {
            Diag.log(c, "Tắt màn hình: bỏ qua vì Dragon chưa là launcher mặc định");
            return;
        }
        AudioManager am = c.getSystemService(AudioManager.class);
        if (am != null) {
            int m = am.getMode();
            // đang gọi điện hoặc đổ chuông: không che màn hình cuộc gọi
            if (m == AudioManager.MODE_IN_CALL || m == AudioManager.MODE_IN_COMMUNICATION
                    || m == AudioManager.MODE_RINGTONE) {
                Diag.log(c, "Tắt màn hình: bỏ qua vì đang gọi điện");
                return;
            }
        }
        // từ lúc này máy được coi là đang khoá cho tới khi mở bằng màn hình khoá Dragon
        Prefs.put(c, Prefs.LOCKED, true);
        boolean aodOn = Prefs.bool(c, Prefs.AOD, true);
        if (LockActivity.sleepIntended) {
            LockActivity.sleepIntended = false;
            show(c, false, false);
        } else if (LockActivity.modeAod) {
            show(c, false, true);
        } else {
            show(c, aodOn, aodOn);
        }
    }

    static void show(Context c, boolean aod, boolean wake) {
        Intent i = intent(c, aod, wake);
        long t = android.os.SystemClock.elapsedRealtime();
        Diag.log(c, "Tắt màn hình → mở " + (aod ? "AOD" : "khoá") + (wake ? " (bật màn hình)" : "")
                + (canShow(c) ? "" : " · CHƯA có quyền hiện trên app khác"));
        try {
            c.startActivity(i);
        } catch (Exception e) {
            Diag.log(c, "Mở thẳng lỗi: " + e.getClass().getSimpleName());
        }
        if (!wake) return;
        // Android có thể chặn lặng lẽ: sau 700 ms vẫn chưa thấy màn hình khoá thì dùng thông báo
        // toàn màn hình (cách ứng dụng báo thức / cuộc gọi hiện lên trên màn hình khoá).
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
            if (lastShown >= t) return;
            Diag.log(c, "Mở thẳng bị chặn → dùng thông báo toàn màn hình");
            postFullScreen(c, aod, wake);
        }, 700);
    }

    static Intent intent(Context c, boolean aod, boolean wake) {
        Intent i = new Intent(c, LockActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        i.putExtra(LockActivity.EXTRA_AOD, aod);
        i.putExtra(LockActivity.EXTRA_WAKE, wake);
        return i;
    }

    private static void postFullScreen(Context c, boolean aod, boolean wake) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) return;
        if (!Diag.notifAllowed(c)) Diag.log(c, "  · Thông báo của Dragon đang bị tắt");
        if (!Diag.fullScreenAllowed(c)) Diag.log(c, "  · CHƯA có quyền thông báo toàn màn hình");
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CH_FS) == null) {
            NotificationChannel ch = new NotificationChannel(CH_FS, "Bật AOD Dragon", NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("Dùng để bật AOD / màn hình khoá Dragon khi tắt màn hình. Không kêu, không rung.");
            ch.setSound(null, null);
            ch.enableVibration(false);
            ch.setShowBadge(false);
            ch.setLockscreenVisibility(Notification.VISIBILITY_SECRET);
            nm.createNotificationChannel(ch);
        }
        PendingIntent pi = PendingIntent.getActivity(c, 1, intent(c, aod, wake),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, CH_FS)
                : new Notification.Builder(c);
        b.setSmallIcon(android.R.drawable.ic_lock_idle_lock)
                .setContentTitle("AOD Dragon")
                .setCategory(Notification.CATEGORY_ALARM)
                .setPriority(Notification.PRIORITY_MAX)
                .setVisibility(Notification.VISIBILITY_SECRET)
                .setFullScreenIntent(pi, true)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setTimeoutAfter(10_000);
        try {
            nm.notify(FS_ID, b.build());
        } catch (Exception e) {
            Diag.log(c, "Thông báo toàn màn hình lỗi: " + e.getClass().getSimpleName());
        }
    }
}
