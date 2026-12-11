package com.vergil.dragonlauncher;

import android.app.Activity;
import android.app.WallpaperManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.View;
import android.widget.Toast;

/**
 * Áp theme Dragon cho cả máy bằng những gì Android cho phép một app thường làm:
 * - hình nền màn hình chính = nền hoa văn của chủ đề đang chọn
 *   (One UI lấy màu từ hình nền cho bảng màu hệ thống: thanh thông báo, Cài đặt, bàn phím…);
 * - hình nền màn hình khoá = đen tuyền, để màn hình khoá / mở khoá của Samsung (nếu lộ ra) cũng đen.
 */
final class ThemeSync {
    private ThemeSync() {}

    static void apply(Activity a, boolean quiet) {
        Theme t = Theme.get(Prefs.theme(a));
        Rect r = bounds(a);
        int w = r.width(), h = r.height();
        Bitmap home;
        try {
            home = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            PatternView pv = new PatternView(a);
            pv.setTheme(t, false);
            pv.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
            pv.layout(0, 0, w, h);
            pv.draw(new Canvas(home));
        } catch (Throwable e) {
            if (!quiet) Toast.makeText(a, "Không tạo được hình nền", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!quiet) Toast.makeText(a, "Đang áp theme " + t.name + " cho máy…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            boolean ok = true;
            try {
                WallpaperManager wm = WallpaperManager.getInstance(a);
                wm.setBitmap(home, null, true, WallpaperManager.FLAG_SYSTEM);
                Bitmap black = Bitmap.createBitmap(Math.max(1, w / 4), Math.max(1, h / 4), Bitmap.Config.ARGB_8888);
                black.eraseColor(Color.BLACK);
                wm.setBitmap(black, null, true, WallpaperManager.FLAG_LOCK);
                black.recycle();
            } catch (Throwable e) {
                ok = false;
            }
            home.recycle();
            final boolean done = ok;
            a.runOnUiThread(() -> {
                if (quiet && done) return;
                Toast.makeText(a, done ? "Đã áp theme " + t.name + " cho máy" : "Không đặt được hình nền",
                        Toast.LENGTH_SHORT).show();
            });
        }, "dragon-theme").start();
    }

    /** Mở trang chọn hình nền / bảng màu của Samsung để chọn bảng màu lấy từ hình nền. */
    static void openPalette(Activity a) {
        Toast.makeText(a, "Hình nền và phong cách → Bảng màu → chọn bảng màu đầu tiên (lấy từ hình nền)",
                Toast.LENGTH_LONG).show();
        Intent[] tries = {
                new Intent("com.samsung.android.app.dressroom.action.WALLPAPER_AND_STYLE"),
                new Intent(Intent.ACTION_SET_WALLPAPER),
                new Intent(android.provider.Settings.ACTION_SETTINGS)};
        for (Intent i : tries) {
            try {
                a.startActivity(i);
                return;
            } catch (Exception ignored) {
            }
        }
    }

    @SuppressWarnings("deprecation")
    private static Rect bounds(Activity a) {
        if (Build.VERSION.SDK_INT >= 30) return a.getWindowManager().getCurrentWindowMetrics().getBounds();
        DisplayMetrics m = new DisplayMetrics();
        a.getWindowManager().getDefaultDisplay().getRealMetrics(m);
        return new Rect(0, 0, m.widthPixels, m.heightPixels);
    }
}
