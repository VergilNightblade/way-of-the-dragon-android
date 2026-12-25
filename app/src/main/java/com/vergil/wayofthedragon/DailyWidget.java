package com.vergil.wayofthedragon;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.RemoteViews;

import java.util.Calendar;

/** Widget màn hình chính: bảng "Công việc hàng ngày" (STT – Tên công việc – Trạng thái). Bấm một dòng để đánh dấu xong hôm nay. */
public class DailyWidget extends AppWidgetProvider {
    static final String ACT_TOGGLE = "com.vergil.wayofthedragon.DAILY_TOGGLE";
    static final String ACT_REFRESH = "com.vergil.wayofthedragon.DAILY_REFRESH";

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        for (int id : ids) draw(c, m, id);
        m.notifyAppWidgetViewDataChanged(ids, R.id.list);
        scheduleMidnight(c);
        FlameClock.start(c);
    }

    @Override public void onEnabled(Context c) { FlameClock.setEnabled(c, true); }      // thêm lại widget: bật lại hiệu ứng

    @Override public void onDisabled(Context c) { FlameClock.stop(c); }

    @Override
    public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, android.os.Bundle o) {
        draw(c, m, id);
        m.notifyAppWidgetViewDataChanged(id, R.id.list);
    }

    @Override
    public void onReceive(final Context c, Intent i) {
        String a = i.getAction();
        if (ACT_TOGGLE.equals(a)) {
            final String tid = i.getStringExtra("id");
            final boolean isTask = "task".equals(i.getStringExtra("kind"));
            if (tid == null || tid.isEmpty()) return;
            FlameClock.start(c);                                   // bấm widget: chắc chắn được phép bật lại
            final PendingResult pr = goAsync();
            final Context app = c.getApplicationContext();
            new Thread(() -> {
                try {
                    if (isTask) BgSync.toggleTask(app, tid); else BgSync.toggleDaily(app, tid);   // lưu trên máy trước, widget đổi ngay
                    refreshAll(app);
                    BgSync.flushPendingAsync(app);          // rồi mới đẩy lên GitHub (có thể mất vài giây)
                } finally { pr.finish(); }
            }).start();
            return;
        }
        if (ACT_REFRESH.equals(a)) { refreshAll(c); scheduleMidnight(c); FlameClock.start(c); return; }
        super.onReceive(c, i);
    }

    /** Vẽ lại mọi widget đang đặt trên màn hình (gọi khi dữ liệu đổi hoặc sang ngày mới). */
    static void refreshAll(Context c) {
        try {
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            int[] ids = m.getAppWidgetIds(new ComponentName(c, DailyWidget.class));
            if (ids == null || ids.length == 0) return;
            for (int id : ids) draw(c, m, id);
            m.notifyAppWidgetViewDataChanged(ids, R.id.list);
            scheduleMidnight(c);
        } catch (Exception ignored) { }
    }

    private static void draw(Context c, AppWidgetManager m, int id) {
        RemoteViews rv = new RemoteViews(c.getPackageName(), R.layout.widget_daily);

        // "THỨ 6, 25/12/2026": thứ ghi sẵn theo hôm nay (vẽ lại lúc nửa đêm), ngày tháng do TextClock tự chạy
        int w = Calendar.getInstance().get(Calendar.DAY_OF_WEEK);
        String df = "'" + (w == Calendar.SUNDAY ? "CHỦ NHẬT" : "THỨ " + w) + ", 'dd/MM/yyyy";
        rv.setCharSequence(R.id.date, "setFormat12Hour", df);
        rv.setCharSequence(R.id.date, "setFormat24Hour", df);
        FlameClock.apply(c, rv);

        Intent svc = new Intent(c, DailyWidgetService.class);
        svc.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
        svc.setData(Uri.parse(svc.toUri(Intent.URI_INTENT_SCHEME)));
        rv.setRemoteAdapter(R.id.list, svc);
        rv.setEmptyView(R.id.list, R.id.empty);

        Intent tpl = new Intent(c, DailyWidget.class).setAction(ACT_TOGGLE);
        int mut = android.os.Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0;
        rv.setPendingIntentTemplate(R.id.list, PendingIntent.getBroadcast(c, 1, tpl, PendingIntent.FLAG_UPDATE_CURRENT | mut));

        Intent open = new Intent(c, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent po = PendingIntent.getActivity(c, 2, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        rv.setOnClickPendingIntent(R.id.empty, po);
        rv.setOnClickPendingIntent(R.id.clock, po);              // bấm đồng hồ: mở app
        m.updateAppWidget(id, rv);
    }

    /** Hẹn vẽ lại ở mốc bắt đầu / hết hạn kế tiếp, chậm nhất là ngay sau nửa đêm (ô tick hàng ngày tự về chưa xong). */
    static void scheduleMidnight(Context c) {
        try {
            long next = BgSync.nextBoundary(c);
            Calendar t = Calendar.getInstance();
            t.add(Calendar.DAY_OF_YEAR, 1);
            t.set(Calendar.HOUR_OF_DAY, 0); t.set(Calendar.MINUTE, 0); t.set(Calendar.SECOND, 5); t.set(Calendar.MILLISECOND, 0);
            PendingIntent pi = PendingIntent.getBroadcast(c, 7, new Intent(c, DailyWidget.class).setAction(ACT_REFRESH),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).set(AlarmManager.RTC, next > 0 && next < t.getTimeInMillis() ? next + 1000 : t.getTimeInMillis(), pi);
        } catch (Exception ignored) { }
    }
}
