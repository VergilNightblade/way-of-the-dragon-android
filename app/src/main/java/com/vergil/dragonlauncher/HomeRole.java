package com.vergil.dragonlauncher;

import android.app.Activity;
import android.app.role.RoleManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.widget.Toast;

/**
 * Thay launcher hiện tại (One UI Home…) bằng Dragon Launcher, hoặc đổi lại.
 * Dùng hộp thoại chuẩn của Android ("Đặt làm ứng dụng màn hình chính mặc định?"),
 * không sửa gì trong hệ thống: người dùng luôn là người chọn.
 */
final class HomeRole {
    private HomeRole() {}

    static final int REQ = 7301;
    private static long askedAt;

    /** Dragon Launcher có đang là màn hình chính mặc định không. */
    static boolean isDefault(Context c) {
        if (Build.VERSION.SDK_INT >= 29) {
            RoleManager rm = c.getSystemService(RoleManager.class);
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME)) return rm.isRoleHeld(RoleManager.ROLE_HOME);
        }
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo ri = c.getPackageManager().resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
        return ri != null && ri.activityInfo != null && c.getPackageName().equals(ri.activityInfo.packageName);
    }

    /** Tên launcher đang được dùng (vd. "One UI Home"), hoặc null. */
    static String currentName(Context c) {
        try {
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            ResolveInfo ri = c.getPackageManager().resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
            if (ri == null || ri.activityInfo == null || "android".equals(ri.activityInfo.packageName)) return null;
            return String.valueOf(ri.loadLabel(c.getPackageManager()));
        } catch (Exception e) {
            return null;
        }
    }

    /** Mở hộp thoại hệ thống để đặt Dragon Launcher làm mặc định. */
    @SuppressWarnings("deprecation")
    static void request(Activity a) {
        if (Build.VERSION.SDK_INT >= 29) {
            RoleManager rm = a.getSystemService(RoleManager.class);
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                try {
                    askedAt = SystemClock.uptimeMillis();
                    a.startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), REQ);
                    return;
                } catch (Exception ignored) {
                }
            }
        }
        openHomeSettings(a, "Chọn \"Dragon Launcher\" trong Ứng dụng màn hình chính");
    }

    /**
     * Kết quả của hộp thoại. Nếu hệ thống không hiện hộp thoại (đã từ chối nhiều lần, hoặc máy chặn),
     * mở thẳng trang chọn ứng dụng màn hình chính.
     * @return true nếu Dragon Launcher đã là mặc định
     */
    static boolean onResult(Activity a, int req) {
        if (req != REQ) return false;
        if (isDefault(a)) {
            Toast.makeText(a, "Đã thay launcher: Dragon Launcher là màn hình chính", Toast.LENGTH_SHORT).show();
            return true;
        }
        if (SystemClock.uptimeMillis() - askedAt < 600)
            openHomeSettings(a, "Chọn \"Dragon Launcher\" trong Ứng dụng màn hình chính");
        return false;
    }

    /** Trang "Ứng dụng màn hình chính" của Android: chọn Dragon hoặc quay lại One UI Home. */
    static void openHomeSettings(Activity a, String hint) {
        Toast.makeText(a, hint, Toast.LENGTH_LONG).show();
        try {
            a.startActivity(new Intent(Settings.ACTION_HOME_SETTINGS));
        } catch (Exception e) {
            try {
                a.startActivity(new Intent(Settings.ACTION_SETTINGS));
            } catch (Exception ignored) {
            }
        }
    }

    /** Mở một trang cài đặt bất kỳ, kèm lời nhắc. */
    static void openHomeSettingsRaw(Activity a, String action, String hint) {
        Toast.makeText(a, hint, Toast.LENGTH_LONG).show();
        try {
            a.startActivity(new Intent(action));
        } catch (Exception ignored) {
        }
    }
}
