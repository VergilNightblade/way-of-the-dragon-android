package com.vergil.dragonlauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** Nền chủ đề: dải màu + hoa văn sóng seigaiha (và mây kumo) vẽ bằng mã. */
public class PatternView extends View {
    private Theme theme = Theme.ALL[0];
    private boolean wallpaper;
    private Bitmap pattern;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public PatternView(Context c) { super(c); }

    void setTheme(Theme t, boolean useWallpaper) {
        if (t == theme && useWallpaper == wallpaper && pattern != null) return;
        theme = t;
        wallpaper = useWallpaper;
        recycle();
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        recycle();
    }

    private void recycle() {
        if (pattern != null) pattern.recycle();
        pattern = null;
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        if (wallpaper) {
            // Lớp tối nhẹ trên/dưới để chữ dễ đọc trên mọi hình nền
            paint.setShader(new LinearGradient(0, 0, 0, h * 0.4f, 0x73000000, 0, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h * 0.4f, paint);
            paint.setShader(new LinearGradient(0, h * 0.55f, 0, h, 0, 0x8C000000, Shader.TileMode.CLAMP));
            c.drawRect(0, h * 0.55f, w, h, paint);
            paint.setShader(null);
            return;
        }
        paint.setShader(new LinearGradient(0, 0, 0, h, theme.top, theme.bottom, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, paint);
        paint.setShader(null);
        if (pattern == null) pattern = buildPattern(w, h);
        c.drawBitmap(pattern, 0, 0, null);
    }

    private static int lerp(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        return Color.argb(255,
                (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    private Bitmap buildPattern(int w, int h) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas pc = new Canvas(b);
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        ring.setStyle(Paint.Style.STROKE);
        int ringAlpha = theme.light ? 0x70 : 0x55;
        ring.setColor((theme.pattern & 0x00FFFFFF) | (ringAlpha << 24));

        // --- Sóng seigaiha ở phần dưới màn hình ---
        float r = w * 0.068f;
        ring.setStrokeWidth(Math.max(1f, r * 0.055f));
        float y0 = h * 0.60f;
        int row = 0;
        for (float y = y0; y < h + r; y += r * 0.5f, row++) {
            float off = (row % 2 == 0) ? 0 : r;
            int base = lerp(theme.top, theme.bottom, y / h);
            fill.setColor(base);
            for (float x = -r + off; x < w + 2 * r; x += 2 * r) {
                pc.drawCircle(x, y, r, fill);
                for (int k = 0; k < 4; k++) pc.drawCircle(x, y, r * (1f - k * 0.22f), ring);
            }
        }
        // Làm mờ dần mép trên của dải sóng
        Paint fade = new Paint();
        fade.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        float fTop = y0 - r, fBot = y0 + r * 4f;
        fade.setShader(new LinearGradient(0, fTop, 0, fBot, 0x00000000, 0xFF000000, Shader.TileMode.CLAMP));
        pc.drawRect(0, fTop, w, fBot, fade);

        // --- Mây kumo phía trên ---
        if (theme.clouds) {
            Paint cl = new Paint(Paint.ANTI_ALIAS_FLAG);
            cl.setStyle(Paint.Style.STROKE);
            cl.setStrokeCap(Paint.Cap.ROUND);
            cl.setColor((theme.pattern & 0x00FFFFFF) | ((theme.light ? 0x80 : 0x66) << 24));
            cl.setStrokeWidth(Math.max(1f, w * 0.0045f));
            cloud(pc, cl, w * 0.78f, h * 0.085f, w * 0.055f);
            cloud(pc, cl, w * 0.80f, h * 0.36f, w * 0.040f);
            cloud(pc, cl, w * 0.24f, h * 0.47f, w * 0.032f);
        }
        return b;
    }

    /** Một cụm mây: xoáy ốc bên trái + các vòm phía trên + đường đáy. */
    private static void cloud(Canvas c, Paint p, float cx, float cy, float s) {
        RectF o = new RectF();
        // xoáy
        float sx = cx - 2.2f * s, sy = cy - 0.2f * s;
        float[] rr = {0.9f, 0.6f, 0.32f};
        for (int i = 0; i < rr.length; i++) {
            float q = rr[i] * s;
            o.set(sx - q, sy - q, sx + q, sy + q);
            c.drawArc(o, 90, i == rr.length - 1 ? 300 : 270, false, p);
        }
        // vòm
        float[][] bumps = {{-1.1f, -0.15f, 0.95f}, {0.3f, -0.55f, 1.25f}, {1.75f, -0.1f, 0.85f}};
        for (float[] bmp : bumps) {
            float bx = cx + bmp[0] * s, by = cy + bmp[1] * s, q = bmp[2] * s;
            o.set(bx - q, by - q, bx + q, by + q);
            c.drawArc(o, 180, 180, false, p);
        }
        // đáy
        c.drawLine(sx, cy + 0.7f * s, cx + 2.8f * s, cy + 0.7f * s, p);
        c.drawLine(sx + 0.9f * s, cy + 0.7f * s, sx + 0.9f * s, sy, p);
    }
}
