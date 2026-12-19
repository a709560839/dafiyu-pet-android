package io.dsh.pet;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.app.KeyguardManager;
import android.os.PowerManager;
import android.telephony.TelephonyManager;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 桌宠总控：窗口、60fps 物理循环、多宠碰撞、交互、定时碎碎念/余额、小游戏。 */
public final class PetManager {
    private static final String TAG = "PetManager";
    private static PetManager inst;

    public static final String[] TAP_LINES = {
            "嘿嘿，被我抓到了～", "再戳就生气了哦", "工作辛苦啦！", "摸头要收费的哦",
            "一起加油鸭", "你是不是在偷懒？", "我在这儿陪着你呢", "唔…好舒服～",
            "今天也要元气满满哦", "别戳啦，会晕的…"
    };
    public static final String[] FEED_LINES = {
            "唔…好好吃！", "再来一口嘛～", "吃饱了才有力气陪你", "这个我喜欢！", "谢谢主人～"
    };

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<PetWindow> windows = new ArrayList<>();

    private Context hostCtx;
    private WindowManager wm;
    private int winType = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
    private int screenW, screenH;
    private boolean started;
    private boolean uiVisible;
    private String uiMode = "";
    private String uiModeBeforeOverlay = "";
    private boolean overlayPanelVisible;
    private boolean uiVisibleBeforeOverlay;
    private boolean tickerRunning;
    private long lastTick;

    private FxOverlay fx;
    private ActionSheet sheet;
    private FoodPanel foodPanel;
    private GameResultPanel gameResultPanel;
    private GameMenu gameMenu;
    private HideStashPanel hideStashPanel;
    private ScreenCommentPrompt screenCommentPrompt;
    private View riceTouchView;
    private boolean riceTouchAdded;
    private float riceTouchLastX;
    private int riceFacing;
    private float riceVX;
    private float riceJoyX;
    private boolean riceMoving;
    private long riceEatingUntil;
    private int riceEatIndex = -1;
    private float riceBowlX;
    private float riceBowlVX;
    private boolean riceBowlEmpty = true;
    private long riceIntroUntil;
    private int riceHeldIndex = -1;
    private String riceAnim = "";
    private int autoPhase;
    private long autoPhaseAt;
    private long autoSpawnAt;
    private float autoStartX, autoStartY, autoTargetX, autoTargetY, autoPatrolX;
    private float autoPetY;
    private boolean autoSide;
    private long autoAnimAt;
    private JoystickControl joystickControl;
    private FloatingChat floatingChat;
    private ActionCascade cascade;
    private ResizePanel resizePanel;
    private PetWindow menuDragPet;
    private float menuDragX, menuDragY;
    private StashTarget stashTarget;
    private StashWhisper stashWhisper;
    private float stashX, stashY;
    private boolean stashed;
    private boolean stashArmed;
    private long lastStashDshAt;
    private long lastStashWhisperAt;
    private Runnable stashWhisperTask;
    private PetWindow menuPet;

    private DshSync dsh;
    private Runnable whisperTask, balanceTask, screenCommentTask;
    private boolean whisperBusy, balanceBusy;
    private boolean timersPaused;
    private volatile boolean screenOff;
    private boolean aodHidden;
    private Boolean keyguardHiddenState = null;
    private Runnable keyguardPollTask, lockRemoveTask, restoreTask;
    // 通话收起：原 LSPosed 模块的 ModifyHideOnCall，现直接内置
    private boolean callHidden;
    private boolean callPollScheduled;
    private boolean fxHidden;
    private final Runnable callPoll = new Runnable() {
        @Override public void run() {
            callPollScheduled = false;
            pollCallState();
            boolean keep = callHidden || (started && SettingsStore.get(app).hideOnCall);
            if (keep && !callPollScheduled) {
                callPollScheduled = true;
                main.postDelayed(this, 2000);
            }
        }
    };
    private String lastDshNotifyPose = "";
    private long lastDshNotifyAt = 0;
    private String lastDshBadge = "";
    private long lastAppAiAt = 0;
    private int lastDshColor = 0;
    private BalanceClient.Result lastBalance;

    private boolean gameRunning;
    private String gameMode = "sling";
    private PetWindow gamePet;
    private int gameScore, gameCombo, gameBest, gameTimeMs;
    private long gameStartAt, gameComboAt;
    private boolean gameAiming;
    private boolean gameStarted;
    private long gameReadyAt, gameShotAt;
    private float gameAnchorX, gameAnchorY, gamePullX, gamePullY;
    private float gameJoyX, gameJoyY;
    private final List<FxOverlay.Target> targets = new ArrayList<>();
    private final List<FxOverlay.Obstacle> gameObstacles = new ArrayList<>();
    private TextView gameExit;

    private long lastForegroundAt;
    private String lastForegroundPkg = "";
    private String lastForegroundLine = "";
    private String lastDshPose = "";
    private String lastDshText = "";
    private String lastDshTool = "";
    private long lastDshBubbleAt;
    private long lastDshSaveAt;
    private long lastDshActionAt;
    private int lastDshIdx = -1;
    private boolean dshBubbleActive = false;
    private String lastDshTask = "";
    private float dragStartX, dragStartY;
    private boolean dshTerminalHeld = false;
    private String dshTerminalPose = "";
    private String dshHoldSuppressedPose = "";

    private PetManager(Context c) {
        app = c.getApplicationContext();
        screenW = Ui.screenW(app);
        screenH = Ui.screenH(app);
        SettingsStore.PetSpec gs = SettingsStore.get(app).primary();
        gameBest = gs == null ? 0 : gs.gameBest;
    }

    public static void onScreenOff(Context ctx) {
        PetManager m = inst;
        if (m != null) m.handleScreenOff();
    }

    public static void onConfigurationChanged(Context ctx) {
        PetManager m = inst;
        if (m != null) m.onScreenChanged();
    }

    public static void onScreenOn(Context ctx) {
        PetManager m = inst;
        if (m != null) m.handleScreenOn();
    }

    public static void onUserPresent(Context ctx) {
        PetManager m = inst;
        if (m != null) m.handleUserPresent();
    }

    public static synchronized PetManager get(Context c) {
        if (inst == null) inst = new PetManager(c);
        return inst;
    }

    public static synchronized PetManager get() { return inst; }

    public int screenW() { return screenW; }
    public int screenH() { return screenH; }
    public FxOverlay fx() { return fx; }
    public boolean isStarted() { return started && !windows.isEmpty(); }
    public boolean isGameRunning() { return gameRunning; }
    public BalanceClient.Result lastBalance() { return lastBalance; }
    public List<PetWindow> windows() { return windows; }

    public long companionTotalMs() {
        PetWindow p = primary();
        if (p != null) return p.companionTotalMs();
        SettingsStore.PetSpec spec = SettingsStore.get(app).primary();
        return spec == null ? 0 : Math.max(0, spec.companionMs);
    }

    public long companionTotalMs(String petId) {
        for (PetWindow p : windows) {
            if (p.id().equals(petId)) return p.companionTotalMs();
        }
        SettingsStore.PetSpec spec = SettingsStore.get(app).getPet(petId);
        return spec == null ? 0 : Math.max(0, spec.companionMs);
    }

    public String companionName() {
        PetWindow p = primary();
        if (p != null && p.spec() != null && p.spec().name != null && !p.spec().name.isEmpty()) {
            return p.spec().name;
        }
        SettingsStore.PetSpec spec = SettingsStore.get(app).primary();
        return spec == null || spec.name == null || spec.name.isEmpty() ? "小女仆" : spec.name;
    }

    public void settleAffection() {
        SettingsStore s = SettingsStore.get(app);
        if (!s.affectionSystem) return;
        for (SettingsStore.PetSpec sp : s.pets) Affection.settleAbsence(sp);
        s.save();
    }

    public void commitCompanionTotals() {
        for (PetWindow p : windows) {
            try { p.commitCompanion(); } catch (Throwable ignored) {}
        }
    }

    public boolean hasWindow(String id) {
        for (PetWindow p : windows) if (p.id().equals(id)) return true;
        return false;
    }

    public PetWindow primary() {
        if (windows.isEmpty()) return null;
        String sel = SettingsStore.get(app).selectedPet;
        for (PetWindow p : windows) if (p.id().equals(sel)) return p;
        return windows.get(0);
    }

    public PetWindow window(String id) {
        for (PetWindow p : windows) if (p.id().equals(id)) return p;
        return primary();
    }

    /* ---------------- 生命周期 ---------------- */

    public void start(Context ctx, int type) {
        if (ctx == null) return;
        stopInternal(false);
        hostCtx = ctx;
        winType = type;
        screenW = Ui.screenW(ctx);
        screenH = Ui.screenH(ctx);
        try {
            wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
        } catch (Throwable t) {
            return;
        }
        if (wm == null) return;

        fx = new FxOverlay(ctx, wm, winType);
        fx.attach();
        fxHidden = false;

        SettingsStore s = SettingsStore.get(app);
        RoamDebug.enabled = s.roamDebug;
        if (s.affectionSystem) {
            for (SettingsStore.PetSpec sp : s.pets) Affection.settleAbsence(sp);
            s.save();
        }
        int count = Math.min(3, s.pets.size());
        for (int i = 0; i < count; i++) {
            if (s.pets.get(i).active) addWindow(s.pets.get(i));
        }
        started = !windows.isEmpty();
        // 新窗口创建后恢复 WebView 全局定时器，避免锁屏暂停后新实例也停住
        for (PetWindow p : windows) { try { p.onScreenOn(); } catch (Throwable ignored) {} }
        if (!started) {
            Ui.toast(app, "没有已唤醒的宠物");
            return;
        }
        timersPaused = false;
        startTimers();
        startKeyguardPoller();
        ensureCallWatcher();
        startDsh();
        DshAutoConnect.ensure(app);
        ensureTicker();
        Log.i(TAG, "pet started with " + windows.size() + " window(s), type=" + type);
    }

    private PetWindow addWindow(SettingsStore.PetSpec spec) {
        try {
            PetWindow p = new PetWindow(this, hostCtx, wm, winType, spec);
            if (p.addToWindow()) {
                windows.add(p);
                return p;
            }
            p.destroy();
        } catch (Throwable t) {
            Log.w(TAG, "add window: " + t);
        }
        return null;
    }

    public void stop() {
        // 用户主动停止时不保留通话收起状态，避免下次恢复把桌宠强拉回来
        callHidden = false;
        callPollScheduled = false;
        main.removeCallbacks(callPoll);
        stopInternal(true);
    }

    private void stopInternal(boolean hide) {
        main.removeCallbacksAndMessages(null);
        callPollScheduled = false;
        tickerRunning = false;
        if (sheet != null) {
            try { sheet.dismiss(); } catch (Throwable ignored) {}
            sheet = null;
            menuPet = null;
        }
        if (foodPanel != null) {
            try { foodPanel.dismiss(); } catch (Throwable ignored) {}
            foodPanel = null;
        }
        if (gameResultPanel != null) {
            try { gameResultPanel.dismiss(); } catch (Throwable ignored) {}
            gameResultPanel = null;
        }
        if (gameMenu != null) {
            try { gameMenu.dismiss(); } catch (Throwable ignored) {}
            gameMenu = null;
        }
        if (hideStashPanel != null) {
            try { hideStashPanel.dismiss(); } catch (Throwable ignored) {}
            hideStashPanel = null;
        }
        if (screenCommentPrompt != null) {
            try { screenCommentPrompt.dismiss(); } catch (Throwable ignored) {}
            screenCommentPrompt = null;
        }
        removeRiceTouch();
        if (joystickControl != null) {
            try { joystickControl.dismiss(); } catch (Throwable ignored) {}
            joystickControl = null;
        }
        if (floatingChat != null) {
            try { floatingChat.dismiss(); } catch (Throwable ignored) {}
            floatingChat = null;
        }
        if (cascade != null) {
            try { cascade.dismiss(); } catch (Throwable ignored) {}
            cascade = null;
        }
        if (resizePanel != null) {
            try { resizePanel.dismiss(); } catch (Throwable ignored) {}
            resizePanel = null;
        }
        if (stashWhisperTask != null) main.removeCallbacks(stashWhisperTask);
        stashWhisperTask = null;
        if (stashWhisper != null) {
            try { stashWhisper.dismiss(); } catch (Throwable ignored) {}
            stashWhisper = null;
        }
        hideStashTarget();
        stashed = false;
        overlayPanelVisible = false;
        uiMode = "";
        uiModeBeforeOverlay = "";
        stopGame(false);
        for (PetWindow p : new ArrayList<>(windows)) {
            // 关闭/重建前落盘坐标，否则从快捷开关重新唤起会回到默认右上角
            try { p.savePositionNow(); } catch (Throwable ignored) {}
            try { p.destroy(); } catch (Throwable ignored) {}
        }
        windows.clear();
        if (fx != null) {
            try { fx.detach(); } catch (Throwable ignored) {}
            fx = null;
        }
        if (dsh != null) {
            try { dsh.stop(); } catch (Throwable ignored) {}
            dsh = null;
        }
        whisperTask = null;
        balanceTask = null;
        started = false;
    }

    public void restart() {
        if (!started) return;
        Context c = hostCtx;
        int t = winType;
        start(c, t);
    }

    /** 设置变更后应用：外观/多宠/定时器/同步。 */
    public void applySettings() {
        SettingsStore s = SettingsStore.get(app);
        if (!started) return;
        // 移除已删除的宠物
        List<String> ids = new ArrayList<>();
        for (SettingsStore.PetSpec sp : s.pets) ids.add(sp.id);
        for (int i = windows.size() - 1; i >= 0; i--) {
            PetWindow p = windows.get(i);
            SettingsStore.PetSpec sp = s.getPet(p.id());
            if (!ids.contains(p.id()) || sp == null || !sp.active || i >= 3) {
                try { p.destroy(); } catch (Throwable ignored) {}
                windows.remove(i);
            }
        }
        // 添加新增/重新唤醒的宠物
        for (SettingsStore.PetSpec sp : s.pets) {
            if (windows.size() >= 3) break;
            if (!sp.active) continue;
            boolean found = false;
            for (PetWindow p : windows) if (p.id().equals(sp.id)) { found = true; break; }
            if (!found) addWindow(sp);
        }
        for (PetWindow p : windows) p.onGlobalSettingsChanged();
        boolean anyActive = false;
        for (SettingsStore.PetSpec sp : s.pets) if (sp.active) { anyActive = true; break; }
        if (anyActive) timersPaused = false;
        startTimers();
        ensureCallWatcher();
        if (dsh != null) { dsh.stop(); dsh = null; }
        startDsh();
        ensureTicker();
    }

    public void setUiVisible(boolean visible) {
        if (!visible && overlayPanelVisible) {
            uiVisible = true;
            return;
        }
        uiVisible = visible;
    }

    /** 系统快捷开关：唤醒主宠，保留上次位置。 */
    public void quickWakePrimary() {
        SettingsStore s = SettingsStore.get(app);
        s.enabled = true;
        SettingsStore.PetSpec main = s.primary();
        if (main != null && !main.active) {
            main.active = true;
            s.save();
        }
        if (stashed) unshelve();
        // 如果主宠之前被单独收起，窗口列表里可能根本没有它：重建一次窗口
        boolean hasMain = main == null;
        for (PetWindow w : windows) if (main != null && w.id().equals(main.id)) hasMain = true;
        if (!hasMain && hostCtx != null) {
            start(hostCtx, winType);
        }
        setOverlayVisible(true);
        timersPaused = false;
        startTimers();
        PetWindow p = primary();
        if (p != null) {
            p.setOverlayVisible(true);
            p.resumeAnimation();
            // 不再 resetToCorner：磁贴重开应回到关闭前的位置，只做一次边界夹取
            p.applyPosition();
        }
    }

    public void setOverlayVisible(boolean visible) {
        for (PetWindow p : windows) {
            try { p.setOverlayVisible(visible); } catch (Throwable ignored) {}
        }
    }

    /** 特效层跟随桌宠一起隐藏/恢复，避免锁屏后拖影、粒子单独留在屏幕上继续播。 */
    private void setFxVisible(boolean visible) {
        fxHidden = !visible;
        if (fx == null) return;
        try {
            if (visible) {
                fx.attach();
            } else {
                fx.clearTransient();
                fx.detach();
            }
        } catch (Throwable ignored) {}
    }

    private void forceOverlayVisible(boolean visible) {
        // 特效层和桌宠同生同灭，避免锁屏时桌宠先没、拖影还留在屏幕上
        setFxVisible(visible);
        for (PetWindow p : windows) {
            try { p.forceOverlayVisible(visible); } catch (Throwable ignored) {}
        }
    }

    public void setUiMode(String mode) {
        uiMode = mode == null ? "" : mode;
    }

    /** 只清除自己设置的界面模式，避免 Activity 生命周期交错把新界面清掉。 */
    public void clearUiMode(String expected) {
        if (expected == null) return;
        if (expected.equals(uiMode)) uiMode = "";
    }

    public boolean isUiVisible() { return uiVisible; }

    /* ---------------- 60fps 循环 ---------------- */

    public void ensureTicker() {
        if (tickerRunning) return;
        tickerRunning = true;
        lastTick = SystemClock.uptimeMillis();
        main.post(tickRunnable);
    }

    private final Runnable tickRunnable = new Runnable() {
        @Override public void run() {
            if (!tickerRunning) return;
            long now = SystemClock.uptimeMillis();
            float dt = Math.min(0.05f, Math.max(0.001f, (now - lastTick) / 1000f));
            lastTick = now;
            boolean active = false;
            if (!stashed) {
                for (PetWindow p : new ArrayList<>(windows)) {
                    active |= p.tick(dt, now);
                }
            }
            SettingsStore perf = SettingsStore.get(app);
            if (!perf.lowPerfMode && perf.collision && windows.size() > 1) {
                if (handleCollisions()) active = true;
            }
            if (gameRunning) {
                tickGame(dt, now);
                active = true;
            }
            if (fx != null) {
                if (fx.tick(dt)) active = true;
            }
            if (active) {
                main.postDelayed(this, SettingsStore.get(app).lowPerfMode ? 32 : 16);
            } else {
                tickerRunning = false;
            }
        }
    };

    private boolean handleCollisions() {
        boolean hit = false;
        for (int i = 0; i < windows.size(); i++) {
            for (int j = i + 1; j < windows.size(); j++) {
                PetWindow a = windows.get(i);
                PetWindow b = windows.get(j);
                if (!a.isFlying() && !b.isFlying() && !a.isDragging() && !b.isDragging()) continue;
                if (!a.body().overlaps(b.body())) continue;
                boolean dragHit = a.isDragging() || b.isDragging();
                if (dragHit) {
                    // 拖动撞到另一只：横向弹飞，被撞者短暂眩晕
                    float ac = a.x() + a.w() / 2f, bc = b.x() + b.w() / 2f;
                    int dir = bc >= ac ? 1 : -1;
                    if (a.isDragging()) {
                        a.launchFromDrag(-dir * Ui.dpf(app, 210), -Ui.dpf(app, 80));
                        b.setFlight(dir * Ui.dpf(app, 720), -Ui.dpf(app, 120));
                        b.stun(1800);
                    } else {
                        b.launchFromDrag(-dir * Ui.dpf(app, 210), -Ui.dpf(app, 80));
                        a.setFlight(dir * Ui.dpf(app, 720), -Ui.dpf(app, 120));
                        a.stun(1800);
                    }
                } else {
                    double[] v = Physics.collide(a.x(), a.y(), a.vx(), a.vy(), a.w(),
                            b.x(), b.y(), b.vx(), b.vy(), b.w());
                    if (v == null) continue;
                    a.setFlight((float) v[0], (float) v[1]);
                    b.setFlight((float) v[2], (float) v[3]);
                    a.stun(1300);
                    b.stun(1300);
                }
                a.squash(0.86f);
                b.squash(0.86f);
                if (fx != null) {
                    fx.burst((a.x() + b.x() + a.w()) / 2f, (a.y() + b.y() + a.h()) / 2f,
                            0xFFFFD37A, 10);
                }
                haptic(8);
                hit = true;
            }
        }
        return hit;
    }

    /* ---------------- 信息展示 ---------------- */

    public void onPetReady(PetWindow p) {
        SettingsStore s = SettingsStore.get(app);
        if (!s.onboarded && windows.size() > 0 && p == windows.get(0)) {
            p.showBubble("我来啦～长按我可以打开菜单，拖动可以把我甩出去！", null, 6500);
            s.onboarded = true;
            s.save();
        }
    }

    public void onTap(PetWindow p) {
        if (SettingsStore.get(app).clickSoundEnabled) ClickSound.play(app);
        clearDshStashStatus();
        String terminal = clearDshTerminalHold(p);
        if (stashed) { unshelve(); return; }
        if (gameRunning) return;
        p.clickAnimation();
        p.squash(0.55f);
        p.suppress(2600);
        String line = terminal != null ? terminal : TAP_LINES[(int) (Math.random() * TAP_LINES.length)];
        p.showBubble(line, null, 3400);
        affectionTouch(p);
        bump(p, line);
        haptic(8);
    }

    public void onDoubleTap(PetWindow p) {
        clearDshStashStatus();
        String terminal = clearDshTerminalHold(p);
        if (stashed) { unshelve(); return; }
        if (gameRunning) return;
        p.playAction("点击回应-害羞惊讶");
        p.squash(0.62f);
        p.suppress(3200);
        String line = terminal != null ? terminal
                : (Math.random() < 0.5 ? "这么喜欢我呀…" : "再摸就要脸红啦！");
        p.showBubble(line, null, 3400);
        affectionTouch(p);
        bump(p, line);
        haptic(16);
        // 内置双击开关：在原有害羞回应之后弹出悬浮聊天窗（原 LSPosed ModifyDoubleTap）
        if (SettingsStore.get(app).doubleTapChat) showFloatingChat(p);
    }

    public void onFlyingTap(PetWindow p, float speed, float rawX, float rawY) {
        clearDshStashStatus();
        String terminal = clearDshTerminalHold(p);
        int sizePx = Math.max(1, (int) p.w());
        int add = Math.max(1, Math.round(speed / 100f * 462f / sizePx));
        if (gameRunning) {
            gameScore += add * Math.max(1, 1 + gameCombo / 3);
            gameCombo++;
            gameComboAt = SystemClock.uptimeMillis();
            if (fx != null) {
                fx.burst(rawX, rawY, 0xFFFFD37A, 20);
                fx.popText(rawX, rawY - Ui.dpf(app, 20), "+" + add, 0xFFFFD37A, 20);
            }
        } else {
            if (fx != null) {
                fx.burst(rawX, rawY, 0xFFFFD37A, 18);
                fx.popText(rawX, rawY - Ui.dpf(app, 20), "+" + add, 0xFFFFD37A, 20);
            }
            SettingsStore s = SettingsStore.get(app);
            affectionTouch(p);
            SettingsStore.PetSpec spec = p.spec();
            if (spec != null) spec.interactions++;
            else s.interactions++;
            s.save();
            if (terminal != null) p.showBubble(terminal, null, 3400);
            else if (Math.random() < 0.35) p.showBubble("好球！+" + add, null, 1600);
        }
        p.squash(0.68f);
        haptic(14);
    }

    public void onDragStart(PetWindow p) {
        clearDshStashStatus();
        dragStartX = p.x();
        dragStartY = p.y();
        String terminal = clearDshTerminalHold(p);
        if (terminal != null && p != null) p.showBubble(terminal, null, 3400);
        dismissMenuForDrag();
        p.suppress(4000);
        stashArmed = false;
        hideStashTarget();
        if (fx != null) fx.burst(p.x() + p.w() / 2f, p.y() + p.h() * 0.7f, 0xFF9DBBFF, 4);
    }

    public boolean isMenuShowing() {
        return sheet != null && sheet.isShowing();
    }

    public void dismissMenuForDrag() {
        if (sheet != null) {
            ActionSheet s = sheet;
            sheet = null;
            menuPet = null;
            try { s.dismissNow(); } catch (Throwable ignored) {}
        }
        menuPet = null;
        PetWindow p = primary();
        if (p != null) p.resumeAnimation();
    }

    public void onDragMove(PetWindow p, float fx, float fy) {
        if (stashed || gameRunning) return;
        if (!SettingsStore.get(app).dragStashEnabled) {
            hideStashTarget();
            stashArmed = false;
            return;
        }
        boolean inZone = inStashZone(fx, fy);
        if (!inZone) {
            // 必须先离开收纳区，再重新拖入才触发，避免从右上角起手时一拖就收
            stashArmed = true;
            hideStashTarget();
            return;
        }
        if (stashTarget == null) stashTarget = new StashTarget(hostCtx, wm, winType);
        stashTarget.show();
        // 只显示投放目标；真正收纳在 onDragEnd 里，且必须松手在目标区内

    }

    public void onDragEnd(PetWindow p, float fx, float fy) {
        boolean near = SettingsStore.get(app).dragStashEnabled
                && inStashZone(fx, fy) && stashArmed && !gameRunning;
        hideStashTarget();
        if (near) { stash(p); stashArmed = false; return; }
        stashArmed = false;
        restoreDshAnimation(p);
        SettingsStore s = SettingsStore.get(app);
        if (s.affectionSystem && p != null) {
            float dx = p.x() - dragStartX, dy = p.y() - dragStartY;
            if (dx * dx + dy * dy > Ui.dp(app, 60) * Ui.dp(app, 60)) {
                int d = Affection.onDrag(p.spec());
                if (d != 0) {
                    s.save();
                    p.showBubble("陪你玩真开心（好感 +" + d + "）", null, 2200);
                }
            }
        }
    }

    private boolean inStashZone(float fx, float fy) {
        return fx > screenW - Ui.dp(app, 162)
                && fy < Ui.statusBarH(app) + Ui.dp(app, 78);
    }

    private void hideStashTarget() {
        if (stashTarget != null) stashTarget.hide();
    }

    public boolean isStashed() { return stashed; }

    private void stash(PetWindow p) {
        if (stashed || gameRunning) return;
        stashed = true;
        stashArmed = false;
        timersPaused = false;
        hideStashTarget();
        stashX = p.x();
        stashY = p.y();
        p.stashToEdge();
        if (stashWhisper != null) stashWhisper.dismiss();
        stashWhisper = new StashWhisper(hostCtx, wm, winType, this::unshelve);
        if (!lastDshBadge.isEmpty()) stashWhisper.setStatus(lastDshBadge, lastDshColor);
        stashWhisper.showWhisper("我先在右边待着，点我就出来～");
        lastStashWhisperAt = SystemClock.uptimeMillis();
        scheduleStashWhisper();
        Ui.toast(app, "已贴边收纳，点露出的小女仆唤起");
    }

    public void stashPrimary() {
        PetWindow p = primary();
        if (p != null) stash(p);
    }

    public void unshelve() {
        if (!stashed) return;
        clearDshStashStatus();
        stashed = false;
        stashArmed = false;
        if (stashWhisperTask != null) main.removeCallbacks(stashWhisperTask);
        stashWhisperTask = null;
        if (stashWhisper != null) {
            stashWhisper.dismiss();
            stashWhisper = null;
        }
        PetWindow p = primary();
        if (p != null) {
            p.unstash(stashX, stashY);
            p.showBubble("我回来啦～", null, 1800);
        }
        timersPaused = false;
        startTimers();
    }

    private void scheduleStashWhisper() {
        if (timersPaused || !stashed) return;
        if (stashWhisperTask != null) main.removeCallbacks(stashWhisperTask);
        stashWhisperTask = () -> {
            if (!stashed) return;
            if (stashWhisper != null) stashWhisper.showWhisper(stashLine());
            main.postDelayed(stashWhisperTask, 22000);
        };
        main.postDelayed(stashWhisperTask, 22000);
    }

    private String stashLine() {
        String[] lines = {
                "在呢，点我一下就出来～", "主人今天也要加油哦", "我在这儿歇会儿…",
                "别找啦，我就在右边", "要不要摸摸头？", "工作辛苦啦！",
                "我一直在看着你哦", "点一下小气泡就能叫我出来"
        };
        return lines[(int) (Math.random() * lines.length)];
    }

    public void onSettled(PetWindow p) { }

    public void onBounce(PetWindow p, boolean ground) {
        if (gameRunning) return;
        if (ground && Math.random() < 0.5 && fx != null) {
            fx.burst(p.x() + p.w() / 2f, p.y() + p.h() * 0.92f, 0xFFC9D8F5, 5);
        }
    }

    private void affectionTouch(PetWindow p) {
        if (p == null || p.spec() == null) return;
        SettingsStore s = SettingsStore.get(app);
        RoamDebug.enabled = s.roamDebug;
        if (s.affectionSystem) {
            int d = Affection.onTouch(p.spec());
            if (d != 0) s.save();
        }
    }

    private void bump(PetWindow p, String said) {
        SettingsStore s = SettingsStore.get(app);
        SettingsStore.PetSpec spec = p == null ? null : p.spec();
        if (spec != null) spec.interactions++;
        else s.interactions++;
        if (said != null) s.lastSaid = said;
        s.save();
    }

    public void savePosition(String id, float x, float y) {
        SettingsStore.get(app).setPos(id, x, y);
    }

    public void showBubble(String petId, String text, String image, int ms) {
        PetWindow p = window(petId);
        if (p != null) p.showBubble(text, image, ms);
    }

    public void say(String text, String image, int ms) {
        PetWindow p = primary();
        if (p != null) p.showBubble(text, image, ms);
    }

    public void playAction(String name) {
        PetWindow p = primary();
        if (p == null || name == null) {
            Ui.toast(app, "桌宠还没醒，先去主界面唤醒它");
            return;
        }
        p.playAction(name);
        p.suppress(6000);
        p.showBubble("🎬 " + name, null, 1800);
    }

    public void playEvent(String kind, int index) {
        PetWindow p = primary();
        if (p != null) p.playEvent(kind, index);
    }

    /* ---------------- 菜单 ---------------- */

    public void showMenu(PetWindow p) { showMenu(p, true); }

    public void showMenu(PetWindow p, boolean touchable) {
        if (stashed) { unshelve(); return; }
        if (gameRunning) {
            p.resumeAnimation();
            return;
        }
        if (sheet != null && sheet.isShowing()) {
            sheet.dismiss();
            return;
        }
        menuPet = p;
        p.pauseAnimation(true);
        SettingsStore ms = SettingsStore.get(app);
        boolean readScreenMenu = ms.dshChatEnabled && ms.screenCommentEnabled
                && DshConnection.isConnected();
        sheet = new ActionSheet(hostCtx, wm, winType, p, new ActionSheet.Listener() {
            @Override public void onAction(String key) {
                handleMenu(key);
            }
            @Override public void onClosed() {
                sheet = null;
                if (menuPet != null) {
                    PetWindow mp = menuPet;
                    menuPet = null;
                    mp.resumeAnimation();
                }
            }
            @Override public void onDragStart(float x, float y) {
                PetWindow p = menuPet != null ? menuPet : primary();
                menuPet = null;
                menuDragPet = p;
                menuDragX = x;
                menuDragY = y;
                if (p != null) {
                    p.pauseAnimation(false);
                    p.beginManualDrag();
                    p.suppress(4000);
                }
            }
            @Override public void onDragMove(float x, float y) {
                PetWindow p = menuDragPet;
                if (p == null) return;
                float dx = x - menuDragX;
                float dy = y - menuDragY;
                menuDragX = x;
                menuDragY = y;
                p.setPosition(p.x() + dx, p.y() + dy);
            }
            @Override public void onDragEnd(float x, float y) {
                PetWindow p = menuDragPet;
                menuDragPet = null;
                if (p != null) {
                    p.finishManualDrag();
                    restoreDshAnimation(p);
                }
            }
        }, readScreenMenu);
        sheet.show(touchable);
    }

    public void enableMenuTouch() {
        if (sheet != null) sheet.setTouchable(true);
    }

    private void handleMenu(String key) {
        PetWindow p = menuPet != null ? menuPet : primary();
        switch (key) {
            case "chat": showFloatingChat(p); break;
            case "whisper": whisper(p, true); break;
            case "balance": balance(true, p); break;
            case "actions": showActionCascade(p); break;
            case "resize": showResizePanel(p); break;
            case "stash": {
                if (p != null) {
                    menuPet = null;
                    stash(p);
                }
                break;
            }
            case "home": {
                if (p != null) {
                    if (stashed) unshelve();
                    p.resetToCorner();
                    p.showBubble("回到初始位置啦～", null, 1800);
                }
                break;
            }
            case "feed": showFoodMenu(p); break;
            case "game": showGameMenu(p); break;
            case "status": showStatus(p); break;
            case "settings": openSettings(); break;
            case "hide": {
                SettingsStore ms2 = SettingsStore.get(app);
                if (ms2.dshChatEnabled && ms2.screenCommentEnabled
                        && DshConnection.isConnected()) showHideStashPanel(p);
                else hidePet(p);
                break;
            }
            case "read_screen": {
                SettingsStore rs = SettingsStore.get(app);
                if (rs.screenCommentAskText) showScreenCommentPrompt(p);
                else screenComment(p, true);
                break;
            }
            case "stash2": if (p != null) stash(p); break;
            default: break;
        }
    }

    public void feed() { showFoodMenu(primary()); }

    public void feed(PetWindow p) {
        showFoodMenu(p);
    }

    public void showFoodMenu(PetWindow p) {
        if (p == null) return;
        if (foodPanel != null && foodPanel.isShowing()) {
            foodPanel.dismiss();
            return;
        }
        SettingsStore s = SettingsStore.get(app);
        List<String> foods = PetConfig.get(app).actionsOf("吃什么");
        if (foods.isEmpty()) {
            p.showBubble("今天没有准备食物…", null, 2000);
            return;
        }
        FoodPrefs.ensure(p.spec(), foods);
        s.save();
        foodPanel = new FoodPanel(hostCtx, wm, winType, p, new FoodPanel.Listener() {
            @Override public void onPick(String food) {
                feedSelected(p, food);
            }
            @Override public void onClosed() {
                foodPanel = null;
            }
        });
        foodPanel.show();
    }

    private void feedSelected(PetWindow p, String food) {
        if (p == null || p.spec() == null || food == null) return;
        SettingsStore s = SettingsStore.get(app);
        if (System.currentTimeMillis() - p.spec().lastFeedAt < 30000) {
            p.showBubble("刚吃过，缓一缓再喂吧～", null, 2200);
            return;
        }
        List<String> foods = PetConfig.get(app).actionsOf("吃什么");
        FoodPrefs.ensure(p.spec(), foods);
        boolean hungerOn = s.hungerEnabled;
        if (hungerOn) Hunger.ensure(p.spec());
        boolean wasWeak = hungerOn && Hunger.weak(p.spec());
        boolean wasHungry = hungerOn && Hunger.hungry(p.spec());
        int pref = FoodPrefs.kind(p.spec(), food);
        int price = FoodPrefs.price(food);
        GameEconomy.ensure(p.spec());
        if (GameEconomy.points(p.spec()) < price) {
            p.showBubble("积分不够买这个…去玩一局小游戏吧", null, 3200);
            return;
        }
        p.spec().gamePoints -= price;
        int d = s.affectionSystem ? Affection.onFeedChoice(p.spec(), pref, hungerOn) : 0;
        int filled = 0;
        if (hungerOn) filled = Hunger.feed(p.spec(), FoodPrefs.satiety(food));
        p.playAction(food);
        String line;
        if (wasWeak) line = "先吃饱再说…";
        else if (pref == FoodPrefs.DISLIKED) line = "这个我其实不太喜欢…";
        else if (pref == FoodPrefs.LIKED) line = "这个我最喜欢啦！谢谢主人～";
        else line = "谢谢，我开动了～";
        if (hungerOn && filled > 0) line += "（饱腹 +" + filled + "）";
        if (d != 0) line += "（好感 " + (d > 0 ? "+" : "") + d + "）";
        else if (hungerOn && wasHungry && !wasWeak && pref >= 0) line += "（饿的时候吃，好感减半）";
        p.showBubble(line, null, 4600);
        s.save();
        bump(p, line);
    }

    private void showHideStashPanel(PetWindow p) {
        if (p == null) return;
        if (hideStashPanel != null && hideStashPanel.isShowing()) {
            hideStashPanel.dismiss();
            hideStashPanel = null;
            return;
        }
        hideStashPanel = new HideStashPanel(hostCtx, wm, winType, new HideStashPanel.Listener() {
            @Override public void onPick(String which) {
                if ("hide".equals(which)) hidePet(p);
                else stash(p);
            }
            @Override public void onClosed() { hideStashPanel = null; }
        });
        hideStashPanel.show();
    }

    private void showGameMenu(PetWindow p) {
        if (p == null) return;
        if (gameMenu != null && gameMenu.isShowing()) { gameMenu.dismiss(); gameMenu = null; return; }
        gameMenu = new GameMenu(hostCtx, wm, winType, new GameMenu.Listener() {
            @Override public void onPick(String mode) { startGame(p, mode); }
            @Override public void onClosed() {
                gameMenu = null;
                if (p != null && !gameRunning) p.resumeAnimation();
            }
        });
        gameMenu.show();
    }

    public void showStatus() { showStatus(primary()); }

    public void showStatus(PetWindow p) {
        if (p == null) return;
        SettingsStore s = SettingsStore.get(app);
        SettingsStore.PetSpec spec = p.spec();
        int affection = spec == null ? s.affection : spec.affection;
        int interactions = spec == null ? s.interactions : spec.interactions;
        int chats = spec == null ? s.chats : spec.chats;
        int best = spec == null ? s.gameBest : spec.gameBest;
        int riceBest = spec == null ? s.riceBest : spec.riceBest;
        StringBuilder sb = new StringBuilder();
        sb.append("好感度 ").append(affection);
        if (s.affectionSystem) sb.append("（").append(Affection.tierName(affection)).append("）");
        sb.append(" · 互动 ").append(interactions)
                .append(" 次\n").append("对话 ").append(chats).append(" 句 · 小游戏最高 ")
                .append(best).append(" 分 · 吃白饭最高 ").append(riceBest).append(" 分");
        if (lastBalance != null) {
            sb.append("\n").append(lastBalance.ok ? lastBalance.headline : lastBalance.message);
        } else {
            sb.append("\n余额还没查过，长按我点「查余额」");
        }
        long companionMs = companionTotalMs();
        sb.append("\n").append(companionName()).append(" 陪伴时间 ")
                .append(Ui.formatDuration(companionMs));
        sb.append("\n模型：").append(s.model);
        p.showBubble(sb.toString(), null, 9000);
    }

    /* ---------------- 余额 ---------------- */

    public interface BalanceCb { void onResult(BalanceClient.Result r); }

    public void balance(final boolean manual) {
        balance(manual, primary(), null);
    }

    public void balance(final boolean manual, final PetWindow target) {
        balance(manual, target, null);
    }

    public void balance(final boolean manual, final BalanceCb cb) {
        balance(manual, primary(), cb);
    }

    public void balance(final boolean manual, final PetWindow target, final BalanceCb cb) {
        // DSH 同步开启时，余额由 /pet-state 推送；不要再额外查一次 DeepSeek 余额
        if (!manual && SettingsStore.get(app).dshSync) return;
        if (balanceBusy) {
            if (cb != null) {
                BalanceClient.Result r = new BalanceClient.Result();
                r.ok = false;
                r.message = "正在查余额，稍等一下～";
                cb.onResult(r);
            }
            return;
        }
        PetWindow p = target != null ? target : primary();
        if (!manual && p != null && !p.spec().balance) return;
        balanceBusy = true;
        if (p != null && manual) {
            p.showBubble("让我数数钱袋…", null, 6000);
            p.playAction("写代码");
        }
        BalanceClient.query(app, r -> {
            balanceBusy = false;
            lastBalance = r;
            if (r.ok) {
                SettingsStore s = SettingsStore.get(app);
                s.lastSaid = r.headline;
                s.save();
                if (p != null) {
                    p.showBubble(r.headline + "\n" + r.detail,
                            null, manual ? 10000 : 9000);
                    p.playEvent("balance", PetConfig.get(app).balanceEventIndex(r.percent));
                }
            } else {
                if (p != null) {
                    p.showBubble(r.headline + "\n" + (r.detail == null ? "" : r.detail)
                            + "\n" + (r.message == null ? "" : r.message), null, manual ? 10000 : 8000);
                }
                if (manual) Ui.toast(app, r.message == null ? "余额查询失败" : r.message);
            }
            if (cb != null) cb.onResult(r);
        });
    }

    /* ---------------- 对话 / 碎碎念 ---------------- */

    /** 悬浮聊天：不离开当前屏幕。 */
    public void showFloatingChat() { showFloatingChat(primary()); }

    public void showFloatingChat(PetWindow p) {
        if (p == null) {
            Ui.toast(app, "先唤醒桌宠再聊天");
            return;
        }
        if (floatingChat != null) {
            floatingChat.dismiss();
            return;
        }
        menuPet = null;
        overlayPanelVisible = true;
        uiVisibleBeforeOverlay = uiVisible;
        uiModeBeforeOverlay = uiMode;
        uiVisible = true;
        floatingChat = new FloatingChat(hostCtx, wm, winType, p, new FloatingChat.Listener() {
            @Override public void onClosed() {
                floatingChat = null;
                overlayPanelVisible = false;
                uiVisible = uiVisibleBeforeOverlay;
                uiMode = uiModeBeforeOverlay;
            }
            @Override public void onOpenFull() {
                floatingChat = null;
                overlayPanelVisible = false;
                uiVisible = uiVisibleBeforeOverlay;
                uiMode = uiModeBeforeOverlay;
                openChat(p);
            }
            @Override public void onReply(String text, String image, boolean sing) {
                onChatReply(p.id(), text, image, sing);
            }
            @Override public void onError(String message) {
                if (p != null) p.showBubble(message, null, 7000);
            }
            @Override public void onSent() {
                if (p != null) {
                    SettingsStore st = SettingsStore.get(app);
                    p.showBubble(st.deepThink ? "思考中…" : "收到，让我想想…", null,
                            st.deepThink ? 60000 : 6000);
                }
            }
            @Override public void onNeedSettings() {
                floatingChat = null;
                overlayPanelVisible = false;
                uiVisible = uiVisibleBeforeOverlay;
                uiMode = uiModeBeforeOverlay;
                openSettings();
            }
        });
        floatingChat.show();
    }

    /** 长按菜单 → 调整大小：二级面板拖动进度条。 */
    public void showResizePanel() { showResizePanel(primary()); }

    public void showResizePanel(PetWindow p) {
        if (p == null) return;
        if (resizePanel != null) {
            resizePanel.dismiss();
            return;
        }
        menuPet = null;
        overlayPanelVisible = true;
        p.pauseAnimation(true);
        resizePanel = new ResizePanel(hostCtx, wm, winType, p, () -> {
            resizePanel = null;
            overlayPanelVisible = false;
            PetWindow pp = primary();
            if (pp != null) pp.resumeAnimation();
        });
        resizePanel.show();
    }

    /** 悬浮三级动作菜单：分类 → 动画，不跳 App。 */
    public void showActionCascade() { showActionCascade(primary()); }

    public void showActionCascade(PetWindow p) {
        if (p == null) {
            Ui.toast(app, "先唤醒桌宠再点播动作");
            return;
        }
        if (cascade != null) {
            cascade.dismiss();
            return;
        }
        menuPet = null;
        overlayPanelVisible = true;
        uiModeBeforeOverlay = uiMode;
        p.pauseAnimation(true);
        cascade = new ActionCascade(hostCtx, wm, winType, p, new ActionCascade.Listener() {
            @Override public void onPlay(String action) {
                playAction(action);
            }
            @Override public void onOpenFull() {
                cascade = null;
                overlayPanelVisible = false;
                uiMode = uiModeBeforeOverlay;
                openActions();
            }
            @Override public void onClosed() {
                cascade = null;
                overlayPanelVisible = false;
                uiMode = uiModeBeforeOverlay;
                if (p != null) p.resumeAnimation();
            }
        });
        cascade.show();
    }

    public void openChatById(String petId) {
        PetWindow p = null;
        for (PetWindow w : windows) if (w.id().equals(petId)) { p = w; break; }
        if (p != null) {
            openChat(p);
            return;
        }
        pauseAll(true);
        Intent i = new Intent(app, ChatActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        i.putExtra("petId", petId);
        try { app.startActivity(i); } catch (Throwable t) { pauseAll(false); }
    }

    public void openChat() { openChat(primary()); }

    public void openChat(PetWindow target) {
        menuPet = null;
        // 悬浮聊天还开着时先收起，避免两套输入框同时抢焦点（原模块也是先 dismiss 再跳页）
        if (floatingChat != null) {
            FloatingChat fc = floatingChat;
            floatingChat = null;
            try { fc.dismiss(); } catch (Throwable ignored) {}
        }
        PetWindow p = target != null ? target : primary();
        if (p == null) {
            Ui.toast(app, "先唤醒桌宠再聊天");
            return;
        }
        pauseAll(true);
        Intent i = new Intent(app, ChatActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        i.putExtra("petId", p.id());
        try { app.startActivity(i); } catch (Throwable t) { pauseAll(false); }
    }

    public void whisper(final boolean manual) { whisper(primary(), manual); }

    public void whisper(PetWindow target, final boolean manual) {
        if (screenOff) return;
        if (whisperBusy) return;
        PetWindow p = target != null ? target : primary();
        if (p == null) return;
        if (!manual && !SettingsStore.get(app).whisperEnabled) return;
        if (!manual && !p.spec().whisper) return;
        whisperBusy = true;
        if (manual) p.showBubble("让我想想说什么…", null, 5000);
        ChatEngine.whisper(app, p.id(), r -> {
            whisperBusy = false;
            if (screenOff) return;
            if (r.ok) {
                p.showBubble(r.text, r.image, 10000, 90);
                p.playRandomEvent("whisper");
                SettingsStore s = SettingsStore.get(app);
                s.lastSaid = r.text;
                s.save();
                SettingsStore ts = SettingsStore.get(app);
                if (ts.ttsEnabled && ts.ttsAutoWhisper && !screenOff) {
                    TtsClient.speak(app, p.id(), r.text, null, false, ts.emotionAffectWhisper);
                }
                if (!uiVisible) Notify.show(app, 1101, p.name() + " 说", r.text);
            } else {
                if (manual) {
                    p.showBubble(r.error, null, 7000, 80);
                    Ui.toast(app, r.error);
                }
            }
        });
    }

    private void handleScreenOff() {
        if (screenOff) return;
        // 某些机型会延迟/乱序投递 SCREEN_OFF；已经亮屏解锁时忽略
        if (isInteractive() && !isKeyguardLocked()) return;
        screenOff = true;
        SettingsStore ss = SettingsStore.get(app);
        if (!ss.showOnAod) {
            // 先收起特效，再暂停 WebView，拖影不会比桌宠晚消失
            setFxVisible(false);
            for (PetWindow p : windows) p.onScreenOff();
            aodHidden = true;
            // 只隐藏窗口，解锁后原窗口恢复，避免快速亮屏丢动画
            forceOverlayVisible(false);
        } else {
            // 开启 AOD 时保留锁屏桌宠，不暂停 WebView，避免息屏后桌宠静止
            for (PetWindow p : windows) p.onScreenOn();
        }
        if (whisperTask != null) main.removeCallbacks(whisperTask);
        if (balanceTask != null) main.removeCallbacks(balanceTask);
        if (screenCommentTask != null) main.removeCallbacks(screenCommentTask);
        whisperBusy = false;
        balanceBusy = false;
        TtsClient.stop();
    }

    private void handleScreenOn() {
        screenOff = false;
        SettingsStore ss = SettingsStore.get(app);
        boolean locked = isKeyguardLocked();
        // 亮屏不等于解锁：锁屏中强制隐藏；已解锁则强制恢复。
        if (!ss.showOnAod) {
            if (locked) {
                aodHidden = true;
                forceOverlayVisible(false);
                setFxVisible(false);
                return;
            }
            aodHidden = false;
            setFxVisible(true);
            // 通话收起期间窗口可能已被移除，亮屏解锁后重建
            if (windows.isEmpty()) {
                restoreShelvedPets();
                return;
            }
            for (PetWindow p : windows) p.onScreenOn();
            if (!windows.isEmpty() && !uiVisible && !overlayPanelVisible) forceOverlayVisible(true);
            startTimers();
            return;
        } else {
            for (PetWindow p : windows) p.onScreenOn();
            if (!uiVisible && !overlayPanelVisible) forceOverlayVisible(true);
        }
        if (!locked) startTimers();
    }

    private void startKeyguardPoller() {
        if (keyguardPollTask != null) main.removeCallbacks(keyguardPollTask);
        keyguardHiddenState = null;
        keyguardPollTask = new Runnable() {
            @Override public void run() {
                if (!started) { keyguardPollTask = null; return; }
                pollKeyguardState();
                main.postDelayed(this, 1000);
            }
        };
        main.post(keyguardPollTask);
    }

    private void pollKeyguardState() {
        SettingsStore ss = SettingsStore.get(app);
        boolean interactive = true;
        try {
            PowerManager pm = (PowerManager) app.getSystemService(Context.POWER_SERVICE);
            interactive = pm == null || pm.isInteractive();
        } catch (Throwable ignored) {}
        boolean hide = !ss.showOnAod && (isKeyguardLocked() || !interactive);
        if (uiVisible || overlayPanelVisible) {
            // 界面打开期间由 Activity 管理悬浮层；关闭后下一次轮询再同步
            keyguardHiddenState = null;
            return;
        }
        if (keyguardHiddenState != null && keyguardHiddenState == hide) return;
        keyguardHiddenState = hide;
        aodHidden = hide;
        if (!hide) {
            // 通话收起期间窗口被移除时，把重建任务放到本轮轮询之后，避免轮询链里重入 start()
            if (windows.isEmpty() && shouldRestoreShelvedPets()) {
                main.post(this::restoreShelvedPets);
                return;
            }
        }
        setFxVisible(!hide);
        forceOverlayVisible(!hide);
    }

    private void handleUserPresent() {
        screenOff = false;
        for (PetWindow p : windows) p.onScreenOn();
        SettingsStore ss = SettingsStore.get(app);
        if (!ss.showOnAod) {
            aodHidden = false;
            setFxVisible(true);
            for (PetWindow p : windows) p.onScreenOn();
            if (windows.isEmpty()) {
                restoreShelvedPets();
            } else if (!uiVisible && !overlayPanelVisible) {
                forceOverlayVisible(true);
            }
        }
        startTimers();
    }

    /** 是否有任意宠物处于唤醒状态；全部收起时不应因为解锁/通话结束被强行拉回来。 */
    private boolean anyPetActive(SettingsStore ss) {
        if (ss == null) return false;
        for (SettingsStore.PetSpec sp : ss.pets) if (sp.active) return true;
        return false;
    }

    /** 被锁屏移除后，当前是否适合重建桌宠。 */
    private boolean shouldRestoreShelvedPets() {
        if (hostCtx == null || started || callHidden) return false;
        SettingsStore ss = SettingsStore.get(app);
        if (!ss.enabled || !anyPetActive(ss)) return false;
        if (screenOff || isKeyguardLocked()) return false;
        return true;
    }

    /** 重建被锁屏/通话移除的桌宠窗口。 */
    private boolean restoreShelvedPets() {
        if (!shouldRestoreShelvedPets()) return false;
        Log.i(TAG, "restore shelved pets");
        start(hostCtx, winType);
        return true;
    }

    /* ---------------- 通话时收起（原 LSPosed ModifyHideOnCall 内置） ---------------- */

    /** 启动通话状态轮询（1.5 秒首查，之后 2 秒一次，只在桌宠运行或收起期间跑）。 */
    private void ensureCallWatcher() {
        SettingsStore ss = SettingsStore.get(app);
        if (!ss.hideOnCall && !callHidden) return;
        if (!callPollScheduled) {
            callPollScheduled = true;
            main.postDelayed(callPoll, 1500);
        }
    }

    /** 系统电话、微信语音/视频通话都会切到通话音频模式，用模式判断覆盖面最广。 */
    private boolean isInCall() {
        try {
            AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                int mode = am.getMode();
                if (mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION) {
                    return true;
                }
            }
        } catch (Throwable ignored) {}
        try {
            TelephonyManager tm = (TelephonyManager) app.getSystemService(Context.TELEPHONY_SERVICE);
            if (tm != null) {
                int state = tm.getCallState();
                if (state == TelephonyManager.CALL_STATE_RINGING
                        || state == TelephonyManager.CALL_STATE_OFFHOOK) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private void pollCallState() {
        if (callHidden) {
            // 收起期间不依赖 started：窗口已经销毁，只能靠这里恢复
            if (!isInCall()) restoreAfterCall();
            return;
        }
        if (!SettingsStore.get(app).hideOnCall) return;
        if (windows.isEmpty() || !started) return;
        if (isInCall()) hideForCall();
    }

    /** 通话开始：记下位置后真正从 WindowManager 移除，避免悬浮层压住通话界面。 */
    private void hideForCall() {
        if (windows.isEmpty()) return;
        for (PetWindow p : windows) {
            try { p.savePositionNow(); } catch (Throwable ignored) {}
        }
        Log.i(TAG, "hide pets for call");
        // stopInternal 会清掉全部回调，所以先记状态，再重新挂通话轮询
        stopInternal(false);
        callHidden = true;
        ensureCallWatcher();
    }

    /** 通话结束：把桌面上的桌宠按原来的活动状态重建回来。 */
    private void restoreAfterCall() {
        callHidden = false;
        Log.i(TAG, "restore pets after call");
        if (screenOff || isKeyguardLocked()) {
            // 还在锁屏/息屏：交给锁屏轮询在解锁后恢复
            return;
        }
        restoreShelvedPets();
    }

    private void scheduleLockRemove(long delayMs) {
        cancelLockRemove();
        lockRemoveTask = () -> {
            lockRemoveTask = null;
            if (!screenOff && !isKeyguardLocked()) return;
            removeWindowsForLock();
        };
        main.postDelayed(lockRemoveTask, Math.max(100, delayMs));
    }

    private void cancelLockRemove() {
        if (lockRemoveTask != null) {
            main.removeCallbacks(lockRemoveTask);
            lockRemoveTask = null;
        }
    }

    private void scheduleRestore(long delayMs) {
        if (restoreTask != null) main.removeCallbacks(restoreTask);
        restoreTask = new Runnable() {
            @Override public void run() {
                if (screenOff) { restoreTask = null; return; }
                if (isKeyguardLocked()) {
                    // 亮屏但还在锁屏：继续等，不能只依赖 USER_PRESENT 广播
                    main.postDelayed(this, 350);
                    return;
                }
                restoreTask = null;
                cancelLockRemove();
                SettingsStore ss = SettingsStore.get(app);
                if (!ss.enabled || hostCtx == null) return;
                if (windows.isEmpty()) {
                    start(hostCtx, winType);
                    if (windows.isEmpty()) main.postDelayed(PetManager.this::scheduleRestoreRetry, 900);
                } else if (!uiVisible && !overlayPanelVisible) {
                    forceOverlayVisible(true);
                }
            }
        };
        main.postDelayed(restoreTask, Math.max(80, delayMs));
    }

    private void scheduleRestoreRetry() {
        if (screenOff || isKeyguardLocked()) return;
        if (windows.isEmpty()) scheduleRestore(0);
    }

    private boolean isInteractive() {
        try {
            PowerManager pm = (PowerManager) app.getSystemService(Context.POWER_SERVICE);
            return pm == null || pm.isInteractive();
        } catch (Throwable ignored) {
            return true;
        }
    }

    /** 清理锁屏残留：不是隐藏 alpha，而是真正从 WindowManager 移除，保证系统能正常熄屏。 */
    private void removeWindowsForLock() {
        if (SettingsStore.get(app).showOnAod) return;
        // 迟到的 SCREEN_OFF 广播不能在已经亮屏解锁后把桌宠删掉
        if (!screenOff && !isKeyguardLocked()) return;
        if (isInteractive() && !isKeyguardLocked()) {
            screenOff = false;
            return;
        }
        if (gameRunning) stopGame(false);
        for (PetWindow p : new ArrayList<>(windows)) {
            try { p.savePositionNow(); } catch (Throwable ignored) {}
            try { p.destroy(); } catch (Throwable ignored) {}
        }
        windows.clear();
        started = false;
        tickerRunning = false;
        if (dsh != null) { dsh.stop(); dsh = null; }
    }

    private boolean isKeyguardLocked() {
        try {
            KeyguardManager km = (KeyguardManager) app.getSystemService(Context.KEYGUARD_SERVICE);
            return km != null && km.isKeyguardLocked();
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean isAccessibilityOverlay() {
        return winType == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
    }

    public void onChatReply(String petId, String text, String image) {
        onChatReply(petId, text, image, false);
    }

    public void onChatReply(String petId, String text, String image, boolean sing) {
        PetWindow p = window(petId);
        if (p != null) {
            p.showBubble(text, image, 10000, 100);
            p.playRandomEvent("whisper");
        }
        SettingsStore ts = SettingsStore.get(app);
        if (ts.ttsEnabled && ts.ttsAutoChat && !screenOff) TtsClient.speak(app, petId, text, null, sing);
        if (!uiVisible) Notify.show(app, 1102, p == null ? "桌宠回复" : p.name() + " 说", text);
    }

    public void debugRoam() {
        PetWindow p = primary();
        if (p == null) {
            Ui.toast(app, "先唤醒一只宠物再调试漫游");
            return;
        }
        p.debugWalk();
        ensureTicker();
        Ui.toast(app, "已触发一次漫游，查看调试日志");
    }

    public String roamDebugInfo() {
        PetWindow p = primary();
        return p == null ? "没有已唤醒的宠物" : p.walkDebugInfo();
    }

    public void reloadCustomAnimations() {
        for (PetWindow p : windows) {
            try { p.reloadCustomAnimations(); } catch (Throwable ignored) {}
        }
    }

    public void pauseAll(boolean pause) {
        for (PetWindow p : windows) p.pauseAnimation(pause);
    }

    public void resumeAll() {
        for (PetWindow p : windows) p.resumeAnimation();
    }

    /* ---------------- 打开页面 ---------------- */

    public void openSettings() {
        menuPet = null;
        pauseAll(true);
        Intent i = new Intent(app, SettingsActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { app.startActivity(i); } catch (Throwable t) { resumeAll(); }
    }

    public void openActions() {
        menuPet = null;
        pauseAll(true);
        Intent i = new Intent(app, ActionPickerActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { app.startActivity(i); } catch (Throwable t) { resumeAll(); }
    }

    public void hidePet(PetWindow p) {
        if (p == null) {
            hidePet();
            return;
        }
        SettingsStore s = SettingsStore.get(app);
        SettingsStore.PetSpec spec = s.getPet(p.id());
        if (spec != null) spec.active = false;
        s.save();
        applySettings();
        boolean any = false;
        for (SettingsStore.PetSpec sp : s.pets) if (sp.active) { any = true; break; }
        if (!any) pauseAllTimers(); else timersPaused = false;
        Ui.toast(app, (p.spec() != null && p.spec().name != null ? p.spec().name : "桌宠") + " 已收起");
    }

    public void hidePet() {
        SettingsStore s = SettingsStore.get(app);
        s.enabled = false;
        s.save();
        stop();
        Intent i = new Intent(app, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { app.startActivity(i); } catch (Throwable ignored) {}
        Ui.toast(app, "桌宠已收起，点 App 图标再叫我");
    }

    /* ---------------- 小游戏 ---------------- */

    public void startGame() { startGame(primary()); }

    public void startGame(PetWindow target) { startGame(target, "sling"); }

    public void startGame(PetWindow target, String mode) {
        if (gameRunning) return;
        gameMode = "auto".equals(mode) ? "auto" : ("rice".equals(mode) ? "rice" : "sling");
        PetWindow p = target != null ? target : primary();
        if (p == null) return;
        menuPet = null;
        if (sheet != null) sheet.dismiss();
        gameRunning = true;
        gamePet = p;
        gameBest = p.spec() == null ? 0 : ("rice".equals(gameMode) ? p.spec().riceBest : p.spec().gameBest);
        gameAiming = false;
        gameStarted = false;
        if (gameResultPanel != null) {
            try { gameResultPanel.dismiss(); } catch (Throwable ignored) {}
            gameResultPanel = null;
        }
        if (gameMenu != null) {
            try { gameMenu.dismiss(); } catch (Throwable ignored) {}
            gameMenu = null;
        }
        if (hideStashPanel != null) {
            try { hideStashPanel.dismiss(); } catch (Throwable ignored) {}
            hideStashPanel = null;
        }
        if (screenCommentPrompt != null) {
            try { screenCommentPrompt.dismiss(); } catch (Throwable ignored) {}
            screenCommentPrompt = null;
        }
        removeRiceTouch();
        if (joystickControl != null) {
            try { joystickControl.dismiss(); } catch (Throwable ignored) {}
            joystickControl = null;
        }
        gameScore = 0;
        gameCombo = 0;
        gameTimeMs = 30000;
        gameStartAt = SystemClock.uptimeMillis();
        gameComboAt = gameStartAt;
        gameShotAt = 0;
        gameReadyAt = gameStartAt;
        gameAnchorX = Math.max(Ui.dp(app, 10), Math.min(screenW - p.w() - Ui.dp(app, 10), p.x()));
        gameAnchorY = screenH - p.h() - Ui.dpf(app, 140);
        gameJoyX = screenW / 2f;
        gameJoyY = screenH - Ui.dpf(app, 155);
        targets.clear();
        gameObstacles.clear();
        if ("auto".equals(gameMode)) {
            gameTimeMs = 0;
            gameStarted = true;
            gameScore = 0;
            autoPhase = 0;
            autoPhaseAt = SystemClock.uptimeMillis();
            autoStartX = p.x();
            autoStartY = p.y();
            autoTargetY = screenH - p.h() - Ui.dpf(app, 8);
            autoPatrolX = autoStartX + p.w() / 2f;
            p.setFullscreenTouch(false);
            p.setTouchActive(false);
            p.setBaifanLock(true);
            // 先停掉上一局的飞行/拖拽/行走，否则自动演出会边平移边被物理带着飞
            p.holdAt(p.x(), p.y());
            p.setFacing(1);
            p.playLoopPose("开心小跑");
            targets.clear();
            autoSpawnAt = 0;
            if (fx != null) {
                fx.setRice(true);
                fx.setObstacles(null);
                fx.setTargets(targets);
                fx.setGame(false, 0, 0, 0);
                fx.setAutoScore(false, 0, 0, 0);
                if (!fxHidden) { fx.detach(); fx.attach(); }
            }
            showGameExit();
            ensureTicker();
            haptic(20);
            return;
        }
        if ("rice".equals(gameMode)) {
            gameTimeMs = 30000;
            gameAnchorX = screenW / 2f - p.w() / 2f;
            gameAnchorY = screenH - p.h() - Ui.dpf(app, 8);
            for (int i = 0; i < 4; i++) targets.add(spawnRiceTarget());
            p.holdAt(gameAnchorX, gameAnchorY);
            p.setFullscreenTouch(true);
            p.pauseAnimation(false);
            p.playPose("开心小跑");
            p.showBubble("开饭了——", null, 1600);
            riceIntroUntil = SystemClock.uptimeMillis() + 900;
            if (fx != null) {
                fx.setRice(true);
                fx.setObstacles(null);
                fx.setTargets(targets);
                fx.setGame(true, 0, 0, gameTimeMs);
            }
            gameJoyX = screenW / 2f;
            gameJoyY = screenH - Ui.dpf(app, 155);
            if (fx != null && !fxHidden) { fx.detach(); fx.attach(); }
            riceVX = 0;
            riceJoyX = 0;
            riceMoving = false;
            riceFacing = 0;
            riceAnim = "开心小跑";
            riceBowlX = gameAnchorX + p.w() / 2f;
            riceBowlVX = 0;
            riceBowlEmpty = true;
            if (fx != null) fx.setBaifanBowl(true, riceBowlX, screenH - Ui.dpf(app, 28),
                    Ui.dpf(app, 84), true, 0);
            joystickControl = new JoystickControl(hostCtx, wm, winType, screenH, gameJoyY);
            joystickControl.show();
            showGameExit();
            ensureTicker();
            haptic(20);
            return;
        }
        if (fx != null) fx.setRice(false);
        gameObstacles.addAll(spawnObstacles());
        for (int i = 0; i < 7; i++) targets.add(spawnTarget());
        p.holdAt(gameAnchorX, gameAnchorY);
        p.pauseAnimation(true);
        if (fx != null) {
            fx.setObstacles(gameObstacles);
            fx.setTargets(targets);
            fx.setGame(true, 0, 0, gameTimeMs);
        }
        showGameExit();
        joystickControl = new JoystickControl(hostCtx, wm, winType, screenH, gameJoyY);
        joystickControl.show();
        ensureTicker();
        haptic(20);
    }

    private List<FxOverlay.Obstacle> spawnObstacles() {
        List<FxOverlay.Obstacle> out = new ArrayList<>();
        int n = 3 + (int) (Math.random() * 3);
        for (int i = 0; i < n; i++) {
            float w = Ui.dpf(app, 70 + (float) Math.random() * 90);
            float h = Ui.dpf(app, 18 + (float) Math.random() * 42);
            float x = Ui.dpf(app, 24) + (float) Math.random() * Math.max(1, screenW - w - Ui.dpf(app, 48));
            float y = Ui.statusBarH(app) + Ui.dpf(app, 110)
                    + (float) Math.random() * Math.max(1, screenH * 0.42f);
            out.add(new FxOverlay.Obstacle(x, y, w, h));
        }
        return out;
    }

    private void updateJoystick(PetWindow p, float rawX, float rawY) {
        gamePullX = rawX;
        gamePullY = rawY;
        if (joystickControl != null) joystickControl.setKnob(rawX, rawY, true);
    }

    public boolean onGameTouch(android.view.MotionEvent e, PetWindow p) {
        if ("rice".equals(gameMode)) return onRiceTouch(e);
        return onJoystickTouch(e);
    }

    private boolean onRiceJoystick(android.view.MotionEvent e) {
        if (SystemClock.uptimeMillis() < riceIntroUntil) return true;
        if (SystemClock.uptimeMillis() < riceEatingUntil) return true;
        switch (e.getActionMasked()) {
            case android.view.MotionEvent.ACTION_DOWN:
                if (!gameStarted) {
                    gameStarted = true;
                    gameTimeMs = 30000;
                    gameStartAt = SystemClock.uptimeMillis();
                }
                updateJoystick(gamePet, e.getRawX(), e.getRawY());
                float downDx = e.getRawX() - gameJoyX;
                riceJoyX = Math.max(-1f, Math.min(1f, downDx / Ui.dpf(app, 190)));
                return true;
            case android.view.MotionEvent.ACTION_MOVE:
                updateJoystick(gamePet, e.getRawX(), e.getRawY());
                float dx = e.getRawX() - gameJoyX;
                riceJoyX = Math.max(-1f, Math.min(1f, dx / Ui.dpf(app, 190)));
                return true;
            case android.view.MotionEvent.ACTION_UP:
            case android.view.MotionEvent.ACTION_CANCEL:
                riceJoyX = 0;
                if (joystickControl != null) joystickControl.resetKnob();
                return true;
            default:
                return true;
        }
    }

    public boolean onJoystickTouch(android.view.MotionEvent e) {
        PetWindow p = gamePet != null ? gamePet : primary();
        if (!gameRunning || p == null) return true;
        if ("rice".equals(gameMode)) return onRiceJoystick(e);
        if (p.isFlying() || (!gameAiming && gameShotAt > 0)) return true;
        switch (e.getActionMasked()) {
            case android.view.MotionEvent.ACTION_DOWN:
                if (!gameStarted) {
                    gameStarted = true;
                    gameTimeMs = 30000;
                    gameStartAt = SystemClock.uptimeMillis();
                }
                gameAiming = true;
                updateJoystick(p, e.getRawX(), e.getRawY());
                return true;
            case android.view.MotionEvent.ACTION_MOVE:
                if (!gameAiming) return true;
                updateJoystick(p, e.getRawX(), e.getRawY());
                return true;
            case android.view.MotionEvent.ACTION_UP:
            case android.view.MotionEvent.ACTION_CANCEL:
                if (!gameAiming) return true;
                gameAiming = false;
                if (joystickControl != null) joystickControl.resetKnob();
                float dx = gameJoyX - gamePullX;
                float dy = gameJoyY - gamePullY;
                float dist = (float) Math.hypot(dx, dy);
                if (dist < Ui.dpf(app, 22)) return true;
                float maxPull = Ui.dpf(app, 190);
                float power = Math.min(1f, dist / maxPull);
                float speed = Ui.dpf(app, 1500) * power;
                p.pauseAnimation(false);
                p.startFlight(dx / dist * speed, dy / dist * speed);
                gameShotAt = SystemClock.uptimeMillis();
                haptic(12);
                return true;
            default:
                return true;
        }
    }

    private FxOverlay.Target spawnTarget() {
        double roll = Math.random() * 100;
        int hue;
        int points;
        float radiusDp;
        if (roll < 4) { hue = 45; points = 30; radiusDp = 6; }
        else if (roll < 17) { hue = 0; points = 15; radiusDp = 10; }
        else if (roll < 50) { hue = 210; points = 8; radiusDp = 15; }
        else { hue = 120; points = 3; radiusDp = 20; }
        float rr = Ui.dpf(app, radiusDp);
        float x, y;
        for (int i = 0; i < 40; i++) {
            x = Ui.dpf(app, 30) + (float) Math.random() * (screenW - Ui.dpf(app, 60));
            y = Ui.statusBarH(app) + Ui.dpf(app, 90)
                    + (float) Math.random() * (screenH * 0.68f);
            boolean ok = true;
            for (FxOverlay.Target t : targets) {
                if (Math.hypot(t.x - x, t.y - y) < t.r + rr + Ui.dpf(app, 26)) { ok = false; break; }
            }
            if (ok) {
                for (FxOverlay.Obstacle o : gameObstacles) {
                    if (x + rr > o.x && x - rr < o.x + o.w && y + rr > o.y && y - rr < o.y + o.h) {
                        ok = false; break;
                    }
                }
            }
            if (ok) return new FxOverlay.Target(x, y, rr, hue, points);
        }
        return new FxOverlay.Target(screenW * 0.5f, screenH * 0.4f, rr, hue, points);
    }

    private FxOverlay.Target spawnRiceTarget() {
        boolean bowl = Math.random() < 0.38;
        float r = Ui.dpf(app, bowl ? 27 : 20);
        float x = r + Ui.dpf(app, 8) + (float) Math.random() * Math.max(1, screenW - 2 * r - Ui.dpf(app, 16));
        float y = Ui.statusBarH(app) + Ui.dpf(app, 90)
                + (float) Math.random() * Math.max(1, screenH * 0.30f);
        FxOverlay.Target t = new FxOverlay.Target(x, y, r, 45, 1);
        t.bowl = bowl;
        return t;
    }

    private void addRiceTouch() {
        if (riceTouchAdded) return;
        riceTouchView = new View(app);
        riceTouchView.setBackgroundColor(Color.TRANSPARENT);
        riceTouchView.setOnTouchListener((v, e) -> {
            onRiceTouch(e);
            return true;
        });
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                screenW,
                screenH,
                petWindowType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = 0;
        lp.y = 0;
        try { wm.addView(riceTouchView, lp); riceTouchAdded = true; }
        catch (Throwable t) { riceTouchAdded = false; riceTouchView = null; }
    }

    private int petWindowType() {
        return winType;
    }

    private void removeRiceTouch() {
        if (riceTouchAdded && riceTouchView != null) {
            try { wm.removeView(riceTouchView); } catch (Throwable ignored) {}
        }
        riceTouchAdded = false;
        riceTouchView = null;
    }

    public boolean onRiceTouchEvent(android.view.MotionEvent e) { return onRiceTouch(e); }

    private boolean onRiceTouch(android.view.MotionEvent e) {
        // 全屏触摸层只用于兜底；实际移动请使用底部摇杆
        if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
            if (!gameStarted) {
                gameStarted = true;
                gameTimeMs = 30000;
                gameStartAt = SystemClock.uptimeMillis();
            }
        }
        return true;
    }

    private String baifanFullLine() {
        String[] lines = {"嗝——还能吃！", "这点不够塞牙缝", "再来十份"};
        return lines[(int) (Math.random() * lines.length)];
    }

    private void collectRice(FxOverlay.Target t, int i, long now) {
        PetWindow p = gamePet != null ? gamePet : primary();
        if (p == null) return;
        int add = 1 + gameCombo / 4;
        gameScore += add;
        gameCombo++;
        gameComboAt = now;
        // 新追碗机制：饭团留在碗边，不再瞬移到桌宠身体中间
        t.x = riceBowlX;
        t.y = screenH - Ui.dpf(app, 52);
        targets.set(i, t);
        riceEatIndex = i;
        riceHeldIndex = -1;
        riceEatingUntil = now + 2400;
        riceBowlEmpty = false;
        riceVX = 0;
        riceJoyX = 0;
        if (joystickControl != null) joystickControl.resetKnob();
        p.playPose(t.bowl ? "吃饭·碗饭" : "吃饭团");
        SettingsStore hs = SettingsStore.get(app);
        if (hs.hungerEnabled && p.spec() != null) {
            Hunger.ensure(p.spec());
            int filled = Hunger.feed(p.spec(), 2);
            if (fx != null && filled > 0) fx.popText(t.x, t.y - Ui.dpf(app, 26), "饱腹 +" + filled, 0xFF9EF0B5, 16);
        }
        if (fx != null) {
            float mouthX = p.x() + p.w() / 2f;
            float mouthY = p.y() + p.h() * 0.58f;
            fx.flyFood(t.x, t.y, mouthX, mouthY, 900, t.bowl);
            if (t.bowl) fx.dropEmptyBowl(mouthX, mouthY, screenH - Ui.dpf(app, 28), 1f);
            fx.burst(t.x, t.y, 0xFFFFF1C8, 14);
            fx.popText(t.x, t.y - Ui.dpf(app, 14), "+" + add, 0xFFFFE7A8, 18);
            fx.setTargets(targets);
        }
        if (gameScore % 5 == 0) p.showBubble(baifanFullLine(), null, 2600);
        haptic(8);
    }

    private void tickAuto(float dt, long now) {
        PetWindow p = gamePet != null ? gamePet : primary();
        if (p == null) return;
        float groundY = screenH - Ui.dpf(app, 26);
        autoPetY = screenH - p.h() - Ui.dpf(app, 8);

        if (autoPhase == 0) {
            if (now - autoPhaseAt < 2100) return;
            autoPhase = 1;
            autoPhaseAt = now;
            autoStartX = p.x();
            autoStartY = p.y();
            float margin = p.w() * 0.5f + Ui.dpf(app, 20);
            autoTargetX = margin + (float) Math.random() * Math.max(10, screenW - margin * 2);
            p.setFacing(autoTargetX >= (p.x() + p.w() / 2f) ? 1 : -1);
            p.playLoopPose("开心小跑");
            return;
        }

        if (autoPhase == 1) {
            float t = Math.min(1f, (now - autoPhaseAt) / 5000f);
            float ease = t * t * (3 - 2 * t);
            float nx = autoStartX + (autoTargetX - autoStartX) * ease;
            float ny = autoStartY + (autoPetY - autoStartY) * ease;
            p.setPosition(nx, ny);
            if (t >= 1f) {
                autoPhase = 2;
                autoPhaseAt = now;
                p.playPose("期待开饭");
            }
            return;
        }

        if (autoPhase == 2) {
            if (now - autoPhaseAt < 2400) return;
            autoPhase = 3;
            autoPhaseAt = now;
            autoSpawnAt = now;
            autoPatrolX = p.x() + p.w() / 2f;
            autoSide = false;
            return;
        }

        // 原版追饭：最多两份，约 4.2 秒掉一份，落地后自己找最近的一份
        if (now >= autoSpawnAt && targets.size() < 2) {
            FxOverlay.Target t = spawnRiceTarget();
            t.y = -Ui.dpf(app, 70);
            t.grounded = false;
            t.vy = Ui.dpf(app, 170 + (float) Math.random() * 60);
            targets.add(t);
            autoSpawnAt = now + 4200;
            if (fx != null) fx.setTargets(targets);
        }

        for (FxOverlay.Target t : targets) {
            t.x = Math.max(t.r + Ui.dpf(app, 8),
                    Math.min(screenW - t.r - Ui.dpf(app, 8), t.x));
            if (t.grounded) continue;
            t.y += t.vy * dt;
            if (t.y >= groundY) {
                t.y = groundY;
                t.vy = 0;
                t.grounded = true;
            }
        }

        if (now < riceEatingUntil) {
            if (fx != null) {
                fx.setTargets(targets);
                fx.setAutoScore(true, p.x() + p.w() / 2f, p.y() + Ui.dpf(app, 24), gameScore);
            }
            return;
        }

        int nearest = -1;
        float best = Float.MAX_VALUE;
        float petCx = p.x() + p.w() / 2f;
        for (int i = 0; i < targets.size(); i++) {
            FxOverlay.Target t = targets.get(i);
            if (!t.grounded) continue;
            float d = Math.abs(t.x - petCx);
            if (d < best) { best = d; nearest = i; }
        }

        if (nearest >= 0 && best <= Ui.dpf(app, 40)) {
            FxOverlay.Target t = targets.get(nearest);
            targets.remove(nearest);
            gameScore++;
            autoSide = false;
            autoAnimAt = 0;
            riceEatingUntil = now + 8000;
            p.playPoseWait(t.bowl ? "吃饭·碗饭" : "吃饭团", 8000,
                    () -> {
                        if (gameRunning && "auto".equals(gameMode)) {
                            riceEatingUntil = SystemClock.uptimeMillis();
                            autoSide = false;
                            autoAnimAt = 0;
                        }
                    });
            float mouthX = petCx;
            float mouthY = p.y() + p.h() * 0.58f;
            if (fx != null) {
                fx.flyFood(t.x, t.y, mouthX, mouthY, 900, t.bowl);
                if (t.bowl) fx.dropEmptyBowl(mouthX, mouthY, groundY, 1f);
                fx.burst(t.x, t.y - Ui.dpf(app, 10), 0xFFFFF1C8, 14);
                fx.setTargets(targets);
                fx.setAutoScore(true, petCx, p.y() + Ui.dpf(app, 24), gameScore);
            }
            if (gameScore % 5 == 0) p.showBubble(baifanFullLine(), null, 2600);
            haptic(8);
            return;
        }

        autoPatrolX = Math.max(Ui.dpf(app, 80),
                Math.min(screenW - Ui.dpf(app, 80), autoPatrolX));
        float goal = nearest >= 0 ? targets.get(nearest).x : autoPatrolX;
        if (nearest < 0) {
            if (Math.abs(goal - petCx) < Ui.dpf(app, 36)) {
                autoPatrolX = Ui.dpf(app, 80) + (float) Math.random() * Math.max(10, screenW - Ui.dpf(app, 160));
                goal = autoPatrolX;
            }
        }
        float speed = Ui.dpf(app, nearest >= 0 ? 290 : 290 * 0.72f);
        float step = Math.max(-speed * (float) dt, Math.min(speed * (float) dt, goal - petCx));
        p.setPosition(p.x() + step, autoPetY);
        int face = step < 0 ? -1 : 1;
        p.setFacing(face);
        if (!autoSide) {
            autoSide = true;
            autoAnimAt = now;
            p.playLoopPose("侧身急躁跑");
        } else if (now - autoAnimAt > 1200) {
            // 兜底：视频循环被打断时重新点播，避免只平移不跑
            autoAnimAt = now;
            p.playLoopPose("侧身急躁跑");
        }
        if (fx != null) {
            fx.setTargets(targets);
            fx.setAutoScore(true, p.x() + p.w() / 2f, p.y() + Ui.dpf(app, 24), gameScore);
        }
    }

    private void tickGame(float dt, long now) {
        if ("auto".equals(gameMode)) { tickAuto(dt, now); return; }
        PetWindow p = gamePet != null ? gamePet : primary();
        if (!gameStarted) {
            if (fx != null) fx.setGame(true, gameScore, gameCombo, gameTimeMs);
            return;
        }
        gameTimeMs -= (int) (dt * 1000);
        if (gameTimeMs <= 0) {
            endGame();
            return;
        }
        if ("rice".equals(gameMode)) {
            PetWindow rp = gamePet != null ? gamePet : primary();
            if (rp != null && now < riceIntroUntil) {
                if (fx != null) fx.setGame(true, gameScore, gameCombo, gameTimeMs);
                return;
            }
            if (rp != null && riceIntroUntil > 0) {
                riceIntroUntil = 0;
                rp.playPose("期待开饭");
            }
            if (rp != null && now < riceEatingUntil) {
                riceVX = 0;
                if (fx != null) fx.setGame(true, gameScore, gameCombo, gameTimeMs);
                return;
            }
            if (rp != null && riceEatIndex >= 0) {
                targets.set(riceEatIndex, spawnRiceTarget());
                riceEatIndex = -1;
                riceBowlEmpty = true;
                rp.playPose("期待开饭");
                if (fx != null) fx.setTargets(targets);
            }
            if (rp != null) {
                // 摇杆控制碗；桌宠追着碗跑
                float bowlSpeed = riceJoyX * Ui.dpf(app, 330);
                riceBowlVX += (bowlSpeed - riceBowlVX) * Math.min(1f, (float) dt * 3.2f);
                if (Math.abs(riceBowlVX) < 2 && riceJoyX == 0) riceBowlVX = 0;
                float halfBowl = Ui.dpf(app, 42);
                riceBowlX = Math.max(halfBowl, Math.min(screenW - halfBowl,
                        riceBowlX + riceBowlVX * (float) dt));
                Physics.Bounds rb = Physics.bounds(screenW, screenH, rp.w());
                float wantPetX = riceBowlX - rp.w() / 2f;
                wantPetX = Math.max((float) rb.minX, Math.min((float) rb.maxX, wantPetX));
                // 空碗：开心小跑，慢一点；碗里有饭：侧身急躁跑，追快一点
                boolean emptyBowl = riceBowlEmpty;
                float follow = (wantPetX - rp.x()) * (emptyBowl ? 4.8f : 7f);
                float maxFollow = Ui.dpf(app, emptyBowl ? 140 : 230);
                follow = Math.max(-maxFollow, Math.min(maxFollow, follow));
                riceVX += (follow - riceVX) * Math.min(1f, (float) dt * 5f);
                rp.setPosition(rp.x() + riceVX * (float) dt, gameAnchorY);
                boolean moving = Math.abs(riceVX) > 8 || Math.abs(riceBowlVX) > 8;
                int face = (Math.abs(riceBowlVX) > 4 ? riceBowlVX : riceVX) < 0 ? -1 : 1;
                String anim = emptyBowl ? "开心小跑" : "侧身急躁跑";
                if (moving) {
                    if (!riceMoving || face != riceFacing || !anim.equals(riceAnim)) {
                        riceMoving = true;
                        riceFacing = face;
                        riceAnim = anim;
                        rp.setFacing(face);
                        rp.playLoopPose(anim);
                    }
                } else if (riceMoving) {
                    riceMoving = false;
                    riceAnim = "";
                    rp.playPose("期待开饭");
                }
                float groundY = screenH - Ui.dpf(app, 28);
                for (int i = 0; i < targets.size(); i++) {
                    if (riceEatingUntil > now) break;
                    FxOverlay.Target t = targets.get(i);
                    t.y += Ui.dpf(app, 72) * dt;
                    if (riceEatIndex >= 0 || riceHeldIndex >= 0) continue;
                    if (t.y > screenH - Ui.dpf(app, 20)) {
                        targets.set(i, spawnRiceTarget());
                        continue;
                    }
                    if (t.y > groundY - Ui.dpf(app, 54)
                            && Math.abs(t.x - riceBowlX) <= halfBowl + t.r * 0.7f) {
                        // 碗先接住；桌宠必须追到碗边才开吃
                        riceHeldIndex = i;
                        riceBowlEmpty = false;
                        t.x = riceBowlX;
                        t.y = screenH - Ui.dpf(app, 52);
                    }
                }
                if (riceHeldIndex >= 0 && riceHeldIndex < targets.size()) {
                    FxOverlay.Target held = targets.get(riceHeldIndex);
                    held.x = riceBowlX;
                    held.y = screenH - Ui.dpf(app, 52);
                    float petCx = rp.x() + rp.w() / 2f;
                    if (Math.abs(petCx - riceBowlX) <= Ui.dpf(app, 38)) {
                        int idx = riceHeldIndex;
                        riceHeldIndex = -1;
                        collectRice(held, idx, now);
                    }
                }
                if (fx != null) {
                    fx.setTargets(targets);
                    fx.setBaifanBowl(true, riceBowlX, groundY, Ui.dpf(app, 84), riceBowlEmpty, gameScore);
                }
            }
            if (now - gameComboAt > 2500 && gameCombo > 0) gameCombo = 0;
            if (fx != null) fx.setGame(true, gameScore, gameCombo, gameTimeMs);
            return;
        }
        if (p != null && !gameAiming) {
            if (gameShotAt == 0) {
                p.holdAt(gameAnchorX, gameAnchorY);
                p.pauseAnimation(true);
                gameAiming = true;
            }
            if (gameShotAt > 0 && now - gameShotAt > 4000) {
                // 兜底：飞行卡住/一直不落地时也强制回位，避免无法继续操作
                p.setFlight(0, 0);
                resetAnchorFrom(p);
                p.pauseAnimation(true);
                gameShotAt = 0;
                gameAiming = true;
                if (fx != null) fx.setAim(false, 0, 0, 0, 0);
            } else if (gameShotAt > 0 && !p.isFlying() && now - gameShotAt > 700) {
                resetAnchorFrom(p);
                p.pauseAnimation(true);
                gameShotAt = 0;
                gameAiming = true;
                if (fx != null) fx.setAim(false, 0, 0, 0, 0);
            }
            if (p.isFlying()) collideObstacles(p);
        }
        if (p != null) {
            Physics.Box box = p.body();
            for (int i = 0; i < targets.size(); i++) {
                FxOverlay.Target t = targets.get(i);
                float nx = Math.max(box.left, Math.min(t.x, box.right));
                float ny = Math.max(box.top, Math.min(t.y, box.bottom));
                if (Math.hypot(t.x - nx, t.y - ny) <= t.r) {
                    int mult = Math.max(1, 1 + gameCombo / 3);
                    boolean hungerOn = SettingsStore.get(app).hungerEnabled;
                    boolean weak = hungerOn && Hunger.weak(p.spec());
                    int add = weak ? 0 : t.points * mult;
                    if (weak && t.points == 3) {
                        Hunger.feed(p.spec(), 3);
                        if (fx != null) fx.popText(t.x, t.y - Ui.dpf(app, 16), "饱腹 +3", 0xFF9EF0B5, 17);
                    } else if (weak) {
                        if (fx != null) fx.popText(t.x, t.y - Ui.dpf(app, 16), "虚弱…", 0xFFB9C6DA, 17);
                    }
                    gameScore += add;
                    gameCombo++;
                    gameComboAt = now;
                    if (fx != null) {
                        fx.burst(t.x, t.y, 0xFFFFD37A, 22);
                        fx.popText(t.x, t.y - Ui.dpf(app, 16),
                                "+" + add + (mult > 1 ? " x" + mult : ""), 0xFFFFE7A8, 19);
                    }
                    targets.set(i, spawnTarget());
                    if (fx != null) fx.setTargets(targets);
                    p.squash(0.82f);
                    haptic(10);
                }
            }
        }
        if (now - gameComboAt > 4000 && gameCombo > 0) gameCombo = 0;
        if (fx != null) fx.setGame(true, gameScore, gameCombo, gameTimeMs);
    }

    private void resetAnchorFrom(PetWindow p) {
        float ax = Math.max(Ui.dp(app, 8), Math.min(screenW - p.w() - Ui.dp(app, 8), p.x()));
        float ay = Math.min(p.y(), screenH - p.h() - Ui.dpf(app, 120));
        ay = Math.max(Ui.statusBarH(app) + Ui.dp(app, 8), ay);
        gameAnchorX = ax;
        gameAnchorY = ay;
        p.holdAt(ax, ay);
    }

    private void collideObstacles(PetWindow p) {
        Physics.Box b = p.body();
        for (FxOverlay.Obstacle o : gameObstacles) {
            if (b.right <= o.x || b.left >= o.x + o.w || b.bottom <= o.y || b.top >= o.y + o.h) continue;
            float left = b.right - o.x;
            float right = o.x + o.w - b.left;
            float top = b.bottom - o.y;
            float bottom = o.y + o.h - b.top;
            float min = Math.min(Math.min(left, right), Math.min(top, bottom));
            float nx = p.x(), ny = p.y(), nvx = p.vx(), nvy = p.vy();
            if (min == left) { nx = o.x - (b.right - p.x()); nvx = -Math.abs(nvx) * 0.78f; }
            else if (min == right) { nx = o.x + o.w - (b.left - p.x()); nvx = Math.abs(nvx) * 0.78f; }
            else if (min == top) { ny = o.y - (b.bottom - p.y()); nvy = -Math.abs(nvy) * 0.78f; }
            else { ny = o.y + o.h - (b.top - p.y()); nvy = Math.abs(nvy) * 0.78f; }
            p.setPosition(nx, ny);
            p.setFlight(nvx, nvy);
            p.squash(0.84f);
            if (fx != null) fx.burst(o.x + o.w / 2f, o.y + o.h / 2f, 0xFF7EA6FF, 10);
            haptic(6);
            break;
        }
    }

    private void stopGame(boolean showResult) {
        if (!gameRunning) { hideGameExit(); return; }
        gameRunning = false;
        if (gamePet != null) {
            gamePet.setBaifanLock(false);
            gamePet.setFullscreenTouch(false);
            gamePet.setTouchActive(true);
        }
        gamePet = null;
        gameAiming = false;
        gameStarted = false;
        targets.clear();
        gameObstacles.clear();
        if (joystickControl != null) { joystickControl.dismiss(); joystickControl = null; }
        if (fx != null) {
            fx.setRice(false);
            fx.setBaifanBowl(false, 0, 0, 0, true, 0);
            fx.setAutoScore(false, 0, 0, 0);
            fx.setGame(false, 0, 0, 0);
            fx.setTargets(targets);
            fx.setObstacles(null);
            fx.setAim(false, 0, 0, 0, 0);
            fx.setJoystick(false, 0, 0);
        }
        hideGameExit();
        if (showResult) endGame();
    }

    public void cancelRiceGame() {
        if (gameRunning && "rice".equals(gameMode)) stopGame(false);
    }

    public void endGame() {
        if (!gameRunning) return;
        gameRunning = false;
        targets.clear();
        if (fx != null) {
            fx.setRice(false);
            fx.setBaifanBowl(false, 0, 0, 0, true, 0);
            fx.setAutoScore(false, 0, 0, 0);
            fx.setGame(false, 0, 0, 0);
            fx.setTargets(targets);
            fx.setObstacles(null);
            fx.setAim(false, 0, 0, 0, 0);
            fx.setJoystick(false, 0, 0);
        }
        gameObstacles.clear();
        gameAiming = false;
        gameStarted = false;
        if (gamePet != null) {
            gamePet.setBaifanLock(false);
            gamePet.setFullscreenTouch(false);
            gamePet.setTouchActive(true);
        }
        if (joystickControl != null) { joystickControl.dismiss(); joystickControl = null; }
        removeRiceTouch();
        hideGameExit();
        SettingsStore s = SettingsStore.get(app);
        gameBest = Math.max(gameBest, gameScore);
        boolean riceEnd = "rice".equals(gameMode);
        PetWindow gp = gamePet != null ? gamePet : primary();
        int earned = 0;
        if (gp != null && gp.spec() != null) {
            if (riceEnd) gp.spec().riceBest = gameBest;
            else gp.spec().gameBest = gameBest;
            GameEconomy.ensure(gp.spec());
            earned = GameEconomy.finish(gp.spec(), gameScore, s.hungerEnabled);
        }
        if (riceEnd) s.riceBest = gameBest; else s.gameBest = gameBest;
        s.save();
        int balance = gp != null && gp.spec() != null ? GameEconomy.points(gp.spec()) : 0;
        if (!uiVisible) Notify.show(app, 1201, "小游戏结束", "本局 " + gameScore + " 分，获得 " + earned + " 积分");
        final PetWindow retryPet = gp;
        gamePet = null;
        gameResultPanel = new GameResultPanel(hostCtx, wm, winType, gameScore, gameBest, earned, balance,
                new GameResultPanel.Listener() {
                    @Override public void onRetry() {
                        gameResultPanel = null;
                        startGame(retryPet, riceEnd ? "rice" : "sling");
                    }
                    @Override public void onClosed() {
                        gameResultPanel = null;
                    }
                });
        gameResultPanel.show();
    }

    private void showGameExit() {
        if (gameExit != null) return;
        gameExit = new TextView(app);
        gameExit.setText("提前结束");
        gameExit.setTextSize(12.5f);
        gameExit.setTextColor(0xFFEAF2FF);
        gameExit.setGravity(Gravity.CENTER);
        gameExit.setPadding(Ui.dp(app, 16), Ui.dp(app, 9), Ui.dp(app, 16), Ui.dp(app, 9));
        gameExit.setBackground(Ui.round(0xE6241720, 18, 0x55FF9CCB, 1));
        gameExit.setOnClickListener(v -> {
            if ("auto".equals(gameMode)) stopGame(false); else endGame();
        });
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                winType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.END;
        lp.x = Ui.dp(app, 12);
        lp.y = Ui.statusBarH(app) + Ui.dp(app, 12);
        try { wm.addView(gameExit, lp); } catch (Throwable t) { gameExit = null; }
    }

    private void hideGameExit() {
        if (gameExit == null) return;
        try { wm.removeView(gameExit); } catch (Throwable ignored) {}
        gameExit = null;
    }

    /* ---------------- 前台应用感知（无障碍只读包名） ---------------- */

    public void onForegroundApp(String pkg, String label) {
        SettingsStore fs = SettingsStore.get(app);
        if (!fs.foregroundSense) return;
        if (pkg == null || pkg.isEmpty() || pkg.equals(app.getPackageName())) return;
        if (fs.foregroundBlocked(pkg)) return;
        if (pkg.equals(lastForegroundPkg) && SystemClock.uptimeMillis() - lastForegroundAt < 45000) return;
        lastForegroundPkg = pkg;
        lastForegroundAt = SystemClock.uptimeMillis();
        PetWindow p = primary();
        if (p == null || p.isDragging() || p.isFlying()) return;
        SettingsStore fs2 = SettingsStore.get(app);
        // 先读缓存：同一个应用生成过一次后，切换不再消耗 token。
        java.util.List<String> cached = AppLineCache.get(app, p.id(), pkg);
        if (!cached.isEmpty()) {
            String line = cached.size() == 1 || !fs2.foregroundVaried
                    ? cached.get(0) : cached.get((int) (Math.random() * cached.size()));
            p.showBubble(line, null, 4500);
            p.playRandomEvent("whisper");
            SettingsStore.get(app).lastSaid = line;
            return;
        }
        long appNow = SystemClock.uptimeMillis();
        if (fs2.foregroundAi && fs2.apiKey != null && !fs2.apiKey.trim().isEmpty()
                && !isKnownApp(pkg) && appNow - lastAppAiAt > 120000) {
            lastAppAiAt = appNow;
            p.showBubble("让我看看你在用什么…", null, 2500);
            final String wantPkg = pkg;
            final String wantLabel = label;
            final PetWindow fp = p;
            ChatEngine.appLine(app, fp.id(), pkg, label, r -> {
                if (!wantPkg.equals(lastForegroundPkg)) return;
                java.util.List<String> lines = r.ok && r.lines != null ? r.lines : new java.util.ArrayList<>();
                if (!lines.isEmpty()) AppLineCache.put(app, fp.id(), wantPkg, lines);
                String line = lines.isEmpty()
                        ? randomLineForApp(wantPkg, wantLabel)
                        : (lines.size() == 1 || !SettingsStore.get(app).foregroundVaried
                            ? lines.get(0) : lines.get((int) (Math.random() * lines.size())));
                fp.showBubble(line, null, 4500);
                fp.playRandomEvent("whisper");
                SettingsStore.get(app).lastSaid = line;
            });
            return;
        }
        String line = fs2.foregroundVaried
                ? randomLineForApp(pkg, label) : lineForApp(pkg, label);
        p.showBubble(line, null, 4500);
        p.playRandomEvent("whisper");
        SettingsStore.get(app).lastSaid = line;
    }

    /** 已有本地分类的应用不请求模型。 */
    private boolean isKnownApp(String pkg) {
        String p = pkg == null ? "" : pkg.toLowerCase();
        return p.contains("tencent.mm") || p.contains("mobileqq")
                || p.contains("bilibili") || p.contains("douyin") || p.contains("aweme")
                || p.contains("chrome") || p.contains("browser") || p.contains("quark") || p.contains("ucmobile")
                || p.contains("game") || p.contains("sgame") || p.contains("camera")
                || p.contains("music") || p.contains("cloudmusic")
                || p.contains("taobao") || p.contains("jd") || p.contains("pdd");
    }

    private String randomLineForApp(String pkg, String label) {
        String p = pkg == null ? "" : pkg.toLowerCase();
        String name = label == null || label.trim().isEmpty() ? "这个应用" : label.trim();
        java.util.List<String> lines = new java.util.ArrayList<>();
        if (p.contains("tencent.mm")) {
            lines.add("又在微信聊天呀～");
            lines.add("微信有人找你吗？");
            lines.add("先聊，我在这里等你～");
            lines.add("微信里的消息好多呢");
        } else if (p.contains("mobileqq")) {
            lines.add("QQ 响个不停呢～");
            lines.add("QQ 里在聊什么呀？");
            lines.add("我先安静陪你～");
        } else if (p.contains("bilibili")) {
            lines.add("看视频不叫我？我也要看！");
            lines.add("B 站又更新了什么？");
            lines.add("这个视频好看吗～");
        } else if (p.contains("douyin") || p.contains("aweme")) {
            lines.add("刷抖音别刷太久哦～");
            lines.add("这个视频好有趣吗？");
            lines.add("再看一个就陪我玩～");
        } else if (p.contains("chrome") || p.contains("browser") || p.contains("quark") || p.contains("ucmobile")) {
            lines.add("在查什么好东西呢？");
            lines.add("浏览器里找到答案了吗？");
            lines.add("别迷路哦～");
        } else if (p.contains("game") || p.contains("sgame")) {
            lines.add("打游戏也不带我…");
            lines.add("这局赢了吗？");
            lines.add("游戏里也要加油～");
        } else if (p.contains("camera")) {
            lines.add("拍照记得带上我！");
            lines.add("拍得好看吗？");
        } else if (p.contains("music") || p.contains("cloudmusic")) {
            lines.add("这首好听，摇摆～");
            lines.add("在听什么歌呀？");
            lines.add("音乐声小一点嘛～");
        } else if (p.contains("taobao") || p.contains("jd") || p.contains("pdd")) {
            lines.add("又在剁手吗？（小声）");
            lines.add("购物车里有什么呀？");
            lines.add("买完记得回来～");
        } else if (p.contains("meituan") || p.contains("eleme")) {
            lines.add("在点好吃的吗？");
            lines.add("我也想吃～");
        } else if (p.contains("map") || p.contains("baidu")) {
            lines.add("在找路吗？别走丢～");
            lines.add("要出门吗？");
        } else if (p.contains("wps") || p.contains("office") || p.contains("notion")) {
            lines.add("在工作吗？辛苦啦～");
            lines.add("文档写完了吗？");
        } else if (p.contains("mail") || p.contains("gmail")) {
            lines.add("有邮件要处理吗？");
            lines.add("先忙，我等你～");
        } else if (p.contains("deepseek") || p.contains("openai") || p.contains("chatgpt")) {
            lines.add("又去找别的 AI 聊天了？");
            lines.add("我也可以陪你聊呀～");
        } else {
            lines.add("换到「" + name + "」啦～");
            lines.add("「" + name + "」里有什么好玩的？");
            lines.add("在「" + name + "」忙什么呢～");
            lines.add("我陪你逛「" + name + "」～");
            lines.add("咦，你打开「" + name + "」了～");
        }
        String pick = lines.get(new java.util.Random().nextInt(lines.size()));
        if (lines.size() > 1 && pick.equals(lastForegroundLine)) {
            pick = lines.get((lines.indexOf(pick) + 1) % lines.size());
        }
        lastForegroundLine = pick;
        return pick;
    }

    private String lineForApp(String pkg, String label) {
        String l = label == null ? "" : label;
        if (pkg.contains("tencent.mm")) return "又在微信聊天呀～";
        if (pkg.contains("mobileqq")) return "QQ 响个不停呢，我先安静陪你～";
        if (pkg.contains("bilibili")) return "看视频不叫我？我也要看！";
        if (pkg.contains("douyin") || pkg.contains("aweme")) return "刷抖音别刷太久哦～";
        if (pkg.contains("chrome") || pkg.contains("browser")) return "在查什么好东西呢？";
        if (pkg.contains("game") || pkg.contains("sgame")) return "打游戏也不带我…";
        if (pkg.contains("camera")) return "拍照记得带上我！";
        if (pkg.contains("music")) return "这首好听，摇摆～";
        if (pkg.contains("taobao") || pkg.contains("jd")) return "又在剁手吗？（小声）";
        if (l.length() > 0) return "换到「" + l + "」啦～";
        return "换了个新界面，我跟着你～";
    }

    public static String appLabel(Context c, String pkg) {
        try {
            PackageManager pm = c.getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            return pm.getApplicationLabel(ai).toString();
        } catch (Throwable t) {
            return "";
        }
    }

    /* ---------------- 定时器 ---------------- */

    private void pauseAllTimers() {
        timersPaused = true;
        if (whisperTask != null) main.removeCallbacks(whisperTask);
        if (balanceTask != null) main.removeCallbacks(balanceTask);
        if (screenCommentTask != null) main.removeCallbacks(screenCommentTask);
        if (stashWhisperTask != null) main.removeCallbacks(stashWhisperTask);
        whisperTask = null;
        balanceTask = null;
        screenCommentTask = null;
        stashWhisperTask = null;
    }

    private void startTimers() {
        if (screenOff || timersPaused) return;
        if (whisperTask != null) main.removeCallbacks(whisperTask);
        if (balanceTask != null) main.removeCallbacks(balanceTask);
        SettingsStore s = SettingsStore.get(app);
        whisperTask = () -> {
            if (!started) return;
            whisper(false);
            scheduleWhisperAgain();
        };
        if (s.whisperEnabled && s.whisperSec > 0) {
            main.postDelayed(whisperTask, Math.max(60, s.whisperSec) * 1000L);
        }
        balanceTask = () -> {
            if (!started) return;
            if (SettingsStore.get(app).balanceAuto) balance(false);
            scheduleBalanceAgain();
        };
        if (!s.dshSync && s.balanceAuto && s.balanceSec > 0) {
            main.postDelayed(balanceTask, Math.max(120, s.balanceSec) * 1000L);
        }
        scheduleScreenComment();
    }

    private void scheduleWhisperAgain() {
        if (!started || screenOff || timersPaused) return;
        SettingsStore s = SettingsStore.get(app);
        if (!s.whisperEnabled || s.whisperSec <= 0) return;
        whisperTask = () -> {
            if (!started) return;
            whisper(false);
            scheduleWhisperAgain();
        };
        main.postDelayed(whisperTask, Math.max(60, s.whisperSec) * 1000L);
    }

    private void scheduleBalanceAgain() {
        if (!started || timersPaused) return;
        SettingsStore s = SettingsStore.get(app);
        if (s.dshSync || !s.balanceAuto || s.balanceSec <= 0) return;
        balanceTask = () -> {
            if (!started) return;
            if (SettingsStore.get(app).balanceAuto) balance(false);
            scheduleBalanceAgain();
        };
        main.postDelayed(balanceTask, Math.max(120, s.balanceSec) * 1000L);
    }

    public void refreshScreenCommentSchedule() { scheduleScreenComment(); }

    private void scheduleScreenComment() {
        if (screenCommentTask != null) main.removeCallbacks(screenCommentTask);
        screenCommentTask = null;
        SettingsStore s = SettingsStore.get(app);
        if (timersPaused || !s.screenCommentEnabled || s.screenCommentIntervalMin <= 0) return;
        screenCommentTask = () -> {
            if (!screenOff) screenComment(false);
            scheduleScreenComment();
        };
        main.postDelayed(screenCommentTask, Math.max(1, s.screenCommentIntervalMin) * 60_000L);
    }

    private void showScreenCommentPrompt(PetWindow target) {
        if (screenCommentPrompt != null && screenCommentPrompt.isShowing()) {
            screenCommentPrompt.dismiss();
            screenCommentPrompt = null;
            return;
        }
        screenCommentPrompt = new ScreenCommentPrompt(hostCtx, wm, winType, new ScreenCommentPrompt.Listener() {
            @Override public void onSend(String text) {
                screenComment(target, true, text);
            }
            @Override public void onClosed() { screenCommentPrompt = null; }
        });
        screenCommentPrompt.show();
    }

    public void screenComment(boolean manual) { screenComment(primary(), manual, null); }

    public void screenComment(boolean manual, String userText) {
        screenComment(primary(), manual, userText);
    }

    public void screenComment(PetWindow target, boolean manual) {
        screenComment(target, manual, null);
    }

    public void screenComment(PetWindow target, boolean manual, String userText) {
        if (screenOff) return;
        if (target == null) target = primary();
        if (target == null) return;
        final PetWindow targetPet = target;
        SettingsStore s = SettingsStore.get(app);
        String source = s.screenCommentSource == null ? "auto" : s.screenCommentSource;
        if (manual) Ui.toast(app, "正在截屏…");
        if (!"local".equals(source) && (!"auto".equals(source) || s.dshChatEnabled)) {
            new Thread(() -> {
                DshChat.Screen sc = DshChat.screen(s);
                if (sc.ok) {
                    Bitmap bmp = BitmapFactory.decodeByteArray(sc.data, 0, sc.data.length);
                    main.post(() -> processScreenBitmap(bmp, sc.platform, userText, targetPet));
                    return;
                }
                if ("auto".equals(source)) {
                    main.post(() -> captureLocalScreen(manual, userText, targetPet));
                } else {
                    main.post(() -> Ui.toast(app, "DSH 主机截屏失败：" + sc.error));
                }
            }).start();
            return;
        }
        captureLocalScreen(manual, userText, targetPet);
    }

    private void captureLocalScreen(boolean manual, String userText, PetWindow target) {
        PetAccessibilityService svc = PetAccessibilityService.instance();
        if (svc == null) {
            Ui.toast(app, "读屏吐槽需要开启无障碍服务，或把读屏来源改为 DSH 主机");
            return;
        }
        svc.captureScreen(bmp -> {
            if (bmp == null) {
                Ui.toast(app, "截屏失败：当前页面可能禁止截图");
                return;
            }
            processScreenBitmap(bmp, "android", userText, target);
        });
    }

    private void processScreenBitmap(Bitmap bmp, String sourceLabel, String userText, PetWindow target) {
        if (bmp == null) {
            Ui.toast(app, "截屏失败：没有拿到图片");
            return;
        }
        try {
            SettingsStore s = SettingsStore.get(app);
            File dir = new File(app.getCacheDir(), "screen-comments");
            if (!dir.exists()) dir.mkdirs();
            File file = new File(dir, "screen-" + System.currentTimeMillis() + ".png");
            try (FileOutputStream out = new FileOutputStream(file)) {
                bmp.compress(Bitmap.CompressFormat.PNG, 90, out);
            }
            bmp.recycle();
            String petId = target != null ? target.id()
                    : (s.primary() == null ? s.selectedPet : s.primary().id);
            MemoryStore.append(app, petId, "user", "[屏幕截图]", "", file.getAbsolutePath());
            String base = s.screenCommentPrompt == null ? "" : s.screenCommentPrompt.trim();
            if (base.isEmpty()) base = SettingsStore.DEFAULT_SCREEN_COMMENT_PROMPT;
            String prompt = base;
            if (userText != null && !userText.trim().isEmpty()) {
                prompt += "\n主人的附加要求：" + userText.trim();
            }
            final PetWindow targetWindow = target != null ? target : primary();
            ChatEngine.generate(app, petId, prompt, file, "screen.png", "image/png", r -> {
                if (r.ok) {
                    s.lastScreenCommentAt = System.currentTimeMillis();
                    s.save();
                    onChatReply(petId, r.text, null, r.sing);
                } else {
                    if (targetWindow != null) targetWindow.showBubble("看图失败：" + r.error, null, 5000);
                }
            });
        } catch (Throwable t) {
            Ui.toast(app, "读屏吐槽失败：" + t.getMessage());
        }
    }

    public void onDshAutoConnected(String base) {
        SettingsStore s = SettingsStore.get(app);
        if (s.dshChatEnabled) {
            PetWindow p = primary();
            if (p != null) p.showBubble("已自动连接 DSH\n" + base, null, 3000);
        }
        if (dsh != null) { dsh.stop(); dsh = null; }
        startDsh();
    }

    private void startDsh() {
        SettingsStore s = SettingsStore.get(app);
        if (!s.dshSync) return;
        String url = s.dshUrl == null ? "" : s.dshUrl.trim();
        if (url.isEmpty()) url = "http://127.0.0.1:3921/pet-state";
        final String fUrl = url;
        dsh = new DshSync(app, new DshSync.Listener() {
            @Override public void onState(String pose, String text, String tool, int running, JSONObject balance, String task) {
                DshConnection.set(true);
                handleDshState(pose, text, tool, running, task);
            }
            @Override public void onOffline() {
                DshConnection.set(false);
                lastDshPose = "";
                lastDshText = "";
                lastDshTool = "";
                lastDshIdx = -1;
                dshBubbleActive = false;
                lastDshTask = "";
                PetWindow p = primary();
                if (p != null) {
                    p.hideStatusBadge();
                    p.showBubble("和本地 DSH 断了连接…\n检查状态源：" + fUrl, null, 3500);
                }
            }
            @Override public void onBalance(JSONObject b) {
                PetWindow p = primary();
                if (p == null) return;
                String total = b.optString("total", "?");
                String cur = b.optString("currency", "CNY");
                String sym = "USD".equalsIgnoreCase(cur) ? "$" : "¥";
                p.showBubble("DSH 余额 " + sym + total, null, 6000);
            }
        });
        dsh.start();
    }

    /** 把本地 DSH 的思考 / 工具执行 / 完成 / 出错推到桌宠：动画 + 气泡 + 常驻小状态条。 */
    private void handleDshState(String pose, String text, String tool, int running, String task) {
        String pz = normalizeDshState(pose);
        if (!pz.equals(lastDshPose) && !isTerminalPose(pz) && !"idle".equals(pz)) {
            dshHoldSuppressedPose = "";
        }
        String tx = text == null ? "" : text;
        String tl = tool == null ? "" : tool;
        String tk = task == null ? "" : task;
        boolean poseChanged = !pz.equals(lastDshPose);
        boolean toolChanged = !tl.equals(lastDshTool);
        boolean textChanged = !tx.equals(lastDshText);
        boolean taskChanged = !tk.equals(lastDshTask);
        lastDshPose = pz;
        lastDshText = tx;
        lastDshTool = tl;
        lastDshTask = tk;

        if (tx.contains("mcp__") || tx.matches("[a-zA-Z0-9_\\-]{2,48}")) {
            tx = friendlyTool(tx);
        }
        if (tx.length() > 72) tx = tx.substring(0, 72) + "…";
        if (stashed) {
            setDshLock(false);
            long n = SystemClock.uptimeMillis();
            if (stashWhisper != null && !tx.isEmpty() && n - lastStashDshAt > 8000) {
                lastStashDshAt = n;
                stashWhisper.showWhisper(tx);
            }
            return;
        }
        PetWindow p = primary();
        if (p == null) return;

        if ("idle".equals(pz)) {
            // 开启终态保持后，DSH 回 idle 也不收起，直到用户第一次交互
            if (SettingsStore.get(app).dshHoldTerminal && dshTerminalHeld) return;
            setDshLock(false);
            p.hideStatusBadge();
            p.hideBubble(10);
            for (PetWindow w : windows) {
                SettingsStore.PetSpec sp = w.spec();
                if (w != p && sp != null && sp.dshStatus) {
                    w.hideStatusBadge();
                    w.hideBubble(10);
                }
            }
            lastDshIdx = -1;
            dshBubbleActive = false;
            lastDshTask = "";
            return;
        }

        // 记录到最近说的话（有变化才写盘，最多 10 秒一次，避免高频 IO）
        long now = SystemClock.uptimeMillis();
        if (now - lastDshSaveAt > 10000 && !tx.isEmpty()) {
            lastDshSaveAt = now;
            SettingsStore.get(app).lastSaid = tx;
        }

        int idx;
        String badge;
        int color;
        boolean terminal;
        switch (pz) {
            case "think":
                idx = 0; badge = "💭 思考中"; color = Ui.ACCENT; terminal = false;
                break;
            case "busy":
                idx = 1;
                badge = tl.isEmpty() ? "⚡ 执行中" : "⚡ " + friendlyTool(tl);
                color = Ui.WARN; terminal = false;
                break;
            case "tidy":
                idx = 2; badge = "📋 整理中"; color = Ui.ACCENT; terminal = false;
                break;
            case "wait":
                idx = 3; badge = "⏳ 等待确认"; color = Ui.WARN; terminal = false;
                break;
            case "ok":
                idx = 4; badge = "✅ 完成"; color = Ui.GOOD; terminal = true;
                break;
            case "error":
                idx = 5; badge = "⚠ 出错"; color = Ui.BAD; terminal = true;
                break;
            default:
                setDshLock(false);
                p.hideStatusBadge();
                lastDshBadge = "";
                lastDshIdx = -1;
                if (stashed && stashWhisper != null) stashWhisper.setStatus("", Ui.DIM);
                return;
        }

        SettingsStore ds = SettingsStore.get(app);
        setDshLock(!terminal && ds.dshActionLink);
        boolean holdThis = terminal && ds.dshHoldTerminal && !pz.equals(dshHoldSuppressedPose);
        if (terminal && holdThis) {
            dshTerminalHeld = true;
            dshTerminalPose = pz;
        } else if (!terminal) {
            dshTerminalHeld = false;
            dshTerminalPose = "";
        }
        // 用户已经交互过，同一个终态不再重新挂起/弹泡
        if (terminal && pz.equals(dshHoldSuppressedPose)) {
            lastDshIdx = idx;
            return;
        }
        long actionNow = SystemClock.uptimeMillis();
        boolean periodic = !terminal && actionNow - lastDshActionAt > 8000;
        boolean actionDue = poseChanged || idx != lastDshIdx || toolChanged || textChanged || taskChanged || periodic;
        if (actionDue && actionNow - lastDshActionAt > 2600) {
            lastDshIdx = idx;
            if (ds.dshActionLink && !p.isSuppressed()) {
                String mapped = ds.dshActionFor(pz);
                if (!"__none__".equals(mapped)) {
                    lastDshActionAt = actionNow;
                    if (mapped == null || mapped.isEmpty()) p.playEvent("workStatus", idx, !terminal || holdThis);
                    else if (!terminal) p.playDshAction(mapped);
                    else p.playAction(mapped);
                    p.suppress(1400);
                }
            }
        } else if (idx != lastDshIdx) {
            lastDshIdx = idx;
        }
        if (ds.dshBadge) {
            p.setStatusBadge(badge, color);
            lastDshBadge = badge;
            lastDshColor = color;
        } else {
            p.hideStatusBadge();
            lastDshBadge = "";
        }
        if (stashed && stashWhisper != null) {
            if (ds.dshBadge) stashWhisper.setStatus(badge, color);
            else stashWhisper.setStatus("", Ui.DIM);
        }

        if (!terminal) lastDshNotifyPose = "";
        if (terminal && (screenOff || stashed) && !pz.equals(lastDshNotifyPose)
                && SystemClock.uptimeMillis() - lastDshNotifyAt > 5000) {
            String nTitle = "error".equals(pz) ? "DSH 出错" : "DSH 完成";
            String nText = !task.isEmpty() ? task
                    : (!tk.isEmpty() ? tk : dshConfiguredText(idx, pz));
            if (nText == null || nText.trim().isEmpty()) nText = "任务已结束";
            Notify.show(app, 1301, nTitle, nText);
            lastDshNotifyPose = pz;
            lastDshNotifyAt = SystemClock.uptimeMillis();
        }

        if (!uiMode.isEmpty() || overlayPanelVisible) return;
        String bubble = !tk.isEmpty() ? tk : dshConfiguredText(idx, pz);
        if (!bubble.isEmpty() && (poseChanged || textChanged || taskChanged || !dshBubbleActive)) {
            dshBubbleActive = true;
            p.showBubble(bubble, null, terminal ? (holdThis ? 0 : 10000) : 0, 10);
        }
        // 其余开启「显示 DSH 状态」的宠物同步同一份状态
        for (PetWindow w : windows) {
            if (w == p) continue;
            SettingsStore.PetSpec sp = w.spec();
            if (sp == null || !sp.dshStatus) continue;
            if (ds.dshBadge) w.setStatusBadge(badge, color); else w.hideStatusBadge();
            if (!uiMode.isEmpty() || overlayPanelVisible) continue;
            if (!bubble.isEmpty()) w.showBubble(bubble, null, terminal ? 10000 : 0, 10);
            if (actionDue && actionNow - lastDshActionAt <= 2600 && ds.dshActionLink && !w.isSuppressed()) {
                String mapped = ds.dshActionFor(pz);
                if (!"__none__".equals(mapped)) {
                    if (mapped == null || mapped.isEmpty()) w.playEvent("workStatus", idx, false);
                    else if (!terminal) w.playDshAction(mapped);
                    else w.playAction(mapped);
                    w.suppress(1200);
                }
            }
        }
    }

    private void restoreDshAnimation(PetWindow p) {
        if (p == null) return;
        SettingsStore ds = SettingsStore.get(app);
        String pz = lastDshPose == null ? "" : lastDshPose;
        if (pz.isEmpty() || "idle".equals(pz) || isTerminalPose(pz) || !ds.dshActionLink) {
            p.setDshLock(false);
            return;
        }
        int idx = lastDshIdx < 0 ? 0 : lastDshIdx;
        String mapped = ds.dshActionFor(pz);
        p.setDshLock(true);
        if ("__none__".equals(mapped)) {
            p.setDshLock(false);
        } else if (mapped == null || mapped.isEmpty()) {
            p.playEvent("workStatus", idx, true);
        } else {
            p.playDshAction(mapped);
        }
    }

    private void setDshLock(boolean on) {
        for (PetWindow w : windows) {
            try { w.setDshLock(on); } catch (Throwable ignored) {}
        }
    }

    private void clearDshStashStatus() {
        lastDshBadge = "";
        lastDshColor = 0;
        if (stashWhisper != null) stashWhisper.setStatus("", Ui.DIM);
    }

    private String clearDshTerminalHold(PetWindow p) {
        clearDshStashStatus();
        if (!dshTerminalHeld) return null;
        String line = "error".equals(dshTerminalPose) ? "又搞砸了" : "任务完成";
        dshTerminalHeld = false;
        if (lastDshPose != null && !lastDshPose.isEmpty()) dshHoldSuppressedPose = lastDshPose;
        if (p != null) {
            p.hideStatusBadge();
            p.hideBubble();
        }
        lastDshIdx = -1;
        dshBubbleActive = false;
        return line;
    }

    private boolean isTerminalPose(String pz) {
        return "ok".equals(pz) || "error".equals(pz);
    }

    private String normalizeDshState(String raw) {
        String p = raw == null ? "" : raw.trim().toLowerCase();
        switch (p) {
            case "thinking": case "think": case "thought": return "think";
            case "working": case "busy": case "work": case "tool": return "busy";
            case "result": case "tidy": case "tidying": case "organizing": return "tidy";
            case "waiting": case "wait": case "asking": case "approval": return "wait";
            case "success": case "ok": case "done": case "complete": case "completed": return "ok";
            case "error": case "failed": case "fail": return "error";
            default: return "idle";
        }
    }

    private String dshConfiguredText(int idx, String pz) {
        try {
            org.json.JSONArray groups = PetConfig.get(app).workStatusTexts;
            if (groups != null && idx >= 0 && idx < groups.length()) {
                org.json.JSONArray g = groups.optJSONArray(idx);
                if (g != null && g.length() > 0) {
                    String t = g.optString((int) (Math.random() * g.length()), "");
                    if (!t.isEmpty()) return t;
                }
            }
        } catch (Throwable ignored) {}
        return dshStateLabel(pz);
    }

    private String dshStateLabel(String pz) {
        switch (pz) {
            case "think": return "思考中…";
            case "busy": return "正在执行…";
            case "tidy": return "整理一下刚才的结果…";
            case "wait": return "等你确认一下…";
            case "ok": return "这一轮完成啦";
            case "error": return "这一步出错了…";
            default: return "";
        }
    }

    private String friendlyTool(String raw) {
        if (raw == null || raw.isEmpty()) return "执行中";
        String s = raw.trim().toLowerCase();
        if (s.contains("mcp__")) {
            int at = s.lastIndexOf("__");
            if (at >= 0 && at + 2 < s.length()) s = s.substring(at + 2);
            s = s.replace('_', ' ');
            if (s.contains("screenshot")) return "截屏";
            if (s.contains("click")) return "点击";
            if (s.contains("swipe")) return "滑动";
            if (s.contains("type") || s.contains("input")) return "输入";
            if (s.contains("state") || s.contains("dump")) return "读屏";
            return "设备操作";
        }
        if (s.contains("bash") || s.contains("shell") || s.contains("terminal")
                || s.equals("exec") || s.contains("command")) return "执行命令";
        if (s.contains("screenshot")) return "截屏";
        if (s.contains("click") || s.contains("tap")) return "点击";
        if (s.contains("swipe") || s.contains("scroll")) return "滑动";
        if (s.contains("type") || s.contains("input") || s.contains("key")) return "输入";
        if (s.contains("read") || s.contains("cat") || s.contains("view")) return "读文件";
        if (s.contains("write") || s.contains("edit") || s.contains("patch")) return "改文件";
        if (s.contains("grep") || s.contains("search") || s.contains("query")) return "搜索";
        if (s.contains("glob") || s.contains("find") || s.contains("list")) return "找文件";
        if (s.contains("web") || s.contains("fetch") || s.contains("browser")) return "查资料";
        if (s.contains("todo") || s.contains("plan")) return "整理计划";
        if (s.contains("agent")) return "子任务";
        if (s.contains("workflow")) return "工作流";
        if (s.contains("job")) return "后台任务";
        if (s.contains("ask") || s.contains("question")) return "等你回答";
        if (s.contains("python") || s.contains("node")) return "运行脚本";
        if (s.matches(".*[\\u4e00-\\u9fa5].*")) return raw;
        return "执行中";
    }

    /** 给主界面/设置页显示的一行 DSH 状态。 */
    public void refreshDshBadge() {
        PetWindow p = primary();
        if (p == null) return;
        SettingsStore s = SettingsStore.get(app);
        if (!s.dshBadge || lastDshPose.isEmpty()) {
            p.hideStatusBadge();
            return;
        }
        String badge = "⚡ 执行中";
        int color = Ui.ACCENT;
        switch (lastDshPose) {
            case "think": badge = "💭 思考中"; break;
            case "busy": badge = lastDshTool.isEmpty() ? "⚡ 执行中" : "⚡ " + friendlyTool(lastDshTool); color = Ui.WARN; break;
            case "ok": badge = "✅ 完成"; color = Ui.GOOD; break;
            case "error": badge = "⚠ 出错"; color = Ui.BAD; break;
            default: p.hideStatusBadge(); return;
        }
        p.setStatusBadge(badge, color);
    }

    public String dshStatusLine() {
        SettingsStore s = SettingsStore.get(app);
        if (!s.dshSync) return "";
        if (lastDshPose.isEmpty()) return "DSH 未连接";
        String label;
        switch (lastDshPose) {
            case "think": label = "思考中"; break;
            case "busy": label = "执行中"; break;
            case "ok": label = "完成"; break;
            case "error": label = "出错"; break;
            default: label = "空闲"; break;
        }
        return "DSH " + label + (lastDshTool.isEmpty() ? "" : " · " + friendlyTool(lastDshTool));
    }

    /* ---------------- 屏幕变化 / 振动 ---------------- */

    public void onScreenChanged() {
        int oldW = screenW;
        int oldH = screenH;
        int newW = Ui.screenW(hostCtx != null ? hostCtx : app);
        int newH = Ui.screenH(hostCtx != null ? hostCtx : app);
        // 亮度/刷新率变化也会走到这里；尺寸没变就不做重排，避免无谓的 applyPosition
        if (newW == oldW && newH == oldH) return;
        screenW = newW;
        screenH = newH;
        for (PetWindow p : windows) p.onScreenChanged(oldW, oldH, screenW, screenH);
        if (!isAccessibilityOverlay()) {
            // 普通悬浮窗在旋转后有时仍按旧窗口坐标布局，重新挂载一次最稳
            for (PetWindow p : windows) {
                try { p.relayoutForRotation(); } catch (Throwable ignored) {}
            }
        }
        if (gameRunning && "rice".equals(gameMode) && gamePet != null) {
            gameAnchorX = screenW / 2f - gamePet.w() / 2f;
            gameAnchorY = screenH - gamePet.h() - Ui.dpf(app, 8);
            gamePet.holdAt(gameAnchorX, gameAnchorY);
            // 旋转后把还留在旧屏幕坐标里的饭团夹回新视口
            for (FxOverlay.Target t : targets) {
                t.x = Math.max(t.r + Ui.dpf(app, 8),
                        Math.min(screenW - t.r - Ui.dpf(app, 8), t.x));
                if (t.y < Ui.statusBarH(app)) t.y = Ui.statusBarH(app) + Ui.dpf(app, 40);
            }
            riceBowlX = Math.max(Ui.dpf(app, 42),
                    Math.min(screenW - Ui.dpf(app, 42), riceBowlX));
            if (joystickControl != null) { joystickControl.dismiss(); joystickControl = null; }
            gameJoyX = screenW / 2f;
            gameJoyY = screenH - Ui.dpf(app, 155);
            joystickControl = new JoystickControl(hostCtx, wm, winType, screenH, gameJoyY);
            joystickControl.show();
            if (fx != null) fx.setTargets(targets);
        }
        if (gameRunning && "auto".equals(gameMode) && gamePet != null) {
            // 自动演出旋转后旧饭团可能落在新视口之外，清空重开追饭阶段，避免一直追屏幕外目标
            targets.clear();
            autoPhase = 3;
            autoPhaseAt = SystemClock.uptimeMillis();
            autoSpawnAt = autoPhaseAt;
            autoPatrolX = screenW / 2f;
            autoTargetX = screenW / 2f;
            riceEatingUntil = 0;
            autoSide = false;
            float ny = screenH - gamePet.h() - Ui.dpf(app, 8);
            gamePet.holdAt(screenW / 2f - gamePet.w() / 2f, ny);
            gamePet.playPose("期待开饭");
            if (fx != null) {
                fx.setTargets(targets);
                fx.setAutoScore(false, 0, 0, 0);
            }
        }
        if (gameRunning) {
            hideGameExit();
            showGameExit();
        }
        if (stashed) {
            PetWindow sp = primary();
            if (sp != null) {
                // 收纳前的位置也要跟着屏幕换算，否则还原时会回到竖屏坐标
                float[] pos = PetWindow.mapForRotation(stashX, stashY, oldW, oldH,
                        screenW, screenH, sp.w());
                stashX = pos[0];
                stashY = pos[1];
                sp.stashToEdge();
            }
            if (stashWhisper != null) stashWhisper.onScreenChanged(screenW, screenH);
        }
        if (fx != null && !fxHidden) {
            fx.detach();
            fx.attach();
        }
    }

    public void haptic(int ms) {
        try {
            Vibrator v;
            if (Build.VERSION.SDK_INT >= 31) {
                android.os.VibratorManager vm = (android.os.VibratorManager)
                        app.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
                v = vm.getDefaultVibrator();
            } else {
                v = (Vibrator) app.getSystemService(Context.VIBRATOR_SERVICE);
            }
            if (v == null || !v.hasVibrator()) return;
            v.vibrate(VibrationEffect.createOneShot(Math.max(5, ms), VibrationEffect.DEFAULT_AMPLITUDE));
        } catch (Throwable ignored) {}
    }

    public String statusLine() {
        if (!started) return "桌宠在休息";
        PetWindow p = primary();
        if (p == null) return "桌宠在休息";
        if (stashed) return p.name() + " 已收纳 · 右侧气泡";
        return p.name() + " 在线 · " + windows.size() + " 只";
    }
}
