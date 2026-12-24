package com.vergil.wayofthedragon;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Nhắc việc: trang app gửi xuống danh sách [{k, at, title, text, ...}] (mili giây).
 *  - Mục thường: một thông báo đúng giờ (nhắc trước 10 phút).
 *  - Mục "ongoing" (từ giờ bắt đầu): thông báo KHÔNG thể gạt tắt (bị gạt thì tự hiện lại), có nút "Hoàn thành".
 *    Nó chỉ mất khi bấm "Hoàn thành" (đánh dấu xong rồi đẩy lên GitHub) hoặc khi chạm hạn chót "until".
 *  - Mục "cancel": đến giờ thì gỡ thông báo của khoá được nêu (dùng để gỡ ở hạn chót).
 * Danh sách được lưu lại để đặt lại sau khi khởi động máy.
 */
final class Reminders {
    static final String CHANNEL = "reminders", CHANNEL_QUIET = "running2", CHANNEL_QUIET_OLD = "running", CHANNEL_PRE = "remind15", CHANNEL_DIGEST = "digest21";
    private static final long[] BUZZ = {0, 220, 110, 220};      // rung ngắn
    private static final int DIGEST_HOUR = 21;
    private static final String PREFS = "reminders", KEY_LIST = "list";

    private Reminders() { }

    /**
     * Đẩy thông báo của app lên đầu danh sách. Android xếp: thông báo "đang diễn ra" trước, rồi theo độ quan trọng của kênh,
     * rồi theo thời điểm (when) mới nhất trước. Đặt when lùi xa về tương lai (không hiện giờ) để luôn là "mới nhất",
     * nên không bị thông báo của app khác (đến sau) chen lên trên. Hệ thống không cho app ép tuyệt đối, đây là mức cao nhất có thể.
     */
    @SuppressWarnings("deprecation")
    private static Notification.Builder pin(Notification.Builder b) {
        return pin(b, System.currentTimeMillis(), false);
    }

    /** Trong các thông báo của app: "Ưu tiên" đứng trước, rồi hạn gần nhất trước (when càng lớn càng đứng trên). */
    @SuppressWarnings("deprecation")
    private static Notification.Builder pin(Notification.Builder b, long dl, boolean star) {
        long when = 4102444800000L - dl + (star ? 1000000000000L : 0);          // vẫn luôn nằm ở tương lai
        String key = (star ? "0" : "1") + String.format(java.util.Locale.US, "%013d", Math.max(0, dl));
        return b.setWhen(when).setShowWhen(false).setSortKey(key).setPriority(Notification.PRIORITY_MAX);
    }

    /** Mục đã lưu của một khoá nhắc (null nếu không có). */
    private static JSONObject entry(Context c, String key) {
        try {
            JSONArray a = new JSONArray(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LIST, "[]"));
            for (int n = 0; n < a.length(); n++) if (key.equals(a.getJSONObject(n).optString("k"))) return a.getJSONObject(n);
        } catch (Exception ignored) { }
        return null;
    }

    private static String mark(JSONObject o) {
        return o.optLong("dl") + "|" + o.optInt("star") + "|" + o.optString("title") + "|" + o.optString("text");
    }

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
        try {                                                         // mục cấu hình từ trang app: bật/tắt thông báo 21h
            JSONArray a = new JSONArray(json);
            for (int n = 0; n < a.length(); n++) {
                JSONObject o = a.getJSONObject(n);
                if ("cfg".equals(o.optString("k"))) sp.edit().putBoolean("digest", o.optBoolean("digest", true)).apply();
            }
        } catch (Exception ignored) { }
        scheduleDigest(c);
    }

    // ---- thông báo 21h hằng ngày: việc bắt đầu vào ngày mai (kèm rung) ----

    private static Intent digestIntent(Context c) {
        Intent i = new Intent(c, ReminderReceiver.class);
        i.setData(Uri.parse("wotd://digest"));
        i.putExtra("digest", true);
        return i;
    }

    /** Hẹn lần 21:00 kế tiếp (nếu đang bật nhắc việc); gỡ hẹn nếu tắt. */
    static void scheduleDigest(Context c) {
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (!sp.getBoolean("digest", true)) {
            PendingIntent p = PendingIntent.getBroadcast(c, 4, digestIntent(c), PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
            if (p != null) { am.cancel(p); p.cancel(); }
            return;
        }
        java.util.Calendar k = java.util.Calendar.getInstance();
        k.set(java.util.Calendar.HOUR_OF_DAY, DIGEST_HOUR); k.set(java.util.Calendar.MINUTE, 0);
        k.set(java.util.Calendar.SECOND, 0); k.set(java.util.Calendar.MILLISECOND, 0);
        if (k.getTimeInMillis() <= System.currentTimeMillis() + 1000) k.add(java.util.Calendar.DAY_OF_MONTH, 1);
        PendingIntent p = PendingIntent.getBroadcast(c, 4, digestIntent(c), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        try {
            if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, k.getTimeInMillis(), p);
            else am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, k.getTimeInMillis(), p);
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, k.getTimeInMillis(), p);
        }
    }

    /** 21:00 đến: gom các việc bắt đầu ngày mai thành một thông báo có rung (không có việc thì im lặng). */
    private static void fireDigest(Context c) {
        try {
            java.util.List<JSONObject> list = BgSync.tomorrowStarts(c);
            if (list.isEmpty()) return;
            StringBuilder sb = new StringBuilder();
            for (int n = 0; n < list.size() && n < 8; n++) {
                JSONObject t = list.get(n);
                if (n > 0) sb.append('\n');
                sb.append(BgSync.hmOf(t.optLong("start", 0))).append("  ").append(t.optString("title", ""));
            }
            if (list.size() > 8) sb.append("\n… và ").append(list.size() - 8).append(" việc nữa");
            alert(c, "digest".hashCode(), "Ngày mai có " + list.size() + " việc", sb.toString(), CHANNEL_DIGEST, "Việc ngày mai (21h)");
        } finally {
            scheduleDigest(c);                                         // hẹn tiếp 21:00 ngày kế
        }
    }

    /** Đặt báo thức cho các mục còn ở tương lai; việc đang diễn ra mà chưa có thông báo thì hiện ngay. */
    static void schedule(Context c, String json) {
        long now = System.currentTimeMillis();
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        try {
            JSONArray a = new JSONArray(json);
            for (int n = 0; n < a.length(); n++) {
                JSONObject o = a.getJSONObject(n);
                long at = o.optLong("at", 0), until = o.optLong("until", 0);
                String key = o.getString("k");
                boolean ongoing = o.optBoolean("ongoing", false);
                if (ongoing && at <= now && now < until) {                 // đang diễn ra
                    SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                    boolean changed = !mark(o).equals(sp.getString("mark_" + key, ""));      // đổi ưu tiên / hạn / tên: vẽ lại
                    if (changed) sp.edit().putString("mark_" + key, mark(o)).apply();
                    if (changed || !isShowing(nm, key.hashCode())) {
                        show(c, key.hashCode(), o.optString("title", ""), o.optString("text", ""), true, o.optString("tid", ""), until, true);
                    }
                    continue;
                }
                if (at <= now) continue;
                arm(c, key, at, o);
            }
        } catch (Exception ignored) { }
    }

    private static boolean isShowing(NotificationManager nm, int id) {
        try {
            for (android.service.notification.StatusBarNotification sn : nm.getActiveNotifications()) if (sn.getId() == id) return true;
        } catch (Exception ignored) { }
        return false;
    }

    /** Đặt một báo thức hệ thống. */
    static void arm(Context c, String key, long at, JSONObject o) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        Intent i = intentFor(c, key);
        i.putExtra("k", key);
        i.putExtra("title", o.optString("title", ""));
        i.putExtra("text", o.optString("text", ""));
        i.putExtra("nid", key.hashCode());
        i.putExtra("ongoing", o.optBoolean("ongoing", false));
        i.putExtra("tid", o.optString("tid", ""));
        i.putExtra("until", o.optLong("until", 0));
        i.putExtra("cancel", o.optString("cancel", ""));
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

    /** Một báo thức vừa nổ. */
    static void fired(Context c, Intent in) {
        String cancel = in.getStringExtra("cancel");
        if (cancel != null && !cancel.isEmpty()) {                          // hạn chót: gỡ thông báo đang giữ
            ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).cancel(cancel.hashCode());
            return;
        }
        if (in.getBooleanExtra("digest", false)) { fireDigest(c); return; }
        boolean ongoing = in.getBooleanExtra("ongoing", false);
        long until = in.getLongExtra("until", 0);
        if (ongoing && until > 0 && System.currentTimeMillis() >= until) return;
        if (!ongoing) { alert(c, in.getIntExtra("nid", 0), in.getStringExtra("title"), in.getStringExtra("text"), CHANNEL_PRE, "Sắp đến giờ (15 phút)"); return; }
        show(c, in.getIntExtra("nid", 0), in.getStringExtra("title"), in.getStringExtra("text"),
                ongoing, in.getStringExtra("tid"), until, false);
    }

    /** Hiện một thông báo ngay (thông báo thử / nhắc thường). */
    static void show(Context c, int nid, String title, String text) {
        show(c, nid, title, text, false, "", 0, false);
    }

    /** Thông báo thường có chuông + rung ngắn (nhắc trước 15 phút, thông báo 21h). */
    static void alert(Context c, int nid, String title, String text, String channel, String channelName) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(channel, channelName, NotificationManager.IMPORTANCE_HIGH);
            ch.enableVibration(true); ch.setVibrationPattern(BUZZ);
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(c, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent tap = PendingIntent.getActivity(c, 1, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(c, channel)
                : new Notification.Builder(c).setPriority(Notification.PRIORITY_HIGH).setDefaults(Notification.DEFAULT_SOUND).setVibrate(BUZZ);
        String body = text == null ? "" : text;
        b.setSmallIcon(R.drawable.ic_stat_logo).setColor(0xFF004D40)
                .setContentTitle(title == null || title.isEmpty() ? "Way of the Dragon" : title)
                .setContentText(body.contains("\n") ? body.substring(0, body.indexOf('\n')) : body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setCategory(Notification.CATEGORY_REMINDER).setContentIntent(tap).setAutoCancel(true);
        pin(b);
        nm.notify(nid, b.build());
    }

    /** Hiện thông báo. ongoing: không gạt được + nút Hoàn thành; quiet: hiện lại âm thầm (không rung/chuông). */
    static void show(Context c, int nid, String title, String text, boolean ongoing, String tid, long until, boolean quiet) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        String ch = quiet ? CHANNEL_QUIET : CHANNEL;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel a = new NotificationChannel(CHANNEL, "Nhắc việc", NotificationManager.IMPORTANCE_HIGH);
            a.setDescription("Nhắc trước giờ và từ giờ bắt đầu cho tới khi bấm Hoàn thành hoặc hết hạn");
            nm.createNotificationChannel(a);
            // Kênh âm thầm cũ ở mức THẤP nên bị xếp dưới thông báo app khác: thay bằng kênh mức MẶC ĐỊNH (vẫn không chuông/rung, không bật lên màn hình)
            NotificationChannel q = new NotificationChannel(CHANNEL_QUIET, "Việc đang diễn ra", NotificationManager.IMPORTANCE_DEFAULT);
            q.setDescription("Thông báo giữ cố định cho tới khi việc hoàn thành (không chuông, không rung)");
            q.setSound(null, null); q.enableVibration(false); q.setShowBadge(false);
            nm.createNotificationChannel(q);
            dropOldQuiet(nm);
        }
        Intent open = new Intent(c, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent tap = PendingIntent.getActivity(c, 1, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(c, ch)
                : new Notification.Builder(c).setPriority(Notification.PRIORITY_MAX)
                        .setDefaults(quiet ? 0 : Notification.DEFAULT_ALL);
        String t = title == null || title.isEmpty() ? "Way of the Dragon" : title;
        String body = text == null ? "" : text;
        b.setSmallIcon(R.drawable.ic_stat_logo)
                .setColor(0xFF004D40)
                .setContentTitle(t)
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setContentIntent(tap);
        if (ongoing && tid != null && !tid.isEmpty()) {
            Intent done = new Intent(c, DoneReceiver.class).setData(Uri.parse("wotd://done/" + Uri.encode(tid))).putExtra("tid", tid);
            PendingIntent donePi = PendingIntent.getBroadcast(c, 2, done, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Intent del = new Intent(c, DeleteReceiver.class).setData(Uri.parse("wotd://del/" + Uri.encode(tid)))
                    .putExtra("tid", tid).putExtra("nid", nid).putExtra("title", t).putExtra("text", body).putExtra("until", until);
            PendingIntent delPi = PendingIntent.getBroadcast(c, 3, del, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Action.Builder ab = Build.VERSION.SDK_INT >= 23
                    ? new Notification.Action.Builder(Icon.createWithResource(c, R.drawable.ic_stat_logo), "✔ Hoàn thành", donePi)
                    : null;
            if (ab != null) b.addAction(ab.build());
            b.setOngoing(true).setAutoCancel(false).setDeleteIntent(delPi).setOnlyAlertOnce(quiet);
        } else {
            b.setAutoCancel(true);
        }
        JSONObject e = tid == null || tid.isEmpty() ? null : entry(c, tid + ":s");
        if (e != null && e.optLong("dl") > 0) pin(b, e.optLong("dl"), e.optInt("star") == 1);
        else pin(b);
        nm.notify(nid, b.build());
    }

    /** Xoá kênh âm thầm cũ (mức thấp) khi không còn thông báo nào đang nằm trên đó. */
    private static void dropOldQuiet(NotificationManager nm) {
        if (Build.VERSION.SDK_INT < 26 || nm.getNotificationChannel(CHANNEL_QUIET_OLD) == null) return;
        try {
            for (android.service.notification.StatusBarNotification n : nm.getActiveNotifications())
                if (CHANNEL_QUIET_OLD.equals(n.getNotification().getChannelId())) return;
            nm.deleteNotificationChannel(CHANNEL_QUIET_OLD);
        } catch (Throwable ignored) { }
    }
}
