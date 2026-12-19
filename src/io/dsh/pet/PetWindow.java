package io.dsh.pet;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.ConsoleMessage;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.webkit.ValueCallback;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 一只桌宠的悬浮窗：WebView 播 106 个透明动画 + 原生触摸层负责
 * 拖动弹簧、甩抛重力反弹、Q 弹、长按菜单/调整大小与点击积分。
 */
public final class PetWindow {
    private static final String TAG = "PetWindow";
    private static final int SLOP_DP = 5;
    private static final float TOUCH_W_RATIO = 0.40f;
    private static final long TAP_MS = 320;

    private final PetManager mgr;
    private final Context ctx;
    private final WindowManager wm;
    private final int type;
    private final SettingsStore.PetSpec spec;
    private final Handler main = new Handler(Looper.getMainLooper());
    private long companionBaseMs;
    private long companionStartElapsed;

    private final FrameLayout root;
    private final WebView web;
    private final BubbleWindow bubble;
    private View touchView;
    private WindowManager.LayoutParams touchParams;
    private boolean touchAdded;
    private boolean fullscreenTouch;

    private WindowManager.LayoutParams params;
    private float x, y, w, h;
    private float touchW, touchH;
    private int sizeDp;
    private boolean webReady;
    private boolean added;
    private boolean passthrough;
    private boolean overlayHidden;

    // 触摸 / 拖拽
    private boolean dragging;
    private boolean flying;
    private boolean wasFlyingDown;
    private float downSpeed;
    private float downRawX, downRawY;
    private float startX, startY;
    private float targetX, targetY;
    private double springVX, springVY;
    private float vx, vy;
    private long downAt, lastMoveAt, lastTapAt, lastReactAt;
    private List<Physics.Sample> trail = new ArrayList<>();
    private Runnable longPress;
    private Runnable dragArm;
    private boolean pressed;
    private boolean menuPending;
    private boolean mouseMode;
    private boolean suppressUp;

    private Walk walk;
    private TextView badge;
    private WindowManager.LayoutParams badgeParams;
    private boolean badgeAdded;
    private int badgeAccent;
    private ValueAnimator squashAnim;
    private boolean paused;
    private long suppressUntil;
    private long dizzyUntil;
    private int poseWaitToken;
    private Runnable poseWaitCallback;
    private Runnable poseWaitFallback;
    private float visualTilt;
    private int flightFacing;

    private int screenW, screenH;

    private static final class Walk {
        float fromX, toX, fromY, toY;
        long startAt, endAt;
    }

    private static final class Root extends FrameLayout {
        Root(Context c) { super(c); }
        @Override public boolean onInterceptTouchEvent(MotionEvent ev) { return true; }
    }

    public PetWindow(PetManager mgr, Context hostCtx, WindowManager wm, int type,
                     SettingsStore.PetSpec spec) {
        this.mgr = mgr;
        this.ctx = hostCtx;
        this.wm = wm;
        this.type = type;
        this.spec = spec;
        this.companionBaseMs = Math.max(0, spec.companionMs);
        this.companionStartElapsed = SystemClock.elapsedRealtime();
        this.screenW = mgr.screenW();
        this.screenH = mgr.screenH();
        this.sizeDp = spec.sizeDp > 0 ? spec.sizeDp : SettingsStore.get(ctx).sizeDp;
        this.passthrough = SettingsStore.get(ctx).passthrough;

        w = Ui.dp(ctx, sizeDp);
        h = w * 9f / 16f;
        touchW = w * TOUCH_W_RATIO;
        touchH = h * 0.88f;

        params = new WindowManager.LayoutParams(
                (int) w, (int) h, type,
                baseFlags(),
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.alpha = windowAlpha();
        if (Build.VERSION.SDK_INT >= 28) {
            params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }

        root = new Root(ctx);
        root.setBackgroundColor(Color.TRANSPARENT);
        root.setKeepScreenOn(false);
        root.setOnTouchListener((v, e) -> false);

        touchView = new View(ctx);
        touchView.setBackgroundColor(Color.TRANSPARENT);
        touchView.setOnTouchListener((v, e) -> handleTouch(e));
        touchParams = new WindowManager.LayoutParams(
                (int) touchW, (int) touchH, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        touchParams.gravity = Gravity.TOP | Gravity.START;

        web = new WebView(ctx);
        web.setBackgroundColor(Color.TRANSPARENT);
        web.setKeepScreenOn(false);
        web.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(false);
        s.setAllowFileAccessFromFileURLs(true);
        s.setAllowUniversalAccessFromFileURLs(true);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        web.setVerticalScrollBarEnabled(false);
        web.setHorizontalScrollBarEnabled(false);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setFocusable(false);
        web.setClickable(false);
        web.setLongClickable(false);
        web.addJavascriptInterface(new Bridge(), "PetBridge");
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) {
                try { view.setKeepScreenOn(false); view.onResume(); view.resumeTimers(); } catch (Throwable ignored) {}
                Log.d(TAG, "pet page loaded");
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onConsoleMessage(ConsoleMessage m) {
                Log.d(TAG, "js: " + m.message());
                return true;
            }
        });
        // WebView.pauseTimers() 是进程级全局状态：锁屏时暂停过，新窗口也必须显式恢复
        try { web.onResume(); web.resumeTimers(); } catch (Throwable ignored) {}
        web.loadUrl("file:///android_asset/pet.html");

        root.addView(web, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        installTouch();

        bubble = new BubbleWindow(ctx, wm, type);
        initPosition();
    }

    private int baseFlags() {
        int f = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED;
        // 显示窗口永远不接触摸；触摸由中间的透明小窗口转发，避免整块 16:9 挡住旁边
        f |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        return f;
    }

    private void initPosition() {
        float dx = Ui.dpf(ctx, spec.marginX);
        float dy = Ui.dpf(ctx, Math.max(24, spec.marginY));
        Physics.Bounds b = Physics.bounds(screenW, screenH, w);
        if (spec.x >= 0 && spec.y >= 0) {
            x = spec.x;
            y = spec.y;
        } else {
            switch (spec.corner == null ? "top-right" : spec.corner) {
                case "top-left": x = dx; y = dy; break;
                case "bottom-left": x = dx; y = screenH - h - Ui.dpf(ctx, 36); break;
                case "bottom-right": x = screenW - w - dx; y = screenH - h - Ui.dpf(ctx, 36); break;
                case "top-right":
                default: x = screenW - w - dx; y = dy; break;
            }
        }
        x = clamp((float) b.minX, (float) b.maxX, x);
        y = clamp((float) b.minY, (float) b.maxY, y);
        params.x = winX();
        params.y = Math.round(y);
        targetX = x;
        targetY = y;
    }

    private static float clamp(float min, float max, float v) {
        if (max < min) return min;
        return Math.max(min, Math.min(max, v));
    }

    public boolean addToWindow() {
        try {
            wm.addView(root, params);
            added = true;
            addTouch();
            bubble.moveTo(Math.round(x), Math.round(y), (int) w, (int) h);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "add pet failed: " + t);
            added = false;
            return false;
        }
    }

    public void destroy() {
        try { commitCompanion(); } catch (Throwable ignored) {}
        try { bubble.destroy(); } catch (Throwable ignored) {}
        try { if (badgeAdded && badge != null) wm.removeView(badge); } catch (Throwable ignored) {}
        badgeAdded = false;
        try { if (squashAnim != null) squashAnim.cancel(); } catch (Throwable ignored) {}
        try { if (longPress != null) main.removeCallbacks(longPress); } catch (Throwable ignored) {}
        try { if (touchAdded) wm.removeView(touchView); } catch (Throwable ignored) {}
        touchAdded = false;
        try { if (added) wm.removeView(root); } catch (Throwable ignored) {}
        added = false;
        try { web.destroy(); } catch (Throwable ignored) {}
    }

    private void addTouch() {
        if (touchAdded || touchView == null || passthrough) return;
        syncTouch();
        try {
            wm.addView(touchView, touchParams);
            touchAdded = true;
        } catch (Throwable t) {
            touchAdded = false;
            Log.w(TAG, "add touch layer failed: " + t);
        }
    }

    private void syncTouch() {
        if (touchParams == null) return;
        if (fullscreenTouch) {
            touchParams.width = screenW;
            touchParams.height = screenH;
            touchParams.x = 0;
            touchParams.y = 0;
        } else {
            touchParams.width = (int) touchW;
            touchParams.height = (int) touchH;
            touchParams.x = Math.round(x + (w - touchW) / 2f);
            touchParams.y = Math.round(y + (h - touchH) / 2f);
        }
        int f = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED;
        if (passthrough) f |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        touchParams.flags = f;
        if (touchAdded) {
            try { wm.updateViewLayout(touchView, touchParams); } catch (Throwable ignored) {}
        }
    }

    /* ---------------- 触摸 ---------------- */    /* ---------------- 触摸 ---------------- */

    @SuppressLint("ClickableViewAccessibility")
    private void installTouch() {
        root.setOnTouchListener((v, e) -> handleTouch(e));
    }

    private void cancelDragArm() {
        if (dragArm != null) {
            main.removeCallbacks(dragArm);
            dragArm = null;
        }
    }

    private boolean isSecondaryButton(MotionEvent e) {
        int buttons = e.getButtonState();
        if (e.getActionMasked() == MotionEvent.ACTION_BUTTON_PRESS) {
            buttons = e.getActionButton();
        }
        return (buttons & MotionEvent.BUTTON_SECONDARY) == MotionEvent.BUTTON_SECONDARY;
    }

    private boolean handleTouch(MotionEvent e) {
        if (mgr.isGameRunning()) return mgr.onGameTouch(e, this);
        long now = SystemClock.uptimeMillis();
        int src = e.getSource();
        if ((src & android.view.InputDevice.SOURCE_MOUSE) == android.view.InputDevice.SOURCE_MOUSE) {
            mouseMode = true;
        } else if ((src & android.view.InputDevice.SOURCE_TOUCHSCREEN) == android.view.InputDevice.SOURCE_TOUCHSCREEN
                || (src & android.view.InputDevice.SOURCE_STYLUS) == android.view.InputDevice.SOURCE_STYLUS) {
            mouseMode = false;
        }
        // 鼠标右键：直接呼出九宫格，不再等长按
        if (isSecondaryButton(e)) {
            pressed = false;
            suppressUp = true;
            cancelLongPress();
            cancelDragArm();
            if (mgr.isMenuShowing()) mgr.dismissMenuForDrag();
            mgr.showMenu(this, true);
            return true;
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                menuPending = false;
                suppressUp = false;
                if (mgr.isMenuShowing()) mgr.dismissMenuForDrag();
                mgr.ensureTicker();
                cancelWalk();
                if (squashAnim != null) squashAnim.cancel();
                root.setScaleX(1f);
                root.setScaleY(1f);
                pressed = true;
                downRawX = e.getRawX();
                downRawY = e.getRawY();
                startX = x;
                startY = y;
                targetX = x;
                targetY = y;
                springVX = 0;
                springVY = 0;
                downAt = now;
                lastMoveAt = now;
                dragging = false;
                wasFlyingDown = flying;
                downSpeed = (float) Math.hypot(vx, vy);
                trail.clear();
                trail.add(new Physics.Sample(now, downRawX, downRawY));
                cancelLongPress();
                longPress = () -> {
                    if (!dragging && pressed) {
                        if (SettingsStore.get(ctx).longPressChat) {
                            // 原 LSPosed ModifyLongPress：长按直接进对话页，跳过九宫格菜单
                            suppressUp = true;
                            pressed = false;
                            lastTapAt = 0;
                            paused = true;
                            js("PetAPI.setPaused(true)");
                            mgr.haptic(12);
                            mgr.openChat(this);
                            return;
                        }
                        paused = true;
                        js("PetAPI.setPaused(true)");
                        mgr.haptic(12);
                        mgr.showMenu(this, false);
                        dragArm = () -> {
                            if (!pressed || dragging || !mgr.isMenuShowing()) return;
                            mgr.haptic(8);
                            mgr.dismissMenuForDrag();
                            dragging = true;
                            mgr.onDragStart(this);
                            js("PetAPI.beginDrag()");
                        };
                        main.postDelayed(dragArm, 480);
                    }
                };
                if (!mouseMode) main.postDelayed(longPress, 520);
                return true;
            }
            case MotionEvent.ACTION_POINTER_DOWN: {
                // 双指缩放已移除：长按菜单 → 调整大小
                cancelLongPress();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (e.getPointerCount() > 1) return true;
                float dx = e.getRawX() - downRawX;
                float dy = e.getRawY() - downRawY;
                if (!dragging && Math.hypot(dx, dy) > Ui.dpf(ctx, SLOP_DP)) {
                    menuPending = false;
                    dragging = true;
                    flying = false;
                    vx = 0;
                    vy = 0;
                    cancelLongPress();
                    cancelDragArm();
                    js("PetAPI.beginDrag()");
                    mgr.onDragStart(this);
                }
                if (dragging) {
                    Physics.Bounds b = Physics.bounds(screenW, screenH, w);
                    targetX = clamp((float) b.minX, (float) b.maxX, startX + dx);
                    targetY = clamp((float) b.minY, (float) b.maxY, startY + dy);
                    trail.add(new Physics.Sample(now, e.getRawX(), e.getRawY()));
                    trail = Physics.trimTrail(trail, now);
                    lastMoveAt = now;
                    mgr.onDragMove(this, e.getRawX(), e.getRawY());
                    if (mgr.isStashed()) return true;
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                pressed = false;
                menuPending = false;
                if (suppressUp) {
                    suppressUp = false;
                    return true;
                }
                cancelLongPress();
                cancelDragArm();
                if (!dragging && mgr.isMenuShowing()) {
                    mgr.enableMenuTouch();
                    return true;
                }
                if (dragging) {
                    dragging = false;
                    mgr.onDragEnd(this, e.getRawX(), e.getRawY());
                    if (mgr.isStashed()) return true;
                    Physics.Vel vel = Physics.estimateReleaseVelocity(trail,
                            SystemClock.uptimeMillis(), SettingsStore.get(ctx).throwPower);
                    if (vel != null) {
                        startFlight((float) vel.vx, (float) vel.vy);
                    } else {
                        js("PetAPI.endDrag()");
                        settle();
                    }
                    savePos();
                    return true;
                }
                if (wasFlyingDown && downSpeed >= 400) {
                    mgr.onFlyingTap(this, downSpeed, e.getRawX(), e.getRawY());
                    return true;
                }
                if (SystemClock.uptimeMillis() - downAt < 420) {
                    int tapGap = SettingsStore.get(ctx).touchIntervalMs;
                    tapGap = Math.max(100, Math.min(1000, tapGap));
                    // 单次触摸间隔：距离上一次触摸反应不足 tapGap 的点击全部忽略
                    if (now - lastReactAt < tapGap) {
                        lastTapAt = 0;
                        return true;
                    }
                    lastReactAt = now;
                    if (now - lastTapAt < 320) {
                        lastTapAt = 0;
                        mgr.onDoubleTap(this);
                    } else {
                        lastTapAt = now;
                        mgr.onTap(this);
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL: {
                pressed = false;
                menuPending = false;
                suppressUp = false;
                cancelLongPress();
                cancelDragArm();
                if (dragging) {
                    dragging = false;
                    mgr.onDragEnd(this, e.getRawX(), e.getRawY());
                    js("PetAPI.endDrag()");
                    settle();
                    savePos();
                }
                return true;
            }
            default:
                return true;
        }
    }

    private void cancelLongPress() {
        if (longPress != null) {
            main.removeCallbacks(longPress);
            longPress = null;
        }
    }

    private void settle() {
        flying = false;
        vx = 0;
        vy = 0;
        springVX = 0;
        springVY = 0;
        visualTilt = 0;
        try { web.setRotation(0); root.setRotation(0); } catch (Throwable ignored) {}
        js("PetAPI.setFlightLock(false)");
        mgr.onSettled(this);
    }

    /** 锁屏/息屏时暂停 WebView 媒体与 JS 定时器，避免视频继续持有亮屏状态。 */
    public void onScreenOff() {
        try { web.setKeepScreenOn(false); } catch (Throwable ignored) {}
        // 只暂停当前 WebView；pauseTimers 是进程级全局状态，会让解锁后新建的 WebView 也停住
        try { web.onPause(); } catch (Throwable ignored) {}
    }

    public void onScreenOn() {
        try { web.onResume(); } catch (Throwable ignored) {}
    }

    /* ---------------- 物理 tick ---------------- */

    public boolean tick(double dt, long now) {
        boolean active = false;
        if (walk != null && SettingsStore.get(ctx).disableAutoMove) cancelWalk();
        if (dragging) {
            double power = SettingsStore.get(ctx).throwPower;
            springVX = Physics.springStep(springVX, x, targetX, dt, power);
            springVY = Physics.springStep(springVY, y, targetY, dt, power);
            x += springVX * dt;
            y += springVY * dt;
            Physics.Bounds b = Physics.bounds(screenW, screenH, w);
            x = clamp((float) b.minX, (float) b.maxX, (float) x);
            y = clamp((float) b.minY, (float) b.maxY, (float) y);
            if (Math.abs(targetX - x) < 1.2 && Math.abs(springVX) < 10) {
                x = targetX;
                springVX = 0;
            }
            if (Math.abs(targetY - y) < 1.2 && Math.abs(springVY) < 10) {
                y = targetY;
                springVY = 0;
            }
            applyPosition();
            updateTilt((float) springVX, (float) springVY, true);
            active = true;
        } else if (flying) {
            SettingsStore s = SettingsStore.get(ctx);
            Physics.Bounds b = Physics.bounds(screenW, screenH, w);
            Physics.State st = new Physics.State();
            st.x = x;
            st.y = y;
            st.vx = vx;
            st.vy = vy;
            double oldVy = vy;
            Physics.State out = Physics.step(st, dt, b, s.gravity, s.restitution, s.friction, s.ceilingBounce);
            x = (float) out.x;
            y = (float) out.y;
            vx = (float) out.vx;
            vy = (float) out.vy;
            applyPosition();
            updateTilt(vx, vy, true);
            if (Math.abs(vx) > 60 && Math.signum(vx) != flightFacing) {
                flightFacing = vx < 0 ? -1 : 1;
                js("PetAPI.setFacingWalk(" + flightFacing + ")");
            }
            FxOverlay fx = mgr.fx();
            if (fx != null && fx.isAttached() && !SettingsStore.get(ctx).lowPerfMode) {
                fx.addTrail(x + w * 0.5f, y + h * 0.62f);
            }
            if (out.bounced) {
                boolean wall = x <= b.minX + 1 || x >= b.maxX - 1;
                boolean ground = y >= b.maxY - 1;
                // 与上游一致：撞边/落地按法向速度门槛触发，轻碰不播
                float impactSpeed = (float) (wall ? Math.abs(vx) : Math.abs(oldVy));
                if (!isDizzy() && impactSpeed >= 1200) stun(1200);
                if (ground && oldVy > 120) {
                    squash(Physics.landingSquash(Math.abs(oldVy)));
                    if (oldVy > 900) mgr.haptic(14);
                } else {
                    squash(0.82f);
                }
                mgr.onBounce(this, ground);
            }
            if (out.atRest) {
                flying = false;
                vx = 0;
                vy = 0;
                js("PetAPI.endDrag()");
                settle();
                savePos();
                active = false;
            } else {
                active = true;
            }
        } else if (walk != null) {
            if (now < walk.startAt) {
                active = true;
            } else if (now >= walk.endAt) {
                x = walk.toX;
                y = walk.toY;
                walk = null;
                applyPosition();
                savePos();
                js("PetAPI.endWalk()");
                RoamDebug.log("walk end x=" + Math.round(x) + " y=" + Math.round(y));
                mgr.onSettled(this);
            } else {
                float t = (now - walk.startAt) / (float) Math.max(1, walk.endAt - walk.startAt);
                t = Math.max(0, Math.min(1, t));
                float ease = t * t * (3 - 2 * t);
                x = walk.fromX + (walk.toX - walk.fromX) * ease;
                y = walk.fromY + (walk.toY - walk.fromY) * ease;
                applyPosition();
                active = true;
            }
        }
        if (!dragging && !flying && walk == null) updateTilt(0, 0, false);
        return active;
    }

    private void updateTilt(float vx, float vy, boolean active) {
        SettingsStore s = SettingsStore.get(ctx);
        float target = 0;
        if (active && !s.lowPerfMode && !s.reducedMotion && (Math.abs(vx) > 1 || Math.abs(vy) > 1)) {
            // 头部朝向速度向量：竖直向上为 0°，顺时针为正
            target = (float) (Math.atan2(vy, vx) * 180.0 / Math.PI + 90.0);
            while (target > 180f) target -= 360f;
            while (target <= -180f) target += 360f;
        }
        visualTilt += (target - visualTilt) * 0.22f;
        if (Math.abs(visualTilt) < 0.05f) visualTilt = 0;
        try {
            // 倾斜必须绕 WebView 中心转；root 的 pivot 被落地 Q 弹改到脚底，
            // 用 root 旋转时 180° 会把角色转到窗口外，看起来就是“向下消失”
            web.setPivotX(w / 2f);
            web.setPivotY(h / 2f);
            web.setRotation(visualTilt);
        } catch (Throwable ignored) {}
    }

    private void cancelWalk() {
        if (walk != null) {
            walk = null;
            js("PetAPI.endWalk()");
        }
    }

    public String walkDebugInfo() {
        Physics.Bounds b = Physics.bounds(screenW, screenH, w);
        String state = walk == null ? "未在行走" : (waveState(walk));
        return "name=" + (spec == null ? "?" : spec.name)
                + "  x=" + Math.round(x) + " y=" + Math.round(y)
                + "  boundsX=[" + Math.round(b.minX) + "," + Math.round(b.maxX) + "]"
                + " boundsY=[" + Math.round(b.minY) + "," + Math.round(b.maxY) + "]"
                + "  screen=" + screenW + "x" + screenH + "  " + state;
    }

    private String waveState(Walk w) {
        long now = SystemClock.uptimeMillis();
        return "walk from=(" + Math.round(w.fromX) + "," + Math.round(w.fromY) + ")"
                + " to=(" + Math.round(w.toX) + "," + Math.round(w.toY) + ")"
                + " startIn=" + (w.startAt - now) + "ms endIn=" + (w.endAt - now) + "ms";
    }

    public void debugWalk() {
        RoamDebug.log("debugWalk request " + walkDebugInfo());
        js("PetAPI.debugWalk()");
    }

    public void startWalk(int dir, int distBase, long durationMs, long leadMs, long tailMs) {
        startWalk2(dir, 0, distBase, durationMs, leadMs, tailMs);
    }

    public void startWalk2(int dirX, int dirY, int distBase, long durationMs, long leadMs, long tailMs) {
        Physics.Bounds b = Physics.bounds(screenW, screenH, w);
        float scale = w / 462f;
        float dist = distBase * scale;
        float fromX = x, fromY = y;
        float margin = Ui.dpf(ctx, 26);
        boolean canX = true, canY = true;
        int actualX = dirX, actualY = dirY;
        if (dirX != 0) {
            boolean canLeft = fromX - b.minX > margin;
            boolean canRight = b.maxX - fromX > margin;
            if (dirX < 0 && !canLeft && canRight) actualX = 1;
            else if (dirX > 0 && !canRight && canLeft) actualX = -1;
            canX = canLeft || canRight;
        }
        if (dirY != 0) {
            boolean canUp = fromY - b.minY > margin;
            boolean canDown = b.maxY - fromY > margin;
            if (dirY < 0 && !canUp && canDown) actualY = 1;
            else if (dirY > 0 && !canDown && canUp) actualY = -1;
            canY = canUp || canDown;
        }
        if (!canX && !canY) {
            RoamDebug.log("walk skipped: no horizontal/vertical space");
            js("PetAPI.endWalk()");
            return;
        }
        if (!canX) actualX = 0;
        if (!canY) actualY = 0;
        if (actualX == 0 && actualY == 0) {
            RoamDebug.log("walk skipped: no usable direction");
            js("PetAPI.endWalk()");
            return;
        }
        if (actualX != 0 && actualX != dirX) {
            // 撞到左右墙：直接朝反方向走，不再沿墙斜向滑
            actualY = 0;
            js("PetAPI.setFacingWalk(" + (actualX < 0 ? -1 : 1) + ")");
        } else if (actualY != 0 && actualY != dirY) {
            // 撞到上下边界：取消横向分量，避免贴边滑行
            actualX = 0;
        }
        float len = (float) Math.sqrt((double) actualX * actualX + (double) actualY * actualY);
        if (len <= 0) return;
        float toX = clamp((float) b.minX, (float) b.maxX, fromX + actualX / len * dist);
        float toY = clamp((float) b.minY, (float) b.maxY, fromY + actualY / len * dist);
        RoamDebug.log("walk dirX=" + dirX + " dirY=" + dirY + " actual=" + actualX + "," + actualY
                + " from=(" + Math.round(fromX) + "," + Math.round(fromY) + ")"
                + " boundsX=[" + Math.round(b.minX) + "," + Math.round(b.maxX) + "]"
                + " boundsY=[" + Math.round(b.minY) + "," + Math.round(b.maxY) + "]"
                + " dist=" + Math.round(dist));
        if (Math.abs(toX - fromX) < Ui.dpf(ctx, 2) && Math.abs(toY - fromY) < Ui.dpf(ctx, 2)) {
            RoamDebug.log("walk skipped: target too close");
            js("PetAPI.endWalk()");
            return;
        }
        Walk wk = new Walk();
        wk.fromX = fromX;
        wk.toX = toX;
        wk.fromY = fromY;
        wk.toY = toY;
        long now = SystemClock.uptimeMillis();
        long start = now + Math.max(0, leadMs);
        long end = now + Math.max(400, durationMs - Math.max(0, tailMs));
        if (end <= start + 200) end = start + 600;
        wk.startAt = start;
        wk.endAt = end;
        walk = wk;
        RoamDebug.log("walk target=(" + Math.round(toX) + "," + Math.round(toY) + ")");
        mgr.ensureTicker();
    }

    /** 小游戏：固定在发射点，不参与普通拖动。 */
    public void holdAt(float nx, float ny) {
        cancelWalk();
        pauseAnimation(false);
        dragging = false;
        flying = false;
        vx = 0;
        vy = 0;
        x = nx;
        y = ny;
        targetX = nx;
        targetY = ny;
        applyPosition();
        visualTilt = 0;
        try { web.setRotation(0); root.setRotation(0); } catch (Throwable ignored) {}
        js("PetAPI.setFlightLock(false)");
    }

    public void startFlight(float nvx, float nvy) {
        cancelWalk();
        flying = true;
        vx = nvx;
        vy = nvy;
        mgr.ensureTicker();
        js("PetAPI.releaseDragToFlight()");
    }

    public void launchFromDrag(float nvx, float nvy) {
        dragging = false;
        pressed = false;
        startFlight(nvx, nvy);
    }

    public void stun(long ms) {
        dizzyUntil = Math.max(dizzyUntil, SystemClock.uptimeMillis() + ms);
        List<String> pool = PetConfig.get(ctx).impacts;
        String anim = pool.isEmpty() ? "碰撞回应-眩晕扶额" : pool.get((int) (Math.random() * pool.size()));
        js("PetAPI.setStun(" + ms + "," + JSONObject.quote(anim) + ")");
        suppress(ms);
    }

    public boolean isDizzy() { return SystemClock.uptimeMillis() < dizzyUntil; }

    public void setFlight(float nvx, float nvy) {
        flying = true;
        vx = nvx;
        vy = nvy;
        mgr.ensureTicker();
    }

    public void squash(float startScale) {
        if (SettingsStore.get(ctx).reducedMotion || SettingsStore.get(ctx).lowPerfMode) return;
        final float sq = Math.max(0.35f, Math.min(0.95f, startScale));
        main.post(() -> {
            try {
                if (squashAnim != null) squashAnim.cancel();
                root.setPivotX(w / 2f);
                root.setPivotY(h * (330f / 360f));
                squashAnim = ValueAnimator.ofFloat(0f, 1f);
                squashAnim.setDuration(Physics.SQ_DURATION_MS);
                squashAnim.addUpdateListener(a -> {
                    float u = (float) a.getAnimatedValue();
                    float sy = Physics.squashScale(u, sq);
                    float sx = 1f + (1f - sy) * 0.42f;
                    root.setScaleX(sx);
                    root.setScaleY(sy);
                });
                squashAnim.addListener(new android.animation.AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(android.animation.Animator a) {
                        root.setScaleX(1f);
                        root.setScaleY(1f);
                    }
                });
                squashAnim.start();
            } catch (Throwable ignored) {}
        });
    }

    /* ---------------- 窗口属性 ---------------- */

    /** 常驻小状态条（DSH 思考/执行/完成），不可触摸，跟随宠物移动。 */
    public void setStatusBadge(String text, int accent) {
        if (text == null || text.isEmpty()) { hideStatusBadge(); return; }
        main.post(() -> {
            try {
                badgeAccent = accent;
                if (badge == null) {
                    badge = new TextView(ctx);
                    badge.setTextSize(11.5f);
                    badge.setTextColor(0xFFEDF3FC);
                    badge.setGravity(Gravity.CENTER);
                    badge.setSingleLine(true);
                    badge.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    badge.setMaxWidth(Ui.dp(ctx, 180));
                    badge.setPadding(Ui.dp(ctx, 11), Ui.dp(ctx, 5), Ui.dp(ctx, 11), Ui.dp(ctx, 5));
                    badge.setBackground(Ui.round(0xE6121A2A, 20, accent, 1.2f));
                    badgeParams = new WindowManager.LayoutParams(
                            WindowManager.LayoutParams.WRAP_CONTENT,
                            WindowManager.LayoutParams.WRAP_CONTENT,
                            type,
                            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                    | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                                    | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                            PixelFormat.TRANSLUCENT);
                    badgeParams.gravity = Gravity.TOP | Gravity.START;
                }
                badge.setText(text);
                badge.setBackground(Ui.round(0xE6121A2A, 20, accent, 1.2f));
                badge.measure(View.MeasureSpec.makeMeasureSpec(Ui.dp(ctx, 190),
                                View.MeasureSpec.AT_MOST),
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                positionBadge();
                if (!badgeAdded) {
                    badge.setAlpha(0f);
                    wm.addView(badge, badgeParams);
                    badgeAdded = true;
                    badge.animate().alpha(1f).setDuration(150).start();
                } else {
                    badge.animate().alpha(1f).setDuration(120).start();
                }
            } catch (Throwable ignored) {}
        });
    }

    public void hideStatusBadge() {
        main.post(() -> {
            if (!badgeAdded || badge == null) return;
            badge.animate().alpha(0f).setDuration(120).withEndAction(() -> {
                try { if (badgeAdded) wm.removeView(badge); } catch (Throwable ignored) {}
                badgeAdded = false;
            }).start();
        });
    }

    private void positionBadge() {
        if (badge == null || badgeParams == null) return;
        int bw = badge.getMeasuredWidth();
        int bh = badge.getMeasuredHeight();
        if (bw <= 0) bw = Ui.dp(ctx, 90);
        if (bh <= 0) bh = Ui.dp(ctx, 26);
        int bx = Math.round(x + w / 2f - bw / 2f);
        bx = Math.max(Ui.dp(ctx, 6), Math.min(screenW - bw - Ui.dp(ctx, 6), bx));
        int by = Math.round(y + h * 0.93f + Ui.dpf(ctx, 3));
        if (by + bh > screenH - Ui.dp(ctx, 30)) {
            by = Math.round(y - bh - Ui.dpf(ctx, 3));
        }
        by = Math.max(Ui.statusBarH(ctx) + Ui.dp(ctx, 2),
                Math.min(screenH - bh - Ui.dp(ctx, 24), by));
        badgeParams.x = bx;
        badgeParams.y = by;
        try { if (badgeAdded) wm.updateViewLayout(badge, badgeParams); } catch (Throwable ignored) {}
    }

    public void applyPosition() {
        if (mgr.isStashed()) return;
        Physics.Bounds b = Physics.bounds(screenW, screenH, w);
        x = clamp((float) b.minX, (float) b.maxX, x);
        // 关闭顶部反弹时，飞行中的宠物允许越过屏幕顶部再落回来
        if (flying && !SettingsStore.get(ctx).ceilingBounce) {
            y = Math.min((float) b.maxY, y);
        } else {
            y = clamp((float) b.minY, (float) b.maxY, y);
        }
        params.x = winX();
        params.y = Math.round(y);
        syncTouch();
        try {
            if (added) wm.updateViewLayout(root, params);
        } catch (Throwable ignored) {}
        bubble.moveTo(Math.round(x), Math.round(y), (int) w, (int) h);
        positionBadge();
    }

    public long companionStartElapsed() { return companionStartElapsed; }

    public long companionTotalMs() {
        return companionBaseMs + Math.max(0, SystemClock.elapsedRealtime() - companionStartElapsed);
    }

    public void commitCompanion() {
        long now = SystemClock.elapsedRealtime();
        if (companionStartElapsed <= 0) return;
        companionBaseMs += Math.max(0, now - companionStartElapsed);
        companionStartElapsed = now;
        if (spec != null) {
            spec.companionMs = companionBaseMs;
            try { SettingsStore.get(ctx).save(); } catch (Throwable ignored) {}
        }
    }

    public void setSizeDp(int newSizeDp, boolean save) {
        int ns = Math.max(92, Math.min(Ui.maxPetDp(ctx), newSizeDp));
        if (ns == sizeDp) return;
        float cx = x + w / 2f;
        float bottom = y + h * (330f / 360f);
        sizeDp = ns;
        w = Ui.dp(ctx, ns);
        h = w * 9f / 16f;
        touchW = w * TOUCH_W_RATIO;
        touchH = h * 0.88f;
        x = cx - w / 2f;
        y = bottom - h * (330f / 360f);
        params.width = (int) w;
        params.height = (int) h;
        applyPosition();
        if (save) {
            spec.sizeDp = ns;
            SettingsStore.get(ctx).save();
        }
    }

    public void relayoutForRotation() {
        if (!added || overlayHidden || mgr.isStashed()) return;
        try {
            if (touchAdded) { wm.removeView(touchView); touchAdded = false; }
            wm.removeView(root);
            added = false;
            wm.addView(root, params);
            added = true;
            addTouch();
            applyPosition();
        } catch (Throwable ignored) {}
    }

    /** 绕过 overlayHidden 去重，强制锁屏/解锁后重新应用窗口可见性。 */
    public void forceOverlayVisible(boolean visible) {
        overlayHidden = !visible;
        if (!visible) {
            hideBubble();
            hideStatusBadge();
            if (touchAdded) { try { wm.removeView(touchView); } catch (Throwable ignored) {} touchAdded = false; }
            params.alpha = 0f;
            params.flags = baseFlags() | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        } else {
            params.alpha = windowAlpha();
            params.flags = baseFlags();
            if (!added) {
                try { wm.addView(root, params); added = true; } catch (Throwable ignored) {}
            }
            if (!passthrough && !touchAdded) addTouch();
        }
        try { if (added) wm.updateViewLayout(root, params); } catch (Throwable ignored) {}
    }

    public void setOverlayVisible(boolean visible) {
        boolean hide = !visible;
        if (overlayHidden == hide) return;
        overlayHidden = hide;
        if (hide) {
            hideBubble();
            hideStatusBadge();
            if (touchAdded) {
                try { wm.removeView(touchView); } catch (Throwable ignored) {}
                touchAdded = false;
            }
            params.alpha = 0f;
            params.flags = baseFlags() | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        } else {
            params.alpha = windowAlpha();
            params.flags = baseFlags();
            if (!passthrough) { if (touchAdded) syncTouch(); else addTouch(); }
        }
        try { if (added) wm.updateViewLayout(root, params); } catch (Throwable ignored) {}
    }

    /** 普通悬浮窗在部分 Android 版本会被系统按安全策略降透明度；强制不透明。 */
    private float windowAlpha() {
        if (type == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY) return 1f;
        return SettingsStore.get(ctx).alpha / 255f;
    }

    public void applyAlpha() {
        params.alpha = overlayHidden ? 0f : windowAlpha();
        try { if (added) wm.updateViewLayout(root, params); } catch (Throwable ignored) {}
    }

    public void applyPassthrough() {
        passthrough = SettingsStore.get(ctx).passthrough;
        params.flags = baseFlags();
        if (passthrough && touchAdded) {
            try { wm.removeView(touchView); } catch (Throwable ignored) {}
            touchAdded = false;
        } else if (!passthrough) {
            if (touchAdded) syncTouch(); else addTouch();
        }
        try { if (added) wm.updateViewLayout(root, params); } catch (Throwable ignored) {}
    }

    /**
     * 旋转坐标迁移：屏幕内按可用宽度等比，右边缘溢出保持超出距离，
     * 左侧露出保持原值，底部溢出保持超出地面的距离。
     * 收纳保存的还原坐标也走这套换算。
     */
    public static float[] mapForRotation(float px, float py, int oldW, int oldH,
                                         int newW, int newH, float pw) {
        float x = px, y = py;
        if (oldW <= 0 || oldH <= 0 || (oldW == newW && oldH == newH)) {
            return new float[]{x, y};
        }
        Physics.Bounds oldB = Physics.bounds(oldW, oldH, pw);
        Physics.Bounds newB = Physics.bounds(newW, newH, pw);
        float edgeOldX = Math.max(1f, oldW - pw);
        float edgeNewX = Math.max(0f, newW - pw);
        if (x > 0f) {
            if (x >= edgeOldX) {
                x = edgeNewX + (x - edgeOldX);
            } else {
                x = x / edgeOldX * edgeNewX;
            }
        }
        if (y >= (float) oldB.maxY) {
            y = (float) newB.maxY + (y - (float) oldB.maxY);
        } else if (oldB.maxY > 0) {
            y = y / (float) oldB.maxY * (float) newB.maxY;
        }
        return new float[]{x, y};
    }

    public void onScreenChanged(int oldW, int oldH, int newW, int newH) {
        screenW = newW;
        screenH = newH;
        try { bubble.onScreenChanged(newW, newH); } catch (Throwable ignored) {}
        if (mgr.isStashed()) return;
        // 旋转时旧行走目标仍按旧屏幕坐标，必须取消并重新夹取位置
        if (walk != null) {
            walk = null;
            js("PetAPI.endWalk()");
        }
        // 旋转迁移：中间区域按比例，贴边/出屏的偏移量原样保留
        if (oldW > 0 && oldH > 0 && (oldW != newW || oldH != newH) && !dragging && !flying) {
            float[] pos = mapForRotation(x, y, oldW, oldH, newW, newH, w);
            x = pos[0];
            y = pos[1];
            targetX = x;
            targetY = y;
        }
        Physics.Bounds b = Physics.bounds(screenW, screenH, w);
        x = clamp((float) b.minX, (float) b.maxX, x);
        y = clamp((float) b.minY, (float) b.maxY, y);
        targetX = clamp((float) b.minX, (float) b.maxX, targetX);
        targetY = clamp((float) b.minY, (float) b.maxY, targetY);
        applyPosition();
    }

    public void onGlobalSettingsChanged() {
        if (SettingsStore.get(ctx).disableAutoMove) cancelWalk();
        applyAlpha();
        applyPassthrough();
        js("PetAPI.setRandomActions(" + SettingsStore.get(ctx).randomActions + ")");
        js("PetAPI.setReducedMotion(" + SettingsStore.get(ctx).reducedMotion + ")");
        js("PetAPI.setRoamGuarantee(" + SettingsStore.get(ctx).roamGuarantee + ")");
        int want = spec.sizeDp > 0 ? spec.sizeDp : SettingsStore.get(ctx).sizeDp;
        if (want != sizeDp) setSizeDp(want, false);
    }

    public void pauseAnimation(boolean p) {
        paused = p;
        js("PetAPI.setPaused(" + p + ")");
    }

    public void resumeAnimation() {
        paused = false;
        js("PetAPI.setPaused(false)");
    }

    public boolean isPaused() { return paused; }

    private void savePos() {
        spec.x = x;
        spec.y = y;
        mgr.savePosition(spec.id, x, y);
    }

    public void savePositionNow() { savePos(); }

    public void resetToCorner() {
        spec.x = -1;
        spec.y = -1;
        flying = false;
        dragging = false;
        vx = vy = 0;
        initPosition();
        applyPosition();
        savePos();
    }

    /** 收纳：宠物贴到右边缘，只露出左半边；不销毁 WebView。 */
    public void stashToEdge() {
        hideBubble();
        hideStatusBadge();
        // 拖动时 WebView 会按速度倾斜、JS 会进入 drag 循环；收纳前先回正并结束拖动，
        // 否则倾斜姿态和拖影会跟着一起收进右侧
        visualTilt = 0;
        springVX = 0;
        springVY = 0;
        try { if (squashAnim != null) squashAnim.cancel(); } catch (Throwable ignored) {}
        try { root.setScaleX(1f); root.setScaleY(1f); } catch (Throwable ignored) {}
        try { web.setRotation(0); root.setRotation(0); } catch (Throwable ignored) {}
        js("PetAPI.endDrag()");
        js("PetAPI.setFlightLock(false)");
        dragging = false;
        flying = false;
        vx = 0;
        vy = 0;
        x = screenW - w * 0.46f;
        y = screenH * 0.34f;
        targetX = x;
        targetY = y;
        params.x = winX();
        params.y = Math.round(y);
        syncTouch();
        try { if (added) wm.updateViewLayout(root, params); } catch (Throwable ignored) {}
    }

    public void unstash(float nx, float ny) {
        x = nx;
        y = ny;
        applyPosition();
    }

    /** 收纳：只移除悬浮窗，保留 WebView 与位置。 */
    public void detachForStash() {
        hideBubble();
        hideStatusBadge();
        try { if (longPress != null) main.removeCallbacks(longPress); } catch (Throwable ignored) {}
        try { if (touchAdded) wm.removeView(touchView); } catch (Throwable ignored) {}
        touchAdded = false;
        try { if (added) wm.removeView(root); } catch (Throwable ignored) {}
        added = false;
        dragging = false;
        flying = false;
        vx = 0;
        vy = 0;
    }

    /** 从收纳气泡唤起。 */
    public void reattachFromStash() {
        if (added) return;
        try {
            wm.addView(root, params);
            added = true;
            addTouch();
            applyPosition();
        } catch (Throwable t) {
            Log.w(TAG, "reattach failed: " + t);
            added = false;
        }
    }

    public boolean isAdded() { return added; }

    public void showBubble(String text, String image, int ms) {
        showBubble(text, image, ms, 20);
    }

    public void showBubble(String text, String image, int ms, int priority) {
        if (overlayHidden) return;
        if (text == null || text.isEmpty()) return;
        bubble.show(spec.name, text, image, ms, priority);
    }

    public void hideBubble() { bubble.hide(); }

    public void hideBubble(int maxPriority) { bubble.hide(maxPriority); }


    /* ---------------- JS 桥 ---------------- */

    private void js(String code) {
        if (!webReady) return;
        try {
            web.post(() -> {
                try { web.evaluateJavascript(code, null); } catch (Throwable ignored) {}
            });
        } catch (Throwable ignored) {}
    }

    public void setFullscreenTouch(boolean full) {
        fullscreenTouch = full;
        syncTouch();
    }

    public void setTouchActive(boolean active) {
        if (!active) {
            if (touchAdded) { try { wm.removeView(touchView); } catch (Throwable ignored) {} touchAdded = false; }
        } else {
            addTouch();
        }
    }

    public void setFacing(int dir) {
        js("PetAPI.setFacing(" + (dir < 0 ? -1 : 1) + ")");
    }

    public void playAction(String name) {
        js("PetAPI.playAction(" + JSONObject.quote(name) + ")");
    }

    public void playPose(String name) {
        js("PetAPI.playPose(" + JSONObject.quote(name) + ")");
    }

    public void playLoopPose(String name) {
        js("PetAPI.playPoseLoop(" + JSONObject.quote(name) + ")");
    }

    public void setBaifanLock(boolean on) {
        js("PetAPI.setBaifanLock(" + on + ")");
    }

    public void playPoseWait(String name, long fallbackMs, Runnable done) {
        if (poseWaitFallback != null) main.removeCallbacks(poseWaitFallback);
        poseWaitToken++;
        final int token = poseWaitToken;
        poseWaitCallback = done;
        js("PetAPI.playPoseWait(" + JSONObject.quote(name) + "," + token + ")");
        poseWaitFallback = () -> {
            if (token != poseWaitToken) return;
            poseWaitToken = 0;
            Runnable cb = poseWaitCallback;
            poseWaitCallback = null;
            if (cb != null) cb.run();
        };
        main.postDelayed(poseWaitFallback, Math.max(500, fallbackMs));
    }

    public void setDshLock(boolean on) {
        js("PetAPI.setDshLock(" + on + ")");
    }

    public void playDshAction(String name) {
        js("PetAPI.playDshAction(" + JSONObject.quote(name) + ")");
    }

    public void reloadCustomAnimations() {
        try {
            org.json.JSONObject map = CustomAnimations.map(ctx);
            js("PetAPI.setCustomAnimations(" + org.json.JSONObject.quote(map.toString()) + ")");
        } catch (Throwable ignored) {}
    }

    public void playEvent(String kind, int index) {
        js("PetAPI.playEvent(" + JSONObject.quote(kind) + "," + index + ")");
    }

    public void playEvent(String kind, int index, boolean loop) {
        js("PetAPI.playEventLoop(" + JSONObject.quote(kind) + "," + index + "," + loop + ")");
    }

    public void playRandomEvent(String kind) {
        js("PetAPI.playRandomEvent(" + JSONObject.quote(kind) + ")");
    }

    public void clickAnimation() {
        js("PetAPI.click()");
    }

    public void playIdle() {
        js("PetAPI.playIdle()");
        js("PetAPI.resume()");
    }

    public final class Bridge {
        @JavascriptInterface public void onReady() {
            main.post(() -> {
                webReady = true;
                js("PetAPI.setRandomActions(" + SettingsStore.get(ctx).randomActions + ")");
                js("PetAPI.setReducedMotion(" + SettingsStore.get(ctx).reducedMotion + ")");
                js("PetAPI.setRoamGuarantee(" + SettingsStore.get(ctx).roamGuarantee + ")");
                reloadCustomAnimations();
                mgr.onPetReady(PetWindow.this);
            });
        }
        @JavascriptInterface public void onMove(String name, int dir, int dist,
                                                int durMs, int leadMs, int tailMs) {
            RoamDebug.log("JS onMove name=" + name + " dir=" + dir + " dist=" + dist
                    + " dur=" + durMs);
            if (SettingsStore.get(ctx).disableAutoMove) {
                main.post(() -> {
                    RoamDebug.log("walk blocked: disableAutoMove");
                    js("PetAPI.endWalk()");
                });
                return;
            }
            main.post(() -> startWalk(dir, dist, durMs, leadMs, tailMs));
        }

        @JavascriptInterface public void onMove2(String name, int dirX, int dirY, int dist,
                                                 int durMs, int leadMs, int tailMs) {
            RoamDebug.log("JS onMove2 name=" + name + " dirX=" + dirX + " dirY=" + dirY
                    + " dist=" + dist + " dur=" + durMs);
            if (SettingsStore.get(ctx).disableAutoMove) {
                main.post(() -> {
                    RoamDebug.log("walk blocked: disableAutoMove");
                    js("PetAPI.endWalk()");
                });
                return;
            }
            main.post(() -> startWalk2(dirX, dirY, dist, durMs, leadMs, tailMs));
        }
        @JavascriptInterface public void onAnimationEnd(String name) {
            // 动画链由 JS 自己衔接；这里只留给调试/统计
        }
        @JavascriptInterface public void onPoseWaitEnded(int token) {
            main.post(() -> {
                if (token != poseWaitToken) return;
                poseWaitToken = 0;
                if (poseWaitFallback != null) main.removeCallbacks(poseWaitFallback);
                poseWaitFallback = null;
                Runnable cb = poseWaitCallback;
                poseWaitCallback = null;
                if (cb != null) cb.run();
            });
        }
        @JavascriptInterface public void onLog(String msg) {
            Log.d(TAG, "js: " + msg);
        }
    }

    /* ---------------- getters ---------------- */

    public String id() { return spec.id; }
    public String name() { return spec.name; }
    public SettingsStore.PetSpec spec() { return spec; }
    public float x() { return x; }
    public float y() { return y; }
    public float w() { return w; }
    public float h() { return h; }
    public float vx() { return vx; }
    public float vy() { return vy; }
    public boolean isFlying() { return flying; }
    public boolean isDragging() { return dragging; }
    public double speed() { return Math.hypot(vx, vy); }
    public Physics.Box body() { return Physics.bodyBox(x, y, w); }
    public void beginManualDrag() {
        dragging = true;
        flying = false;
        vx = 0;
        vy = 0;
        paused = false;
        js("PetAPI.setPaused(false)");
        js("PetAPI.beginDrag()");
    }

    public void finishManualDrag() {
        dragging = false;
        js("PetAPI.endDrag()");
        settle();
        savePos();
    }

    private int winX() {
        return Math.round(x);
    }

    public void setPosition(float nx, float ny) {
        x = nx;
        y = ny;
        applyPosition();
    }

    /** 悬浮聊天打开时把宠物停下并让到一边，避免被面板遮住。 */
    public void stopMotionForUi() {
        cancelWalk();
        dragging = false;
        flying = false;
        vx = 0;
        vy = 0;
        springVX = 0;
        springVY = 0;
        targetX = x;
        targetY = y;
        try {
            if (squashAnim != null) squashAnim.cancel();
            root.setScaleX(1f);
            root.setScaleY(1f);
        } catch (Throwable ignored) {}
    }
    public long suppressUntil() { return suppressUntil; }
    public void suppress(long ms) { suppressUntil = SystemClock.uptimeMillis() + ms; }
    public boolean isSuppressed() { return SystemClock.uptimeMillis() < suppressUntil; }
}
