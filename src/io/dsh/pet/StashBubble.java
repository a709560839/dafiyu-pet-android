package io.dsh.pet;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 收纳后留在右侧的小气泡，可显示碎碎念，点击唤起小女仆。 */
public final class StashBubble {
    public interface Listener {
        void onOpen();
    }

    private final Context ctx;
    private final WindowManager wm;
    private final int type;
    private final Listener listener;
    private final int screenW, screenH;
    private final int circle;

    private LinearLayout panel;
    private TextView whisper;
    private TextView dot;
    private WindowManager.LayoutParams params;
    private boolean added;
    private long whisperToken;

    public StashBubble(Context ctx, WindowManager wm, int type, Listener l) {
        this.ctx = ctx;
        this.wm = wm;
        this.type = type;
        this.listener = l;
        this.screenW = Ui.screenW(ctx);
        this.screenH = Ui.screenH(ctx);
        this.circle = Ui.dp(ctx, 58);
        build();
    }

    private void build() {
        panel = new LinearLayout(ctx);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.END);

        whisper = new TextView(ctx);
        whisper.setTextSize(11.5f);
        whisper.setTextColor(0xFFEAF1FF);
        whisper.setMaxLines(3);
        whisper.setMaxWidth(Ui.dp(ctx, 220));
        whisper.setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 8), Ui.dp(ctx, 12), Ui.dp(ctx, 8));
        whisper.setBackground(Ui.round(0xF2151D2D, 14, 0x447EA6FF, 1));
        whisper.setVisibility(View.GONE);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        wlp.gravity = Gravity.END;
        wlp.bottomMargin = Ui.dp(ctx, 7);
        panel.addView(whisper, wlp);

        dot = new TextView(ctx);
        dot.setText("🐾");
        dot.setTextSize(24);
        dot.setGravity(Gravity.CENTER);
        dot.setTextColor(0xFFFFFFFF);
        dot.setBackground(Ui.round(0xFF315D9E, 29, 0xFF8DB6FF, 1));
        dot.setElevation(Ui.dp(ctx, 10));
        dot.setContentDescription("唤起小女仆");
        dot.setOnClickListener(v -> {
            if (listener != null) listener.onOpen();
        });
        panel.addView(dot, new LinearLayout.LayoutParams(circle, circle));

        params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = screenW - circle - Ui.dp(ctx, 6);
        params.y = (int) (screenH * 0.36f) - circle / 2;
        if (Build.VERSION.SDK_INT >= 28) {
            params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
    }

    public void show() {
        if (added) return;
        try {
            wm.addView(panel, params);
            added = true;
        } catch (Throwable t) {
            added = false;
            return;
        }
        panel.post(this::place);
        panel.setAlpha(0f);
        panel.setTranslationX(Ui.dpf(ctx, 24));
        panel.animate().alpha(1f).translationX(0f).setDuration(160).start();
    }

    private void place() {
        int w = panel.getWidth();
        int h = panel.getHeight();
        if (w <= 0) {
            panel.measure(View.MeasureSpec.makeMeasureSpec(screenW, View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(screenH, View.MeasureSpec.AT_MOST));
            w = panel.getMeasuredWidth();
            h = panel.getMeasuredHeight();
        }
        params.x = screenW - w - Ui.dp(ctx, 6);
        params.y = (int) (screenH * 0.36f) - h / 2;
        params.y = Math.max(Ui.statusBarH(ctx) + Ui.dp(ctx, 8), Math.min(screenH - h, params.y));
        try { wm.updateViewLayout(panel, params); } catch (Throwable ignored) {}
    }

    public void showWhisper(String text) {
        if (!added || text == null || text.trim().isEmpty()) return;
        String t = text.trim();
        if (t.length() > 48) t = t.substring(0, 48) + "…";
        whisper.setText(t);
        whisper.setVisibility(View.VISIBLE);
        whisper.setAlpha(0f);
        whisper.animate().alpha(1f).setDuration(140).start();
        panel.post(this::place);
        final long token = ++whisperToken;
        panel.postDelayed(() -> {
            if (token != whisperToken) return;
            hideWhisper();
        }, 7000);
    }

    public void hideWhisper() {
        whisperToken++;
        if (whisper == null) return;
        whisper.animate().alpha(0f).setDuration(130).withEndAction(() -> {
            whisper.setVisibility(View.GONE);
            panel.post(this::place);
        }).start();
    }

    public void dismiss() {
        whisperToken++;
        if (!added) return;
        try { wm.removeView(panel); } catch (Throwable ignored) {}
        added = false;
    }

    public boolean isShowing() { return added; }
}
