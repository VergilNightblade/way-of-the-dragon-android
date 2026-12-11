package com.vergil.dragonlauncher;

import android.content.Context;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

/** Khung nhận cử chỉ vuốt dọc (kéo theo ngón tay) và nhấn giữ vào chỗ trống. */
public class SwipeFrame extends FrameLayout {
    interface Callbacks {
        boolean canStart(float dy);

        void onDrag(float dy);

        void onRelease(float dy, float velocityY);
    }

    private Callbacks cb;
    private Runnable longPress;
    private final int slop;
    private float downX, downY, startY, lastDy;
    private boolean dragging;
    private VelocityTracker vt;
    private final GestureDetector gd;

    public SwipeFrame(Context c) {
        super(c);
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        gd = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) { return true; }

            @Override
            public void onLongPress(MotionEvent e) {
                if (!dragging && longPress != null) {
                    performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                    longPress.run();
                }
            }
        });
    }

    void setCallbacks(Callbacks c) { cb = c; }

    void setOnEmptyLongPress(Runnable r) { longPress = r; }

    private void track(MotionEvent ev) {
        if (vt == null) vt = VelocityTracker.obtain();
        vt.addMovement(ev);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (vt != null) vt.clear();
                track(ev);
                downX = ev.getX();
                downY = ev.getY();
                dragging = false;
                return false;
            case MotionEvent.ACTION_MOVE:
                track(ev);
                if (!dragging && maybeStart(ev)) return true;
                return dragging;
            default:
                return dragging;
        }
    }

    private boolean maybeStart(MotionEvent ev) {
        float dx = ev.getX() - downX, dy = ev.getY() - downY;
        if (Math.abs(dy) > slop && Math.abs(dy) > Math.abs(dx) * 1.3f && cb != null && cb.canStart(dy)) {
            dragging = true;
            startY = downY + Math.signum(dy) * slop;
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            return true;
        }
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        gd.onTouchEvent(ev);
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (vt != null) vt.clear();
                track(ev);
                downX = ev.getX();
                downY = ev.getY();
                dragging = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                track(ev);
                if (!dragging && !maybeStart(ev)) return true;
                lastDy = ev.getY() - startY;
                cb.onDrag(lastDy);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                track(ev);
                if (dragging) {
                    vt.computeCurrentVelocity(1000);
                    float v = vt.getYVelocity();
                    dragging = false;
                    cb.onRelease(ev.getY() - startY, v);
                }
                return true;
        }
        return true;
    }
}
