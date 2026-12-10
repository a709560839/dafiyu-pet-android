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
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/** 悬浮投喂菜单：列出动画分类里的食物，点击后按隐藏偏好结算。 */
public final class FoodPanel {
    public interface Listener {
        void onPick(String food);
        void onClosed();
    }

    private final Context ctx;
    private final WindowManager wm;
    private final int type;
    private final PetWindow pet;
    private final Listener listener;
    private final List<String> foods;
    private LinearLayout panel;
    private WindowManager.LayoutParams params;
    private boolean added;
    private int panelW, screenW, screenH;

    public FoodPanel(Context ctx, WindowManager wm, int type, PetWindow pet, Listener l) {
        this.ctx = ctx;
        this.wm = wm;
        this.type = type;
        this.pet = pet;
        this.listener = l;
        this.foods = PetConfig.get(ctx).actionsOf("吃什么");
        this.screenW = Ui.screenW(ctx);
        this.screenH = Ui.screenH(ctx);
        this.panelW = Math.min(screenW - Ui.dp(ctx, 28), Ui.dp(ctx, 340));
        build();
    }

    private void build() {
        panel = new LinearLayout(ctx);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Ui.dp(ctx, 14), Ui.dp(ctx, 12), Ui.dp(ctx, 14), Ui.dp(ctx, 12));
        panel.setBackground(Ui.round(0xF2151D2D, 20, 0x447EA6FF, 1));
        panel.setElevation(Ui.dp(ctx, 14));

        LinearLayout head = Ui.hbox(ctx);
        head.addView(Ui.text(ctx, "想喂她吃什么？", 16, Ui.TEXT, true),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = Ui.text(ctx, "✕", 16, Ui.SUB, false);
        close.setGravity(Gravity.CENTER);
        close.setPadding(Ui.dp(ctx, 10), 0, Ui.dp(ctx, 2), 0);
        close.setOnClickListener(v -> dismiss());
        head.addView(close);
        panel.addView(head);
        int pts = GameEconomy.points(pet.spec());
        String hungerLine = SettingsStore.get(ctx).hungerEnabled
                ? Hunger.summary(pet.spec()) : "饱腹系统已关闭";
        panel.addView(Ui.text(ctx, "积分 " + pts + " · " + hungerLine
                + "\n她有自己的口味，喜欢什么要靠你猜。", 10.5f, Ui.DIM, false));

        ScrollView scroll = new ScrollView(ctx);
        LinearLayout list = Ui.vbox(ctx);
        list.setPadding(0, Ui.dp(ctx, 5), 0, 0);
        int col = 0;
        LinearLayout row = null;
        for (String food : foods) {
            if (col == 0) {
                row = Ui.hbox(ctx);
                list.addView(row);
            }
            int price = FoodPrefs.price(food);
            TextView b = Ui.smallButton(ctx, food + "  " + price, v -> {
                dismiss();
                if (listener != null) listener.onPick(food);
            });
            if (pts < price) {
                b.setEnabled(false);
                b.setAlpha(0.4f);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(ctx, 42), 1f);
            lp.setMargins(Ui.dp(ctx, 3), Ui.dp(ctx, 3), Ui.dp(ctx, 3), Ui.dp(ctx, 3));
            row.addView(b, lp);
            col++;
            if (col == 2) col = 0;
        }
        if (foods.isEmpty()) list.addView(Ui.text(ctx, "没有可投喂的食物动画", 11, Ui.WARN, false));
        scroll.addView(list);
        panel.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.min(Ui.dp(ctx, 360), (int) (screenH * 0.5f))));
        panel.addView(Ui.text(ctx, "积分不足时食物不可选；投喂直接扣积分，不设商店。喜欢 +4、普通 +2、不喜欢 -1。", 10, Ui.DIM, false));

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
            params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        panel.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_OUTSIDE) {
                dismiss();
                return true;
            }
            return false;
        });
    }

    public void show() {
        if (added) return;
        panel.measure(View.MeasureSpec.makeMeasureSpec(panelW, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int ph = panel.getMeasuredHeight();
        int px = (int) (pet.x() + pet.w() / 2 - panelW / 2f);
        int py = (int) (pet.y() + pet.h() + Ui.dpf(ctx, 10));
        if (py + ph > screenH - Ui.dp(ctx, 20)) py = (int) (pet.y() - ph - Ui.dpf(ctx, 10));
        px = Math.max(Ui.dp(ctx, 8), Math.min(screenW - panelW - Ui.dp(ctx, 8), px));
        py = Math.max(Ui.statusBarH(ctx) + Ui.dp(ctx, 4), Math.min(screenH - ph - Ui.dp(ctx, 16), py));
        params.x = px;
        params.y = py;
        panel.setAlpha(0f);
        try {
            wm.addView(panel, params);
            added = true;
        } catch (Throwable t) {
            added = false;
            if (listener != null) listener.onClosed();
            return;
        }
        panel.animate().alpha(1f).setDuration(120).start();
    }

    public void dismiss() {
        if (!added) {
            if (listener != null) listener.onClosed();
            return;
        }
        try { wm.removeView(panel); } catch (Throwable ignored) {}
        added = false;
        if (listener != null) listener.onClosed();
    }

    public boolean isShowing() { return added; }
}
