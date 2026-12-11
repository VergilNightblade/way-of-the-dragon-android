package com.vergil.dragonlauncher;

import android.content.Context;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.os.UserManager;
import android.util.LruCache;
import android.widget.ImageView;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Danh sách ứng dụng + bộ đệm biểu tượng. Tự cập nhật khi cài/gỡ app. */
final class AppRepo {
    private static AppRepo inst;

    static synchronized AppRepo get(Context c) {
        if (inst == null) inst = new AppRepo(c.getApplicationContext());
        return inst;
    }

    private final Context ctx;
    private final LauncherApps la;
    private final UserManager um;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService loader = Executors.newSingleThreadExecutor();
    private final ExecutorService iconPool = Executors.newFixedThreadPool(3);
    private final LruCache<String, Bitmap> icons;
    private final int dpi, iconPx;
    private final List<Runnable> listeners = new ArrayList<>();
    private List<AppInfo> apps = Collections.emptyList();
    private Map<String, AppInfo> byKey = new HashMap<>();
    private boolean loaded;
    private volatile int iconStyle = 0, iconAccent, iconBg;

    /** Kiểu biểu tượng: 0 = gốc, 1 = theo chủ đề (một màu nhấn trên nền tròn). Đổi kiểu thì vẽ lại. */
    void setStyle(int style, Theme t) {
        int bg = t.light ? t.bottom : mix(t.top, 0xFF000000, .35f);
        int acc = t.accent;
        if (style == iconStyle && (style == 0 || (acc == iconAccent && bg == iconBg))) return;
        iconStyle = style;
        iconAccent = acc;
        iconBg = bg;
        icons.evictAll();
    }

    private static int mix(int a, int b, float t) {
        int r = Math.round(android.graphics.Color.red(a) + (android.graphics.Color.red(b) - android.graphics.Color.red(a)) * t);
        int g = Math.round(android.graphics.Color.green(a) + (android.graphics.Color.green(b) - android.graphics.Color.green(a)) * t);
        int bl = Math.round(android.graphics.Color.blue(a) + (android.graphics.Color.blue(b) - android.graphics.Color.blue(a)) * t);
        return android.graphics.Color.rgb(r, g, bl);
    }

    private AppRepo(Context c) {
        ctx = c;
        la = c.getSystemService(LauncherApps.class);
        um = c.getSystemService(UserManager.class);
        dpi = c.getResources().getDisplayMetrics().densityDpi;
        iconPx = Math.round(72 * c.getResources().getDisplayMetrics().density);
        int maxKb = (int) (Runtime.getRuntime().maxMemory() / 1024 / 10);
        icons = new LruCache<String, Bitmap>(maxKb) {
            @Override
            protected int sizeOf(String k, Bitmap b) { return b.getByteCount() / 1024; }
        };
        la.registerCallback(new LauncherApps.Callback() {
            @Override public void onPackageRemoved(String p, UserHandle u) { changed(p); }
            @Override public void onPackageAdded(String p, UserHandle u) { changed(p); }
            @Override public void onPackageChanged(String p, UserHandle u) { changed(p); }
            @Override public void onPackagesAvailable(String[] p, UserHandle u, boolean r) { changed(p); }
            @Override public void onPackagesUnavailable(String[] p, UserHandle u, boolean r) { changed(p); }
        }, main);
    }

    private void changed(String... pkgs) {
        for (String k : new ArrayList<>(icons.snapshot().keySet())) {
            for (String p : pkgs) if (k.startsWith(p + "/")) icons.remove(k);
        }
        load();
    }

    boolean isLoaded() { return loaded; }

    List<AppInfo> apps() { return apps; }

    AppInfo byKey(String k) { return byKey.get(k); }

    AppInfo byPackage(String pkg) {
        for (AppInfo a : apps) if (a.pkg.equals(pkg) && !a.work) return a;
        return null;
    }

    List<AppInfo> resolve(List<String> keys) {
        List<AppInfo> r = new ArrayList<>();
        for (String k : keys) {
            AppInfo a = byKey.get(k);
            if (a != null) r.add(a);
        }
        return r;
    }

    void addListener(Runnable r) { listeners.add(r); }

    void removeListener(Runnable r) { listeners.remove(r); }

    void load() {
        loader.execute(() -> {
            List<AppInfo> list = new ArrayList<>();
            Map<String, AppInfo> map = new HashMap<>();
            try {
                for (UserHandle u : la.getProfiles()) {
                    long serial = um.getSerialNumberForUser(u);
                    for (LauncherActivityInfo i : la.getActivityList(null, u)) {
                        if (i.getComponentName().getPackageName().equals(ctx.getPackageName())) continue;
                        AppInfo a = new AppInfo(i, serial);
                        if (map.containsKey(a.key)) continue;
                        list.add(a);
                        map.put(a.key, a);
                    }
                }
            } catch (Exception ignored) {
            }
            Collator col = Collator.getInstance(new Locale("vi", "VN"));
            col.setStrength(Collator.PRIMARY);
            list.sort((x, y) -> col.compare(x.label, y.label));
            main.post(() -> {
                apps = list;
                byKey = map;
                loaded = true;
                for (Runnable r : new ArrayList<>(listeners)) r.run();
            });
        });
    }

    /** Gắn biểu tượng vào ImageView (tải nền, có bộ đệm). */
    void loadIcon(AppInfo a, ImageView iv) {
        iv.setTag(a.key);
        Bitmap b = icons.get(a.key);
        if (b != null) {
            iv.setImageBitmap(b);
            return;
        }
        iv.setImageDrawable(null);
        iconPool.execute(() -> {
            Bitmap bmp = render(a);
            main.post(() -> {
                if (bmp != null) icons.put(a.key, bmp);
                if (a.key.equals(iv.getTag())) iv.setImageBitmap(bmp);
            });
        });
    }

    private Bitmap render(AppInfo a) {
        if (iconStyle == 1) {
            try {
                return renderThemed(a);
            } catch (Exception ignored) {
            }
        }
        Drawable d;
        try {
            d = a.info.getBadgedIcon(dpi);
        } catch (Exception e) {
            d = null;
        }
        if (d == null) d = ctx.getPackageManager().getDefaultActivityIcon();
        Bitmap b = Bitmap.createBitmap(iconPx, iconPx, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        d.setBounds(0, 0, iconPx, iconPx);
        d.draw(c);
        return b;
    }

    /**
     * Biểu tượng theo chủ đề: nền tròn màu chủ đề, hình biểu tượng một màu nhấn.
     * Dùng lớp đơn sắc (themed icon) của app nếu có, không thì đổi lớp trước sang tông màu nhấn.
     */
    private Bitmap renderThemed(AppInfo a) {
        int acc = iconAccent, bg = iconBg, n = iconPx;
        Bitmap b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        p.setColor(bg);
        c.drawCircle(n / 2f, n / 2f, n / 2f, p);
        p.setStyle(android.graphics.Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, n / 48f));
        p.setColor((acc & 0x00FFFFFF) | 0x59000000);
        c.drawCircle(n / 2f, n / 2f, n / 2f - p.getStrokeWidth(), p);

        Drawable d = a.info.getIcon(dpi);
        if (d == null) d = ctx.getPackageManager().getDefaultActivityIcon();
        Drawable glyph = d;
        boolean mono = false, adaptive = false;
        if (d instanceof android.graphics.drawable.AdaptiveIconDrawable) {
            android.graphics.drawable.AdaptiveIconDrawable ad = (android.graphics.drawable.AdaptiveIconDrawable) d;
            adaptive = true;
            if (android.os.Build.VERSION.SDK_INT >= 33 && ad.getMonochrome() != null) {
                glyph = ad.getMonochrome();
                mono = true;
            } else if (ad.getForeground() != null) {
                glyph = ad.getForeground();
            }
        }
        glyph = glyph.mutate();
        if (mono) {
            glyph.setColorFilter(new android.graphics.PorterDuffColorFilter(acc, android.graphics.PorterDuff.Mode.SRC_IN));
        } else {
            // đổi sang tông màu nhấn: độ sáng điểm ảnh → 45..100% màu nhấn, giữ độ trong suốt
            float ar = android.graphics.Color.red(acc) / 255f, ag = android.graphics.Color.green(acc) / 255f,
                    ab = android.graphics.Color.blue(acc) / 255f, k = .55f;
            float[] m = {
                    ar * k * .299f, ar * k * .587f, ar * k * .114f, 0, ar * 255 * .45f,
                    ag * k * .299f, ag * k * .587f, ag * k * .114f, 0, ag * 255 * .45f,
                    ab * k * .299f, ab * k * .587f, ab * k * .114f, 0, ab * 255 * .45f,
                    0, 0, 0, 1, 0};
            glyph.setColorFilter(new android.graphics.ColorMatrixColorFilter(m));
        }
        if (adaptive) {
            // lớp của biểu tượng thích ứng rộng 108/72: chừa 1/4 mỗi bên
            int e = Math.round(n * .25f);
            glyph.setBounds(-e, -e, n + e, n + e);
        } else {
            int e = Math.round(n * .17f);
            glyph.setBounds(e, e, n - e, n - e);
        }
        c.save();
        android.graphics.Path clip = new android.graphics.Path();
        clip.addCircle(n / 2f, n / 2f, n / 2f, android.graphics.Path.Direction.CW);
        c.clipPath(clip);
        glyph.draw(c);
        c.restore();
        return b;
    }
}
