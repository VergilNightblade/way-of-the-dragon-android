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
}
