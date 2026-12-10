package io.dsh.pet;

import android.content.Context;
import android.graphics.PixelFormat;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 悬浮小游戏二级菜单：弹弓 / 吃白饭。 */
public final class GameMenu {
    public interface Listener { void onPick(String mode); void onClosed(); }

    private final Context ctx;
    private final WindowManager wm;
    private final int type;
    private final Listener listener;
    private LinearLayout panel;
    private WindowManager.LayoutParams params;
    private boolean added;
    private final int panelW;

    public GameMenu(Context ctx, WindowManager wm, int type, Listener l) {
        this.ctx = ctx;
        this.wm = wm;
        this.type = type;
        this.listener = l;
        this.panelW = Math.min(Ui.screenW(ctx) - Ui.dp(ctx, 28), Ui.dp(ctx, 320));
        build();
    }

    private void build() {
        panel = new LinearLayout(ctx);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Ui.dp(ctx, 14), Ui.dp(ctx, 12), Ui.dp(ctx, 14), Ui.dp(ctx, 12));
        panel.setBackground(Ui.round(0xF2151D2D, 20, 0x447EA6FF, 1));
        panel.setElevation(Ui.dp(ctx, 14));

        LinearLayout head = Ui.hbox(ctx);
        head.addView(Ui.text(ctx, "玩点什么？", 16, Ui.TEXT, true),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = Ui.text(ctx, "✕", 16, Ui.SUB, false);
        close.setGravity(Gravity.CENTER);
        close.setPadding(Ui.dp(ctx, 10), 0, Ui.dp(ctx, 2), 0);
        close.setOnClickListener(v -> dismiss());
        head.addView(close);
        panel.addView(head);
        panel.addView(Ui.text(ctx, "小游戏不消耗积分，结算后按分数加积分。", 10.5f, Ui.DIM, false));

        panel.addView(button("🎯 弹弓小游戏", "拖动底部摇杆发射，吃球得分", "sling"));
        panel.addView(button("🍙 吃白饭·手动", "摇杆控制碗，桌宠追着碗跑", "rice"));
        panel.addView(button("🎬 吃白饭·自动演出", "复刻原版：饭掉地上，桌宠自己捡", "auto"));
        panel.addView(Ui.text(ctx, "吃白饭使用最新上游素材：期待开饭 / 碗饭 / 饭团。", 10, Ui.DIM, false));

        params = new WindowManager.LayoutParams(
                panelW, WindowManager.LayoutParams.WRAP_CONTENT, type,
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

    private LinearLayout button(String title, String sub, String mode) {
        LinearLayout box = Ui.vbox(ctx);
        box.setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 8), Ui.dp(ctx, 12), Ui.dp(ctx, 8));
        box.setBackground(Ui.round(0x221F8AFF, 14, 0x331F8AFF, 1));
        TextView t = Ui.text(ctx, title, 15, Ui.TEXT, true);
        box.addView(t);
        box.addView(Ui.text(ctx, sub, 10.5f, Ui.DIM, false));
        box.setOnClickListener(v -> {
            dismiss();
            if (listener != null) listener.onPick(mode);
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(ctx, 8);
        box.setLayoutParams(lp);
        return box;
    }

    public void show() {
        if (added) return;
        try {
            wm.addView(panel, params);
            added = true;
            panel.post(this::place);
        } catch (Throwable ignored) { added = false; }
    }

    private void place() {
        if (!added) return;
        int w = panel.getWidth(), h = panel.getHeight();
        if (w <= 0) { panel.measure(android.view.View.MeasureSpec.makeMeasureSpec(panelW, android.view.View.MeasureSpec.AT_MOST), android.view.View.MeasureSpec.makeMeasureSpec(Ui.screenH(ctx), android.view.View.MeasureSpec.AT_MOST)); w = panel.getMeasuredWidth(); h = panel.getMeasuredHeight(); }
        params.x = Math.max(Ui.dp(ctx, 8), (Ui.screenW(ctx) - w) / 2);
        params.y = Math.max(Ui.statusBarH(ctx) + Ui.dp(ctx, 20), (Ui.screenH(ctx) - h) / 2);
        try { wm.updateViewLayout(panel, params); } catch (Throwable ignored) {}
    }

    public void dismiss() {
        if (!added) return;
        try { wm.removeView(panel); } catch (Throwable ignored) {}
        added = false;
        if (listener != null) listener.onClosed();
    }

    public boolean isShowing() { return added; }
}
