package io.dsh.pet;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** 长按弹出的触屏动作面板（3×3 大按钮，替代桌面右键级联菜单）。 */
public final class ActionSheet {
    public interface Listener {
        void onAction(String key);
        void onClosed();
        void onDragStart(float x, float y);
        void onDragMove(float x, float y);
        void onDragEnd(float x, float y);
    }

    private final Context ctx;
    private final WindowManager wm;
    private final int type;
    private final PetWindow pet;
    private final Listener listener;
    private final LinearLayout panel;
    private FrameLayout root;
    private WindowManager.LayoutParams params;
    private boolean added;
    private int panelW, panelH;
    private int screenW, screenH;
    private boolean draggingOutside;
    private boolean touchable = true;
    private boolean readScreenMode;
    private boolean closed;
    private final Handler watchdog = new Handler(Looper.getMainLooper());
    private Runnable watchdogTask;

    private static final String[][] ITEMS = {
            {"chat", "💬", "对话"},
            {"whisper", "💭", "碎碎念"},
            {"balance", "💰", "查余额"},
            {"actions", "🎬", "动作"},
            {"feed", "🍙", "投喂"},
            {"game", "🎮", "小游戏"},
            {"status", "🩺", "状态"},
            {"settings", "⚙️", "设置"},
            {"hide", "✕", "收起"},
    };

    public ActionSheet(Context ctx, WindowManager wm, int type, PetWindow pet, Listener l) {
        this(ctx, wm, type, pet, l, false);
    }

    public ActionSheet(Context ctx, WindowManager wm, int type, PetWindow pet, Listener l,
                       boolean readScreenMode) {
        this.readScreenMode = readScreenMode;
        this.ctx = ctx;
        this.wm = wm;
        this.type = type;
        this.pet = pet;
        this.listener = l;
        this.screenW = Ui.screenW(ctx);
        this.screenH = Ui.screenH(ctx);
        panel = new LinearLayout(ctx);
        build();
        root = new FrameLayout(ctx);
        root.setBackgroundColor(Color.TRANSPARENT);
        root.addView(panel, new FrameLayout.LayoutParams(
                panelW, FrameLayout.LayoutParams.WRAP_CONTENT));
        root.setOnTouchListener(this::onRootTouch);
        params = new WindowManager.LayoutParams(
                screenW, screenH,
                type, flagsFor(touchable),
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        if (Build.VERSION.SDK_INT >= 28) {
            params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
    }

    private void build() {
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Ui.dp(ctx, 10), Ui.dp(ctx, 10), Ui.dp(ctx, 10), Ui.dp(ctx, 8));
        panel.setBackground(Ui.round(0xF2151D2D, 24, 0x33AFC4FF, 1));
        panel.setElevation(Ui.dp(ctx, 12));

        LinearLayout head = Ui.hbox(ctx);
        TextView title = Ui.text(ctx, "想让" + pet.name() + "做什么？", 14, Ui.TEXT, true);
        title.setTypeface(Ui.font(ctx));
        head.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = Ui.text(ctx, "✕", 15, Ui.SUB, true);
        close.setGravity(Gravity.CENTER);
        close.setPadding(Ui.dp(ctx, 10), Ui.dp(ctx, 2), Ui.dp(ctx, 4), Ui.dp(ctx, 2));
        close.setOnClickListener(v -> dismiss());
        head.addView(close);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hlp.bottomMargin = Ui.dp(ctx, 4);
        panel.addView(head, hlp);

        for (int r = 0; r < 3; r++) {
            LinearLayout row = Ui.hbox(ctx);
            for (int c = 0; c < 3; c++) {
                final String[] it = ITEMS[r * 3 + c];
                LinearLayout cell = new LinearLayout(ctx);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER);
                cell.setPadding(Ui.dp(ctx, 4), Ui.dp(ctx, 10), Ui.dp(ctx, 4), Ui.dp(ctx, 9));
                cell.setBackground(Ui.ripple(0xFF1E283B, 16));
                cell.setClickable(true);
                cell.setFocusable(true);
                TextView emoji = Ui.text(ctx, it[1], 21, Ui.TEXT, false);
                emoji.setGravity(Gravity.CENTER);
                TextView label = Ui.text(ctx, it[2], 11.5f, Ui.SUB, true);
                label.setGravity(Gravity.CENTER);
                label.setPadding(0, Ui.dp(ctx, 2), 0, 0);
                cell.addView(emoji);
                cell.addView(label);
                cell.setOnClickListener(v -> {
                    dismiss();
                    listener.onAction(it[0]);
                });
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                clp.setMargins(Ui.dp(ctx, 3), Ui.dp(ctx, 3), Ui.dp(ctx, 3), Ui.dp(ctx, 3));
                row.addView(cell, clp);
            }
            panel.addView(row, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }

        LinearLayout bottomRow = Ui.hbox(ctx);
        TextView resize = Ui.smallButton(ctx, "📏 大小", v -> {
            dismiss();
            listener.onAction("resize");
        });
        bottomRow.addView(resize, new LinearLayout.LayoutParams(0, Ui.dp(ctx, 44), 1f));
        TextView home = Ui.smallButton(ctx, "🏠 回原位", v -> {
            dismiss();
            listener.onAction("home");
        });
        LinearLayout.LayoutParams homeLp = new LinearLayout.LayoutParams(0, Ui.dp(ctx, 44), 1f);
        homeLp.leftMargin = Ui.dp(ctx, 6);
        bottomRow.addView(home, homeLp);
        TextView stash = Ui.smallButton(ctx, readScreenMode ? "👁 读屏" : "📥 收纳", v -> {
            dismiss();
            listener.onAction(readScreenMode ? "read_screen" : "stash");
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, Ui.dp(ctx, 44), 1f);
        slp.leftMargin = Ui.dp(ctx, 6);
        bottomRow.addView(stash, slp);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.setMargins(Ui.dp(ctx, 3), Ui.dp(ctx, 5), Ui.dp(ctx, 3), Ui.dp(ctx, 2));
        panel.addView(bottomRow, rlp);

        TextView hint = Ui.text(ctx, "拖动甩飞 · 单击摸头 · 长按呼出", 10.5f, Ui.DIM, false);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, Ui.dp(ctx, 6), 0, 0);
        panel.addView(hint);
        panelW = Ui.dp(ctx, 300);
    }

    public void show() { show(true); }

    public void show(boolean touchable) {
        if (added) return;
        this.touchable = touchable;
        panel.measure(View.MeasureSpec.makeMeasureSpec(panelW, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        panelH = panel.getMeasuredHeight();
        int px = (int) (pet.x() + pet.w() / 2 - panelW / 2f);
        int py = (int) (pet.y() + pet.h() + Ui.dpf(ctx, 8));
        if (py + panelH > screenH - Ui.dp(ctx, 16)) {
            py = (int) (pet.y() - panelH - Ui.dpf(ctx, 8));
        }
        px = Math.max(Ui.dp(ctx, 8), Math.min(screenW - panelW - Ui.dp(ctx, 8), px));
        py = Math.max(Ui.statusBarH(ctx) + Ui.dp(ctx, 4),
                Math.min(screenH - panelH - Ui.dp(ctx, 12), py));
        // 只让菜单本身占据触摸区域；避免全屏不可点击层卡住系统
        params.width = panelW;
        params.height = panelH;
        params.x = px;
        params.y = py;
        panel.setLayoutParams(new FrameLayout.LayoutParams(panelW, panelH));
        panel.setAlpha(0f);
        panel.setScaleX(0.92f);
        panel.setScaleY(0.92f);
        panel.setPivotX(panelW / 2f);
        panel.setPivotY(0);
        try {
            wm.addView(root, params);
            added = true;
        } catch (Throwable t) {
            added = false;
            return;
        }
        panel.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(160).start();
        if (watchdogTask != null) watchdog.removeCallbacks(watchdogTask);
        watchdogTask = this::dismissNow;
        watchdog.postDelayed(watchdogTask, 60000);
    }

    private int flagsFor(boolean touchable) {
        int f = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
        if (!touchable) f |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        return f;
    }

    public void setTouchable(boolean touchable) {
        this.touchable = touchable;
        if (!added) return;
        params.flags = flagsFor(touchable);
        try { wm.updateViewLayout(root, params); } catch (Throwable ignored) {}
    }

    private boolean onRootTouch(View v, MotionEvent e) {
        float x = e.getRawX(), y = e.getRawY();
        if (e.getActionMasked() == MotionEvent.ACTION_OUTSIDE) {
            dismissNow();
            return true;
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                draggingOutside = true;
                listener.onDragStart(x, y);
                panel.setVisibility(View.GONE);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!draggingOutside) {
                    draggingOutside = true;
                    listener.onDragStart(x, y);
                    panel.setVisibility(View.GONE);
                }
                listener.onDragMove(x, y);
                return true;
            case MotionEvent.ACTION_UP:
                if (draggingOutside) {
                    listener.onDragEnd(x, y);
                    draggingOutside = false;
                    dismissNow();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (draggingOutside) {
                    listener.onDragEnd(x, y);
                    draggingOutside = false;
                }
                dismissNow();
                return true;
            default:
                return false;
        }
    }

    public void dismiss() {
        if (!added) {
            if (!closed) { closed = true; listener.onClosed(); }
            return;
        }
        panel.animate().alpha(0f).scaleX(0.95f).scaleY(0.95f).setDuration(120)
                .withEndAction(this::removeNow).start();
        // 动画被系统打断时也必须释放触摸层
        watchdog.postDelayed(this::removeNow, 260);
    }

    private void removeNow() {
        if (watchdogTask != null) watchdog.removeCallbacks(watchdogTask);
        watchdog.removeCallbacksAndMessages(null);
        if (added) {
            try { wm.removeView(root); } catch (Throwable ignored) {}
            added = false;
        }
        if (!closed) {
            closed = true;
            listener.onClosed();
        }
    }

    /** 拖动女仆时立即移除菜单，避免 dismissal 动画继续拦截触摸。 */
    public void dismissNow() {
        removeNow();
    }

    public boolean isShowing() { return added; }
}
