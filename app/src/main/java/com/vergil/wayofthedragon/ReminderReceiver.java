package com.vergil.wayofthedragon;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Nhận báo thức đến giờ và hiện thông báo. */
public class ReminderReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        Reminders.show(context, intent.getIntExtra("nid", 0),
                intent.getStringExtra("title"), intent.getStringExtra("text"));
    }
}
