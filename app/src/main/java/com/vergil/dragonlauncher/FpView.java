package com.vergil.dragonlauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

/**
 * Biểu tượng vân tay của màn hình khoá: thở nhẹ khi chờ, quét từ dưới lên khi giữ ngón tay,
 * loé sáng khi mở khoá, rung và nháy đỏ khi lỗi.
 */
final class FpView extends View {

    interface Listener {
        /** Vừa đặt ngón tay lên: xin hệ thống đọc vân tay ngay. */
        void onScanStart();

        /** Đã giữ đủ lâu: quét xong. */
        void onScanComplete();

        /** Thả tay trước khi quét xong. */
        void onScanAbort();
    }

    static final int IDLE = 0, SCAN = 1, HOLD = 2, OK = 3, FAIL = 4;
    static final long SCAN_MS = 900, FAIL_MS = 750, OK_MS = 500;
    private static final int RED = 0xFFFF3344;

    private final float k;            // px cho mỗi px của bản web (màn 360 px ngang)
    private final float fw, fh;       // kích thước hình vân tay
    private final Bitmap mask, glow;  // mặt nạ alpha và quầng sáng đã làm mờ
    private final int[] glowOff = new int[2];
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int col = 0xFF4DD0B8;
    private int state = IDLE;
    private long t0 = SystemClock.uptimeMillis();
    private boolean completed;
    private Listener listener;

    FpView(Context c, float k) {
        super(c);
        this.k = k;
        fw = 80 * k;
        fh = 99 * k;
        Bitmap src = BitmapFactory.decodeResource(c.getResources(), R.drawable.fp_mask);
        Bitmap scaled = Bitmap.createScaledBitmap(src, Math.round(fw), Math.round(fh), true);
        mask = scaled.extractAlpha();
        Paint blur = new Paint();
        blur.setMaskFilter(new BlurMaskFilter(10 * k, BlurMaskFilter.Blur.NORMAL));
        glow = scaled.extractAlpha(blur, glowOff);
        if (scaled != src) src.recycle();
        line.setStyle(Paint.Style.FILL);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(2 * k);
    }

    /** Kích thước khung vẽ (chừa chỗ cho quầng sáng, vòng loé và hiệu ứng rung). */
    static int boxSize(float k) {
        return Math.round(210 * k);
    }

    void setListener(Listener l) { listener = l; }

    void setColor(int c) {
        col = c;
        invalidate();
    }

    int state() { return state; }

    void setState(int s) {
        state = s;
        t0 = SystemClock.uptimeMillis();
        completed = false;
        postInvalidateOnAnimation();
    }

    void fail() {
        setState(FAIL);
        performHapticFeedback(android.os.Build.VERSION.SDK_INT >= 30
                ? android.view.HapticFeedbackConstants.REJECT : android.view.HapticFeedbackConstants.LONG_PRESS);
    }

    void ok() {
        setState(OK);
        performHapticFeedback(android.os.Build.VERSION.SDK_INT >= 30
                ? android.view.HapticFeedbackConstants.CONFIRM : android.view.HapticFeedbackConstants.VIRTUAL_KEY);
    }

    /** Điểm chạm có nằm trên vân tay (nới rộng 26 px như bản web) không. */
    boolean hit(float x, float y) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f, m = 26 * k;
        return x >= cx - fw / 2 - m && x <= cx + fw / 2 + m && y >= cy - fh / 2 - m && y <= cy + fh / 2 + m;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (!hit(e.getX(), e.getY())) return false;
                if (state == IDLE || state == FAIL) {
                    setState(SCAN);
                    performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                    if (listener != null) listener.onScanStart();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (state == SCAN && !completed) {
                    if (listener != null) listener.onScanAbort();
                }
                return true;
            default:
                return true;
        }
    }

    private static int alpha(int c, float a) {
        int ai = Math.max(0, Math.min(255, Math.round(255 * a)));
        return (c & 0x00FFFFFF) | (ai << 24);
    }

    @Override
    protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        long t = now - t0;
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float fx = cx - fw / 2, fy = cy - fh / 2;

        if (state == SCAN && t >= SCAN_MS && !completed) {
            completed = true;
            state = HOLD;
            if (listener != null) post(() -> listener.onScanComplete());
        }
        if (state == FAIL && t >= FAIL_MS) {
            state = IDLE;
            t0 = now;
            t = 0;
        }

        c.save();
        if (state == FAIL && t < 380) {
            // rung ngang: 20%,60% → −7; 40%,80% → +7
            float q = t / 380f, a = 7 * k, dx;
            if (q < .2f) dx = -a * q / .2f;
            else if (q < .4f) dx = -a + 2 * a * (q - .2f) / .2f;
            else if (q < .6f) dx = a - 2 * a * (q - .4f) / .2f;
            else if (q < .8f) dx = -a + 2 * a * (q - .6f) / .2f;
            else dx = a - a * (q - .8f) / .2f;
            c.translate(dx, 0);
        }

        switch (state) {
            case IDLE: {
                float br = .38f + .24f * (float) (.5 - .5 * Math.cos(2 * Math.PI * (now % 3200) / 3200.0));
                p.setColor(alpha(col, br));
                c.drawBitmap(mask, fx, fy, p);
                break;
            }
            case SCAN:
            case HOLD: {
                float q = state == HOLD ? 1f : Math.min(1f, t / (float) SCAN_MS);
                p.setColor(alpha(col, .8f));
                c.drawBitmap(glow, fx + glowOff[0], fy + glowOff[1], p);
                p.setColor(alpha(col, .55f));
                c.drawBitmap(mask, fx, fy, p);
                // phần đã quét, dâng từ dưới lên
                c.save();
                c.clipRect(fx - 2, fy + fh * (1 - q), fx + fw + 2, fy + fh + 2);
                p.setColor(col);
                c.drawBitmap(mask, fx, fy, p);
                c.restore();
                // dải sáng chạy từ dưới lên
                float bq = (now % SCAN_MS) / (float) SCAN_MS;
                float bh = fh * .28f, by = fy + fh - (fh + bh) * bq;
                c.save();
                c.clipRect(fx - 2, by, fx + fw + 2, by + bh);
                p.setColor(alpha(Color.WHITE, .5f));
                c.drawBitmap(mask, fx, fy, p);
                c.restore();
                // vạch quét chạy lên xuống
                double s = (now % (2 * SCAN_MS)) / (double) SCAN_MS;
                double lin = s <= 1 ? s : 2 - s;
                float e = (float) (.5 - .5 * Math.cos(Math.PI * lin));
                float ly = fy + fh * e, lx0 = fx - fw * .14f, lx1 = fx + fw * 1.14f;
                line.setShader(new LinearGradient(lx0, 0, lx1, 0,
                        new int[]{0, col, Color.WHITE, col, 0}, new float[]{0, .2f, .5f, .8f, 1}, Shader.TileMode.CLAMP));
                line.setShadowLayer(12 * k, 0, 0, col);
                c.drawRoundRect(lx0, ly - k, lx1, ly + k, k, k, line);
                break;
            }
            case OK: {
                p.setColor(col);
                c.drawBitmap(glow, fx + glowOff[0], fy + glowOff[1], p);
                c.drawBitmap(glow, fx + glowOff[0], fy + glowOff[1], p);
                c.drawBitmap(mask, fx, fy, p);
                p.setColor(alpha(Color.WHITE, .4f));
                c.drawBitmap(mask, fx, fy, p);
                float q = Math.min(1f, t / (float) OK_MS);
                float eo = 1 - (1 - q) * (1 - q);
                ring.setColor(alpha(col, .9f * (1 - eo)));
                c.drawCircle(cx, cy, 65 * k * (.5f + eo), ring);
                break;
            }
            case FAIL: {
                float q = t / (float) FAIL_MS;
                float[] kt = {0, 1 / 6f, 2 / 6f, 3 / 6f, 4 / 6f, 5 / 6f, 1};
                float[] kv = {1, .15f, 1, .15f, 1, .15f, 0};
                float op = 0;
                for (int i = 0; i < 6; i++) {
                    if (q >= kt[i] && q <= kt[i + 1]) {
                        op = kv[i] + (kv[i + 1] - kv[i]) * (q - kt[i]) / (kt[i + 1] - kt[i]);
                        break;
                    }
                }
                int seg = (int) (q * 6);
                if (seg == 0 || seg == 2 || seg == 4) {
                    p.setColor(alpha(RED, .9f));
                    c.drawBitmap(glow, fx + glowOff[0], fy + glowOff[1], p);
                }
                p.setColor(alpha(RED, op));
                c.drawBitmap(mask, fx, fy, p);
                break;
            }
        }
        c.restore();
        if (isAttachedToWindow()) postInvalidateOnAnimation();
    }
}
