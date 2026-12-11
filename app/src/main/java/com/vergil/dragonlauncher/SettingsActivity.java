package com.vergil.dragonlauncher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** Cài đặt: chủ đề, hình nền, màn hình chính, menu ứng dụng. */
public class SettingsActivity extends Activity {
    private Theme th;
    private ScrollView scroll;
    private int insetTop, insetBottom;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Window w = getWindow();
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 30) w.setDecorFitsSystemWindows(false);
        else w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        AppRepo.get(this).load();
        rebuild();
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private static GradientDrawable round(int color, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(r);
        return g;
    }

    private static int withAlpha(int c, int a) {
        return (c & 0x00FFFFFF) | (a << 24);
    }

    private TextView tv(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    private void rebuild() {
        th = Theme.get(Prefs.theme(this));
        int y = scroll == null ? 0 : scroll.getScrollY();
        scroll = new ScrollView(this);
        scroll.setBackgroundColor(th.bottom);
        scroll.setClipToPadding(false);
        scroll.setFillViewport(true);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(12), dp(20), dp(28));
        scroll.addView(box);

        TextView title = tv("Cài đặt", 30, th.text, false);
        title.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        box.addView(title);
        box.addView(tv("Dragon Launcher · phiên bản 1.0", 13, th.sub, false));

        // ---- Chủ đề
        section(box, "Chủ đề");
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipToPadding(false);
        LinearLayout cards = new LinearLayout(this);
        cards.setOrientation(LinearLayout.HORIZONTAL);
        hs.addView(cards);
        for (int i = 0; i < Theme.ALL.length; i++) cards.addView(themeCard(i));
        box.addView(hs);

        // ---- Theme máy
        section(box, "Theme máy");
        LinearLayout gt = group(box);
        action(gt, "Áp dụng theme Dragon cho cả máy",
                "Hình nền màn hình chính theo chủ đề đang chọn, hình nền khoá đen tuyền. One UI lấy màu hình nền cho thanh thông báo, Cài đặt, bàn phím.",
                v -> new AlertDialog.Builder(this, dialogTheme())
                        .setTitle("Áp theme " + th.name + " cho máy?")
                        .setMessage("Hình nền màn hình chính và màn hình khoá hiện tại sẽ được thay. Muốn đổi lại thì chọn hình nền khác trong Cài đặt của Samsung.")
                        .setNegativeButton("Huỷ", null)
                        .setPositiveButton("Áp dụng", (d, w) -> {
                            Prefs.put(this, Prefs.SYNC_THEME, true);
                            ThemeSync.apply(this, false);
                            rebuild();
                        })
                        .show());
        toggle(gt, "Đổi theo khi đổi chủ đề", "Chọn chủ đề Dragon khác thì hình nền máy đổi theo",
                Prefs.SYNC_THEME, false);
        choice(gt, "Biểu tượng ứng dụng", new String[]{"Gốc", "Theo chủ đề"}, new int[]{0, 1}, Prefs.ICON_STYLE, 0);
        action(gt, "Bảng màu hệ thống theo hình nền",
                "Samsung: Hình nền và phong cách → Bảng màu → chọn bảng màu lấy từ hình nền",
                v -> ThemeSync.openPalette(this));

        // ---- Hình nền
        section(box, "Hình nền");
        LinearLayout g1 = group(box);
        toggle(g1, "Dùng hình nền của điện thoại", "Hiện hình nền hệ thống thay cho hoa văn chủ đề",
                Prefs.WALL, false);
        action(g1, "Đổi hình nền…", "Mở trình chọn hình nền của điện thoại", v -> {
            try {
                startActivity(Intent.createChooser(new Intent(Intent.ACTION_SET_WALLPAPER), "Chọn hình nền"));
            } catch (Exception e) {
                toast("Không mở được trình chọn hình nền");
            }
        });

        // ---- Màn hình chính
        section(box, "Màn hình chính");
        LinearLayout g2 = group(box);
        toggle(g2, "Hiện đồng hồ và ngày", null, Prefs.CLOCK, true);
        toggle(g2, "Hiện ngày âm lịch", "Ví dụ: Âm lịch 3/11 · Năm Bính Ngọ", Prefs.LUNAR, true);
        toggle(g2, "Đồng hồ 24 giờ", null, Prefs.H24, true);
        toggle(g2, "Vuốt xuống để mở thông báo", null, Prefs.NOTIF, true);
        toggle(g2, "Hiện tên ứng dụng", null, Prefs.LABELS, true);

        // ---- Màn hình khoá
        // ---- Kiểm tra: mọi điều kiện để Dragon thay màn hình khoá / AOD của One UI
        section(box, "Thay màn hình khoá One UI: kiểm tra");
        LinearLayout gk = group(box);
        boolean isHome = HomeRole.isDefault(this);
        check(gk, isHome, "Dragon là launcher mặc định", "Bấm để thay launcher", v -> HomeRole.request(this));
        check(gk, LockService.canShow(this), "Quyền hiện trên ứng dụng khác",
                "Cho phép Dragon tự mở màn hình khoá khi tắt màn hình", v -> LauncherActivity.openOverlaySettings(this));
        check(gk, Diag.notifAllowed(this), "Quyền thông báo",
                "Cần cho đường dự phòng: thông báo toàn màn hình (không kêu, không hiện nội dung)", v -> askNotif());
        if (Build.VERSION.SDK_INT >= 34) {
            check(gk, Diag.fullScreenAllowed(this), "Quyền thông báo toàn màn hình",
                    "Cách ứng dụng báo thức hiện lên trên màn hình khoá", v -> {
                        try {
                            startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                                    android.net.Uri.parse("package:" + getPackageName())));
                        } catch (Exception e) {
                            openAppSettings();
                        }
                    });
        }
        android.os.PowerManager pm = getSystemService(android.os.PowerManager.class);
        check(gk, pm != null && pm.isIgnoringBatteryOptimizations(getPackageName()), "Pin: Không giới hạn",
                "Để Samsung không tắt dịch vụ nền của Dragon", v -> {
                    try {
                        startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                android.net.Uri.parse("package:" + getPackageName())));
                    } catch (Exception e) {
                        openAppSettings();
                    }
                });
        check(gk, LockService.running, "Dịch vụ nền đang chạy",
                isHome ? "Bấm để khởi động lại" : "Chỉ chạy khi Dragon là launcher mặc định", v -> {
                    LockService.sync(this);
                    getWindow().getDecorView().postDelayed(this::rebuild, 600);
                });
        Boolean sa = Diag.samsungAod(this);
        check(gk, sa == null || !sa, "AOD của Samsung đã tắt",
                sa == null ? "Không đọc được, hãy tự kiểm tra: Màn hình khoá và AOD → Always On Display: Tắt"
                        : "Màn hình khoá và AOD → Always On Display: Tắt",
                v -> HomeRole.openHomeSettingsRaw(this, android.provider.Settings.ACTION_SETTINGS,
                        "Màn hình khoá và AOD → tắt Always On Display"));
        android.app.KeyguardManager km = getSystemService(android.app.KeyguardManager.class);
        boolean secure = km != null && km.isKeyguardSecure();
        action(gk, secure ? "Khoá Samsung: đang bật (vân tay / PIN)" : "Khoá Samsung: Không có / Vuốt",
                secure ? "Màn hình khoá Samsung sẽ thoáng hiện khi mở khoá. Muốn chỉ dùng Dragon: Màn hình khoá và AOD → Kiểu khoá màn hình → Không có."
                        : "Dragon tự khoá máy. Nên đặt Mã Dragon bên dưới vì vân tay không còn được kiểm tra.",
                v -> HomeRole.openHomeSettingsRaw(this, android.provider.Settings.ACTION_SECURITY_SETTINGS,
                        "Màn hình khoá và AOD → Kiểu khoá màn hình"));
        if (!secure) {
            check(gk, PinCode.enabled(this), "Mã Dragon",
                    "Chưa đặt: ai giữ biểu tượng vân tay cũng mở được máy. Bấm để đặt.", v -> pinDialog());
        }
        action(gk, "Nhật ký màn hình khoá", "Xem lần tắt màn hình gần nhất Dragon đã làm gì", v -> showDiag());

        section(box, "Màn hình khoá");
        LinearLayout gl = group(box);
        toggle(gl, "Màn hình khoá Dragon",
                "Thay màn hình khoá One UI khi Dragon là launcher mặc định: giờ điện tử, ngày dương/âm, vòng sạc, vân tay. Mở khoá thật vẫn do Samsung (vân tay, mã PIN) kiểm tra.",
                Prefs.LOCK, true);
        toggle(gl, "AOD Dragon",
                "Thay Always On Display của Samsung: tắt màn hình vẫn hiện giờ, ngày, vòng sạc ở độ sáng rất thấp. Chạm để bật màn hình khoá. Tốn pin hơn AOD gốc.",
                Prefs.AOD, true);
        choice(gl, "Hiện AOD", new String[]{"Luôn", "10 ph", "1 ph"}, new int[]{0, 10, 1}, Prefs.AOD_TIME, 0);
        action(gl, "Xem thử AOD", "Chạm để chuyển sang màn hình khoá, giữ vân tay để thoát", v -> {
            Intent i = new Intent(this, LockActivity.class);
            i.putExtra(LockActivity.EXTRA_PREVIEW, true);
            i.putExtra(LockActivity.EXTRA_AOD, true);
            startActivity(i);
        });
        action(gl, "Tắt AOD và màn hình khoá trang trí của Samsung",
                "Cài đặt → Màn hình khoá và AOD → tắt Always On Display, để không chồng lên AOD Dragon. Giữ nguyên kiểu khoá vân tay/mã PIN.",
                v -> HomeRole.openHomeSettingsRaw(this, android.provider.Settings.ACTION_SETTINGS,
                        "Vào Màn hình khoá và AOD → tắt Always On Display"));
        action(gl, "Xem thử màn hình khoá", "Nhấn giữ vân tay để thoát", v -> {
            Intent i = new Intent(this, LockActivity.class);
            i.putExtra(LockActivity.EXTRA_PREVIEW, true);
            startActivity(i);
        });
        action(gl, "Chỉnh vị trí vân tay", "Dời biểu tượng ▲▼ cho trùng cảm biến dưới màn hình", v -> {
            Intent i = new Intent(this, LockActivity.class);
            i.putExtra(LockActivity.EXTRA_CALIB, true);
            startActivity(i);
        });

        // ---- Menu ứng dụng
        section(box, "Menu ứng dụng");
        LinearLayout g3 = group(box);
        choice(g3, "Số cột", new String[]{"4", "5", "6"}, new int[]{4, 5, 6}, Prefs.COLS, 4);
        choice(g3, "Cỡ biểu tượng", new String[]{"Nhỏ", "Vừa", "Lớn"}, new int[]{0, 1, 2}, Prefs.ICON, 1);
        int nHidden = Prefs.list(this, Prefs.HIDDEN).size();
        action(g3, "Ứng dụng đã ẩn", nHidden == 0 ? "Chưa ẩn ứng dụng nào" : nHidden + " ứng dụng đang ẩn",
                v -> hiddenDialog());

        // ---- Hệ thống
        section(box, "Hệ thống");
        LinearLayout g4 = group(box);
        if (HomeRole.isDefault(this)) {
            action(g4, "Dragon Launcher đang là màn hình chính ✓",
                    "Muốn quay lại One UI Home hay dùng launcher khác: bấm vào đây rồi chọn lại.",
                    v -> HomeRole.openHomeSettings(this, "Chọn launcher muốn dùng (vd. One UI Home)"));
        } else {
            String cur = HomeRole.currentName(this);
            action(g4, "Thay launcher hiện tại bằng Dragon",
                    (cur != null ? "Đang dùng: " + cur + ". " : "")
                            + "Bấm để đặt Dragon Launcher làm màn hình chính mặc định.",
                    v -> HomeRole.request(this));
        }
        action(g4, "Khôi phục bố cục mặc định", "Xếp lại màn hình chính và dock như lúc mới cài", v ->
                new AlertDialog.Builder(this, dialogTheme())
                        .setTitle("Khôi phục bố cục?")
                        .setMessage("Màn hình chính và dock sẽ được xếp lại như lúc mới cài. Chủ đề và cài đặt khác giữ nguyên.")
                        .setNegativeButton("Huỷ", null)
                        .setPositiveButton("Khôi phục", (d, w) -> {
                            Prefs.remove(this, Prefs.HOME, Prefs.DOCK);
                            AppRepo.get(this).load();
                            toast("Đã khôi phục");
                        })
                        .show());

        TextView foot = tv("Launcher chỉ mở ứng dụng và các trang cài đặt của Android, không thay đổi hệ thống.",
                12, th.sub, false);
        foot.setPadding(dp(4), dp(20), dp(4), 0);
        box.addView(foot);

        scroll.setOnApplyWindowInsetsListener((v, ins) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets s = ins.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout());
                insetTop = s.top;
                insetBottom = s.bottom;
            } else {
                insetTop = ins.getSystemWindowInsetTop();
                insetBottom = ins.getSystemWindowInsetBottom();
            }
            v.setPadding(0, insetTop, 0, insetBottom);
            return ins;
        });
        scroll.setPadding(0, insetTop, 0, insetBottom);
        setContentView(scroll);
        final int keepY = y;
        scroll.post(() -> scroll.scrollTo(0, keepY));

        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) {
                int m = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                c.setSystemBarsAppearance(th.light ? m : 0, m);
            }
        } else {
            int f = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
            if (th.light) f |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            getWindow().getDecorView().setSystemUiVisibility(f);
        }
    }

    private void check(LinearLayout g, boolean ok, String title, String subtitle, View.OnClickListener l) {
        action(g, (ok ? "✓  " : "✗  ") + title, ok ? null : subtitle, ok ? v -> {} : l);
    }

    private void askNotif() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 11);
            return;
        }
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName()));
        } catch (Exception e) {
            openAppSettings();
        }
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        rebuild();
    }

    private void openAppSettings() {
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.parse("package:" + getPackageName())));
        } catch (Exception ignored) {
        }
    }

    /** Đặt / đổi / tắt Mã Dragon. Đổi hoặc tắt phải nhập mã cũ. */
    private void pinDialog() {
        if (PinCode.enabled(this)) {
            askPin("Nhập mã Dragon hiện tại", cur -> {
                if (!PinCode.check(this, cur)) {
                    int w = PinCode.waitSeconds();
                    toast(w > 0 ? "Sai 5 lần, chờ " + w + " giây" : "Sai mã");
                    return;
                }
                new AlertDialog.Builder(this, dialogTheme())
                        .setTitle("Mã Dragon")
                        .setItems(new String[]{"Đổi mã", "Tắt mã"}, (d, which) -> {
                            if (which == 0) newPin();
                            else {
                                PinCode.clear(this);
                                toast("Đã tắt Mã Dragon");
                                rebuild();
                            }
                        })
                        .show();
            });
        } else {
            newPin();
        }
    }

    private void newPin() {
        askPin("Mã Dragon mới (4–8 chữ số)", p1 -> {
            if (p1.length() < 4 || p1.length() > 8) {
                toast("Mã cần 4 đến 8 chữ số");
                return;
            }
            askPin("Nhập lại mã mới", p2 -> {
                if (!p1.equals(p2)) {
                    toast("Hai lần nhập không khớp");
                    return;
                }
                PinCode.set(this, p1);
                toast("Đã đặt Mã Dragon");
                rebuild();
            });
        });
    }

    private interface PinCb { void on(String pin); }

    private void askPin(String title, PinCb cb) {
        android.widget.EditText e = new android.widget.EditText(this);
        e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(8)});
        e.setGravity(Gravity.CENTER);
        e.setTextSize(22);
        FrameLayout wrap = new FrameLayout(this);
        wrap.setPadding(dp(24), dp(8), dp(24), 0);
        wrap.addView(e);
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(title)
                .setView(wrap)
                .setNegativeButton("Huỷ", null)
                .setPositiveButton("Tiếp", (d, w) -> cb.on(e.getText().toString().trim()))
                .show();
        e.requestFocus();
    }

    private void showDiag() {
        List<String> l = Diag.lines(this);
        StringBuilder b = new StringBuilder();
        for (int i = l.size() - 1; i >= 0; i--) b.append(l.get(i)).append('\n');
        if (b.length() == 0) b.append("Chưa có gì. Tắt màn hình rồi bật lại, sau đó mở lại mục này.");
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle("Nhật ký (mới nhất ở trên)")
                .setMessage(b.toString())
                .setPositiveButton("Đóng", null)
                .show();
    }

    @Override
    protected void onPause() {
        super.onPause();
        LockService.sync(this);
    }

    @Override
    protected void onRestart() {
        super.onRestart();
        rebuild();   // cập nhật trạng thái launcher mặc định khi quay lại từ trang hệ thống
    }

    @SuppressWarnings("deprecation")
    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        HomeRole.onResult(this, req);
        rebuild();
    }

    private int dialogTheme() {
        return th.light ? android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
                : android.R.style.Theme_DeviceDefault_Dialog_Alert;
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private void section(LinearLayout box, String name) {
        TextView t = tv(name.toUpperCase(), 12, th.accent, true);
        t.setLetterSpacing(0.12f);
        t.setPadding(dp(4), dp(26), 0, dp(10));
        box.addView(t);
    }

    private LinearLayout group(LinearLayout box) {
        LinearLayout g = new LinearLayout(this);
        g.setOrientation(LinearLayout.VERTICAL);
        g.setBackground(round(withAlpha(th.text, 0x10), dp(20)));
        g.setPadding(0, dp(4), 0, dp(4));
        box.addView(g, new LinearLayout.LayoutParams(-1, -2));
        return g;
    }

    private LinearLayout row(LinearLayout g, String title, String subtitle) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(18), dp(14), dp(14), dp(14));
        r.setMinimumHeight(dp(56));
        android.content.res.TypedArray ta = obtainStyledAttributes(new int[]{android.R.attr.selectableItemBackground});
        r.setForeground(ta.getDrawable(0));
        ta.recycle();
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(tv(title, 16, th.text, false));
        if (subtitle != null) {
            TextView s = tv(subtitle, 13, th.sub, false);
            s.setPadding(0, dp(2), 0, 0);
            col.addView(s);
        }
        r.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        g.addView(r, new LinearLayout.LayoutParams(-1, -2));
        return r;
    }

    private void toggle(LinearLayout g, String title, String subtitle, String key, boolean def) {
        LinearLayout r = row(g, title, subtitle);
        Switch sw = new Switch(this);
        sw.setChecked(Prefs.bool(this, key, def));
        int[][] states = {{android.R.attr.state_checked}, {}};
        sw.setThumbTintList(new ColorStateList(states, new int[]{th.accent, withAlpha(th.text, 0xCC)}));
        sw.setTrackTintList(new ColorStateList(states, new int[]{withAlpha(th.accent, 0x80), withAlpha(th.text, 0x40)}));
        sw.setClickable(false);
        sw.setFocusable(false);
        r.addView(sw);
        r.setOnClickListener(v -> {
            boolean nv = !sw.isChecked();
            sw.setChecked(nv);
            Prefs.put(this, key, nv);
        });
    }

    private void action(LinearLayout g, String title, String subtitle, View.OnClickListener l) {
        LinearLayout r = row(g, title, subtitle);
        TextView chev = tv("›", 22, th.sub, false);
        chev.setPadding(dp(8), 0, dp(4), 0);
        r.addView(chev);
        r.setOnClickListener(l);
    }

    private void choice(LinearLayout g, String title, String[] labels, int[] values, String key, int def) {
        LinearLayout r = row(g, title, null);
        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setBackground(round(withAlpha(th.text, 0x14), dp(18)));
        seg.setPadding(dp(3), dp(3), dp(3), dp(3));
        int cur = Prefs.integer(this, key, def);
        List<TextView> opts = new ArrayList<>();
        for (int i = 0; i < labels.length; i++) {
            TextView o = tv(labels[i], 14, th.text, true);
            o.setGravity(Gravity.CENTER);
            o.setMinWidth(dp(44));
            o.setPadding(dp(10), dp(6), dp(10), dp(6));
            final int val = values[i];
            o.setTag(val);
            o.setOnClickListener(v -> {
                Prefs.put(this, key, val);
                paintSeg(opts, val);
            });
            opts.add(o);
            seg.addView(o);
        }
        paintSeg(opts, cur);
        r.addView(seg);
    }

    private void paintSeg(List<TextView> opts, int val) {
        for (TextView o : opts) {
            boolean on = ((int) o.getTag()) == val;
            o.setBackground(on ? round(th.accent, dp(15)) : null);
            o.setTextColor(on ? (th.light ? Color.WHITE : 0xFF0A0A0A) : th.text);
        }
    }

    private View themeCard(int i) {
        Theme t = Theme.ALL[i];
        boolean sel = i == Prefs.theme(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(0, 0, dp(12), 0);

        FrameLayout card = new FrameLayout(this);
        card.setBackground(round(t.bottom, dp(16)));
        card.setClipToOutline(true);
        PatternView pv = new PatternView(this);
        pv.setTheme(t, false);
        card.addView(pv, new FrameLayout.LayoutParams(-1, -1));
        TextView clk = tv("09:41", 20, t.text, false);
        clk.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
        clk.setPadding(dp(10), dp(14), 0, 0);
        card.addView(clk);
        View bar = new View(this);
        bar.setBackground(round(t.accent, dp(2)));
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(dp(16), dp(2));
        bl.setMargins(dp(11), dp(46), 0, 0);
        card.addView(bar, bl);
        if (sel) {
            GradientDrawable border = new GradientDrawable();
            border.setCornerRadius(dp(16));
            border.setStroke(dp(3), th.accent);
            card.setForeground(border);
        }
        col.addView(card, new LinearLayout.LayoutParams(dp(92), dp(160)));
        TextView name = tv(t.name, 13, sel ? th.accent : th.text, sel);
        name.setPadding(0, dp(8), 0, 0);
        col.addView(name);
        col.setOnClickListener(v -> {
            Prefs.put(this, Prefs.THEME, i);
            if (Prefs.bool(this, Prefs.SYNC_THEME, false)) ThemeSync.apply(this, true);
            rebuild();
        });
        return col;
    }

    private void hiddenDialog() {
        List<AppInfo> apps = AppRepo.get(this).apps();
        if (apps.isEmpty()) {
            toast("Đang tải danh sách ứng dụng, thử lại sau giây lát");
            return;
        }
        List<String> hidden = Prefs.list(this, Prefs.HIDDEN);
        String[] labels = new String[apps.size()];
        boolean[] checked = new boolean[apps.size()];
        for (int i = 0; i < apps.size(); i++) {
            AppInfo a = apps.get(i);
            labels[i] = a.label + (a.work ? " (Công việc)" : "");
            checked[i] = hidden.contains(a.key);
        }
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle("Chọn ứng dụng cần ẩn khỏi menu")
                .setMultiChoiceItems(labels, checked, (d, w, on) -> checked[w] = on)
                .setNegativeButton("Huỷ", null)
                .setPositiveButton("Lưu", (d, w) -> {
                    List<String> out = new ArrayList<>();
                    for (int i = 0; i < apps.size(); i++) if (checked[i]) out.add(apps.get(i).key);
                    Prefs.setList(this, Prefs.HIDDEN, out);
                    rebuild();
                })
                .show();
    }
}
