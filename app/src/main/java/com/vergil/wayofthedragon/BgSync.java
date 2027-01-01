package com.vergil.wayofthedragon;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Đồng bộ ngầm: cứ ~30 phút (kể cả khi app đóng) tải dữ liệu từ repo GitHub, gộp với dữ liệu trên máy
 * (bản nào updatedAt mới hơn thì thắng, giống trang app), rồi đặt lại báo thức nhắc việc.
 * Nhờ vậy việc thêm/sửa/hoàn thành ở máy khác vẫn kịp nhắc trên điện thoại mà không cần mở app.
 */
final class BgSync {
    private static final String PREFS = "bgsync";
    private static final long EVERY = 30 * 60_000L, HORIZON = 45L * 864_00000L, REM_LEAD = 15 * 60_000L, GRACE = 7L * 864_00000L;   // nhắc trước 15 phút; việc quá hạn chưa xong vẫn giữ thông báo tối đa 7 ngày

    private BgSync() { }

    /** Trang app gửi cấu hình kết nối (rỗng = tắt). Token chỉ nằm trong bộ nhớ riêng của app. */
    static void configure(Context c, String repo, String path, String token) {
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        sp.edit().putString("repo", repo == null ? "" : repo).putString("path", path == null ? "" : path)
                .putString("token", token == null ? "" : token).apply();
        if (repo == null || repo.isEmpty() || token == null || token.isEmpty()) cancel(c); else arm(c, false);
    }

    private static boolean enabled(Context c) {
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return !sp.getString("repo", "").isEmpty() && !sp.getString("token", "").isEmpty();
    }

    private static PendingIntent pi(Context c, int flags) {
        Intent i = new Intent(c, SyncReceiver.class).setData(Uri.parse("wotd://bgsync"));
        return PendingIntent.getBroadcast(c, 0, i, flags | PendingIntent.FLAG_IMMUTABLE);
    }

    static void cancel(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent p = pi(c, PendingIntent.FLAG_NO_CREATE);
        if (p != null) { am.cancel(p); p.cancel(); }
    }

    /** Hẹn lần đồng bộ kế tiếp. force=true: đặt lại dù đã có hẹn. */
    static void arm(Context c, boolean force) {
        if (!enabled(c)) return;
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (!force && pi(c, PendingIntent.FLAG_NO_CREATE) != null) return;
        PendingIntent p = pi(c, PendingIntent.FLAG_UPDATE_CURRENT);
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + EVERY, p);
    }

    /** Chạy một lần đồng bộ (gọi trong luồng nền). */
    static void run(Context c) {
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String repo = sp.getString("repo", ""), path = sp.getString("path", ""), token = sp.getString("token", "");
        if (repo.isEmpty() || token.isEmpty()) return;
        synchronized (LOCK) { flushPending(c); }
        try { Updater.check(c); Updater.checkApk(c); } catch (Exception ignored) { }   // tải sẵn giao diện mới, báo nếu có APK mới
        try {
            HttpURLConnection h = (HttpURLConnection) new URL("https://api.github.com/repos/" + repo + "/contents/"
                    + (path.isEmpty() ? "data.json" : path)).openConnection();
            h.setConnectTimeout(8000); h.setReadTimeout(8000);
            h.setRequestProperty("Accept", "application/vnd.github.raw+json");
            h.setRequestProperty("Authorization", "Bearer " + token);
            h.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
            if (h.getResponseCode() != 200) return;
            String txt = readAll(h.getInputStream());
            JSONArray remote;
            String t = txt.trim();
            remote = t.startsWith("[") ? new JSONArray(t) : new JSONObject(t).optJSONArray("tasks");
            if (remote == null) return;

            Map<String, JSONObject> byId = new HashMap<>();
            File local = new File(c.getFilesDir(), "tasks.json");
            if (local.exists()) {
                JSONArray la = new JSONArray(readAll(new FileInputStream(local)));
                for (int n = 0; n < la.length(); n++) { JSONObject o = la.optJSONObject(n); if (o != null) byId.put(o.optString("id"), o); }
            }
            for (int n = 0; n < remote.length(); n++) {
                JSONObject o = remote.optJSONObject(n);
                if (o == null) continue;
                JSONObject cur = byId.get(o.optString("id"));
                if (cur == null || o.optLong("updatedAt", 0) > cur.optLong("updatedAt", 0)) byId.put(o.optString("id"), o);
            }
            Reminders.apply(c, build(new ArrayList<>(byId.values())).toString());
        } catch (Exception ignored) {
        } finally {
            arm(c, true);
        }
    }

    /**
     * Công việc gửi cho app Mộc: 30 ngày trước đến 7 ngày tới, thêm việc hằng ngày. Chỉ đọc.
     * Không gửi ghi chú, mua sắm hay chi tiêu. Có mạng thì gộp bản mới trên GitHub trước (không ghi gì xuống máy).
     */
    static JSONObject forMoc(Context c) throws Exception {
        Map<String, JSONObject> byId = new HashMap<>();
        for (JSONObject o : readLocal(c)) byId.put(o.optString("id"), o);
        long updatedAt = localFile(c).lastModified();
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String repo = sp.getString("repo", ""), path = sp.getString("path", ""), token = sp.getString("token", "");
        if (!repo.isEmpty() && !token.isEmpty()) {
            try {
                HttpURLConnection h = (HttpURLConnection) new URL("https://api.github.com/repos/" + repo + "/contents/"
                        + (path.isEmpty() ? "data.json" : path)).openConnection();
                h.setConnectTimeout(5000); h.setReadTimeout(6000);
                h.setRequestProperty("Accept", "application/vnd.github.raw+json");
                h.setRequestProperty("Authorization", "Bearer " + token);
                h.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
                if (h.getResponseCode() == 200) {
                    String t = readAll(h.getInputStream()).trim();
                    JSONArray remote = t.startsWith("[") ? new JSONArray(t) : new JSONObject(t).optJSONArray("tasks");
                    for (int n = 0; remote != null && n < remote.length(); n++) {
                        JSONObject o = remote.optJSONObject(n);
                        if (o == null) continue;
                        JSONObject cur = byId.get(o.optString("id"));
                        if (cur == null || o.optLong("updatedAt", 0) > cur.optLong("updatedAt", 0)) byId.put(o.optString("id"), o);
                    }
                    if (remote != null) updatedAt = System.currentTimeMillis();
                }
            } catch (Exception ignored) { }
        }
        java.text.SimpleDateFormat day = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US);
        Calendar k = Calendar.getInstance();
        String today = day.format(k.getTime());
        k.add(Calendar.DAY_OF_MONTH, -30);
        String from = day.format(k.getTime());
        k.add(Calendar.DAY_OF_MONTH, 37);
        String to = day.format(k.getTime());

        List<JSONObject> picked = new ArrayList<>();
        for (JSONObject o : byId.values()) {
            if (o.optBoolean("deleted") || o.optInt("spend") == 1) continue;
            if (o.optInt("daily") == 1) {
                picked.add(new JSONObject().put("daily", true).put("title", o.optString("title"))
                        .put("done", today.equals(o.optString("doneOn"))));
                continue;
            }
            if (o.optInt("shop") == 1) continue;
            String date = o.optString("date");
            if (date.compareTo(from) < 0 || date.compareTo(to) > 0) continue;
            picked.add(new JSONObject().put("date", date).put("start", o.optLong("start")).put("end", o.optLong("end"))
                    .put("title", o.optString("title")).put("status", o.optString("status", "todo"))
                    .put("cat", o.optString("cat")).put("star", o.optInt("star") == 1));
        }
        Collections.sort(picked, (a, z) -> {
            int d = a.optString("date").compareTo(z.optString("date"));
            return d != 0 ? d : Long.compare(a.optLong("start"), z.optLong("start"));
        });
        return new JSONObject().put("updatedAt", updatedAt).put("tasks", new JSONArray(picked));
    }

    // ---- bản chuyển sang Java của buildReminders() trong trang app ----

    private static long at(String date, long minutes) {
        try {
            Calendar cal = Calendar.getInstance();
            cal.clear();
            cal.set(Integer.parseInt(date.substring(0, 4)), Integer.parseInt(date.substring(5, 7)) - 1,
                    Integer.parseInt(date.substring(8, 10)), 0, (int) minutes);
            return cal.getTimeInMillis();
        } catch (Exception e) { return 0; }
    }

    private static String hm(long m) { return String.format(java.util.Locale.US, "%02d:%02d", m / 60, m % 60); }

    private static String addDay(String date, int d) {
        Calendar cal = Calendar.getInstance();
        cal.clear();
        cal.set(Integer.parseInt(date.substring(0, 4)), Integer.parseInt(date.substring(5, 7)) - 1, Integer.parseInt(date.substring(8, 10)));
        cal.add(Calendar.DAY_OF_MONTH, d);
        return String.format(java.util.Locale.US, "%04d-%02d-%02d", cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH));
    }

    private static final String[][] CATS = {{"work", "Việc Công ty"}, {"study", "Việc Học"}, {"personal", "Việc Cá nhân"}};

    private static String catLabel(String cat) {
        for (String[] c : CATS) if (c[0].equals(cat)) return c[1];
        return "";
    }

    private static boolean live(JSONObject t) {
        if (t.optBoolean("deleted", false)) return false;
        Object shop = t.opt("shop");
        if (shop instanceof Boolean) return !((Boolean) shop);
        if (shop instanceof Number) return ((Number) shop).intValue() == 0;
        return shop == null || shop == JSONObject.NULL;
    }

    /** Chuỗi các đoạn của một việc nhiều ngày (cùng grp, hoặc nối 24:00 → 00:00 cùng tên + hạng mục). */
    private static List<JSONObject> chain(JSONObject t, List<JSONObject> all) {
        List<JSONObject> out = new ArrayList<>();
        String grp = t.optString("grp", "");
        if (!grp.isEmpty()) {
            for (JSONObject x : all) if (live(x) && grp.equals(x.optString("grp", ""))) out.add(x);
            Collections.sort(out, (a, b) -> {
                int d = a.optString("date").compareTo(b.optString("date"));
                return d != 0 ? d : Long.compare(a.optLong("start"), b.optLong("start"));
            });
            return out;
        }
        out.add(t);
        JSONObject c = t;
        while (c.optLong("start") == 0) {
            JSONObject p = same(c, addDay(c.optString("date"), -1), all);
            if (p == null || p.optLong("end") < 1440 || out.contains(p)) break;
            out.add(0, p); c = p;
        }
        c = t;
        while (c.optLong("end") >= 1440) {
            JSONObject n = same(c, addDay(c.optString("date"), 1), all);
            if (n == null || n.optLong("start") != 0 || out.contains(n)) break;
            out.add(n); c = n;
        }
        return out;
    }

    private static JSONObject same(JSONObject x, String date, List<JSONObject> all) {
        for (JSONObject y : all) {
            if (y != x && live(y) && y.optString("grp", "").isEmpty() && date.equals(y.optString("date"))
                    && x.optString("title").equals(y.optString("title")) && x.optString("cat").equals(y.optString("cat"))) return y;
        }
        return null;
    }

    static JSONArray build(List<JSONObject> all) throws Exception {
        long now = System.currentTimeMillis(), horizon = now + HORIZON;
        List<JSONObject> out = new ArrayList<>();
        for (JSONObject t : all) {
            if (!live(t)) continue;
            String st = t.optString("status", "todo");
            if (!st.equals("todo") && !st.equals("doing")) continue;
            String date = t.optString("date", "");
            if (date.length() < 10) continue;
            long start = t.optLong("start"), end = t.optLong("end");
            long s = at(date, start);
            if (s == 0 || s > horizon) continue;
            List<JSONObject> ch = chain(t, all);
            if (start == 0 && !ch.isEmpty() && ch.get(0) != t) continue;   // đoạn nối tiếp: không nhắc lại
            JSONObject last = ch.isEmpty() ? t : ch.get(ch.size() - 1);
            long dl = at(last.optString("date"), last.optLong("end"));
            if (dl + GRACE <= now) continue;                       // quá hạn hơn 7 ngày mà chưa xong: thôi giữ thông báo
            String title = t.optString("title", ""), lbl = catLabel(t.optString("cat"));
            long lead = s - REM_LEAD;
            String id = t.optString("id");
            if (lead > now) out.add(rem(id + ":p", lead, title, "Bắt đầu lúc " + hm(start) + " · " + lbl, null, 0));
            // từ giờ bắt đầu: thông báo giữ cố định (có nút Hoàn thành), chỉ mất khi bấm Hoàn thành (hoặc việc bị xoá)
            JSONObject run = rem(id + ":s", s, title, "Đang diễn ra: " + hm(start) + "–" + (end >= 1440 ? "24:00" : hm(end)) + " · " + lbl, id, dl + GRACE);
            run.put("dl", dl);
            if (truthy(t.opt("star"))) run.put("star", 1);
            out.add(run);
        }
        Collections.sort(out, (a, b) -> Long.compare(a.optLong("at"), b.optLong("at")));
        JSONArray arr = new JSONArray();
        for (int n = 0; n < out.size() && n < 300; n++) arr.put(out.get(n));
        return arr;
    }

    /** Các việc BẮT ĐẦU vào ngày mai (không tính việc nhiều ngày đã bắt đầu từ trước), theo giờ bắt đầu. */
    static List<JSONObject> tomorrowStarts(Context c) {
        Calendar k = Calendar.getInstance(); k.add(Calendar.DAY_OF_MONTH, 1);
        String tm = String.format(java.util.Locale.US, "%04d-%02d-%02d", k.get(Calendar.YEAR), k.get(Calendar.MONTH) + 1, k.get(Calendar.DAY_OF_MONTH));
        List<JSONObject> all = readLocal(c), out = new ArrayList<>();
        for (JSONObject t : all) {
            if (!live(t) || truthy(t.opt("shop"))) continue;
            String st = t.optString("status", "todo");
            if (!st.equals("todo") && !st.equals("doing")) continue;
            if (!tm.equals(t.optString("date"))) continue;
            List<JSONObject> ch = chain(t, all);
            if (!ch.isEmpty() && ch.get(0) != t) continue;          // đoạn nối tiếp của việc đã bắt đầu từ trước
            out.add(t);
        }
        Collections.sort(out, (a, b) -> Long.compare(a.optLong("start", 0), b.optLong("start", 0)));
        return out;
    }

    static String catLabelOf(String cat) { return catLabel(cat); }
    static String hmOf(long m) { return hm(m); }

    private static JSONObject rem(String k, long at, String title, String text, String tid, long until) throws Exception {
        JSONObject o = new JSONObject();
        o.put("k", k); o.put("at", at); o.put("title", title); o.put("text", text);
        if (tid != null) { o.put("ongoing", true); o.put("tid", tid); o.put("until", until); }
        return o;
    }

    // ---- bấm "Hoàn thành" từ thông báo ----

    private static File localFile(Context c) { return new File(c.getFilesDir(), "tasks.json"); }

    private static List<JSONObject> readLocal(Context c) {
        List<JSONObject> out = new ArrayList<>();
        try {
            File f = localFile(c);
            if (!f.exists()) return out;
            JSONArray a = new JSONArray(readAll(new FileInputStream(f)));
            for (int n = 0; n < a.length(); n++) { JSONObject o = a.optJSONObject(n); if (o != null) out.add(o); }
        } catch (Exception ignored) { }
        return out;
    }

    private static void writeLocal(Context c, List<JSONObject> list) throws Exception {
        JSONArray a = new JSONArray();
        for (JSONObject o : list) a.put(o);
        File f = localFile(c), tmp = new File(c.getFilesDir(), "tasks.json.tmp");
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(tmp)) {
            o.write(a.toString().getBytes(StandardCharsets.UTF_8)); o.getFD().sync();
        }
        if (!tmp.renameTo(f)) throw new Exception("rename failed");
    }

    /** Việc đã được đánh dấu xong (hoặc không còn) trong dữ liệu trên máy? */
    static boolean isDone(Context c, String tid) {
        for (JSONObject o : readLocal(c)) if (tid.equals(o.optString("id"))) {
            String st = o.optString("status", "todo");
            return o.optBoolean("deleted", false) || st.equals("done") || st.equals("skip");
        }
        return false;
    }

    static final Object LOCK = new Object();

    /** Trang app ghi lại toàn bộ dữ liệu: với mỗi việc, nếu bản trên máy (vd. vừa tick từ widget) mới hơn thì giữ bản đó.
     *  Trả về JSON đã trộn; renamed[0] = true nếu có bản trên máy mới hơn (trang cần nạp lại). */
    static String keepNewer(Context c, String incoming, boolean[] newer) {
        try {
            Map<String, JSONObject> local = new HashMap<>();
            for (JSONObject o : readLocal(c)) local.put(o.optString("id"), o);
            JSONArray in = new JSONArray(incoming), out = new JSONArray();
            for (int n = 0; n < in.length(); n++) {
                JSONObject o = in.optJSONObject(n);
                if (o == null) continue;
                JSONObject l = local.get(o.optString("id"));
                if (l != null && l.optLong("updatedAt", 0) > o.optLong("updatedAt", 0)) { o = l; newer[0] = true; }
                out.put(o);
            }
            return out.toString();
        } catch (Exception e) { return incoming; }
    }

    // ---- widget "Công việc hàng ngày" ----

    /** Ngày hôm nay dạng yyyy-MM-dd theo giờ máy (giống today() của trang app). */
    static String today() {
        Calendar k = Calendar.getInstance();
        return String.format(java.util.Locale.US, "%04d-%02d-%02d", k.get(Calendar.YEAR), k.get(Calendar.MONTH) + 1, k.get(Calendar.DAY_OF_MONTH));
    }

    private static boolean truthy(Object v) {
        if (v instanceof Boolean) return (Boolean) v;
        if (v instanceof Number) return ((Number) v).intValue() != 0;
        return false;
    }

    /** Các dòng của bảng "Công việc hàng ngày" theo thứ tự thêm vào. */
    static List<JSONObject> dailyItems(Context c) {
        List<JSONObject> out = new ArrayList<>();
        for (JSONObject o : readLocal(c)) {
            if (truthy(o.opt("shop")) && truthy(o.opt("daily")) && !o.optBoolean("deleted", false)) out.add(o);
        }
        Collections.sort(out, (a, b) -> Long.compare(a.optLong("ord", 0), b.optLong("ord", 0)));
        return out;
    }

    /** Số ngày hoàn thành liên tiếp của một việc hàng ngày (0 = chưa có hoặc đã bỏ lỡ một ngày). */
    static int streakOf(JSONObject o) {
        String td = today(), d = o.optString("doneOn");
        if (!td.equals(d) && !addDay(td, -1).equals(d)) return 0;
        return Math.max(1, o.optInt("stk", 0));
    }

    /** Bấm một dòng ở widget: đảo trạng thái xong của hôm nay (chỉ lưu trên máy + đánh dấu chờ đẩy lên GitHub). */
    static void toggleDaily(Context c, String id) {
        synchronized (LOCK) {
            try {
                List<JSONObject> all = readLocal(c);
                JSONObject t = null;
                for (JSONObject o : all) if (id.equals(o.optString("id"))) t = o;
                if (t == null) return;
                String td = today();
                String y = addDay(td, -1);
                int s = streakOf(t);
                if (td.equals(t.optString("doneOn"))) {                 // bỏ tích hôm nay: trả về chuỗi của hôm qua
                    t.put("doneOn", s > 1 ? y : "");
                    t.put("stk", Math.max(0, s - 1));
                } else {
                    t.put("stk", (y.equals(t.optString("doneOn")) ? s : 0) + 1);
                    t.put("doneOn", td);
                }
                t.put("updatedAt", System.currentTimeMillis());
                writeLocal(c, all);
                SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                java.util.Set<String> pend = new java.util.HashSet<>(sp.getStringSet("pending", new java.util.HashSet<String>()));
                pend.add(id);
                sp.edit().putStringSet("pending", pend).apply();
                MainActivity.notifyDataChanged();                       // app đang mở: nạp lại ngay
            } catch (Exception ignored) { }
        }
    }

    /** Đánh dấu xong cả chuỗi đoạn của việc, gỡ thông báo, đặt lại nhắc và đẩy lên GitHub. */
    static void complete(Context c, String tid) {
        completeLocal(c, tid);
        synchronized (LOCK) { flushPending(c); }
    }

    /** Như complete() nhưng chỉ lưu trên máy (chưa đẩy lên GitHub) để widget đổi ngay. */
    static void completeLocal(Context c, String tid) {
        ((android.app.NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).cancel((tid + ":s").hashCode());
        synchronized (LOCK) {
            try {
                List<JSONObject> all = readLocal(c);
                JSONObject t = null;
                for (JSONObject o : all) if (tid.equals(o.optString("id"))) t = o;
                if (t == null) return;
                long now = System.currentTimeMillis();
                SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                java.util.Set<String> pend = new java.util.HashSet<>(sp.getStringSet("pending", new java.util.HashSet<String>()));
                for (JSONObject seg : chain(t, all)) {
                    seg.put("status", "done");
                    seg.put("updatedAt", now);
                    pend.add(seg.optString("id"));
                }
                writeLocal(c, all);
                sp.edit().putStringSet("pending", pend).apply();
                MainActivity.notifyDataChanged();                       // app đang mở: cập nhật danh sách ngay
                Reminders.apply(c, build(all).toString());
            } catch (Exception ignored) { }
        }
    }

    /**
     * Việc theo giờ ĐANG DIỄN RA (đã bắt đầu, chưa tới hạn, chưa xong). Việc nhiều ngày lấy đoạn của hôm nay, hạn là đoạn cuối.
     * Mỗi mục có thêm "dl" (mili giây hạn chót). Xếp: "Ưu tiên" lên trên, rồi hạn gần nhất trước.
     */
    static List<JSONObject> runningTasks(Context c) {
        String td = today();
        long now = System.currentTimeMillis();
        List<JSONObject> all = readLocal(c), out = new ArrayList<>();
        for (JSONObject t : all) {
            if (truthy(t.opt("shop")) || !live(t) || !td.equals(t.optString("date"))) continue;
            String st = t.optString("status", "todo");
            if (!st.equals("todo") && !st.equals("doing")) continue;
            List<JSONObject> ch = chain(t, all);
            JSONObject first = ch.isEmpty() ? t : ch.get(0), last = ch.isEmpty() ? t : ch.get(ch.size() - 1);
            long s = at(first.optString("date"), first.optLong("start")), dl = at(last.optString("date"), last.optLong("end"));
            if (s > now || dl <= now) continue;
            try {
                JSONObject o = new JSONObject(t.toString());
                o.put("dl", dl);
                out.add(o);
            } catch (Exception ignored) { }
        }
        Collections.sort(out, (a, b) -> {
            int p = (truthy(b.opt("star")) ? 1 : 0) - (truthy(a.opt("star")) ? 1 : 0);
            return p != 0 ? p : Long.compare(a.optLong("dl"), b.optLong("dl"));
        });
        return out;
    }

    static boolean starred(JSONObject o) { return truthy(o.opt("star")); }

    /** Mốc bắt đầu / kết thúc gần nhất sắp tới của hôm nay (để widget tự làm mới); 0 = không còn. */
    static long nextBoundary(Context c) {
        String td = today();
        long now = System.currentTimeMillis(), next = 0;
        for (JSONObject t : readLocal(c)) {
            if (truthy(t.opt("shop")) || !live(t) || !td.equals(t.optString("date"))) continue;
            for (long m : new long[]{at(td, t.optLong("start")), at(td, t.optLong("end"))})
                if (m > now && (next == 0 || m < next)) next = m;
        }
        return next;
    }

    /** Bấm một việc trong ngày ở widget: chưa xong -> xong (cả chuỗi đoạn, như nút Hoàn thành ở thông báo); đã xong -> bỏ tick. */
    static void toggleTask(Context c, String id) {
        boolean wasDone = false;
        synchronized (LOCK) {
            for (JSONObject o : readLocal(c)) if (id.equals(o.optString("id"))) wasDone = "done".equals(o.optString("status", "todo"));
        }
        if (!wasDone) { completeLocal(c, id); return; }
        synchronized (LOCK) {
            try {
                List<JSONObject> all = readLocal(c);
                JSONObject t = null;
                for (JSONObject o : all) if (id.equals(o.optString("id"))) t = o;
                if (t == null) return;
                t.put("status", "todo");
                t.put("updatedAt", System.currentTimeMillis());
                writeLocal(c, all);
                SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                java.util.Set<String> pend = new java.util.HashSet<>(sp.getStringSet("pending", new java.util.HashSet<String>()));
                pend.add(id);
                sp.edit().putStringSet("pending", pend).apply();
                MainActivity.notifyDataChanged();
                Reminders.apply(c, build(all).toString());
            } catch (Exception ignored) { }
        }
    }

    static void flushPendingAsync(Context c) { synchronized (LOCK) { flushPending(c); } }

    /** Đẩy các việc đã hoàn thành từ thông báo lên GitHub (thử lại ở lần sau nếu mất mạng). */
    static void flushPending(Context c) {
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        java.util.Set<String> pend = sp.getStringSet("pending", null);
        String repo = sp.getString("repo", ""), path = sp.getString("path", ""), token = sp.getString("token", "");
        if (pend == null || pend.isEmpty() || repo.isEmpty() || token.isEmpty()) return;
        String api = "https://api.github.com/repos/" + repo + "/contents/" + (path.isEmpty() ? "data.json" : path);
        try {
            for (int attempt = 0; attempt < 3; attempt++) {
                HttpURLConnection g = (HttpURLConnection) new URL(api).openConnection();
                g.setConnectTimeout(8000); g.setReadTimeout(8000);
                g.setRequestProperty("Accept", "application/vnd.github+json");
                g.setRequestProperty("Authorization", "Bearer " + token);
                g.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
                if (g.getResponseCode() != 200) return;
                JSONObject j = new JSONObject(readAll(g.getInputStream()));
                String content = j.optString("content", "");
                if (content.isEmpty() || !"base64".equals(j.optString("encoding"))) return;
                String txt = new String(android.util.Base64.decode(content, android.util.Base64.DEFAULT), StandardCharsets.UTF_8).trim();
                JSONArray ra = txt.startsWith("[") ? new JSONArray(txt) : new JSONObject(txt).optJSONArray("tasks");
                if (ra == null) return;
                List<JSONObject> list = new ArrayList<>();
                long now = System.currentTimeMillis();
                for (int n = 0; n < ra.length(); n++) {
                    JSONObject o = ra.optJSONObject(n);
                    if (o == null) continue;
                    if (pend.contains(o.optString("id")) && o.optLong("updatedAt", 0) <= now) {
                        for (JSONObject l : readLocal(c)) if (o.optString("id").equals(l.optString("id")) && l.optLong("updatedAt", 0) > o.optLong("updatedAt", 0)) o = l;
                    }
                    list.add(o);
                }
                Collections.sort(list, (a, b) -> {
                    int d = a.optString("date").compareTo(b.optString("date"));
                    if (d != 0) return d;
                    d = Long.compare(a.optLong("start"), b.optLong("start"));
                    return d != 0 ? d : a.optString("id").compareTo(b.optString("id"));
                });
                StringBuilder sb = new StringBuilder("{\"version\":1,\"app\":\"way-of-the-dragon\",\"tasks\":[\n");
                for (int n = 0; n < list.size(); n++) { if (n > 0) sb.append(",\n"); sb.append(list.get(n).toString()); }
                sb.append("\n]}\n");
                JSONObject body = new JSONObject();
                body.put("message", "sync từ android – hoàn thành từ thông báo");
                body.put("content", android.util.Base64.encodeToString(sb.toString().getBytes(StandardCharsets.UTF_8), android.util.Base64.NO_WRAP));
                body.put("sha", j.optString("sha"));
                HttpURLConnection pu = (HttpURLConnection) new URL(api).openConnection();
                pu.setRequestMethod("PUT"); pu.setDoOutput(true);
                pu.setConnectTimeout(8000); pu.setReadTimeout(10000);
                pu.setRequestProperty("Accept", "application/vnd.github+json");
                pu.setRequestProperty("Authorization", "Bearer " + token);
                pu.setRequestProperty("Content-Type", "application/json");
                pu.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
                try (java.io.OutputStream o = pu.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
                int code = pu.getResponseCode();
                if (code == 200 || code == 201) { sp.edit().remove("pending").apply(); return; }
                if (code != 409 && code != 422) return;          // xung đột: tải lại rồi thử tiếp
            }
        } catch (Exception ignored) { }
    }

    private static String readAll(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[16384]; int n;
        try (InputStream i = in) { while ((n = i.read(buf)) > 0) b.write(buf, 0, n); }
        return b.toString(StandardCharsets.UTF_8.name());
    }
}
