package com.vergil.dragonlauncher;

/** Một chủ đề màu của launcher. */
final class Theme {
    final String name;
    final int top, bottom;   // nền chuyển màu từ trên xuống dưới
    final int accent;        // màu nhấn
    final int text, sub;     // chữ chính, chữ phụ
    final int panel;         // nền menu ứng dụng
    final int pattern;       // màu hoa văn
    final boolean clouds;    // có hoa văn mây phía trên
    final boolean light;     // chủ đề sáng (chữ tối, biểu tượng thanh trạng thái tối)

    Theme(String name, int top, int bottom, int accent, int text, int sub, int panel, int pattern,
          boolean clouds, boolean light) {
        this.name = name;
        this.top = top;
        this.bottom = bottom;
        this.accent = accent;
        this.text = text;
        this.sub = sub;
        this.panel = panel;
        this.pattern = pattern;
        this.clouds = clouds;
        this.light = light;
    }

    static final Theme[] ALL = {
            new Theme("Rồng Ngọc", 0xFF0B4F47, 0xFF021A17, 0xFF4DD0B8, 0xFFF2FFFB, 0xBFD8F3EC,
                    0xF2052421, 0xFFC9A54A, false, false),
            new Theme("Mực Tàu", 0xFF24242B, 0xFF070709, 0xFFE8E2D0, 0xFFF5F2EA, 0xBFCFCABD,
                    0xF20C0C0F, 0xFF8C8577, true, false),
            new Theme("Huyết Long", 0xFF5C1111, 0xFF150404, 0xFFFF8566, 0xFFFFF1EC, 0xBFF3CFC5,
                    0xF21A0606, 0xFFD9A441, false, false),
            new Theme("Hoàng Kim", 0xFF1B2463, 0xFF050820, 0xFFE8C46A, 0xFFFFF8E6, 0xBFE6DDC3,
                    0xF2080C28, 0xFFE8C46A, true, false),
            new Theme("Sương Sớm", 0xFFF7F3EA, 0xFFDCD5C4, 0xFF00796B, 0xFF1D2A27, 0xBF3E524D,
                    0xF7F2EEE4, 0xFF6F9C93, true, true),
    };

    static Theme get(int i) {
        return ALL[Math.max(0, Math.min(ALL.length - 1, i))];
    }
}
