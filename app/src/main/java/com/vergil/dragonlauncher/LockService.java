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

    private static final String CH = "dragon_lock";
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
        if (!Prefs.bool(c, Prefs.LOCK, true) || !HomeRole.isDefault(c)) return;
        AudioManager am = c.getSystemService(AudioManager.class);
        if (am != null) {
            int m = am.getMode();
            // đang gọi điện hoặc đổ chuông: không che màn hình cuộc gọi
            if (m == AudioManager.MODE_IN_CALL || m == AudioManager.MODE_IN_COMMUNICATION
                    || m == AudioManager.MODE_RINGTONE) return;
        }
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
        try {
            Intent i = new Intent(c, LockActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            i.putExtra(LockActivity.EXTRA_AOD, aod);
            i.putExtra(LockActivity.EXTRA_WAKE, wake);
            c.startActivity(i);
        } catch (Exception ignored) {
        }
    }
}
