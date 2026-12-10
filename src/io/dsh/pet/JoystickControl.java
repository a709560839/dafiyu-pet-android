package io.dsh.pet;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

/** 小游戏底部常驻摇杆：外圈固定，内圈可拖出，附带开始提示。 */
public final class JoystickControl {
    private final Context ctx;
    private final WindowManager wm;
    private final int type;
    private final int stripH;
    private final float centerY;
    private final View view;
    private WindowManager.LayoutParams params;
    private boolean added;
    private boolean showHint = true;
    private boolean active;
    private float knobX, knobY;

    public JoystickControl(Context ctx, WindowManager wm, int type, float screenH, float centerY) {
        this.ctx = ctx;
        this.wm = wm;
        this.type = type;
        this.stripH = Ui.dp(ctx, 340);
        this.centerY = stripH - (screenH - centerY);
        this.knobX = Ui.screenW(ctx) / 2f;
        this.knobY = this.centerY;
        view = new JoystickView(ctx);
        params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, stripH, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.BOTTOM;
    }

    public void show() {
        if (added) return;
        try {
            wm.addView(view, params);
            added = true;
        } catch (Throwable t) {
            added = false;
        }
    }

    public void dismiss() {
        if (!added) return;
        try { wm.removeView(view); } catch (Throwable ignored) {}
        added = false;
    }

    public boolean isShowing() { return added; }

    /** 由管理器在拖动时更新内圈位置，坐标使用屏幕坐标。 */
    public void setKnob(float rawX, float rawY, boolean active) {
        this.active = active;
        this.knobX = rawX;
        this.knobY = rawY - (Ui.screenH(ctx) - stripH);
        view.invalidate();
    }

    public void resetKnob() {
        active = false;
        knobX = Ui.screenW(ctx) / 2f;
        knobY = centerY;
        view.invalidate();
    }

    public void hideHint() {
        if (!showHint) return;
        showHint = false;
        view.invalidate();
    }

    private final class JoystickView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        JoystickView(Context c) { super(c); setLayerType(LAYER_TYPE_HARDWARE, null); }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float cx = Ui.screenW(ctx) / 2f;
            float r = Ui.dpf(ctx, 52);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x30121A2A);
            canvas.drawCircle(cx, centerY, r, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Ui.dpf(ctx, 2));
            paint.setColor(0x99FFD37A);
            canvas.drawCircle(cx, centerY, r, paint);
            if (active) {
                paint.setStrokeWidth(Ui.dpf(ctx, 3));
                paint.setColor(0xCCFFD37A);
                canvas.drawLine(cx, centerY, knobX, knobY, paint);
            }
            // 内圈常驻：松手后回到外圈中心，避免看起来消失
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xE6FFD37A);
            canvas.drawCircle(knobX, knobY, Ui.dpf(ctx, 18), paint);
            paint.setColor(0xFF1B2438);
            canvas.drawCircle(knobX, knobY, Ui.dpf(ctx, 9), paint);
            if (showHint) {
                String hint = "拖动摇杆开始游戏";
                paint.setTextSize(Ui.dpf(ctx, 12));
                paint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                float w = paint.measureText(hint);
                float pad = Ui.dpf(ctx, 10);
                float top = centerY - r - Ui.dpf(ctx, 42);
                rect.set(cx - w / 2f - pad, top, cx + w / 2f + pad, top + Ui.dpf(ctx, 30));
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xE6121A2A);
                canvas.drawRoundRect(rect, Ui.dpf(ctx, 14), Ui.dpf(ctx, 14), paint);
                paint.setColor(0xFFFFE7A8);
                paint.setTextAlign(Paint.Align.CENTER);
                canvas.drawText(hint, cx, top + Ui.dpf(ctx, 20), paint);
            }
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            PetManager m = PetManager.get(ctx);
            if (m == null) return true;
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                hideHint();
                m.onJoystickTouch(e);
                return true;
            }
            m.onJoystickTouch(e);
            return true;
        }
    }
}
