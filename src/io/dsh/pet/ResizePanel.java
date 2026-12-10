package io.dsh.pet;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 悬浮「调整大小」二级面板：拖动进度条实时缩放，完成/取消。 */
public final class ResizePanel {
    public interface Listener {
        void onClosed();
    }

    private final Context ctx;
    private final WindowManager wm;
    private final int type;
    private final PetWindow pet;
    private final Listener listener;
    private final int min = 92;
    private int max = 200;

    private LinearLayout panel;
    private ResizeBar bar;
    private TextView value;
    private WindowManager.LayoutParams params;
    private boolean added;
    private int initialSize;
    private int pendingSize;
    private int panelW;
    private int screenW, screenH;

    public ResizePanel(Context ctx, WindowManager wm, int type, PetWindow pet, Listener l) {
        this.ctx = ctx;
        this.wm = wm;
        this.type = type;
        this.pet = pet;
        this.listener = l;
        this.screenW = Ui.screenW(ctx);
        this.screenH = Ui.screenH(ctx);
        this.panelW = Math.min(screenW - Ui.dp(ctx, 32), Ui.dp(ctx, 310));
        this.max = Math.max(200, Ui.maxPetDp(ctx));
        this.initialSize = Math.max(min, Math.min(max,
                Math.round(pet.w() / ctx.getResources().getDisplayMetrics().density)));
        this.pendingSize = initialSize;
        build();
    }

    private void build() {
        panel = new LinearLayout(ctx);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Ui.dp(ctx, 16), Ui.dp(ctx, 12), Ui.dp(ctx, 16), Ui.dp(ctx, 12));
        panel.setBackground(Ui.round(0xF2151D2D, 20, 0x447EA6FF, 1));
        panel.setElevation(Ui.dp(ctx, 14));

        LinearLayout head = Ui.hbox(ctx);
        TextView title = Ui.text(ctx, "调整大小", 16, Ui.TEXT, true);
        title.setTypeface(Ui.font(ctx));
        head.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = Ui.text(ctx, "✕", 16, Ui.SUB, false);
        close.setGravity(Gravity.CENTER);
        close.setPadding(Ui.dp(ctx, 10), Ui.dp(ctx, 2), Ui.dp(ctx, 2), Ui.dp(ctx, 2));
        close.setOnClickListener(v -> cancel());
        head.addView(close);
        panel.addView(head);

        LinearLayout row = Ui.hbox(ctx);
        row.setPadding(0, Ui.dp(ctx, 10), 0, Ui.dp(ctx, 2));
        row.addView(Ui.text(ctx, "拖动时实时缩放，松手自动保存", 11.5f, Ui.DIM, false),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        value = Ui.text(ctx, initialSize + " dp", 14, Ui.ACCENT, true);
        row.addView(value);
        panel.addView(row);

        bar = new ResizeBar(ctx);
        bar.setProgress((initialSize - min) / (float) (max - min));
        bar.setOnChange(p -> {
            int size = Math.round(min + p * (max - min));
            pendingSize = size;
            value.setText(size + " dp");
            pet.setSizeDp(size, false);
        });
        bar.setOnCommit(() -> {
            SettingsStore st = SettingsStore.get(ctx);
            if (pet.spec() != null) pet.spec().sizeDp = pendingSize;
            else st.sizeDp = pendingSize;
            st.save();
        });
        panel.addView(bar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 42)));
        panel.addView(Ui.text(ctx, "关闭面板也会保留当前大小。", 10.5f, Ui.DIM, false));

        params = new WindowManager.LayoutParams(
                panelW, WindowManager.LayoutParams.WRAP_CONTENT, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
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
                cancel();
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
        int px = (screenW - panelW) / 2;
        int py = (int) (pet.y() + pet.h() + Ui.dpf(ctx, 10));
        if (py + ph > screenH - Ui.dp(ctx, 24)) {
            py = (int) (pet.y() - ph - Ui.dpf(ctx, 10));
        }
        px = Math.max(Ui.dp(ctx, 8), Math.min(screenW - panelW - Ui.dp(ctx, 8), px));
        py = Math.max(Ui.statusBarH(ctx) + Ui.dp(ctx, 4),
                Math.min(screenH - ph - Ui.dp(ctx, 16), py));
        params.x = px;
        params.y = py;
        panel.setAlpha(0f);
        panel.setScaleX(0.95f);
        panel.setScaleY(0.95f);
        panel.setPivotX(panelW / 2f);
        panel.setPivotY(0);
        try {
            wm.addView(panel, params);
            added = true;
        } catch (Throwable t) {
            added = false;
            listener.onClosed();
            return;
        }
        panel.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(140).start();
    }

    private void cancel() {
        dismiss();
    }

    private void done() {
        dismiss();
    }

    public void dismiss() {
        if (!added) {
            listener.onClosed();
            return;
        }
        panel.animate().alpha(0f).scaleX(0.96f).scaleY(0.96f).setDuration(100)
                .withEndAction(() -> {
                    try { if (added) wm.removeView(panel); } catch (Throwable ignored) {}
                    added = false;
                    listener.onClosed();
                }).start();
    }

    public boolean isShowing() { return added; }

    /** 自绘拖动条：不依赖 SeekBar 的窗口内触摸行为。 */
    static final class ResizeBar extends View {
        interface OnChange { void onChange(float p); }
        interface OnCommit { void onCommit(); }
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private float progress;
        private OnChange change;
        private OnCommit commit;

        ResizeBar(Context c) {
            super(c);
            setClickable(true);
            setFocusable(true);
        }

        void setProgress(float p) {
            progress = Math.max(0f, Math.min(1f, p));
            invalidate();
        }

        void setOnChange(OnChange l) { change = l; }
        void setOnCommit(OnCommit l) { commit = l; }

        private int pad() { return Ui.dp(getContext(), 14); }

        private void setFromX(float x) {
            int p = pad();
            float usable = Math.max(1, getWidth() - p * 2);
            float v = (x - p) / usable;
            progress = Math.max(0f, Math.min(1f, v));
            invalidate();
            if (change != null) change.onChange(progress);
        }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            int p = pad();
            float cy = h / 2f;
            float trackH = Ui.dpf(getContext(), 3.5f);
            paint.setColor(0xFF2B3650);
            rect.set(p, cy - trackH / 2, w - p, cy + trackH / 2);
            c.drawRoundRect(rect, trackH, trackH, paint);
            float x = p + (w - p * 2) * progress;
            paint.setColor(Ui.ACCENT);
            rect.set(p, cy - trackH / 2, x, cy + trackH / 2);
            c.drawRoundRect(rect, trackH, trackH, paint);
            paint.setColor(0xFFEAF1FF);
            float r = Ui.dpf(getContext(), 9f);
            c.drawCircle(x, cy, r, paint);
            paint.setColor(Ui.ACCENT);
            c.drawCircle(x, cy, r * 0.55f, paint);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                case MotionEvent.ACTION_MOVE:
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    setFromX(e.getX());
                    return true;
                case MotionEvent.ACTION_UP:
                    setFromX(e.getX());
                    if (commit != null) commit.onCommit();
                    performClick();
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    return true;
                default:
                    return super.onTouchEvent(e);
            }
        }

        @Override public boolean performClick() {
            super.performClick();
            return true;
        }
    }
}
