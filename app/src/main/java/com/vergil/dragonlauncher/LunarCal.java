package com.vergil.dragonlauncher;

/** Lịch âm Việt Nam (thuật toán Hồ Ngọc Đức, múi giờ +7). */
final class LunarCal {
    private LunarCal() {}
    static final String[] CAN = {"Giáp", "Ất", "Bính", "Đinh", "Mậu", "Kỷ", "Canh", "Tân", "Nhâm", "Quý"};
    static final String[] CHI = {"Tý", "Sửu", "Dần", "Mão", "Thìn", "Tỵ", "Ngọ", "Mùi", "Thân", "Dậu", "Tuất", "Hợi"};

    static String canChiYear(int y) { return CAN[(y + 6) % 10] + " " + CHI[(y + 8) % 12]; }

    private static int floor(double d) { return (int) Math.floor(d); }

    static int jdFromDate(int dd, int mm, int yy) {
        int a = floor((14 - mm) / 12.0);
        int y = yy + 4800 - a;
        int m = mm + 12 * a - 3;
        int jd = dd + floor((153 * m + 2) / 5.0) + 365 * y + floor(y / 4.0) - floor(y / 100.0) + floor(y / 400.0) - 32045;
        if (jd < 2299161) jd = dd + floor((153 * m + 2) / 5.0) + 365 * y + floor(y / 4.0) - 32083;
        return jd;
    }

    static int newMoonDay(int k, double tz) {
        double T = k / 1236.85, T2 = T * T, T3 = T2 * T, dr = Math.PI / 180;
        double jd1 = 2415020.75933 + 29.53058868 * k + 0.0001178 * T2 - 0.000000155 * T3;
        jd1 += 0.00033 * Math.sin((166.56 + 132.87 * T - 0.009173 * T2) * dr);
        double M = 359.2242 + 29.10535608 * k - 0.0000333 * T2 - 0.00000347 * T3;
        double Mpr = 306.0253 + 385.81691806 * k + 0.0107306 * T2 + 0.00001236 * T3;
        double F = 21.2964 + 390.67050646 * k - 0.0016528 * T2 - 0.00000239 * T3;
        double c1 = (0.1734 - 0.000393 * T) * Math.sin(M * dr) + 0.0021 * Math.sin(2 * dr * M);
        c1 = c1 - 0.4068 * Math.sin(Mpr * dr) + 0.0161 * Math.sin(dr * 2 * Mpr);
        c1 = c1 - 0.0004 * Math.sin(dr * 3 * Mpr);
        c1 = c1 + 0.0104 * Math.sin(dr * 2 * F) - 0.0051 * Math.sin(dr * (M + Mpr));
        c1 = c1 - 0.0074 * Math.sin(dr * (M - Mpr)) + 0.0004 * Math.sin(dr * (2 * F + M));
        c1 = c1 - 0.0004 * Math.sin(dr * (2 * F - M)) - 0.0006 * Math.sin(dr * (2 * F + Mpr));
        c1 = c1 + 0.0010 * Math.sin(dr * (2 * F - Mpr)) + 0.0005 * Math.sin(dr * (2 * Mpr + M));
        double deltat = T < -11
                ? 0.001 + 0.000839 * T + 0.0002261 * T2 - 0.00000845 * T3 - 0.000000081 * T * T3
                : -0.000278 + 0.000265 * T + 0.000262 * T2;
        return floor(jd1 + c1 - deltat + 0.5 + tz / 24);
    }

    static int sunLongitude(int jdn, double tz) {
        double T = (jdn - 2451545.5 - tz / 24) / 36525, T2 = T * T, dr = Math.PI / 180;
        double M = 357.52910 + 35999.05030 * T - 0.0001559 * T2 - 0.00000048 * T * T2;
        double L0 = 280.46645 + 36000.76983 * T + 0.0003032 * T2;
        double DL = (1.914600 - 0.004817 * T - 0.000014 * T2) * Math.sin(dr * M);
        DL = DL + (0.019993 - 0.000101 * T) * Math.sin(dr * 2 * M) + 0.000290 * Math.sin(dr * 3 * M);
        double L = (L0 + DL) * dr;
        L = L - Math.PI * 2 * floor(L / (Math.PI * 2));
        return floor(L / Math.PI * 6);
    }

    static int lunarMonth11(int yy, double tz) {
        int off = jdFromDate(31, 12, yy) - 2415021;
        int k = floor(off / 29.530588853);
        int nm = newMoonDay(k, tz);
        if (sunLongitude(nm, tz) >= 9) nm = newMoonDay(k - 1, tz);
        return nm;
    }

    static int leapMonthOffset(int a11, double tz) {
        int k = floor((a11 - 2415021.076998695) / 29.530588853 + 0.5);
        int i = 1, last;
        int arc = sunLongitude(newMoonDay(k + i, tz), tz);
        do {
            last = arc;
            i++;
            arc = sunLongitude(newMoonDay(k + i, tz), tz);
        } while (arc != last && i < 14);
        return i - 1;
    }

    /** @return {ngày, tháng, năm, nhuận(0/1)} âm lịch */
    static int[] solarToLunar(int dd, int mm, int yy, double tz) {
        int dayNumber = jdFromDate(dd, mm, yy);
        int k = floor((dayNumber - 2415021.076998695) / 29.530588853);
        int monthStart = newMoonDay(k + 1, tz);
        if (monthStart > dayNumber) monthStart = newMoonDay(k, tz);
        int a11 = lunarMonth11(yy, tz), b11 = a11, lunarYear;
        if (a11 >= monthStart) {
            lunarYear = yy;
            a11 = lunarMonth11(yy - 1, tz);
        } else {
            lunarYear = yy + 1;
            b11 = lunarMonth11(yy + 1, tz);
        }
        int lunarDay = dayNumber - monthStart + 1;
        int diff = floor((monthStart - a11) / 29.0);
        int leap = 0, lunarMonth = diff + 11;
        if (b11 - a11 > 365) {
            int leapDiff = leapMonthOffset(a11, tz);
            if (diff >= leapDiff) {
                lunarMonth = diff + 10;
                if (diff == leapDiff) leap = 1;
            }
        }
        if (lunarMonth > 12) lunarMonth -= 12;
        if (lunarMonth >= 11 && diff < 4) lunarYear -= 1;
        return new int[]{lunarDay, lunarMonth, lunarYear, leap};
    }
}
