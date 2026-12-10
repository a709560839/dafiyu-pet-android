package io.dsh.pet;

import android.content.Context;
import android.graphics.PixelFormat;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

/** 拖到右上角时出现的「松手收纳」投放目标。 */
public final class StashTarget {
    private final Context ctx;
    private final WindowManager wm;
    private final int type;
    private final int w, h;
    private TextView view;
    private WindowManager.LayoutParams params;
    private boolean added;

    public StashTarget(Context ctx, WindowManager wm, int type) {
        this.ctx = ctx;
        this.wm = wm;
        this.type = type;
        this.w = Ui.dp(ctx, 150);
        this.h = Ui.dp(ctx, 56);
        build();
    }

    private void build() {
        view = new TextView(ctx);
        view.setText("📥 拖到这里收纳");
        view.setTextSize(13);
        view.setTextColor(0xFFEAF1FF);
        view.setGravity(Gravity.CENTER);
        view.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        view.setBackground(Ui.round(0xF21B2740, 18, 0xFF7EA6FF, 1));
        view.setElevation(Ui.dp(ctx, 12));
        params = new WindowManager.LayoutParams(
                w, h, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = Ui.screenW(ctx) - w - Ui.dp(ctx, 12);
        params.y = Ui.statusBarH(ctx) + Ui.dp(ctx, 10);
    }

    public void show() {
        if (added) return;
        view.setAlpha(0f);
        view.setScaleX(0.9f);
        view.setScaleY(0.9f);
        try {
            wm.addView(view, params);
            added = true;
        } catch (Throwable t) {
            added = false;
            return;
        }
        view.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(120).start();
    }

    public void hide() {
        if (!added) return;
        try { wm.removeView(view); } catch (Throwable ignored) {}
        added = false;
    }

    public boolean isShowing() { return added; }
}
