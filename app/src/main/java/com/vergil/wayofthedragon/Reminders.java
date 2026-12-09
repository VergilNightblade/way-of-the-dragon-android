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
 * Nhắc việc: trang app gửi xuống danh sách [{k, at, title, text, every?, until?}] (mili giây).
 * Mỗi mục là một báo thức hệ thống; danh sách được lưu lại để đặt lại sau khi khởi động máy.
 * Mục có "every" + "until" là nhắc lặp: cứ mỗi "every" ms lại báo một lần cho tới "until" (hạn chót).
 * Việc được bấm hoàn thành thì app gửi danh sách mới (không còn mục đó) và chuỗi lặp bị huỷ.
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
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        java.util.HashSet<String> keep = new java.util.HashSet<>();
        try {
            JSONArray nw = new JSONArray(json);
            for (int n = 0; n < nw.length(); n++) keep.add(nw.getJSONObject(n).getString("k"));
        } catch (Exception ignored) { }
        try {
            JSONArray old = new JSONArray(sp.getString(KEY_LIST, "[]"));
            for (int n = 0; n < old.length(); n++) {
                String k = old.getJSONObject(n).getString("k");
                PendingIntent p = PendingIntent.getBroadcast(c, 0, intentFor(c, k),
                        PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
                if (p != null) { am.cancel(p); p.cancel(); }
                if (!keep.contains(k)) nm.cancel(k.hashCode());            // việc đã xong/xoá/quá hạn: gỡ thông báo đang hiện
            }
        } catch (Exception ignored) { }
        sp.edit().putString(KEY_LIST, json).apply();
        schedule(c, json);
    }

    /** Đặt báo thức cho các mục còn ở tương lai (mục lặp: lần kế tiếp còn trước hạn chót). */
    static void schedule(Context c, String json) {
        long now = System.currentTimeMillis();
        try {
            JSONArray a = new JSONArray(json);
            for (int n = 0; n < a.length(); n++) {
                JSONObject o = a.getJSONObject(n);
                long at = o.optLong("at", 0), every = o.optLong("every", 0), until = o.optLong("until", 0);
                if (every > 0 && until > 0 && at <= now) {                 // chuỗi lặp đã bắt đầu: tìm lần kế tiếp
                    at = at + ((now - at) / every + 1) * every;
                }
                if (at <= now || (until > 0 && at >= until)) continue;
                arm(c, o.getString("k"), at, o.optString("title", ""), o.optString("text", ""), every, until);
            }
        } catch (Exception ignored) { }
    }

    /** Đặt một báo thức hệ thống. */
    static void arm(Context c, String key, long at, String title, String text, long every, long until) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        Intent i = intentFor(c, key);
        i.putExtra("k", key);
        i.putExtra("title", title);
        i.putExtra("text", text);
        i.putExtra("nid", key.hashCode());
        i.putExtra("at", at);
        i.putExtra("every", every);
        i.putExtra("until", until);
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

    /** Một lần báo của chuỗi lặp vừa nổ: hiện thông báo rồi đặt lần kế tiếp nếu còn trước hạn chót. */
    static void fired(Context c, Intent in) {
        long every = in.getLongExtra("every", 0), until = in.getLongExtra("until", 0), at = in.getLongExtra("at", 0);
        long now = System.currentTimeMillis();
        String text = in.getStringExtra("text");
        if (every > 0 && until > 0) {
            if (now >= until) return;                                        // đã chạm hạn chót: dừng
            long left = (until - now + 59999) / 60000;
            text = (text == null ? "" : text) + " · còn " + (left >= 60 ? (left / 60) + " giờ " + (left % 60 > 0 ? (left % 60) + " phút" : "") : left + " phút");
            long next = Math.max(at, now) + every;
            if (next < until) arm(c, in.getStringExtra("k"), next, in.getStringExtra("title"), in.getStringExtra("text"), every, until);
        }
        show(c, in.getIntExtra("nid", 0), in.getStringExtra("title"), text == null ? "" : text.trim());
    }

    /** Hiện một thông báo ngay. */
    static void show(Context c, int nid, String title, String text) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Nhắc việc", NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("Nhắc trước giờ, rồi nhắc liên tục từ giờ bắt đầu cho tới khi xong việc hoặc hết hạn");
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
                .setOnlyAlertOnce(false)
                .setContentIntent(tap);
        nm.notify(nid, b.build());
    }
}
