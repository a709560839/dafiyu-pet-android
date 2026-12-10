package io.dsh.pet;

import android.content.Context;
import android.graphics.PixelFormat;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * 悬浮动作菜单：桌宠菜单「动作」→ 分类 → 具体动画，三级都在悬浮层里完成，不跳 App。
 * 底部保留「在 App 中打开全部动作」作为高级入口。
 */
public final class ActionCascade {
    public interface Listener {
        void onPlay(String action);
        void onOpenFull();
        void onClosed();
    }

    private final Context ctx;
    private final WindowManager wm;
    private final int type;
    private final PetConfig cfg;
    private final PetWindow pet;
    private final Listener listener;

    private LinearLayout panel;
    private LinearLayout list;
    private TextView title, back;
    private WindowManager.LayoutParams params;
    private boolean added;
    private int level = 0;
    private String category = "";
    private int panelW, panelH;
    private int screenW, screenH;

    public ActionCascade(Context ctx, WindowManager wm, int type, PetWindow pet, Listener l) {
        this.ctx = ctx;
        this.wm = wm;
        this.type = type;
        this.cfg = PetConfig.get(ctx);
        this.pet = pet;
        this.listener = l;
        this.screenW = Ui.screenW(ctx);
        this.screenH = Ui.screenH(ctx);
        this.panelW = Math.min(screenW - Ui.dp(ctx, 28), Ui.dp(ctx, 330));
        this.panelH = Math.min((int) (screenH * 0.66f), Ui.dp(ctx, 540));
        build();
    }

    private void build() {
        panel = new LinearLayout(ctx);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(Ui.round(0xF2151D2D, 24, 0x33AFC4FF, 1));
        panel.setElevation(Ui.dp(ctx, 14));

        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 10), Ui.dp(ctx, 8), Ui.dp(ctx, 8));
        back = Ui.text(ctx, "‹", 22, Ui.ACCENT, true);
        back.setGravity(Gravity.CENTER);
        back.setPadding(Ui.dp(ctx, 4), 0, Ui.dp(ctx, 10), 0);
        back.setOnClickListener(v -> {
            if (level > 0) {
                level = 0;
                category = "";
                render();
            }
        });
        head.addView(back);
        title = Ui.text(ctx, "动作", 16, Ui.TEXT, true);
        title.setTypeface(Ui.font(ctx));
        head.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = Ui.text(ctx, "✕", 16, Ui.SUB, false);
        close.setGravity(Gravity.CENTER);
        close.setPadding(Ui.dp(ctx, 10), Ui.dp(ctx, 4), Ui.dp(ctx, 8), Ui.dp(ctx, 4));
        close.setOnClickListener(v -> dismiss());
        head.addView(close);
        panel.addView(head);

        ScrollView sv = new ScrollView(ctx);
        sv.setFillViewport(true);
        list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(Ui.dp(ctx, 8), 0, Ui.dp(ctx, 8), Ui.dp(ctx, 6));
        sv.addView(list, new ScrollView.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        panel.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView full = Ui.text(ctx, "在 App 中打开全部动作 ↗", 10.5f, Ui.DIM, false);
        full.setGravity(Gravity.CENTER);
        full.setPadding(0, Ui.dp(ctx, 7), 0, Ui.dp(ctx, 9));
        full.setOnClickListener(v -> {
            dismiss();
            listener.onOpenFull();
        });
        panel.addView(full);

        params = new WindowManager.LayoutParams(
                panelW, panelH, type,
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
        int px = (int) (pet.x() + pet.w() / 2f - panelW / 2f);
        int py = (int) (pet.y() + pet.h() + Ui.dpf(ctx, 8));
        if (py + panelH > screenH - Ui.dp(ctx, 18)) {
            py = (int) (pet.y() - panelH - Ui.dpf(ctx, 8));
        }
        px = Math.max(Ui.dp(ctx, 8), Math.min(screenW - panelW - Ui.dp(ctx, 8), px));
        py = Math.max(Ui.statusBarH(ctx) + Ui.dp(ctx, 4),
                Math.min(screenH - panelH - Ui.dp(ctx, 14), py));
        params.x = px;
        params.y = py;
        panel.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_OUTSIDE) {
                dismiss();
                return true;
            }
            return false;
        });
    }

    private void render() {
        list.removeAllViews();
        back.setVisibility(level > 0 ? View.VISIBLE : View.INVISIBLE);
        if (level == 0) {
            title.setText("动作 · 选择分类");
            for (String[] c : categories()) {
                addRow(c[1] + "  " + c[0], c[2] + " 个动作", "\u203A", () -> {
                    category = c[0];
                    level = 1;
                    render();
                });
            }
        } else {
            List<String> actions = actionsOf(category);
            title.setText(category + " · " + actions.size());
            addRow("🎲 随机一个", "从本分类随机点播", "", () -> {
                if (!actions.isEmpty()) {
                    listener.onPlay(actions.get((int) (Math.random() * actions.size())));
                    dismiss();
                }
            });
            for (String a : actions) {
                addRow("▶  " + a, "", "", () -> {
                    listener.onPlay(a);
                    dismiss();
                });
            }
        }
    }

    private void addRow(String main, String sub, String arrow, Runnable action) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 9), Ui.dp(ctx, 12), Ui.dp(ctx, 9));
        row.setBackground(Ui.ripple(0xFF1B2436, 14));
        row.setClickable(true);
        row.setFocusable(true);
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView m = Ui.text(ctx, main, 13.5f, Ui.TEXT, true);
        m.setMaxLines(2);
        m.setEllipsize(android.text.TextUtils.TruncateAt.END);
        col.addView(m);
        if (sub != null && !sub.isEmpty()) {
            TextView s = Ui.text(ctx, sub, 10, Ui.DIM, false);
            s.setPadding(0, Ui.dp(ctx, 1), 0, 0);
            col.addView(s);
        }
        row.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        if (arrow != null && !arrow.isEmpty()) {
            row.addView(Ui.text(ctx, arrow, 16, Ui.DIM, false));
        }
        row.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(ctx, 3);
        list.addView(row, lp);
    }

    private List<String[]> categories() {
        List<String[]> out = new ArrayList<>();
        for (PetConfig.Category c : cfg.categories) {
            out.add(new String[]{c.id, emoji(c.id), String.valueOf(c.actions.size())});
        }
        addCat(out, "余额", "💰", eventsSize("balance"));
        addCat(out, "碎碎念", "💭", eventsSize("whisper"));
        addCat(out, "工作状态", "🩺", eventsSize("workStatus"));
        addCat(out, "点击回应", "👆", cfg.clicks.size());
        addCat(out, "待机", "😴", cfg.idle.size());
        addCat(out, "转向", "↔️", cfg.turn.size());
        addCat(out, "拖拽", "🫳", cfg.drag.size());
        if (!cfg.customNames.isEmpty()) out.add(new String[]{"自定义", "🎞", String.valueOf(cfg.customNames.size())});
        int other = otherActions().size();
        if (other > 0) out.add(new String[]{"其他", "🎬", String.valueOf(other)});
        return out;
    }

    private void addCat(List<String[]> out, String id, String emoji, int count) {
        if (count > 0) out.add(new String[]{id, emoji, String.valueOf(count)});
    }

    private int eventsSize(String kind) {
        List<String> l = cfg.events.get(kind);
        return l == null ? 0 : l.size();
    }

    private List<String> actionsOf(String cat) {
        switch (cat) {
            case "余额": return safe(cfg.events.get("balance"));
            case "碎碎念": return safe(cfg.events.get("whisper"));
            case "工作状态": return safe(cfg.events.get("workStatus"));
            case "点击回应": return new ArrayList<>(cfg.clicks);
            case "待机": return new ArrayList<>(cfg.idle);
            case "转向": return new ArrayList<>(cfg.turn);
            case "拖拽": return new ArrayList<>(cfg.drag);
            case "自定义": return new ArrayList<>(cfg.customNames);
            case "其他": return otherActions();
            default: return new ArrayList<>(cfg.actionsOf(cat));
        }
    }

    private List<String> safe(List<String> l) {
        return l == null ? new ArrayList<>() : new ArrayList<>(l);
    }

    private List<String> otherActions() {
        List<String> out = new ArrayList<>();
        for (String n : cfg.allNames) if ("其他".equals(cfg.categoryOf(n))) out.add(n);
        return out;
    }

    private String emoji(String id) {
        switch (id) {
            case "小动作": return "✨";
            case "玩耍": return "🎮";
            case "吃什么": return "🍙";
            case "时节": return "🍂";
            case "文字": return "💬";
            default: return "🎬";
        }
    }

    public void show() {
        if (added) return;
        render();
        panel.setAlpha(0f);
        panel.setScaleX(0.94f);
        panel.setScaleY(0.94f);
        panel.setPivotX(panelW / 2f);
        panel.setPivotY(0);
        try {
            wm.addView(panel, params);
            added = true;
        } catch (Throwable t) {
            added = false;
            listener.onClosed();
            Ui.toast(ctx.getApplicationContext(), "动作菜单打不开：" + t.getClass().getSimpleName());
            return;
        }
        panel.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(150).start();
    }

    public void dismiss() {
        if (!added) {
            listener.onClosed();
            return;
        }
        panel.animate().alpha(0f).scaleX(0.95f).scaleY(0.95f).setDuration(110)
                .withEndAction(() -> {
                    try { if (added) wm.removeView(panel); } catch (Throwable ignored) {}
                    added = false;
                    listener.onClosed();
                }).start();
    }

    public boolean isShowing() { return added; }
}
