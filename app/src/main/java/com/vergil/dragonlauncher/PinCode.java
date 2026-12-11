package com.vergil.dragonlauncher;

import android.content.Context;
import android.os.SystemClock;

import java.security.MessageDigest;
import java.security.SecureRandom;

/**
 * Mã Dragon: mã số riêng của màn hình khoá Dragon, dùng khi máy không còn khoá bảo mật của Samsung.
 * Chỉ lưu bản băm SHA-256 có muối, không lưu mã gốc.
 */
final class PinCode {
    private PinCode() {}

    private static final String HASH = "pin_hash", SALT = "pin_salt", LEN = "pin_len";
    static final int MAX_FAILS = 5;
    static final long LOCKOUT_MS = 30_000;
    private static int fails;
    private static long lockedUntil;

    static boolean enabled(Context c) {
        String h = Prefs.sp(c).getString(HASH, null);
        return h != null && !h.isEmpty();
    }

    static int length(Context c) {
        return Prefs.integer(c, LEN, 4);
    }

    static void set(Context c, String pin) {
        byte[] s = new byte[16];
        new SecureRandom().nextBytes(s);
        String salt = hex(s);
        Prefs.sp(c).edit().putString(SALT, salt).putString(HASH, hash(salt, pin)).putInt(LEN, pin.length()).apply();
    }

    static void clear(Context c) {
        Prefs.sp(c).edit().remove(SALT).remove(HASH).remove(LEN).apply();
    }

    static boolean check(Context c, String pin) {
        String salt = Prefs.sp(c).getString(SALT, ""), h = Prefs.sp(c).getString(HASH, "");
        boolean ok = h != null && !h.isEmpty() && h.equals(hash(salt, pin));
        if (ok) {
            fails = 0;
        } else if (++fails >= MAX_FAILS) {
            fails = 0;
            lockedUntil = SystemClock.elapsedRealtime() + LOCKOUT_MS;
        }
        return ok;
    }

    /** Số giây còn phải chờ sau 5 lần nhập sai (0 nếu không bị khoá). */
    static int waitSeconds() {
        long left = lockedUntil - SystemClock.elapsedRealtime();
        return left > 0 ? (int) Math.ceil(left / 1000.0) : 0;
    }

    private static String hash(String salt, String pin) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return hex(md.digest((salt + ":" + pin).getBytes("UTF-8")));
        } catch (Exception e) {
            return "";
        }
    }

    private static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(String.format("%02x", x));
        return s.toString();
    }
}
