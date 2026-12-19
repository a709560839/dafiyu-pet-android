package io.dsh.pet;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 全屏特效层：碰撞粒子、得分飘字、飞行拖尾、小游戏靶子与 HUD。不可触摸。 */
public final class FxOverlay {
    public static final class Target {
        public float x, y, r;
        public int hue;
        public int points;
        public boolean bowl;
        public boolean grounded;
        public float vy;
        public float phase;
        public Target(float x, float y, float r, int hue) {
            this(x, y, r, hue, 10);
        }
        public Target(float x, float y, float r, int hue, int points) {
            this.x = x; this.y = y; this.r = r; this.hue = hue; this.points = points;
            this.phase = (float) (Math.random() * Math.PI * 2);
        }
    }

    public static final class Obstacle {
        public float x, y, w, h;
        public Obstacle(float x, float y, float w, float h) {
            this.x = x; this.y = y; this.w = w; this.h = h;
        }
    }

    private static final class Particle {
        float x, y, vx, vy, life, max, size;
        int color;
    }

    private static final class FloatText {
        String text;
        float x, y, life, max;
        int color;
        float size;
    }

    private static final class FoodFly {
        float sx, sy, tx, ty, life, max, arc;
        boolean bowl;
    }

    private static final class BowlDrop {
        float x, y, ground, life, max, scale;
    }

    private static final class Trail {
        float x, y, life;
    }

    private final Context ctx;
    private final WindowManager wm;
    private final int type;
    private final FxView view;
    private WindowManager.LayoutParams params;
    private boolean added;

    private final List<Particle> particles = new ArrayList<>();
    private final List<FloatText> texts = new ArrayList<>();
    private final List<Target> targets = new ArrayList<>();
    private final List<Trail> trails = new ArrayList<>();
    private final List<FoodFly> foodFlies = new ArrayList<>();
    private final List<BowlDrop> bowlDrops = new ArrayList<>();
    private final List<Obstacle> obstacles = new ArrayList<>();

    private boolean game;
    private boolean aim;
    private boolean joyOn;
    private boolean rice;
    private Bitmap riceBitmap;
    private Bitmap bowlFullBitmap;
    private Bitmap bowlEmptyBitmap;
    private boolean baifanBowl;
    private boolean bowlEmpty;
    private float bowlX, bowlY, bowlW;
    private int baifanScore;
    private boolean autoScoreOn;
    private float autoScoreX, autoScoreY;
    private int autoScore;
    private float aimX, aimY, pullX, pullY;
    private float joyX, joyY;
    private int score, combo;
    private long timeLeftMs;

    public FxOverlay(Context ctx, WindowManager wm, int type) {
        this.ctx = ctx;
        this.wm = wm;
        this.type = type;
        try { riceBitmap = BitmapFactory.decodeStream(ctx.getAssets().open("pic/baifan/rice-ball.png")); } catch (Throwable ignored) {}
        try { bowlFullBitmap = BitmapFactory.decodeStream(ctx.getAssets().open("pic/baifan/bowl-full.png")); } catch (Throwable ignored) {}
        try { bowlEmptyBitmap = BitmapFactory.decodeStream(ctx.getAssets().open("pic/baifan/bowl-empty.png")); } catch (Throwable ignored) {}
        view = new FxView(ctx);
        params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        if (Build.VERSION.SDK_INT >= 28) {
            params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
    }

    public void attach() {
        if (added) return;
        try {
            wm.addView(view, params);
            added = true;
        } catch (Throwable ignored) {}
    }

    public boolean isAttached() { return added; }

    public void detach() {
        if (!added) return;
        try { wm.removeView(view); } catch (Throwable ignored) {}
        added = false;
    }

    public void burst(float x, float y, int color, int count) {
        for (int i = 0; i < count; i++) {
            Particle p = new Particle();
            double a = Math.random() * Math.PI * 2;
            double speed = Ui.dpf(ctx, 40) + Math.random() * Ui.dpf(ctx, 150);
            p.x = x; p.y = y;
            p.vx = (float) Math.cos(a) * (float) speed;
            p.vy = (float) Math.sin(a) * (float) speed;
            p.max = 0.45f + (float) Math.random() * 0.45f;
            p.life = p.max;
            p.size = Ui.dpf(ctx, 2.5f + (float) Math.random() * 3.5f);
            p.color = color;
            particles.add(p);
        }
        view.invalidate();
    }

    public void popText(float x, float y, String text, int color, float sizeSp) {
        FloatText t = new FloatText();
        t.text = text;
        t.x = x; t.y = y;
        t.max = 1.0f; t.life = 1.0f;
        t.color = color;
        t.size = Ui.dpf(ctx, sizeSp);
        texts.add(t);
        view.invalidate();
    }

    public void addTrail(float x, float y) {
        Trail t = new Trail();
        t.x = x; t.y = y; t.life = 0.35f;
        trails.add(t);
        if (trails.size() > 36) trails.remove(0);
    }

    public void setTargets(List<Target> list) {
        targets.clear();
        if (list != null) targets.addAll(list);
        view.invalidate();
    }

    public void setObstacles(List<Obstacle> list) {
        obstacles.clear();
        if (list != null) obstacles.addAll(list);
        view.invalidate();
    }

    public void setAim(boolean on, float x, float y, float px, float py) {
        aim = on; aimX = x; aimY = y; pullX = px; pullY = py;
        view.invalidate();
    }

    public void setJoystick(boolean on, float x, float y) {
        joyOn = on;
        joyX = x;
        joyY = y;
        view.invalidate();
    }

    public void flyFood(float sx, float sy, float tx, float ty, long ms, boolean bowl) {
        FoodFly f = new FoodFly();
        f.sx = sx; f.sy = sy; f.tx = tx; f.ty = ty;
        f.max = Math.max(0.2f, ms / 1000f); f.life = f.max;
        f.arc = Ui.dpf(ctx, 28); f.bowl = bowl;
        foodFlies.add(f);
        view.invalidate();
    }

    public void dropEmptyBowl(float x, float y, float ground, float scale) {
        BowlDrop b = new BowlDrop();
        b.x = x; b.y = y; b.ground = ground; b.scale = scale;
        b.max = 1.5f; b.life = b.max;
        bowlDrops.add(b);
        view.invalidate();
    }

    public void setRice(boolean on) { rice = on; view.invalidate(); }

    public void setAutoScore(boolean on, float x, float y, int score) {
        autoScoreOn = on;
        autoScoreX = x;
        autoScoreY = y;
        autoScore = score;
        view.invalidate();
    }

    public void setBaifanBowl(boolean on, float x, float y, float w, boolean empty, int score) {
        baifanBowl = on;
        bowlX = x;
        bowlY = y;
        bowlW = w;
        bowlEmpty = empty;
        baifanScore = score;
        view.invalidate();
    }

    public void setGame(boolean on, int score, int combo, long timeLeftMs) {
        this.game = on;
        this.score = score;
        this.combo = combo;
        this.timeLeftMs = timeLeftMs;
        view.invalidate();
    }

    /** 只清拖影/粒子/飘字，保留游戏目标与饭团状态。 */
    public void clearTransient() {
        particles.clear();
        texts.clear();
        trails.clear();
        view.invalidate();
    }

    public void clearAll() {
        particles.clear();
        texts.clear();
        trails.clear();
        foodFlies.clear();
        bowlDrops.clear();
        targets.clear();
        obstacles.clear();
        aim = false;
        joyOn = false;
        game = false;
        rice = false;
        baifanBowl = false;
        autoScoreOn = false;
        view.invalidate();
    }

    /** 推进特效；返回是否还需要继续刷新。 */
    public boolean tick(float dt) {
        boolean active = game || !targets.isEmpty();
        for (int i = particles.size() - 1; i >= 0; i--) {
            Particle p = particles.get(i);
            p.life -= dt;
            if (p.life <= 0) { particles.remove(i); continue; }
            p.vy += Ui.dpf(ctx, 900) * dt;
            p.x += p.vx * dt;
            p.y += p.vy * dt;
            p.vx *= (1 - 1.5f * dt);
            active = true;
        }
        for (int i = texts.size() - 1; i >= 0; i--) {
            FloatText t = texts.get(i);
            t.life -= dt;
            if (t.life <= 0) { texts.remove(i); continue; }
            t.y -= Ui.dpf(ctx, 55) * dt;
            active = true;
        }
        for (int i = trails.size() - 1; i >= 0; i--) {
            Trail t = trails.get(i);
            t.life -= dt;
            if (t.life <= 0) trails.remove(i);
            else active = true;
        }
        for (int i = foodFlies.size() - 1; i >= 0; i--) {
            FoodFly f = foodFlies.get(i);
            f.life -= dt;
            if (f.life <= 0) { foodFlies.remove(i); continue; }
            active = true;
        }
        for (int i = bowlDrops.size() - 1; i >= 0; i--) {
            BowlDrop b = bowlDrops.get(i);
            b.life -= dt;
            if (b.life <= 0) { bowlDrops.remove(i); continue; }
            active = true;
        }
        if (active) view.invalidate();
        return active;
    }

    private final class FxView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        FxView(Context c) {
            super(c);
            setLayerType(LAYER_TYPE_HARDWARE, null);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth(), h = getHeight();

            // 飞行拖尾
            paint.setStyle(Paint.Style.FILL);
            for (Trail t : trails) {
                float a = Math.max(0, Math.min(1, t.life / 0.35f));
                paint.setColor(Color.argb((int) (a * 90), 150, 190, 255));
                canvas.drawCircle(t.x, t.y, Ui.dpf(ctx, 3.5f) * a + 1, paint);
            }

            // 弹弓障碍物
            for (Obstacle o : obstacles) {
                rect.set(o.x, o.y, o.x + o.w, o.y + o.h);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xCC1B2A45);
                canvas.drawRoundRect(rect, Ui.dpf(ctx, 10), Ui.dpf(ctx, 10), paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Ui.dpf(ctx, 1.5f));
                paint.setColor(0xAA6E9BD8);
                canvas.drawRoundRect(rect, Ui.dpf(ctx, 10), Ui.dpf(ctx, 10), paint);
            }
            // 摇杆：外圈常驻，拖动时才画连线和小圆
            if (joyOn) {
                float big = Ui.dpf(ctx, 52);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0x30121A2A);
                canvas.drawCircle(joyX, joyY, big, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Ui.dpf(ctx, 2));
                paint.setColor(0x99FFD37A);
                canvas.drawCircle(joyX, joyY, big, paint);
                if (aim) {
                    paint.setStrokeWidth(Ui.dpf(ctx, 3));
                    paint.setColor(0xCCFFD37A);
                    canvas.drawLine(joyX, joyY, pullX, pullY, paint);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(0xE6FFD37A);
                    canvas.drawCircle(pullX, pullY, Ui.dpf(ctx, 18), paint);
                    paint.setColor(0xFF1B2438);
                    canvas.drawCircle(pullX, pullY, Ui.dpf(ctx, 9), paint);
                }
            }

            // 吃白饭的碗与头顶分数
            if (baifanBowl) {
                Bitmap bowl = bowlEmpty ? bowlEmptyBitmap : bowlFullBitmap;
                if (bowl != null) {
                    paint.setAlpha(245);
                    rect.set(bowlX - bowlW / 2f, bowlY - bowlW, bowlX + bowlW / 2f, bowlY);
                    canvas.drawBitmap(bowl, null, rect, paint);
                    paint.setAlpha(255);
                }
                if (baifanScore > 0) {
                    String sc = String.valueOf(baifanScore);
                    paint.setTextSize(Ui.dpf(ctx, 18));
                    paint.setTypeface(Typeface.DEFAULT_BOLD);
                    paint.setTextAlign(Paint.Align.CENTER);
                    float tw = paint.measureText(sc);
                    rect.set(bowlX - tw / 2f - Ui.dpf(ctx, 13), bowlY - bowlW - Ui.dpf(ctx, 38),
                            bowlX + tw / 2f + Ui.dpf(ctx, 13), bowlY - bowlW - Ui.dpf(ctx, 8));
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(0xF2FFFFFF);
                    canvas.drawRoundRect(rect, Ui.dpf(ctx, 13), Ui.dpf(ctx, 13), paint);
                    paint.setColor(0xFF17406B);
                    canvas.drawText(sc, bowlX, bowlY - bowlW - Ui.dpf(ctx, 15), paint);
                }
            }

            // 饭吃进嘴里 / 空碗掉落
            paint.setStyle(Paint.Style.FILL);
            for (FoodFly f : foodFlies) {
                float p = 1f - Math.max(0, f.life / f.max);
                float x = f.sx + (f.tx - f.sx) * p;
                float y = f.sy + (f.ty - f.sy) * p - (float) Math.sin(Math.PI * p) * f.arc;
                float sc = 1f - 0.86f * p;
                float s = Ui.dpf(ctx, f.bowl ? 24 : 20) * sc;
                Bitmap img = f.bowl ? bowlFullBitmap : riceBitmap;
                if (img != null) {
                    paint.setAlpha((int) (255 * (1f - p * 0.9f)));
                    rect.set(x - s, y - s, x + s, y + s);
                    canvas.drawBitmap(img, null, rect, paint);
                    paint.setAlpha(255);
                }
            }
            for (BowlDrop b : bowlDrops) {
                float t = 1f - Math.max(0, b.life / b.max);
                float drop = Math.max(0, b.ground - b.y);
                float y;
                if (t < 0.45f) y = b.y + drop * (t / 0.45f);
                else if (t < 0.65f) y = b.ground - (float) Math.sin((t - 0.45f) / 0.2f * Math.PI) * Ui.dpf(ctx, 34) * b.scale;
                else y = b.ground;
                float s = Ui.dpf(ctx, 24) * b.scale;
                float alpha = t > 0.85f ? (1f - (t - 0.85f) / 0.15f) : 1f;
                if (bowlEmptyBitmap != null) {
                    paint.setAlpha((int) (230 * Math.max(0, alpha)));
                    rect.set(b.x - s, y - s, b.x + s, y + s);
                    canvas.drawBitmap(bowlEmptyBitmap, null, rect, paint);
                    paint.setAlpha(255);
                }
            }

            if (autoScoreOn) {
                String sc = "🍚 " + autoScore;
                paint.setTextSize(Ui.dpf(ctx, 17));
                paint.setTypeface(Typeface.DEFAULT_BOLD);
                paint.setTextAlign(Paint.Align.CENTER);
                float tw = paint.measureText(sc);
                rect.set(autoScoreX - tw / 2f - Ui.dpf(ctx, 11), autoScoreY - Ui.dpf(ctx, 42),
                        autoScoreX + tw / 2f + Ui.dpf(ctx, 11), autoScoreY - Ui.dpf(ctx, 12));
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xF2FFFFFF);
                canvas.drawRoundRect(rect, Ui.dpf(ctx, 13), Ui.dpf(ctx, 13), paint);
                paint.setColor(0xFF17406B);
                canvas.drawText(sc, autoScoreX, autoScoreY - Ui.dpf(ctx, 19), paint);
            }

            // 小游戏靶子
            long now = android.os.SystemClock.uptimeMillis();
            for (Target t : targets) {
                float pulse = 1f + 0.05f * (float) Math.sin(now / 220.0 + t.phase);
                float r = t.r * pulse;
                if (rice && riceBitmap != null) {
                    Bitmap food = t.bowl && bowlFullBitmap != null ? bowlFullBitmap : riceBitmap;
                    paint.setAlpha(235);
                    RectF dst = new RectF(t.x - r, t.y - r, t.x + r, t.y + r);
                    canvas.drawBitmap(food, null, dst, paint);
                    paint.setAlpha(255);
                    continue;
                }
                int c = rice ? 0xFFFFF1C8 : Color.HSVToColor(new float[]{(t.hue % 360), 0.62f, 1f});
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.argb(36, Color.red(c), Color.green(c), Color.blue(c)));
                canvas.drawCircle(t.x, t.y, r * 1.35f, paint);
                paint.setColor(Color.argb(110, Color.red(c), Color.green(c), Color.blue(c)));
                canvas.drawCircle(t.x, t.y, r, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Ui.dpf(ctx, 2.4f));
                paint.setColor(Color.argb(230, Color.red(c), Color.green(c), Color.blue(c)));
                canvas.drawCircle(t.x, t.y, r * 0.92f, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.argb(240, 255, 255, 255));
                paint.setTextAlign(Paint.Align.CENTER);
                paint.setTextSize(Ui.dpf(ctx, 17));
                paint.setTypeface(Typeface.DEFAULT_BOLD);
                canvas.drawText(rice ? "米" : "✦", t.x, t.y + Ui.dpf(ctx, 6), paint);
            }

            // 粒子
            paint.setStyle(Paint.Style.FILL);
            for (Particle p : particles) {
                float a = Math.max(0, p.life / p.max);
                paint.setColor(Color.argb((int) (a * 230), Color.red(p.color), Color.green(p.color), Color.blue(p.color)));
                canvas.drawCircle(p.x, p.y, p.size * a + 1, paint);
            }

            // 飘字
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(Ui.font(ctx));
            for (FloatText t : texts) {
                float a = Math.max(0, Math.min(1, t.life / t.max));
                paint.setColor(Color.argb((int) (a * 255), Color.red(t.color), Color.green(t.color), Color.blue(t.color)));
                paint.setTextSize(t.size);
                paint.setShadowLayer(Ui.dpf(ctx, 4), 0, Ui.dpf(ctx, 2), 0xAA000000);
                canvas.drawText(t.text, t.x, t.y, paint);
                paint.clearShadowLayer();
            }

            // 小游戏 HUD
            if (game) {
                String left = String.format(Locale.US, "%.1f", Math.max(0, timeLeftMs) / 1000.0);
                String label = "🏆 " + score + "   ·   x" + Math.max(1, combo) + " 连击   ·   ⏱ " + left + "s";
                paint.setTextSize(Ui.dpf(ctx, 15));
                paint.setTypeface(Typeface.DEFAULT_BOLD);
                float tw = paint.measureText(label);
                float pad = Ui.dpf(ctx, 16);
                float top = Ui.statusBarH(ctx) + Ui.dpf(ctx, 12);
                rect.set(w / 2f - tw / 2f - pad, top, w / 2f + tw / 2f + pad, top + Ui.dpf(ctx, 38));
                paint.setColor(0xE6121A2A);
                canvas.drawRoundRect(rect, Ui.dpf(ctx, 19), Ui.dpf(ctx, 19), paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Ui.dpf(ctx, 1));
                paint.setColor(0x557EA6FF);
                canvas.drawRoundRect(rect, Ui.dpf(ctx, 19), Ui.dpf(ctx, 19), paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xFFEAF2FF);
                paint.setTextAlign(Paint.Align.CENTER);
                canvas.drawText(label, w / 2f, top + Ui.dpf(ctx, 25), paint);
            }
        }
    }
}
