package com.vergil.wayofthedragon;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Nhắc việc: trang app gửi xuống danh sách [{k, at, title, text}] (at = mili giây).
 * Mỗi mục là một báo thức hệ thống; danh sách được lưu lại để đặt lại sau khi khởi động máy.
 */
final class Reminders {
    static final String CHANNEL = "reminders";
    private static final String PREFS = "reminders", KEY_LIST = "list";

    private Reminders() { }

    private static Intent intentFor(Context c, String key) {
        Intent i = new Intent(c, ReminderReceiver.class);
        i.setData(Uri.parse("wotd://reminder/" + Uri.encode(key)));
        return i;
    }

    /** Huỷ các nhắc cũ, lưu danh sách mới và đặt lại. */
    static synchronized void apply(Context c, String json) {
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        try {
            JSONArray old = new JSONArray(sp.getString(KEY_LIST, "[]"));
            for (int n = 0; n < old.length(); n++) {
                PendingIntent p = PendingIntent.getBroadcast(c, 0, intentFor(c, old.getJSONObject(n).getString("k")),
                        PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
                if (p != null) { am.cancel(p); p.cancel(); }
            }
        } catch (Exception ignored) { }
        sp.edit().putString(KEY_LIST, json).apply();
        schedule(c, json);
    }

    /** Đặt báo thức cho các mục còn ở tương lai. */
    static void schedule(Context c, String json) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        long now = System.currentTimeMillis();
        try {
            JSONArray a = new JSONArray(json);
            for (int n = 0; n < a.length(); n++) {
                JSONObject o = a.getJSONObject(n);
                long at = o.optLong("at", 0);
                if (at <= now) continue;
                String key = o.getString("k");
                Intent i = intentFor(c, key);
                i.putExtra("title", o.optString("title", ""));
                i.putExtra("text", o.optString("text", ""));
                i.putExtra("nid", key.hashCode());
                PendingIntent p = PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                try {
                    if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
                        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
                    } else {
                        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
                    }
                } catch (SecurityException e) {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
                }
            }
        } catch (Exception ignored) { }
    }

    /** Hiện một thông báo ngay. */
    static void show(Context c, int nid, String title, String text) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Nhắc việc", NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("Nhắc trước giờ và đúng giờ bắt đầu công việc");
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(c, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent tap = PendingIntent.getActivity(c, 1, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(c, CHANNEL)
                : new Notification.Builder(c).setPriority(Notification.PRIORITY_HIGH).setDefaults(Notification.DEFAULT_ALL);
        b.setSmallIcon(R.drawable.ic_stat_logo)
                .setColor(0xFF004D40)
                .setContentTitle(title == null || title.isEmpty() ? "Way of the Dragon" : title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setContentIntent(tap);
        nm.notify(nid, b.build());
    }
}
