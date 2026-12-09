package com.vergil.wayofthedragon;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Thông báo việc đang diễn ra bị gạt đi: hiện lại (âm thầm) trừ khi việc đã xong hoặc đã hết hạn. */
public class DeleteReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        final String tid = intent.getStringExtra("tid");
        final long until = intent.getLongExtra("until", 0);
        if (tid == null || System.currentTimeMillis() >= until) return;
        final PendingResult pr = goAsync();
        final Context app = context.getApplicationContext();
        final int nid = intent.getIntExtra("nid", 0);
        final String title = intent.getStringExtra("title"), text = intent.getStringExtra("text");
        new Thread(() -> {
            try {
                if (!BgSync.isDone(app, tid)) Reminders.show(app, nid, title, text, true, tid, until, true);
            } finally { pr.finish(); }
        }).start();
    }
}
