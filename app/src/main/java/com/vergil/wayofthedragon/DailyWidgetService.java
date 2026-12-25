package com.vergil.wayofthedragon;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/** Cấp các dòng cho widget: "Công việc hàng ngày", rồi "Công việc đang diễn ra" chia 3 nhóm Công việc - Học - Cá nhân. */
public class DailyWidgetService extends RemoteViewsService {
    @Override
    public RemoteViewsFactory onGetViewFactory(Intent intent) { return new Factory(getApplicationContext()); }

    static class Factory implements RemoteViewsFactory {
        private static final int DAILY = 0, SECTION = 1, TASK = 2, GROUP = 3, HEAD = 4;
        private static final String[] CATS = {"work", "study", "personal"};
        private static final String[] NAMES = {"Công việc", "Học", "Cá nhân"};
        private final Context c;
        private final List<Integer> kinds = new ArrayList<>();
        private final List<JSONObject> data = new ArrayList<>();
        private String today = "";
        private int running = 0;

        Factory(Context c) { this.c = c; }

        @Override public void onCreate() { }

        @Override
        public void onDataSetChanged() {
            kinds.clear(); data.clear();
            today = BgSync.today();
            List<JSONObject> daily = BgSync.dailyItems(c);
            int done = 0;
            for (JSONObject o : daily) if (today.equals(o.optString("doneOn"))) done++;
            JSONObject top = new JSONObject();
            try { top.put("n", daily.size()); top.put("done", done); } catch (Exception ignored) { }
            kinds.add(HEAD); data.add(top);                                      // tiêu đề cũng cuộn cùng danh sách
            for (JSONObject o : daily) { kinds.add(DAILY); data.add(o); }
            List<JSONObject> tasks = BgSync.runningTasks(c);
            running = tasks.size();
            kinds.add(SECTION); data.add(new JSONObject());
            for (int g = 0; g < CATS.length; g++) {
                List<JSONObject> in = new ArrayList<>();
                for (JSONObject o : tasks) {
                    String cat = o.optString("cat", "personal");
                    if (!cat.equals("work") && !cat.equals("study")) cat = "personal";
                    if (CATS[g].equals(cat)) in.add(o);
                }
                JSONObject head = new JSONObject();
                try { head.put("name", NAMES[g]); head.put("n", in.size()); } catch (Exception ignored) { }
                kinds.add(GROUP); data.add(head);
                for (JSONObject o : in) { kinds.add(TASK); data.add(o); }
            }
        }

        @Override public void onDestroy() { kinds.clear(); data.clear(); }
        @Override public int getCount() { return kinds.size(); }

        private static String hm(long m) { return String.format(Locale.US, "%02d:%02d", m / 60, m % 60); }

        @Override
        public RemoteViews getViewAt(int pos) {
            if (pos < 0 || pos >= kinds.size()) return new RemoteViews(c.getPackageName(), R.layout.widget_daily_row);
            int k = kinds.get(pos);
            JSONObject t = data.get(pos);
            if (k == HEAD) {
                RemoteViews rv = new RemoteViews(c.getPackageName(), R.layout.widget_head_row);
                int n = t.optInt("n");
                rv.setTextViewText(R.id.cnt, n == 0 ? "" : t.optInt("done") + "/" + n + " xong");
                rv.setViewVisibility(R.id.dnone, n == 0 ? android.view.View.VISIBLE : android.view.View.GONE);
                return rv;
            }
            if (k == SECTION) {
                RemoteViews rv = new RemoteViews(c.getPackageName(), R.layout.widget_sec_row);
                rv.setTextViewText(R.id.scnt, running == 0 ? "" : running + " việc");
                return rv;
            }
            if (k == GROUP) {
                RemoteViews rv = new RemoteViews(c.getPackageName(), R.layout.widget_group_row);
                rv.setTextViewText(R.id.gname, t.optString("name"));
                rv.setTextViewText(R.id.gcnt, String.valueOf(t.optInt("n")));
                rv.setViewVisibility(R.id.gnone, t.optInt("n") == 0 ? android.view.View.VISIBLE : android.view.View.GONE);
                return rv;
            }
            boolean daily = k == DAILY;
            boolean done = daily ? today.equals(t.optString("doneOn")) : "done".equals(t.optString("status", "todo"));
            String title = t.optString("title", "").trim();
            String shown = title.isEmpty() ? "(chưa đặt tên)" : title;
            if (!daily && BgSync.starred(t)) shown = "★ " + shown;
            SpannableStringBuilder s = new SpannableStringBuilder(shown);
            if (done) s.setSpan(new StrikethroughSpan(), 0, s.length(), 0);
            int streak = daily ? BgSync.streakOf(t) : 0;
            if (streak > 0) {                                                   // ×n: số ngày liên tục
                int from = s.length();
                s.append("  ×").append(String.valueOf(streak));
                s.setSpan(new ForegroundColorSpan(Color.parseColor("#80E5D8")), from, s.length(), 0);
                s.setSpan(new StyleSpan(Typeface.BOLD), from, s.length(), 0);
            }
            RemoteViews rv = new RemoteViews(c.getPackageName(), daily ? R.layout.widget_daily_row : R.layout.widget_task_row);
            if (daily) {
                int n = 0; for (int i = 0; i <= pos; i++) if (kinds.get(i) == DAILY) n++;
                rv.setTextViewText(R.id.stt, String.valueOf(n));
            } else {
                Calendar d = Calendar.getInstance();
                d.setTimeInMillis(t.optLong("dl"));
                boolean midnight = d.get(Calendar.HOUR_OF_DAY) == 0 && d.get(Calendar.MINUTE) == 0;
                if (midnight) d.add(Calendar.DAY_OF_MONTH, -1);                      // 24:00 thuộc ngày trước
                String at = midnight ? "24:00" : hm(d.get(Calendar.HOUR_OF_DAY) * 60L + d.get(Calendar.MINUTE));
                rv.setTextViewText(R.id.tm, at + "\n" + d.get(Calendar.DAY_OF_MONTH) + "/" + (d.get(Calendar.MONTH) + 1));
            }
            rv.setTextViewText(R.id.name, s);
            rv.setTextColor(R.id.name, done || title.isEmpty() ? Color.parseColor("#A9C9C4") : Color.parseColor("#FFFFFF"));
            rv.setTextViewText(R.id.chk, done ? "✓" : "");
            rv.setInt(R.id.chk, "setBackgroundResource", done ? R.drawable.chk_on : R.drawable.chk_off);
            Intent fill = new Intent().putExtra("id", t.optString("id")).putExtra("kind", daily ? "daily" : "task");
            rv.setOnClickFillInIntent(R.id.row, fill);
            rv.setOnClickFillInIntent(R.id.chk, fill);
            rv.setOnClickFillInIntent(R.id.name, fill);
            rv.setOnClickFillInIntent(daily ? R.id.stt : R.id.tm, fill);
            return rv;
        }

        @Override public RemoteViews getLoadingView() { return null; }
        @Override public int getViewTypeCount() { return 5; }
        @Override public long getItemId(int pos) { return pos; }
        @Override public boolean hasStableIds() { return false; }
    }
}
