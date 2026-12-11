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

/** Cấp các dòng cho danh sách trong widget "Công việc hàng ngày". */
public class DailyWidgetService extends RemoteViewsService {
    @Override
    public RemoteViewsFactory onGetViewFactory(Intent intent) { return new Factory(getApplicationContext()); }

    static class Factory implements RemoteViewsFactory {
        private final Context c;
        private List<JSONObject> items = new ArrayList<>();
        private String today = "";

        Factory(Context c) { this.c = c; }

        @Override public void onCreate() { }
        @Override public void onDataSetChanged() { items = BgSync.dailyItems(c); today = BgSync.today(); }
        @Override public void onDestroy() { items.clear(); }
        @Override public int getCount() { return items.size(); }

        @Override
        public RemoteViews getViewAt(int pos) {
            RemoteViews rv = new RemoteViews(c.getPackageName(), R.layout.widget_daily_row);
            if (pos < 0 || pos >= items.size()) return rv;
            JSONObject t = items.get(pos);
            boolean done = today.equals(t.optString("doneOn"));
            String title = t.optString("title", "").trim();
            SpannableString s = new SpannableString(title.isEmpty() ? "(chưa đặt tên)" : title);
            if (done) s.setSpan(new StrikethroughSpan(), 0, s.length(), 0);
            rv.setTextViewText(R.id.stt, String.valueOf(pos + 1));
            rv.setTextViewText(R.id.name, s);
            rv.setTextColor(R.id.name, done || title.isEmpty() ? Color.parseColor("#7FA39E") : Color.parseColor("#E0F2F1"));
            rv.setTextViewText(R.id.chk, done ? "✓" : "");
            rv.setInt(R.id.chk, "setBackgroundResource", done ? R.drawable.chk_on : R.drawable.chk_off);
            Intent fill = new Intent().putExtra("id", t.optString("id"));
            rv.setOnClickFillInIntent(R.id.row, fill);
            rv.setOnClickFillInIntent(R.id.chk, fill);
            rv.setOnClickFillInIntent(R.id.name, fill);
            rv.setOnClickFillInIntent(R.id.stt, fill);
            return rv;
        }

        @Override public RemoteViews getLoadingView() { return null; }
        @Override public int getViewTypeCount() { return 1; }
        @Override public long getItemId(int pos) { return pos; }
        @Override public boolean hasStableIds() { return false; }
    }
}
