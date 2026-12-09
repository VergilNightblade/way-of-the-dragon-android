package com.vergil.wayofthedragon;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Nút "Hoàn thành" dưới thông báo: đánh dấu xong, gỡ thông báo, đẩy lên GitHub. */
public class DoneReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        final String tid = intent.getStringExtra("tid");
        if (tid == null || tid.isEmpty()) return;
        final PendingResult pr = goAsync();
        final Context app = context.getApplicationContext();
        new Thread(() -> {
            try { BgSync.complete(app, tid); } finally { pr.finish(); }
        }).start();
    }
}
