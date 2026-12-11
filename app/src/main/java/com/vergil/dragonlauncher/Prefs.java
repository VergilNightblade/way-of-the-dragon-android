package com.vergil.dragonlauncher;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Cài đặt của launcher, lưu trong bộ nhớ riêng của app. */
final class Prefs {
    private Prefs() {}

    static final String THEME = "theme", WALL = "wall", CLOCK = "clock", LUNAR = "lunar", H24 = "h24",
            NOTIF = "notif", COLS = "cols", ICON = "icon", LABELS = "labels",
            HOME = "home", DOCK = "dock", HIDDEN = "hidden",
            LOCK = "lock", FPY = "fpy", HOME_ASKED = "home_asked",
            AOD = "aod", AOD_TIME = "aod_time", OVERLAY_ASKED = "overlay_asked",
            ICON_STYLE = "icon_style", SYNC_THEME = "sync_theme", LOCKED = "locked";

    static final int HOME_COLS = 4, HOME_ROWS = 5, DOCK_MAX = 5;

    static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("dragon", Context.MODE_PRIVATE);
    }

    static boolean bool(Context c, String k, boolean def) { return sp(c).getBoolean(k, def); }

    static int integer(Context c, String k, int def) { return sp(c).getInt(k, def); }

    static void put(Context c, String k, boolean v) { sp(c).edit().putBoolean(k, v).apply(); }

    static void put(Context c, String k, int v) { sp(c).edit().putInt(k, v).apply(); }

    static boolean has(Context c, String k) { return sp(c).contains(k); }

    static void remove(Context c, String... keys) {
        SharedPreferences.Editor e = sp(c).edit();
        for (String k : keys) e.remove(k);
        e.apply();
    }

    static List<String> list(Context c, String k) {
        String s = sp(c).getString(k, "");
        if (s == null || s.isEmpty()) return new ArrayList<>();
        return new ArrayList<>(Arrays.asList(s.split("\n")));
    }

    static void setList(Context c, String k, List<String> l) {
        sp(c).edit().putString(k, TextUtils.join("\n", l)).apply();
    }

    static int theme(Context c) { return integer(c, THEME, 0); }

    static int cols(Context c) { return integer(c, COLS, 4); }

    static int iconDp(Context c) {
        int[] v = {46, 54, 62};
        int i = integer(c, ICON, 1);
        return v[Math.max(0, Math.min(2, i))];
    }

    static boolean wall(Context c) { return bool(c, WALL, false); }

    static boolean labels(Context c) { return bool(c, LABELS, true); }
}
