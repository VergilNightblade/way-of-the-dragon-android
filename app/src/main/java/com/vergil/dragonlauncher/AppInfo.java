package com.vergil.dragonlauncher;

import android.content.ComponentName;
import android.content.pm.ApplicationInfo;
import android.content.pm.LauncherActivityInfo;
import android.os.Process;
import android.os.UserHandle;

import java.text.Normalizer;
import java.util.Locale;

/** Một ứng dụng hiện trong menu (một activity khởi chạy, theo từng hồ sơ người dùng). */
final class AppInfo {
    final LauncherActivityInfo info;
    final ComponentName cn;
    final UserHandle user;
    final String pkg, label, norm, key;
    final boolean system, work;

    AppInfo(LauncherActivityInfo i, long userSerial) {
        info = i;
        cn = i.getComponentName();
        user = i.getUser();
        pkg = cn.getPackageName();
        CharSequence l = i.getLabel();
        label = l == null ? pkg : l.toString().trim();
        norm = norm(label);
        key = cn.flattenToShortString() + "#" + userSerial;
        ApplicationInfo ai = i.getApplicationInfo();
        system = (ai.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
        work = !Process.myUserHandle().equals(user);
    }

    /** Chữ thường, bỏ dấu tiếng Việt để tìm kiếm ("zalo" khớp "Zalo", "cai dat" khớp "Cài đặt"). */
    static String norm(String s) {
        String n = Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        return n.replace('đ', 'd');
    }
}
