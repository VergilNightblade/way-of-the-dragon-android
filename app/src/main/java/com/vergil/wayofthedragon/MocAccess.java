package com.vergil.wayofthedragon;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;

import java.security.MessageDigest;

/**
 * Quyền của app Mộc: chỉ đúng gói Mộc, và chỉ sau khi người dùng bấm cho phép trên điện thoại này.
 * Lưu dấu vân tay chữ ký lúc cho phép: nếu Mộc bị thay bằng bản ký khác thì phải cho phép lại.
 */
final class MocAccess {
    static final String PACKAGE = "vn.lam.avatar";
    private static final String PREFS = "moc", KEY = "cert";

    private MocAccess() { }

    @SuppressWarnings("deprecation")
    private static String cert(Context c) {
        try {
            PackageManager pm = c.getPackageManager();
            Signature[] signers;
            if (Build.VERSION.SDK_INT >= 28) {
                PackageInfo p = pm.getPackageInfo(PACKAGE, PackageManager.GET_SIGNING_CERTIFICATES);
                signers = p.signingInfo.getApkContentsSigners();
            } else signers = pm.getPackageInfo(PACKAGE, PackageManager.GET_SIGNATURES).signatures;
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(signers[0].toByteArray());
            StringBuilder s = new StringBuilder();
            for (byte b : hash) s.append(String.format(java.util.Locale.US, "%02x", b & 255));
            return s.toString();
        } catch (Exception e) { return ""; }
    }

    static boolean allowed(Context c) {
        String saved = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "");
        return !saved.isEmpty() && saved.equals(cert(c));
    }

    static boolean allow(Context c) {
        String now = cert(c);
        if (now.isEmpty()) return false;
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, now).apply();
        return true;
    }

    static void revoke(Context c) { c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply(); }
}
