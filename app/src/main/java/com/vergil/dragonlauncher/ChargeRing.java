package com.vergil.dragonlauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.Random;

/**
 * Vòng năng lượng khi sạc: lấp đầy ngược chiều kim đồng hồ từ hướng 12 giờ tới mức pin,
 * tia sét ở giữa, vệt sáng chạy dọc vòng, đốm sáng ở đầu vòng và hạt năng lượng bay vào tâm.
 */
final class ChargeRing extends View {

    private static final class Part {
        double a;
        float r, v;
    }

    private final float k;
    private final Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bolt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint flash = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path boltPath = new Path();
    private final RectF oval = new RectF();
    private final ArrayList<Part> parts = new ArrayList<>();
    private final Random rnd = new Random();
    private int col = 0xFF4DD0B8;
    private int level = 0;          // % pin
    private float shown = 0;        // phần vòng đang hiển thị (0..1)
    private boolean on;             // đang sạc
    private long t0, plugT = -1;

    ChargeRing(Context c, float k) {
        super(c);
        this.k = k;
        tick.setStyle(Paint.Style.STROKE);
        tick.setStrokeWidth(1.5f * k);
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeWidth(6 * k);
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeWidth(6 * k);
        arc.setStrokeCap(Paint.Cap.ROUND);
        shine.setStyle(Paint.Style.STROKE);
        shine.setStrokeWidth(3 * k);
        shine.setStrokeCap(Paint.Cap.ROUND);
        // tia sét theo toạ độ của bản web (khung 180), tâm (90, 90)
        float[][] pts = {{98, 52}, {70, 96}, {88, 96}, {80, 128}, {112, 80}, {93, 80}};
        for (int i = 0; i < pts.length; i++) {
            float x = (pts[i][0] - 90) * k, y = (pts[i][1] - 90) * k;
            if (i == 0) boltPath.moveTo(x, y);
            else boltPath.lineTo(x, y);
        }
        boltPath.close();
        setAlpha(0f);
        setScaleX(.6f);
        setScaleY(.6f);
    }

    /** Kích thước khung vẽ: vòng 180 px của bản web, chừa thêm chỗ cho quầng sáng. */
    static int boxSize(float k) {
        return Math.round(240 * k);
    }

    void setColor(int c) {
        col = c;
        invalidate();
    }

    /** Cập nhật trạng thái sạc. {@code fresh}: vừa cắm sạc (có hiệu ứng phóng điện). */
    void update(boolean charging, int pct, boolean fresh) {
        level = Math.max(0, Math.min(100, pct));
        if (charging && !on) {
            on = true;
            t0 = SystemClock.uptimeMillis();
            shown = 0;
            plugT = fresh ? t0 : -1;
            animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(450)
                    .setInterpolator(new android.view.animation.OvershootInterpolator(2.2f)).start();
            if (fresh) performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        } else if (!charging && on) {
            on = false;
            animate().alpha(0f).scaleX(.6f).scaleY(.6f).setDuration(350).start();
        }
        postInvalidateOnAnimation();
    }

    private static int alpha(int c, float a) {
        int ai = Math.max(0, Math.min(255, Math.round(255 * a)));
        return (c & 0x00FFFFFF) | (ai << 24);
    }

    private static int mix(int a, int b, float t) {
        int r = Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t);
        int g = Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t);
        int bl = Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t);
        return Color.rgb(r, g, bl);
    }

    @Override
    protected void onDraw(Canvas c) {
        if (!on && getAlpha() <= 0.01f) return;
        long now = SystemClock.uptimeMillis();
        long t = now - t0;
        float cx = getWidth() / 2f, cy = getHeight() / 2f, rad = 68 * k;

        // ramp từ 0 lên mức pin trong 1,2 s (ease-out), sau đó bám theo % pin
        float target = level / 100f;
        if (t < 1200) {
            float q = t / 1200f;
            shown = target * (1 - (1 - q) * (1 - q) * (1 - q));
        } else {
            shown += (target - shown) * .08f;
        }

        // loé sáng khi vừa cắm
        if (plugT > 0 && now - plugT < 800) {
            float q = (now - plugT) / 800f;
            float op = q < .25f ? q / .25f : 1 - (q - .25f) / .75f;
            float rr = (90 + 30) * k * (.4f + .9f * q);
            flash.setShader(new RadialGradient(cx, cy, rr, new int[]{alpha(col, .55f * op), 0},
                    new float[]{0, .65f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, rr, flash);
        }

        // vạch chia quanh vòng
        tick.setColor(alpha(col, .35f));
        for (int i = 0; i < 60; i++) {
            double a = Math.toRadians(i * 6);
            float r1 = 80 * k, r2 = (i % 5 == 0 ? 86 : 83) * k;
            float s = (float) Math.sin(a), co = (float) Math.cos(a);
            c.drawLine(cx + r1 * s, cy - r1 * co, cx + r2 * s, cy - r2 * co, tick);
        }

        // rãnh và phần đã sạc (góc âm = ngược chiều kim đồng hồ, bắt đầu từ −90° = 12 giờ)
        oval.set(cx - rad, cy - rad, cx + rad, cy + rad);
        track.setColor(alpha(col, .16f));
        c.drawCircle(cx, cy, rad, track);
        float sweep = 360f * shown;
        int arcCol = level >= 100 ? mix(col, Color.WHITE, .4f) : col;
        if (sweep > .3f) {
            arc.setColor(arcCol);
            arc.setShadowLayer(10 * k, 0, 0, alpha(col, .8f));
            c.drawArc(oval, -90, -sweep, false, arc);
            arc.setShadowLayer(4 * k, 0, 0, col);
            c.drawArc(oval, -90, -sweep, false, arc);
        }

        // vệt sáng chạy dọc phần đã sạc
        float per = 1800f, kq = (now % (long) per) / per;
        float segDeg = Math.min((float) Math.toDegrees(26.0 / 68.0), sweep * .35f);
        if (sweep > 4) {
            float pos = kq * Math.max(0, sweep - segDeg);
            shine.setColor(alpha(Color.WHITE, .85f * (float) Math.sin(kq * Math.PI)));
            shine.setShadowLayer(6 * k, 0, 0, Color.WHITE);
            c.drawArc(oval, -90 - pos, -segDeg, false, shine);
        }

        // hạt năng lượng bay từ vòng vào tia sét
        double th = shown * 2 * Math.PI;
        if (on && shown > .01f && rnd.nextFloat() < .18f) {
            Part p = new Part();
            p.a = rnd.nextDouble() * th;
            p.r = 66;
            p.v = .6f + rnd.nextFloat() * .7f;
            parts.add(p);
        }
        Iterator<Part> it = parts.iterator();
        while (it.hasNext()) {
            Part p = it.next();
            p.r -= p.v * 1.4f;
            if (p.r <= 20) {
                it.remove();
                continue;
            }
            float life = p.r / 66f;
            float op = Math.min(1f, (1 - life) * 3) * life * 1.4f;
            dot.setShadowLayer(0, 0, 0, 0);
            dot.setColor(alpha(col, Math.min(1f, op)));
            c.drawCircle(cx - p.r * k * (float) Math.sin(p.a), cy - p.r * k * (float) Math.cos(p.a),
                    (1 + 1.6f * life) * k, dot);
        }

        // đốm sáng ở đầu vòng
        if (shown > .005f) {
            float tx = cx - rad * (float) Math.sin(th), ty = cy - rad * (float) Math.cos(th);
            dot.setColor(Color.WHITE);
            dot.setShadowLayer(9 * k, 0, 0, col);
            c.drawCircle(tx, ty, (4 + 1.2f * (float) Math.sin(now / 120.0)) * k, dot);
            dot.setShadowLayer(0, 0, 0, 0);
        }

        // tia sét: nhịp sáng 1,8 s; lúc cắm thì chớp như phóng điện
        float bp = (float) (.5 - .5 * Math.cos(2 * Math.PI * (now % 1800) / 1800.0));
        float bs = 1 + .07f * bp, ba = .85f + .15f * bp;
        int bc = col;
        if (plugT > 0 && now - plugT < 700) {
            float q = (now - plugT) / 700f;
            if (q < .1f) ba = 0;
            else if (q < .2f) { ba = 1; bc = Color.WHITE; }
            else if (q < .3f) ba = .2f;
            else if (q < .45f) { ba = 1; bc = Color.WHITE; }
            else if (q < .6f) ba = .4f;
            else ba = 1;
            bs = 1;
        }
        c.save();
        c.translate(cx, cy);
        c.scale(bs, bs);
        bolt.setColor(alpha(bc, ba));
        bolt.setShadowLayer(16 * k, 0, 0, alpha(col, .7f * ba));
        c.drawPath(boltPath, bolt);
        bolt.setShadowLayer(6 * k, 0, 0, alpha(col, ba));
        c.drawPath(boltPath, bolt);
        c.restore();

        if (on || getAlpha() > 0.01f) postInvalidateOnAnimation();
    }
}
