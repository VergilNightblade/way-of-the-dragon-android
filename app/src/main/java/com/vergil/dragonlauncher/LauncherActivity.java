package com.vergil.dragonlauncher;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.ActivityOptions;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.LauncherApps;
import android.content.pm.ResolveInfo;
import android.content.pm.ShortcutInfo;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.AlarmClock;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.Space;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Dragon Launcher – màn hình chính.
 * Gồm: đồng hồ + ngày (dương & âm lịch), lưới ứng dụng ghim, dock, và menu ứng dụng vuốt lên.
 * Không thay đổi gì của hệ thống: chỉ mở app, mở trang thông tin/gỡ app của Android.
 */
public class LauncherActivity extends Activity {
    private static final int CTX_DRAWER = 0, CTX_HOME = 1, CTX_DOCK = 2;
    private static final String[] DAYS = {"Chủ Nhật", "Thứ Hai", "Thứ Ba", "Thứ Tư", "Thứ Năm", "Thứ Sáu", "Thứ Bảy"};

    private AppRepo repo;
    private LauncherApps la;
    private Theme th = Theme.ALL[0];
    private boolean wall;
    private int text, sub, iconPx;

    private SwipeFrame root, drawer;
    private PatternView bg;
    private LinearLayout home, clockBox, homeGrid, dock, drawerBox;
    private TextView greet, clock, date, lunar, more;
    private View accentBar, homePill, drawerPill;
    private EditText search;
    private GridView grid;
    private final AppAdapter adapter = new AppAdapter();
    private final List<AppInfo> filtered = new ArrayList<>();

    private float progress;
    private ValueAnimator anim;
    private BroadcastReceiver timeRx;
    private BroadcastReceiver screenRx;
    private final Runnable appsListener = this::onAppsChanged;

    // ------------------------------------------------------------------ vòng đời

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Window w = getWindow();
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) w.setNavigationBarContrastEnforced(false);
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
        } else {
            w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
        la = getSystemService(LauncherApps.class);
        repo = AppRepo.get(this);
        buildUi();
        setContentView(root);
        repo.addListener(appsListener);
        if (repo.isLoaded()) onAppsChanged();
        repo.load();
    }

    @Override
    protected void onStart() {
        super.onStart();
        timeRx = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) { updateClock(); }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        f.addAction(Intent.ACTION_DATE_CHANGED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(timeRx, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(timeRx, f);
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (timeRx != null) {
            try {
                unregisterReceiver(timeRx);
            } catch (Exception ignored) {
            }
            timeRx = null;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyAll();
        LockService.sync(this);
        // máy không còn khoá Samsung mà đang ở trạng thái khoá (vd. bấm Home, khởi động lại): hiện khoá Dragon
        android.app.KeyguardManager km = getSystemService(android.app.KeyguardManager.class);
        if (Prefs.bool(this, Prefs.LOCK, true) && Prefs.bool(this, Prefs.LOCKED, false) && !LockActivity.visible
                && km != null && !km.isKeyguardSecure() && HomeRole.isDefault(this)) {
            LockService.show(this, false, false);
            return;
        }
        if (!maybeOfferHome()) maybeAskOverlay();
    }

    @Override
    protected void onDestroy() {
        repo.removeListener(appsListener);
        if (screenRx != null) {
            try {
                unregisterReceiver(screenRx);
            } catch (Exception ignored) {
            }
            screenRx = null;
        }
        super.onDestroy();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // Bấm nút Home khi đang ở launcher: đóng menu ứng dụng
        if (progress > 0f) animateTo(0f);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (progress > 0f) animateTo(0f);
    }

    // ------------------------------------------------------------------ giao diện

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView tv(float sp, String family, int style) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTypeface(Typeface.create(family, style));
        return t;
    }

    private static GradientDrawable round(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        return g;
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    private void buildUi() {
        root = new SwipeFrame(this);
        bg = new PatternView(this);
        root.addView(bg, new FrameLayout.LayoutParams(-1, -1));

        // ---- Màn hình chính
        home = new LinearLayout(this);
        home.setOrientation(LinearLayout.VERTICAL);

        clockBox = new LinearLayout(this);
        clockBox.setOrientation(LinearLayout.VERTICAL);
        clockBox.setPadding(dp(28), dp(40), dp(28), 0);
        greet = tv(13, "sans-serif-medium", Typeface.NORMAL);
        greet.setLetterSpacing(0.14f);
        clock = tv(80, "sans-serif-thin", Typeface.NORMAL);
        clock.setIncludeFontPadding(false);
        clock.setLetterSpacing(-0.02f);
        date = tv(18, "sans-serif", Typeface.NORMAL);
        lunar = tv(14, "sans-serif", Typeface.NORMAL);
        accentBar = new View(this);
        clockBox.addView(greet);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, -2);
        cl.topMargin = dp(2);
        clockBox.addView(clock, cl);
        clockBox.addView(date);
        LinearLayout.LayoutParams ab = new LinearLayout.LayoutParams(dp(40), dp(3));
        ab.topMargin = dp(12);
        ab.bottomMargin = dp(10);
        clockBox.addView(accentBar, ab);
        clockBox.addView(lunar);
        clock.setOnClickListener(v -> startSafe(new Intent(AlarmClock.ACTION_SHOW_ALARMS)));
        View.OnClickListener cal = v -> startSafe(
                Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR));
        date.setOnClickListener(cal);
        lunar.setOnClickListener(cal);
        home.addView(clockBox, new LinearLayout.LayoutParams(-1, -2));

        homeGrid = new LinearLayout(this);
        homeGrid.setOrientation(LinearLayout.VERTICAL);
        homeGrid.setGravity(Gravity.BOTTOM);
        homeGrid.setPadding(dp(10), 0, dp(10), dp(6));
        home.addView(homeGrid, new LinearLayout.LayoutParams(-1, 0, 1f));

        homePill = new View(this);
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(dp(34), dp(4));
        pl.gravity = Gravity.CENTER_HORIZONTAL;
        pl.bottomMargin = dp(10);
        home.addView(homePill, pl);

        dock = new LinearLayout(this);
        dock.setOrientation(LinearLayout.HORIZONTAL);
        dock.setGravity(Gravity.CENTER);
        dock.setPadding(dp(6), dp(8), dp(6), dp(8));
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-1, -2);
        dl.setMargins(dp(14), 0, dp(14), dp(12));
        home.addView(dock, dl);
        root.addView(home, new FrameLayout.LayoutParams(-1, -1));

        // ---- Menu ứng dụng (vuốt lên)
        drawer = new SwipeFrame(this);
        drawerBox = new LinearLayout(this);
        drawerBox.setOrientation(LinearLayout.VERTICAL);
        drawerPill = new View(this);
        LinearLayout.LayoutParams dpl = new LinearLayout.LayoutParams(dp(34), dp(4));
        dpl.gravity = Gravity.CENTER_HORIZONTAL;
        dpl.topMargin = dp(10);
        drawerBox.addView(drawerPill, dpl);

        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        search = new EditText(this);
        search.setHint("Tìm ứng dụng");
        search.setSingleLine(true);
        search.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        search.setPadding(dp(18), dp(12), dp(18), dp(12));
        searchRow.addView(search, new LinearLayout.LayoutParams(0, -2, 1f));
        more = tv(24, "sans-serif-medium", Typeface.NORMAL);
        more.setText("⋮");
        more.setGravity(Gravity.CENTER);
        more.setContentDescription("Cài đặt launcher");
        more.setOnClickListener(v -> openSettings());
        searchRow.addView(more, new LinearLayout.LayoutParams(dp(44), dp(48)));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2);
        sl.setMargins(dp(16), dp(12), dp(8), dp(6));
        drawerBox.addView(searchRow, sl);

        grid = new GridView(this);
        grid.setVerticalSpacing(dp(10));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setSelector(new ColorDrawable(Color.TRANSPARENT));
        grid.setClipToPadding(false);
        grid.setVerticalScrollBarEnabled(false);
        grid.setPadding(dp(8), dp(6), dp(8), dp(16));
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((p, v, pos, id) -> {
            if (pos < filtered.size()) launch(filtered.get(pos), v);
        });
        grid.setOnItemLongClickListener((p, v, pos, id) -> {
            if (pos < filtered.size()) showMenu(filtered.get(pos), v, CTX_DRAWER);
            return true;
        });
        drawerBox.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1f));
        drawer.addView(drawerBox, new FrameLayout.LayoutParams(-1, -1));
        drawer.setVisibility(View.INVISIBLE);
        root.addView(drawer, new FrameLayout.LayoutParams(-1, -1));

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable e) { filter(); }
        });
        search.setOnEditorActionListener((v, action, e) -> {
            if (!filtered.isEmpty()) launch(filtered.get(0), search);
            return true;
        });

        // ---- Cử chỉ
        root.setCallbacks(new SwipeFrame.Callbacks() {
            @Override
            public boolean canStart(float dy) { return progress == 0f && !animating(); }

            @Override
            public void onDrag(float dy) {
                setProgress(dy < 0 ? Math.min(1f, -dy / height()) : 0f);
            }

            @Override
            public void onRelease(float dy, float vy) {
                if (dy < 0) {
                    animateTo(vy < -dp(450) || progress > 0.25f ? 1f : 0f);
                } else if (dy > dp(40) && Prefs.bool(LauncherActivity.this, Prefs.NOTIF, true)) {
                    expandNotifications();
                }
            }
        });
        root.setOnEmptyLongPress(() -> {
            if (progress == 0f) openSettings();
        });
        drawer.setCallbacks(new SwipeFrame.Callbacks() {
            @Override
            public boolean canStart(float dy) {
                return dy > 0 && progress == 1f && !animating() && !grid.canScrollVertically(-1);
            }

            @Override
            public void onDrag(float dy) {
                hideKeyboard();
                setProgress(1f - Math.max(0f, dy) / height());
            }

            @Override
            public void onRelease(float dy, float vy) {
                animateTo(vy > dp(450) || progress < 0.75f ? 0f : 1f);
            }
        });

        // ---- Tràn viền: chừa chỗ cho thanh trạng thái / điều hướng / bàn phím
        root.setOnApplyWindowInsetsListener((v, ins) -> {
            int top, bot, ime = 0;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets s = ins.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout());
                top = s.top;
                bot = s.bottom;
                ime = ins.getInsets(WindowInsets.Type.ime()).bottom;
            } else {
                top = ins.getSystemWindowInsetTop();
                bot = ins.getSystemWindowInsetBottom();
            }
            home.setPadding(0, top, 0, bot);
            drawerBox.setPadding(0, top, 0, 0);
            grid.setPadding(dp(8), dp(6), dp(8), Math.max(bot, ime) + dp(16));
            return ins;
        });
    }

    private float height() {
        return Math.max(1, root.getHeight());
    }

    private boolean animating() {
        return anim != null && anim.isRunning();
    }

    // ------------------------------------------------------------------ áp dụng cài đặt

    private void applyAll() {
        th = Theme.get(Prefs.theme(this));
        wall = Prefs.wall(this);
        Window w = getWindow();
        if (wall) w.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
        else w.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
        bg.setTheme(th, wall);

        text = wall ? Color.WHITE : th.text;
        sub = wall ? 0xE6FFFFFF : th.sub;
        greet.setTextColor(wall ? 0xCCFFFFFF : th.accent);
        clock.setTextColor(text);
        date.setTextColor(text);
        lunar.setTextColor(sub);
        for (TextView t : new TextView[]{greet, clock, date, lunar}) {
            if (wall) t.setShadowLayer(dp(6), 0, dp(1), 0x80000000);
            else t.setShadowLayer(0, 0, 0, 0);
        }
        accentBar.setBackground(round(wall ? Color.WHITE : th.accent, dp(2)));
        boolean showClock = Prefs.bool(this, Prefs.CLOCK, true);
        clockBox.setVisibility(showClock ? View.VISIBLE : View.GONE);
        boolean showLunar = Prefs.bool(this, Prefs.LUNAR, true);
        lunar.setVisibility(showLunar ? View.VISIBLE : View.GONE);
        accentBar.setVisibility(showLunar ? View.VISIBLE : View.INVISIBLE);
        dock.setBackground(round(wall ? 0x40000000 : withAlpha(th.text, 0x16), dp(30)));
        homePill.setBackground(round(withAlpha(text, 0x80), dp(2)));

        int dText = wall ? Color.WHITE : th.text;
        drawer.setBackgroundColor(wall ? 0xE60E1012 : th.panel);
        drawerPill.setBackground(round(withAlpha(dText, 0x66), dp(2)));
        search.setTextColor(dText);
        search.setHintTextColor(withAlpha(dText, 0x8C));
        search.setBackground(round(withAlpha(dText, 0x1A), dp(26)));
        more.setTextColor(dText);

        boolean lightBars = !wall && th.light;
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = w.getInsetsController();
            if (c != null) {
                int m = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                c.setSystemBarsAppearance(lightBars ? m : 0, m);
            }
        } else {
            int f = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
            if (lightBars) f |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            w.getDecorView().setSystemUiVisibility(f);
        }

        repo.setStyle(Prefs.integer(this, Prefs.ICON_STYLE, 0), th);
        iconPx = dp(Prefs.iconDp(this));
        grid.setNumColumns(Prefs.cols(this));
        renderHome();
        renderDock();
        updateClock();
        filter();
    }

    private void onAppsChanged() {
        ensureDefaults();
        renderHome();
        renderDock();
        filter();
    }

    // ------------------------------------------------------------------ đồng hồ

    private void updateClock() {
        Calendar c = Calendar.getInstance();
        int h = c.get(Calendar.HOUR_OF_DAY), mi = c.get(Calendar.MINUTE);
        if (Prefs.bool(this, Prefs.H24, true)) {
            clock.setText(String.format(Locale.US, "%02d:%02d", h, mi));
        } else {
            int h12 = h % 12 == 0 ? 12 : h % 12;
            clock.setText(String.format(Locale.US, "%d:%02d", h12, mi));
        }
        int d = c.get(Calendar.DAY_OF_MONTH), m = c.get(Calendar.MONTH) + 1, y = c.get(Calendar.YEAR);
        date.setText(DAYS[c.get(Calendar.DAY_OF_WEEK) - 1] + ", " + d + " tháng " + m + (h24() ? "" : (h < 12 ? " · Sáng" : " · Chiều")));
        String g;
        if (h < 5) g = "ĐÊM KHUYA";
        else if (h < 11) g = "CHÀO BUỔI SÁNG";
        else if (h < 13) g = "BUỔI TRƯA";
        else if (h < 18) g = "CHÀO BUỔI CHIỀU";
        else g = "CHÀO BUỔI TỐI";
        greet.setText(g);
        int[] l = LunarCal.solarToLunar(d, m, y, 7.0);
        lunar.setText("Âm lịch " + l[0] + "/" + l[1] + (l[3] == 1 ? " nhuận" : "")
                + " · Năm " + LunarCal.canChiYear(l[2]));
    }

    private boolean h24() {
        return Prefs.bool(this, Prefs.H24, true);
    }

    // ------------------------------------------------------------------ màn hình chính & dock

    private Cell cell(AppInfo a, int ctx, int size, boolean labels) {
        Cell c = new Cell(this);
        c.bind(a, size, labels, text, wall);
        c.setOnClickListener(v -> launch(a, c.icon));
        c.setOnLongClickListener(v -> {
            showMenu(a, c, ctx);
            return true;
        });
        return c;
    }

    private void renderHome() {
        homeGrid.removeAllViews();
        if (!repo.isLoaded()) return;
        List<AppInfo> items = repo.resolve(Prefs.list(this, Prefs.HOME));
        int cols = Prefs.HOME_COLS;
        if (items.isEmpty()) {
            TextView t = tv(14, "sans-serif", Typeface.NORMAL);
            t.setText("Vuốt lên để mở menu ứng dụng.\nNhấn giữ một ứng dụng → \"Thêm vào màn hình chính\".");
            t.setTextColor(sub);
            t.setGravity(Gravity.CENTER);
            t.setLineSpacing(0, 1.25f);
            homeGrid.addView(t, new LinearLayout.LayoutParams(-1, -2));
            return;
        }
        boolean labels = Prefs.labels(this);
        LinearLayout row = null;
        for (int i = 0; i < items.size(); i++) {
            if (i % cols == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
                rl.bottomMargin = dp(6);
                homeGrid.addView(row, rl);
            }
            row.addView(cell(items.get(i), CTX_HOME, iconPx, labels), new LinearLayout.LayoutParams(0, -2, 1f));
        }
        int rem = items.size() % cols;
        if (rem != 0 && row != null) {
            for (int k = 0; k < cols - rem; k++) row.addView(new Space(this), new LinearLayout.LayoutParams(0, 1, 1f));
        }
    }

    private void renderDock() {
        dock.removeAllViews();
        if (!repo.isLoaded()) return;
        List<AppInfo> items = repo.resolve(Prefs.list(this, Prefs.DOCK));
        if (items.isEmpty()) {
            TextView t = tv(13, "sans-serif", Typeface.NORMAL);
            t.setText("Dock trống · thêm ứng dụng từ menu");
            t.setTextColor(sub);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(14), 0, dp(14));
            dock.addView(t, new LinearLayout.LayoutParams(-1, -2));
            return;
        }
        for (AppInfo a : items) {
            dock.addView(cell(a, CTX_DOCK, dp(52), false), new LinearLayout.LayoutParams(0, -2, 1f));
        }
    }

    /** Lần chạy đầu: tự điền dock và vài ứng dụng quen thuộc. */
    private void ensureDefaults() {
        if (Prefs.has(this, Prefs.DOCK) || !repo.isLoaded() || repo.apps().isEmpty()) return;
        List<String> dockL = new ArrayList<>();
        addResolved(dockL, new Intent(Intent.ACTION_DIAL));
        addResolved(dockL, Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING));
        addResolved(dockL, Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER));
        addResolved(dockL, new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA));
        List<String> homeL = new ArrayList<>();
        String[] pkgs = {"com.zing.zalo", "com.google.android.youtube", "com.sec.android.gallery3d",
                "com.google.android.gm", "com.samsung.android.calendar", "com.sec.android.app.clockpackage",
                "com.google.android.apps.maps", "com.android.vending", "com.sec.android.app.myfiles",
                "com.vergil.wayofthedragon", "com.android.settings", "com.samsung.android.app.notes"};
        for (String p : pkgs) {
            AppInfo a = repo.byPackage(p);
            if (a != null && !dockL.contains(a.key) && !homeL.contains(a.key) && homeL.size() < 12) homeL.add(a.key);
        }
        Prefs.setList(this, Prefs.DOCK, dockL);
        Prefs.setList(this, Prefs.HOME, homeL);
    }

    private void addResolved(List<String> out, Intent i) {
        try {
            ResolveInfo r = getPackageManager().resolveActivity(i, 0);
            if (r == null || r.activityInfo == null) return;
            AppInfo a = repo.byPackage(r.activityInfo.packageName);
            if (a != null && !out.contains(a.key) && out.size() < Prefs.DOCK_MAX) out.add(a.key);
        } catch (Exception ignored) {
        }
    }

    // ------------------------------------------------------------------ menu ứng dụng

    private void setProgress(float p) {
        boolean wasOpen = progress > 0f;
        progress = p;
        float h = height();
        drawer.setVisibility(p > 0f ? View.VISIBLE : View.INVISIBLE);
        drawer.setTranslationY((1f - p) * h);
        drawer.setAlpha(Math.min(1f, 0.35f + p));
        home.setAlpha(1f - p);
        home.setTranslationY(-p * dp(70));
        if (p == 0f && wasOpen) onDrawerClosed();
    }

    private void animateTo(float target) {
        if (anim != null) anim.cancel();
        if (target == 0f) hideKeyboard();
        anim = ValueAnimator.ofFloat(progress, target);
        anim.setDuration((long) (180 + 200 * Math.abs(target - progress)));
        anim.setInterpolator(new DecelerateInterpolator(1.8f));
        anim.addUpdateListener(a -> setProgress((float) a.getAnimatedValue()));
        anim.start();
    }

    private void onDrawerClosed() {
        if (search.getText().length() > 0) search.setText("");
        search.clearFocus();
        grid.setSelection(0);
    }

    private void hideKeyboard() {
        InputMethodManager imm = getSystemService(InputMethodManager.class);
        if (imm != null) imm.hideSoftInputFromWindow(search.getWindowToken(), 0);
    }

    private void filter() {
        String q = AppInfo.norm(search.getText().toString().trim());
        Set<String> hidden = new HashSet<>(Prefs.list(this, Prefs.HIDDEN));
        filtered.clear();
        if (q.isEmpty()) {
            for (AppInfo a : repo.apps()) if (!hidden.contains(a.key)) filtered.add(a);
        } else {
            List<AppInfo> rest = new ArrayList<>();
            for (AppInfo a : repo.apps()) {
                if (a.norm.startsWith(q) || a.norm.contains(" " + q)) filtered.add(a);
                else if (a.norm.contains(q) || a.pkg.contains(q)) rest.add(a);
            }
            filtered.addAll(rest);
        }
        adapter.notifyDataSetChanged();
    }

    private class AppAdapter extends BaseAdapter {
        @Override public int getCount() { return filtered.size(); }
        @Override public Object getItem(int i) { return filtered.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int i, View v, ViewGroup parent) {
            Cell c = v instanceof Cell ? (Cell) v : new Cell(LauncherActivity.this);
            c.bind(filtered.get(i), iconPx, Prefs.labels(LauncherActivity.this),
                    wall ? Color.WHITE : th.text, false);
            return c;
        }
    }

    // ------------------------------------------------------------------ hành động

    private void launch(AppInfo a, View from) {
        try {
            int[] loc = new int[2];
            from.getLocationOnScreen(loc);
            Rect r = new Rect(loc[0], loc[1], loc[0] + from.getWidth(), loc[1] + from.getHeight());
            Bundle opts = ActivityOptions.makeScaleUpAnimation(from, 0, 0, from.getWidth(), from.getHeight()).toBundle();
            la.startMainActivity(a.cn, a.user, r, opts);
        } catch (Exception e) {
            toast("Không mở được " + a.label);
        }
    }

    private void startSafe(Intent i) {
        try {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            toast("Không tìm thấy ứng dụng phù hợp");
        }
    }

    private void openSettings() {
        startActivity(new Intent(this, SettingsActivity.class));
    }

    // ------------------------------------------------------------------ thay launcher hiện tại

    /** Lần đầu mở Dragon khi nó chưa là màn hình chính: hỏi có muốn thay launcher hiện tại không. */
    private boolean maybeOfferHome() {
        if (Prefs.bool(this, Prefs.HOME_ASKED, false) || HomeRole.isDefault(this)) return false;
        Prefs.put(this, Prefs.HOME_ASKED, true);
        String cur = HomeRole.currentName(this);
        root.postDelayed(() -> {
            if (isFinishing()) return;
            new android.app.AlertDialog.Builder(this, th.light
                    ? android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
                    : android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("Thay launcher hiện tại?")
                    .setMessage((cur != null ? "Máy đang dùng " + cur + ". " : "")
                            + "Đặt Dragon Launcher làm màn hình chính: bấm phím Home sẽ về Dragon. "
                            + "Muốn quay lại launcher cũ lúc nào cũng được, trong Cài đặt của Dragon.")
                    .setNegativeButton("Để sau", null)
                    .setPositiveButton("Thay launcher", (d, w) -> HomeRole.request(this))
                    .show();
        }, 600);
        return true;
    }

    /** Màn hình khoá / AOD Dragon cần quyền "Hiện trên ứng dụng khác" để tự bật khi tắt màn hình. */
    private void maybeAskOverlay() {
        if (!Prefs.bool(this, Prefs.LOCK, true) || !HomeRole.isDefault(this) || LockService.canShow(this)) return;
        if (Prefs.bool(this, Prefs.OVERLAY_ASKED, false)) return;
        Prefs.put(this, Prefs.OVERLAY_ASKED, true);
        root.postDelayed(() -> {
            if (isFinishing()) return;
            new android.app.AlertDialog.Builder(this, th.light
                    ? android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
                    : android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("Cho phép AOD Dragon tự hiện")
                    .setMessage("Để AOD và màn hình khoá Dragon tự bật khi tắt màn hình, Android cần quyền "
                            + "\"Hiện trên ứng dụng khác\" cho Dragon Launcher. Dragon chỉ dùng quyền này để mở màn hình khoá của mình.")
                    .setNegativeButton("Để sau", null)
                    .setNeutralButton("Danh sách kiểm tra", (d, w) -> openSettings())
                    .setPositiveButton("Cấp quyền", (d, w) -> openOverlaySettings(this))
                    .show();
        }, 700);
    }

    static void openOverlaySettings(android.app.Activity a) {
        Toast.makeText(a, "Bật \"Cho phép hiện trên ứng dụng khác\" cho Dragon Launcher", Toast.LENGTH_LONG).show();
        try {
            a.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + a.getPackageName())));
        } catch (Exception e) {
            try {
                a.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
            } catch (Exception ignored) {
            }
        }
    }

    @SuppressWarnings("deprecation")
    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        HomeRole.onResult(this, req);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    /** Vuốt xuống trên màn hình chính → mở bảng thông báo (như One UI). */
    private void expandNotifications() {
        try {
            Object sbs = getSystemService("statusbar");
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(sbs);
        } catch (Throwable ignored) {
        }
    }

    private List<ShortcutInfo> shortcuts(AppInfo a) {
        try {
            if (!la.hasShortcutHostPermission()) return Collections.emptyList();
            LauncherApps.ShortcutQuery q = new LauncherApps.ShortcutQuery();
            q.setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC
                    | LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST);
            q.setPackage(a.pkg);
            q.setActivity(a.cn);
            List<ShortcutInfo> r = la.getShortcuts(q, a.user);
            if (r == null) return Collections.emptyList();
            List<ShortcutInfo> list = new ArrayList<>(r);
            list.sort(Comparator.comparingInt(ShortcutInfo::getRank));
            return list.size() > 4 ? new ArrayList<>(list.subList(0, 4)) : list;
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    private void showMenu(AppInfo a, View anchor, int ctx) {
        Context wrap = new ContextThemeWrapper(this, th.light && !wall
                ? android.R.style.Theme_DeviceDefault_Light : android.R.style.Theme_DeviceDefault);
        PopupMenu pm = new PopupMenu(wrap, anchor, Gravity.CENTER_HORIZONTAL);
        Menu m = pm.getMenu();
        List<ShortcutInfo> scs = shortcuts(a);
        for (int i = 0; i < scs.size(); i++) {
            CharSequence l = scs.get(i).getShortLabel();
            m.add(0, 100 + i, i, l == null ? "Lối tắt" : l);
        }
        List<String> homeL = Prefs.list(this, Prefs.HOME);
        List<String> dockL = Prefs.list(this, Prefs.DOCK);
        if (ctx == CTX_DRAWER) {
            if (!homeL.contains(a.key)) m.add(1, 1, 10, "Thêm vào màn hình chính");
            if (!dockL.contains(a.key)) m.add(1, 2, 11, "Thêm vào dock");
            if (search.getText().length() == 0) m.add(1, 3, 12, "Ẩn khỏi menu");
        } else {
            m.add(1, 4, 10, "Chuyển sang trái");
            m.add(1, 5, 11, "Chuyển sang phải");
            m.add(1, 6, 12, ctx == CTX_HOME ? "Gỡ khỏi màn hình chính" : "Gỡ khỏi dock");
        }
        m.add(2, 7, 20, "Thông tin ứng dụng");
        if (!a.system) m.add(2, 8, 21, "Gỡ cài đặt");

        pm.setOnMenuItemClickListener(it -> {
            int id = it.getItemId();
            String listKey = ctx == CTX_DOCK ? Prefs.DOCK : Prefs.HOME;
            List<String> l = ctx == CTX_DOCK ? dockL : homeL;
            if (id >= 100) {
                try {
                    la.startShortcut(scs.get(id - 100), null, null);
                } catch (Exception e) {
                    toast("Không mở được lối tắt");
                }
            } else if (id == 1) {
                if (homeL.size() >= Prefs.HOME_COLS * Prefs.HOME_ROWS) {
                    toast("Màn hình chính đã đầy (" + Prefs.HOME_COLS * Prefs.HOME_ROWS + " ứng dụng)");
                } else {
                    homeL.add(a.key);
                    Prefs.setList(this, Prefs.HOME, homeL);
                    renderHome();
                    toast("Đã thêm " + a.label + " vào màn hình chính");
                }
            } else if (id == 2) {
                if (dockL.size() >= Prefs.DOCK_MAX) {
                    toast("Dock tối đa " + Prefs.DOCK_MAX + " ứng dụng");
                } else {
                    dockL.add(a.key);
                    Prefs.setList(this, Prefs.DOCK, dockL);
                    renderDock();
                    toast("Đã thêm " + a.label + " vào dock");
                }
            } else if (id == 3) {
                List<String> hid = Prefs.list(this, Prefs.HIDDEN);
                if (!hid.contains(a.key)) hid.add(a.key);
                Prefs.setList(this, Prefs.HIDDEN, hid);
                filter();
                toast("Đã ẩn " + a.label + ". Hiện lại trong Cài đặt.");
            } else if (id == 4 || id == 5) {
                int i = l.indexOf(a.key), j = id == 4 ? i - 1 : i + 1;
                if (i >= 0 && j >= 0 && j < l.size()) {
                    Collections.swap(l, i, j);
                    Prefs.setList(this, listKey, l);
                    if (ctx == CTX_DOCK) renderDock();
                    else renderHome();
                }
            } else if (id == 6) {
                l.remove(a.key);
                Prefs.setList(this, listKey, l);
                if (ctx == CTX_DOCK) renderDock();
                else renderHome();
            } else if (id == 7) {
                try {
                    la.startAppDetailsActivity(a.cn, a.user, null, null);
                } catch (Exception e) {
                    toast("Không mở được thông tin ứng dụng");
                }
            } else if (id == 8) {
                Intent i = new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + a.pkg));
                i.putExtra(Intent.EXTRA_USER, a.user);
                startSafe(i);
            }
            return true;
        });
        pm.show();
    }
}
