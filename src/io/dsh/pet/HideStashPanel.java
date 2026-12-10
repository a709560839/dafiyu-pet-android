package io.dsh.pet;

import android.content.Context;
import android.graphics.PixelFormat;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 收起/收纳二级菜单；开启读屏吐槽时替代原来的直接收纳按钮。 */
public final class HideStashPanel {
    public interface Listener { void onPick(String which); void onClosed(); }

    private final Context ctx;
    private final WindowManager wm;
    private final int type;
    private final Listener listener;
    private final LinearLayout panel;
    private WindowManager.LayoutParams params;
    private boolean added;
    private final int panelW;

    public HideStashPanel(Context ctx, WindowManager wm, int type, Listener l) {
        this.ctx = ctx;
        this.wm = wm;
        this.type = type;
        this.listener = l;
        this.panelW = Math.min(Ui.screenW(ctx) - Ui.dp(ctx, 32), Ui.dp(ctx, 300));
        panel = new LinearLayout(ctx);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 10), Ui.dp(ctx, 12), Ui.dp(ctx, 10));
        panel.setBackground(Ui.round(0xF2151D2D, 20, 0x447EA6FF, 1));
        panel.setElevation(Ui.dp(ctx, 14));

        LinearLayout head = Ui.hbox(ctx);
        head.addView(Ui.text(ctx, "收起还是收纳？", 15, Ui.TEXT, true),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = Ui.text(ctx, "✕", 15, Ui.SUB, false);
        close.setGravity(Gravity.CENTER);
        close.setPadding(Ui.dp(ctx, 10), 0, Ui.dp(ctx, 2), 0);
        close.setOnClickListener(v -> dismiss());
        head.addView(close);
        panel.addView(head);
        panel.addView(Ui.text(ctx, "收起：暂停全部计时与动画。收纳：贴边待着，计时继续。", 10.5f, Ui.DIM, false));

        LinearLayout row = Ui.hbox(ctx);
        TextView hide = Ui.smallButton(ctx, "✕ 收起", v -> pick("hide"));
        row.addView(hide, new LinearLayout.LayoutParams(0, Ui.dp(ctx, 46), 1f));
        TextView stash = Ui.smallButton(ctx, "📥 收纳", v -> pick("stash"));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, Ui.dp(ctx, 46), 1f);
        slp.leftMargin = Ui.dp(ctx, 6);
        row.addView(stash, slp);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = Ui.dp(ctx, 6);
        panel.addView(row, rlp);

        params = new WindowManager.LayoutParams(panelW, WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        if (Build.VERSION.SDK_INT >= 28) {
            params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        panel.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_OUTSIDE) { dismiss(); return true; }
            return false;
        });
    }

    private void pick(String which) {
        dismiss();
        if (listener != null) listener.onPick(which);
    }

    public void show() {
        if (added) return;
        try {
            wm.addView(panel, params);
            added = true;
            panel.post(() -> {
                int w = panel.getWidth(), h = panel.getHeight();
                if (w <= 0) { panel.measure(android.view.View.MeasureSpec.makeMeasureSpec(panelW,
                        android.view.View.MeasureSpec.AT_MOST),
                        android.view.View.MeasureSpec.makeMeasureSpec(Ui.screenH(ctx),
                                android.view.View.MeasureSpec.AT_MOST));
                    w = panel.getMeasuredWidth(); h = panel.getMeasuredHeight(); }
                params.x = Math.max(Ui.dp(ctx, 8), (Ui.screenW(ctx) - w) / 2);
                params.y = Math.max(Ui.statusBarH(ctx) + Ui.dp(ctx, 20), (Ui.screenH(ctx) - h) / 2);
                try { wm.updateViewLayout(panel, params); } catch (Throwable ignored) {}
            });
        } catch (Throwable t) { added = false; }
    }

    public void dismiss() {
        if (!added) return;
        try { wm.removeView(panel); } catch (Throwable ignored) {}
        added = false;
        if (listener != null) listener.onClosed();
    }

    public boolean isShowing() { return added; }
}
