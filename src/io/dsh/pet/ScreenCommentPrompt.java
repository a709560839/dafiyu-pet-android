package io.dsh.pet;

import android.content.Context;
import android.graphics.PixelFormat;
import android.os.Build;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 点读屏时先问一句「想对桌宠说什么」的悬浮输入框。 */
public final class ScreenCommentPrompt {
    public interface Listener { void onSend(String text); void onClosed(); }

    private final Context ctx;
    private final WindowManager wm;
    private final int type;
    private final Listener listener;
    private final LinearLayout panel;
    private final EditText input;
    private WindowManager.LayoutParams params;
    private boolean added;
    private final int panelW;

    public ScreenCommentPrompt(Context ctx, WindowManager wm, int type, Listener l) {
        this.ctx = ctx; this.wm = wm; this.type = type; this.listener = l;
        this.panelW = Math.min(Ui.screenW(ctx) - Ui.dp(ctx, 28), Ui.dp(ctx, 330));
        panel = new LinearLayout(ctx);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Ui.dp(ctx, 14), Ui.dp(ctx, 12), Ui.dp(ctx, 14), Ui.dp(ctx, 12));
        panel.setBackground(Ui.round(0xF2151D2D, 20, 0x447EA6FF, 1));
        panel.setElevation(Ui.dp(ctx, 16));

        LinearLayout head = Ui.hbox(ctx);
        head.addView(Ui.text(ctx, "先对桌宠说一句", 16, Ui.TEXT, true),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = Ui.text(ctx, "✕", 16, Ui.SUB, false);
        close.setGravity(Gravity.CENTER);
        close.setPadding(Ui.dp(ctx, 10), 0, Ui.dp(ctx, 2), 0);
        close.setOnClickListener(v -> dismiss());
        head.addView(close);
        panel.addView(head);
        panel.addView(Ui.text(this.ctx, "留空则直接按默认读屏指令。", 10.5f, Ui.DIM, false));
        input = Ui.input(ctx, "例如：看看我现在在忙什么，吐槽一下", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(2);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setMaxLines(4);
        panel.addView(input);
        TextView send = Ui.button(ctx, "发送并读屏", v -> {
            String text = input.getText().toString().trim();
            dismiss();
            if (listener != null) listener.onSend(text);
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(ctx, 6);
        panel.addView(send, lp);

        params = new WindowManager.LayoutParams(panelW, WindowManager.LayoutParams.WRAP_CONTENT, type,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        if (Build.VERSION.SDK_INT >= 28) {
            params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        panel.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_OUTSIDE) { dismiss(); return true; }
            return false;
        });
    }

    public void show() {
        if (added) return;
        try {
            wm.addView(panel, params);
            added = true;
            panel.post(() -> {
                int w = panel.getWidth(), h = panel.getHeight();
                if (w <= 0) {
                    panel.measure(android.view.View.MeasureSpec.makeMeasureSpec(panelW,
                            android.view.View.MeasureSpec.AT_MOST),
                            android.view.View.MeasureSpec.makeMeasureSpec(Ui.screenH(ctx),
                                    android.view.View.MeasureSpec.AT_MOST));
                    w = panel.getMeasuredWidth(); h = panel.getMeasuredHeight();
                }
                params.x = Math.max(Ui.dp(ctx, 8), (Ui.screenW(ctx) - w) / 2);
                params.y = Math.max(Ui.statusBarH(ctx) + Ui.dp(ctx, 40), (Ui.screenH(ctx) - h) / 2);
                try { wm.updateViewLayout(panel, params); } catch (Throwable ignored) {}
                input.requestFocus();
                try {
                    InputMethodManager im = (InputMethodManager) ctx.getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (im != null) im.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
                } catch (Throwable ignored) {}
            });
        } catch (Throwable t) { added = false; }
    }

    public void dismiss() {
        if (!added) return;
        try { wm.removeView(panel); } catch (Throwable ignored) {}
        added = false;
        try {
            InputMethodManager im = (InputMethodManager) ctx.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (im != null) im.hideSoftInputFromWindow(panel.getWindowToken(), 0);
        } catch (Throwable ignored) {}
        if (listener != null) listener.onClosed();
    }

    public boolean isShowing() { return added; }
}
