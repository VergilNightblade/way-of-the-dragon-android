package com.vergil.wayofthedragon;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.text.SpannableString;
import android.text.style.StrikethroughSpan;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Cấp các dòng cho danh sách trong widget: bảng "Công việc hàng ngày", thanh ngang, rồi "Công việc trong ngày". */
public class DailyWidgetService extends RemoteViewsService {
    @Override
    public RemoteViewsFactory onGetViewFactory(Intent intent) { return new Factory(getApplicationContext()); }

    static class Factory implements RemoteViewsFactory {
        private static final int DAILY = 0, SECTION = 1, TASK = 2;
        private final Context c;
        private final List<Integer> kinds = new ArrayList<>();
        private final List<JSONObject> data = new ArrayList<>();
        private String today = "";
        private int taskDone = 0, taskTotal = 0;

        Factory(Context c) { this.c = c; }

        @Override public void onCreate() { }

        @Override
        public void onDataSetChanged() {
            kinds.clear(); data.clear();
            today = BgSync.today();
            for (JSONObject o : BgSync.dailyItems(c)) { kinds.add(DAILY); data.add(o); }
            List<JSONObject> tasks = BgSync.todayTasks(c);
            taskTotal = tasks.size(); taskDone = 0;
            for (JSONObject o : tasks) if ("done".equals(o.optString("status", "todo"))) taskDone++;
            kinds.add(SECTION); data.add(new JSONObject());
            for (JSONObject o : tasks) { kinds.add(TASK); data.add(o); }
        }

        @Override public void onDestroy() { kinds.clear(); data.clear(); }
        @Override public int getCount() { return kinds.size(); }

        private static String hm(long m) { return String.format(Locale.US, "%02d:%02d", m / 60, m % 60); }

        @Override
        public RemoteViews getViewAt(int pos) {
            if (pos < 0 || pos >= kinds.size()) return new RemoteViews(c.getPackageName(), R.layout.widget_daily_row);
            int k = kinds.get(pos);
            JSONObject t = data.get(pos);
            if (k == SECTION) {
                RemoteViews rv = new RemoteViews(c.getPackageName(), R.layout.widget_sec_row);
                rv.setTextViewText(R.id.scnt, taskTotal == 0 ? "" : taskDone + "/" + taskTotal + " xong");
                rv.setViewVisibility(R.id.snone, taskTotal == 0 ? android.view.View.VISIBLE : android.view.View.GONE);
                return rv;
            }
            boolean daily = k == DAILY;
            boolean done = daily ? today.equals(t.optString("doneOn")) : "done".equals(t.optString("status", "todo"));
            String title = t.optString("title", "").trim();
            SpannableString s = new SpannableString(title.isEmpty() ? "(chưa đặt tên)" : title);
            if (done) s.setSpan(new StrikethroughSpan(), 0, s.length(), 0);
            RemoteViews rv = new RemoteViews(c.getPackageName(), daily ? R.layout.widget_daily_row : R.layout.widget_task_row);
            if (daily) {
                int n = 0; for (int i = 0; i <= pos; i++) if (kinds.get(i) == DAILY) n++;
                rv.setTextViewText(R.id.stt, String.valueOf(n));
            } else {
                rv.setTextViewText(R.id.tm, hm(t.optLong("start", 0)) + "\n" + hm(t.optLong("end", 0) >= 1440 ? 1439 : t.optLong("end", 0)));
            }
            rv.setTextViewText(R.id.name, s);
            rv.setTextColor(R.id.name, done || title.isEmpty() ? Color.parseColor("#7FA39E") : Color.parseColor("#E0F2F1"));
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
        @Override public int getViewTypeCount() { return 3; }
        @Override public long getItemId(int pos) { return pos; }
        @Override public boolean hasStableIds() { return false; }
    }
}
