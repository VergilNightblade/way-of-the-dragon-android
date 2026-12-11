package com.vergil.dragonlauncher;

import android.content.Context;
import android.content.res.TypedArray;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Ô ứng dụng: biểu tượng + tên. */
public class Cell extends LinearLayout {
    final ImageView icon;
    final TextView label;
    AppInfo app;

    public Cell(Context c) {
        super(c);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        int p = dp(4);
        setPadding(p, dp(6), p, dp(6));
        TypedArray ta = c.obtainStyledAttributes(new int[]{android.R.attr.selectableItemBackgroundBorderless});
        setBackground(ta.getDrawable(0));
        ta.recycle();
        icon = new ImageView(c);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        addView(icon, new LayoutParams(dp(54), dp(54)));
        label = new TextView(c);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setGravity(Gravity.CENTER);
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(6);
        addView(label, lp);
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    void bind(AppInfo a, int iconPx, boolean showLabel, int color, boolean shadow) {
        app = a;
        LayoutParams lp = (LayoutParams) icon.getLayoutParams();
        if (lp.width != iconPx) {
            lp.width = iconPx;
            lp.height = iconPx;
            icon.setLayoutParams(lp);
        }
        label.setText(a.label);
        label.setVisibility(showLabel ? VISIBLE : GONE);
        label.setTextColor(color);
        if (shadow) label.setShadowLayer(dp(3), 0, dp(1), 0x99000000);
        else label.setShadowLayer(0, 0, 0, 0);
        setContentDescription(a.label);
        AppRepo.get(getContext()).loadIcon(a, icon);
    }
}
