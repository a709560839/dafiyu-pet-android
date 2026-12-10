package io.dsh.pet;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 小游戏结算悬浮卡片，不离开当前桌面。 */
public final class GameResultPanel {
    public interface Listener {
        void onRetry();
        void onClosed();
    }

    private final Context ctx;
    private final WindowManager wm;
    private final int type;
    private final int score, best, earned, balance;
    private final Listener listener;
    private LinearLayout panel;
    private WindowManager.LayoutParams params;
    private boolean added;
    private int panelW;

    public GameResultPanel(Context ctx, WindowManager wm, int type,
                           int score, int best, int earned, int balance, Listener l) {
        this.ctx = ctx;
        this.wm = wm;
        this.type = type;
        this.score = score;
        this.best = best;
        this.earned = earned;
        this.balance = balance;
        this.listener = l;
        this.panelW = Math.min(Ui.screenW(ctx) - Ui.dp(ctx, 40), Ui.dp(ctx, 320));
        build();
    }

    private void build() {
        panel = new LinearLayout(ctx);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Ui.dp(ctx, 18), Ui.dp(ctx, 16), Ui.dp(ctx, 18), Ui.dp(ctx, 14));
        panel.setBackground(Ui.gradient(0xFF1E2C49, 0xFF141C2B, 22));
        panel.setElevation(Ui.dp(ctx, 16));

        TextView title = Ui.text(ctx, "挑战结束", 14, Ui.PINK, true);
        title.setGravity(Gravity.CENTER);
        title.setLetterSpacing(0.1f);
        panel.addView(title);
        TextView big = Ui.text(ctx, String.valueOf(score), 46, Ui.TEXT, true);
        big.setGravity(Gravity.CENTER);
        big.setTypeface(Ui.font(ctx));
        panel.addView(big);
        TextView unit = Ui.text(ctx, "分 · 最高 " + best + " 分", 12.5f, Ui.SUB, false);
        unit.setGravity(Gravity.CENTER);
        panel.addView(unit);
        TextView economy = Ui.text(ctx, "本局获得 " + earned + " 积分 · 当前 " + balance,
                12.5f, Ui.ACCENT, true);
        economy.setGravity(Gravity.CENTER);
        economy.setPadding(0, Ui.dp(ctx, 8), 0, Ui.dp(ctx, 8));
        panel.addView(economy);
        LinearLayout actions = Ui.hbox(ctx);
        actions.addView(Ui.primary(ctx, "再来一局", v -> {
            dismiss();
            if (listener != null) listener.onRetry();
        }), new LinearLayout.LayoutParams(0, Ui.dp(ctx, 46), 1f));
        TextView close = Ui.smallButton(ctx, "回到桌面", v -> {
            dismiss();
            if (listener != null) listener.onClosed();
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, Ui.dp(ctx, 46), 1f);
        clp.leftMargin = Ui.dp(ctx, 8);
        actions.addView(close, clp);
        panel.addView(actions);

        params = new WindowManager.LayoutParams(
                panelW, WindowManager.LayoutParams.WRAP_CONTENT, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.CENTER;
        if (Build.VERSION.SDK_INT >= 28) {
            params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        panel.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_OUTSIDE) {
                dismiss();
                if (listener != null) listener.onClosed();
                return true;
            }
            return false;
        });
    }

    public void show() {
        if (added) return;
        try {
            wm.addView(panel, params);
            added = true;
        } catch (Throwable t) {
            added = false;
            if (listener != null) listener.onClosed();
        }
        panel.setAlpha(0f);
        panel.setScaleX(0.94f);
        panel.setScaleY(0.94f);
        panel.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(150).start();
    }

    public void dismiss() {
        if (!added) return;
        try { wm.removeView(panel); } catch (Throwable ignored) {}
        added = false;
    }

    public boolean isShowing() { return added; }
}
