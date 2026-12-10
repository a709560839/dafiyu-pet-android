package io.dsh.pet;

import android.content.Context;
import android.graphics.PixelFormat;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 收纳后贴在右边缘的碎碎念文字，可附带 DSH 监听状态。 */
public final class StashWhisper {
    public interface Listener { void onOpen(); }

    private final Context ctx;
    private final WindowManager wm;
    private final int type;
    private final Listener listener;
    private int screenW, screenH;

    private LinearLayout panel;
    private TextView status;
    private TextView view;
    private WindowManager.LayoutParams params;
    private boolean added;
    private long token;

    public StashWhisper(Context ctx, WindowManager wm, int type, Listener l) {
        this.ctx = ctx;
        this.wm = wm;
        this.type = type;
        this.listener = l;
        this.screenW = Ui.screenW(ctx);
        this.screenH = Ui.screenH(ctx);
        build();
    }

    private void build() {
        panel = new LinearLayout(ctx);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.END);

        status = new TextView(ctx);
        status.setTextSize(10.5f);
        status.setTextColor(0xFFFFFFFF);
        status.setMaxWidth(Ui.dp(ctx, 210));
        status.setMaxLines(2);
        status.setPadding(Ui.dp(ctx, 10), Ui.dp(ctx, 5), Ui.dp(ctx, 10), Ui.dp(ctx, 5));
        status.setBackground(Ui.round(0xF2151D2D, 12, 0x667EA6FF, 1));
        status.setVisibility(View.GONE);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        slp.gravity = Gravity.END;
        slp.bottomMargin = Ui.dp(ctx, 5);
        panel.addView(status, slp);

        view = new TextView(ctx);
        view.setTextSize(11.5f);
        view.setTextColor(0xFFEAF1FF);
        view.setMaxWidth(Ui.dp(ctx, 210));
        view.setMaxLines(3);
        view.setPadding(Ui.dp(ctx, 11), Ui.dp(ctx, 7), Ui.dp(ctx, 11), Ui.dp(ctx, 7));
        view.setBackground(Ui.round(0xF2151D2D, 13, 0x447EA6FF, 1));
        view.setOnClickListener(v -> {
            if (listener != null) listener.onOpen();
        });
        panel.addView(view);

        params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = screenW - Ui.dp(ctx, 210);
        params.y = Ui.dp(ctx, 260);
    }

    /** 常驻的小状态条；传空字符串隐藏。 */
    public void setStatus(String text, int color) {
        if (status == null) return;
        if (text == null || text.trim().isEmpty()) {
            status.setVisibility(View.GONE);
        } else {
            status.setText(text);
            status.setTextColor(color);
            status.setVisibility(View.VISIBLE);
        }
        if (added) panel.post(this::place);
    }

    public void showWhisper(String text) {
        if (text == null || text.trim().isEmpty()) return;
        String t = text.trim();
        if (t.length() > 42) t = t.substring(0, 42) + "…";
        view.setText(t);
        view.setVisibility(View.VISIBLE);
        if (!added) {
            try {
                wm.addView(panel, params);
                added = true;
            } catch (Throwable e) {
                added = false;
                return;
            }
        }
        view.animate().cancel();
        view.setAlpha(0f);
        view.animate().alpha(1f).setDuration(130).start();
        panel.post(this::place);
        final long my = ++token;
        view.postDelayed(() -> {
            if (my == token) hide();
        }, 7000);
    }

    public void onScreenChanged(int sw, int sh) {
        screenW = sw;
        screenH = sh;
        if (added) panel.post(this::place);
    }

    private void place() {
        int w = panel.getWidth();
        int h = panel.getHeight();
        if (w <= 0) {
            panel.measure(View.MeasureSpec.makeMeasureSpec(Ui.dp(ctx, 220), View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(screenH, View.MeasureSpec.AT_MOST));
            w = panel.getMeasuredWidth();
            h = panel.getMeasuredHeight();
        }
        params.x = screenW - w - Ui.dp(ctx, 8);
        params.y = Math.max(Ui.statusBarH(ctx) + Ui.dp(ctx, 8),
                (int) (screenH * 0.34f) - h - Ui.dp(ctx, 10));
        try { wm.updateViewLayout(panel, params); } catch (Throwable ignored) {}
    }

    public void hide() {
        token++;
        if (!added || view == null) return;
        view.animate().cancel();
        view.animate().alpha(0f).setDuration(120).withEndAction(() -> {
            view.setVisibility(View.GONE);
            // 状态条还在时保留窗口，不能整块移除
            if (status != null && status.getVisibility() == View.VISIBLE) {
                panel.post(this::place);
                return;
            }
            if (!added) return;
            try { wm.removeView(panel); } catch (Throwable ignored) {}
            added = false;
        }).start();
    }

    public void dismiss() {
        token++;
        if (!added) return;
        try { wm.removeView(panel); } catch (Throwable ignored) {}
        added = false;
    }

    public boolean isShowing() { return added; }
}
