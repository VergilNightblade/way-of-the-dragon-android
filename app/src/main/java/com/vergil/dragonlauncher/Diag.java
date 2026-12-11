package com.vergil.dragonlauncher;

import android.app.NotificationManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.Settings;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Nhật ký ngắn để biết vì sao màn hình khoá / AOD Dragon không hiện. */
final class Diag {
    private Diag() {}

    private static final String KEY = "diag_log";

    static synchronized void log(Context c, String msg) {
        List<String> l = Prefs.list(c, KEY);
        l.add(new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date()) + "  " + msg);
        while (l.size() > 18) l.remove(0);
        Prefs.setList(c, KEY, l);
    }

    static List<String> lines(Context c) {
        return new ArrayList<>(Prefs.list(c, KEY));
    }

    static boolean notifAllowed(Context c) {
        if (Build.VERSION.SDK_INT >= 33
                && c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            return false;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        return nm == null || nm.areNotificationsEnabled();
    }

    static boolean fullScreenAllowed(Context c) {
        if (Build.VERSION.SDK_INT < 34) return true;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        return nm != null && nm.canUseFullScreenIntent();
    }

    /** AOD của Samsung đang bật? (null nếu không đọc được) */
    static Boolean samsungAod(Context c) {
        try {
            return Settings.System.getInt(c.getContentResolver(), "aod_mode") != 0;
        } catch (Throwable e) {
            return null;
        }
    }
}
