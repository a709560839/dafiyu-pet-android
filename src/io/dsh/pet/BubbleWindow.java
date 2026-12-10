package io.dsh.pet;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.InputStream;

/** 头顶气泡：独立、不可触摸的悬浮窗，不挡操作。 */
public final class BubbleWindow {
    private final Context ctx;
    private final WindowManager wm;
    private final int type;
    private final Handler main = new Handler(Looper.getMainLooper());

    private LinearLayout root;
    private LinearLayout card;
    private TailView tail;
    private TextView title, body;
    private ImageView image;
    private WindowManager.LayoutParams params;
    private boolean added;
    private int petX, petY, petW, petH;
    private int screenW, screenH;
    private int generation;
    private Runnable hideTask;
    private int pendingImageGen = -1;
    private boolean tailAtTop;
    private int currentPriority = 0;
    private long currentExpiresAt = 0;

    public BubbleWindow(Context ctx, WindowManager wm, int type) {
        this.ctx = ctx;
        this.wm = wm;
        this.type = type;
        screenW = Ui.screenW(ctx);
        screenH = Ui.screenH(ctx);
    }

    private void build() {
        if (card != null) return;
        card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setMinimumWidth(Ui.dp(ctx, 150));
        card.setPadding(Ui.dp(ctx, 13), Ui.dp(ctx, 10), Ui.dp(ctx, 13), Ui.dp(ctx, 11));
        card.setBackground(Ui.round(0xEBFFFFFF, 16, 0, 0));
        card.setElevation(Ui.dp(ctx, 6));

        tail = new TailView(ctx);
        tail.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(ctx, 18), Ui.dp(ctx, 9)));

        root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.addView(card, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        root.addView(tail);
        root.setAlpha(0f);

        title = new TextView(ctx);
        title.setTextColor(0x992B2B2B);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        title.setTypeface(Ui.font(ctx), Typeface.NORMAL);
        title.setSingleLine(false);
        title.setMaxLines(2);
        title.setEllipsize(null);
        card.addView(title);

        body = new TextView(ctx);
        body.setTextColor(0xFF2B2B2B);
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        body.setTypeface(Ui.font(ctx));
        body.setLineSpacing(Ui.dp(ctx, 3), 1f);
        body.setMaxLines(7);
        body.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        blp.topMargin = Ui.dp(ctx, 3);
        card.addView(body, blp);

        image = new ImageView(ctx);
        image.setAdjustViewBounds(true);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(ctx, 120));
        ilp.topMargin = Ui.dp(ctx, 8);
        ilp.gravity = Gravity.CENTER_HORIZONTAL;
        image.setVisibility(View.GONE);
        card.addView(image, ilp);

        params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = 0;
        params.y = -10000;
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
    }

    public void show(String petName, String text, String meme, int timeoutMs) {
        show(petName, text, meme, timeoutMs, 20);
    }

    public void show(String petName, String text, String meme, int timeoutMs, int priority) {
        main.post(() -> showInternal(petName, text, meme, timeoutMs, priority));
    }

    private void showInternal(String petName, String text, String meme, int timeoutMs, int priority) {
        long now = android.os.SystemClock.uptimeMillis();
        if (added && currentPriority > priority && now < currentExpiresAt) return;
        build();
        generation++;
        final int g = generation;
        title.setText("💭 " + petName);
        body.setText(text == null ? "" : text);
        image.setVisibility(View.GONE);
        image.setImageDrawable(null);
        if (meme != null && !meme.isEmpty()) {
            image.setVisibility(View.VISIBLE);
            loadImage(meme, g);
        }
        if (!added) {
            try {
                wm.addView(root, params);
                added = true;
            } catch (Throwable t) {
                added = false;
                return;
            }
        }
        currentPriority = priority;
        currentExpiresAt = timeoutMs > 0 ? now + timeoutMs : Long.MAX_VALUE;
        measureRoot();
        position();
        root.animate().cancel();
        root.animate().alpha(1f).setDuration(180).start();
        if (hideTask != null) main.removeCallbacks(hideTask);
        hideTask = () -> hideInternal();
        if (timeoutMs > 0) main.postDelayed(hideTask, timeoutMs);
    }

    private void loadImage(String meme, int g) {
        final int maxPx = Math.max(Ui.dp(ctx, 230), Ui.dp(ctx, 120));
        new Thread(() -> {
            // 统一走 MemeImage：GIF 在 Android 9+ 播放动画，旧版本显示首帧。
            android.graphics.drawable.Drawable d = MemeImage.load(ctx, meme, maxPx);
            main.post(() -> {
                if (g != generation || !added) return;
                if (d != null) {
                    image.setImageDrawable(d);
                    image.setVisibility(View.VISIBLE);
                    measureRoot();
                    position();
                } else {
                    image.setVisibility(View.GONE);
                    image.setImageDrawable(null);
                }
            });
        }, "pet-bubble-img").start();
    }

    public void onScreenChanged(int sw, int sh) {
        screenW = sw;
        screenH = sh;
        if (added) position();
    }

    public void moveTo(int px, int py, int pw, int ph) {
        petX = px; petY = py; petW = pw; petH = ph;
        main.post(() -> {
            if (added && card != null) position();
        });
    }

    private void measureRoot() {
        int maxW = Math.min((int) (screenW * 0.86f), Ui.dp(ctx, Math.max(180, 300)));
        card.measure(View.MeasureSpec.makeMeasureSpec(maxW, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        root.measure(View.MeasureSpec.makeMeasureSpec(maxW, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
    }

    private void position() {
        if (root == null || card == null) return;
        int bw = root.getMeasuredWidth();
        int bh = root.getMeasuredHeight();
        if (bw <= 0) bw = Ui.dp(ctx, 200);
        if (bh <= 0) bh = Ui.dp(ctx, 60);
        int topLimit = Ui.statusBarH(ctx) + Ui.dp(ctx, 6);
        int tailH = Ui.dp(ctx, 9);
        int y = petY - bh + tailH - Ui.dp(ctx, 2);
        boolean below = y < topLimit;
        if (below) {
            y = petY + petH + Ui.dp(ctx, 2);
        }
        if (arrangeTail(below)) {
            measureRoot();
            bw = root.getMeasuredWidth();
            bh = root.getMeasuredHeight();
            if (bw <= 0) bw = Ui.dp(ctx, 200);
            if (bh <= 0) bh = Ui.dp(ctx, 60);
            if (below) y = petY + petH + Ui.dp(ctx, 2);
        }
        int x = petX + petW / 2 - bw / 2;
        x = Math.max(Ui.dp(ctx, 8), Math.min(screenW - bw - Ui.dp(ctx, 8), x));
        y = Math.max(Ui.dp(ctx, 2), Math.min(screenH - bh - Ui.dp(ctx, 8), y));
        params.x = x;
        params.y = y;

        // 让尖尖对准女仆中心，而不是永远在气泡正中
        int tailW = tail.getWidth() > 0 ? tail.getWidth() : Ui.dp(ctx, 18);
        int petCenter = petX + petW / 2;
        int bubbleCenter = x + bw / 2;
        int maxShift = Math.max(0, bw / 2 - tailW / 2 - Ui.dp(ctx, 8));
        int shift = Math.max(-maxShift, Math.min(maxShift, petCenter - bubbleCenter));
        tail.setTranslationX(shift);

        try {
            if (added) wm.updateViewLayout(root, params);
        } catch (Throwable ignored) {}
    }

    /** 气泡在女仆上方时尖尖朝下；上方空间不够、放到下方时尖尖朝上。 */
    private boolean arrangeTail(boolean atTop) {
        if (root == null || card == null || tail == null) return false;
        if (atTop == tailAtTop && root.getChildCount() > 0) {
            tail.setPointUp(atTop);
            return false;
        }
        tailAtTop = atTop;
        root.removeAllViews();
        if (atTop) {
            root.addView(tail);
            root.addView(card, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        } else {
            root.addView(card, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            root.addView(tail);
        }
        tail.setPointUp(atTop);
        return true;
    }

    public void hide() {
        main.post(this::hideInternal);
    }

    /** 只隐藏不高于该优先级的气泡；用于 DSH 等低优先级自动消息。 */
    public void hide(int maxPriority) {
        main.post(() -> {
            if (currentPriority > maxPriority) return;
            hideInternal();
        });
    }

    private void hideInternal() {
        currentPriority = 0;
        currentExpiresAt = 0;
        if (hideTask != null) {
            main.removeCallbacks(hideTask);
            hideTask = null;
        }
        if (!added || root == null) return;
        generation++;
        root.animate().cancel();
        root.animate().alpha(0f).setDuration(120).withEndAction(() -> {
            try {
                if (added) wm.removeView(root);
            } catch (Throwable ignored) {}
            added = false;
        }).start();
    }

    public boolean isShowing() { return added; }

    public void destroy() {
        main.post(() -> {
            generation++;
            if (hideTask != null) main.removeCallbacks(hideTask);
            if (added && root != null) {
                try { wm.removeView(root); } catch (Throwable ignored) {}
            }
            added = false;
            root = null;
            card = null;
        });
    }

    private static final class TailView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private boolean pointUp;
        TailView(Context c) { super(c); paint.setColor(0xEBFFFFFF); }
        void setPointUp(boolean up) {
            if (pointUp == up) return;
            pointUp = up;
            invalidate();
        }
        @Override protected void onDraw(Canvas canvas) {
            path.reset();
            if (pointUp) {
                path.moveTo(0, getHeight());
                path.lineTo(getWidth() / 2f, 0);
                path.lineTo(getWidth(), getHeight());
            } else {
                path.moveTo(0, 0);
                path.lineTo(getWidth() / 2f, getHeight());
                path.lineTo(getWidth(), 0);
            }
            path.close();
            canvas.drawPath(path, paint);
        }
    }
}
