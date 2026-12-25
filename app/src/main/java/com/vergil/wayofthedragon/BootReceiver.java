package com.vergil.wayofthedragon;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Đặt lại các nhắc việc sau khi khởi động máy, cập nhật app hoặc đổi giờ. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String json = context.getSharedPreferences("reminders", Context.MODE_PRIVATE).getString("list", "[]");
        Reminders.schedule(context, json);
        Reminders.scheduleDigest(context);
        BgSync.arm(context, true);
        DailyWidget.refreshAll(context);
        DailyWidget.scheduleMidnight(context);
        FlameClock.start(context);
    }
}
