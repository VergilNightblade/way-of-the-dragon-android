package com.vergil.wayofthedragon;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Báo thức định kỳ: đồng bộ ngầm với GitHub rồi đặt lại nhắc việc. */
public class SyncReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(final Context context, Intent intent) {
        final PendingResult pr = goAsync();
        final Context app = context.getApplicationContext();
        new Thread(() -> {
            try { BgSync.run(app); } finally { pr.finish(); }
        }).start();
    }
}
