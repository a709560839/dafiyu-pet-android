package io.dsh.pet;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Bitmap;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.os.PowerManager;
import android.view.Display;
import android.content.Context;
import android.app.KeyguardManager;
import android.content.pm.ApplicationInfo;
import android.content.res.Configuration;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

/** 无障碍服务：只用来创建 TYPE_ACCESSIBILITY_OVERLAY 悬浮层（可选读取前台应用包名）。 */
public final class PetAccessibilityService extends AccessibilityService {
    private static PetAccessibilityService inst;

    public static boolean isConnected() {
        return inst != null;
    }

    public static PetAccessibilityService instance() {
        return inst;
    }

    public static void showPet() {
        if (inst == null) return;
        PetManager.get(inst).start(inst, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY);
    }

    public static void hidePet() {
        if (inst == null) return;
        PetManager.get(inst).stop();
    }

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        inst = this;
        AppCtx.init(this);
        PetConfig.get(this);
        SettingsStore.get(this);
        Notify.ensure(this);
        SettingsStore s = SettingsStore.get(this);
        if (s.enabled) {
            PetManager.get(this).start(this, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY);
        }
    }

    public interface Capture { void onBitmap(Bitmap bitmap); }

    public void captureScreen(Capture cb) {
        if (Build.VERSION.SDK_INT < 30) { if (cb != null) cb.onBitmap(null); return; }
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, getMainExecutor(),
                    new TakeScreenshotCallback() {
                        @Override public void onSuccess(ScreenshotResult result) {
                            Bitmap copy = null;
                            HardwareBuffer hb = null;
                            try {
                                hb = result.getHardwareBuffer();
                                Bitmap wrapped = Bitmap.wrapHardwareBuffer(hb, result.getColorSpace());
                                if (wrapped != null) copy = wrapped.copy(Bitmap.Config.ARGB_8888, false);
                            } catch (Throwable ignored) {
                            } finally {
                                if (hb != null) try { hb.close(); } catch (Throwable ignored) {}
                            }
                            if (cb != null) cb.onBitmap(copy);
                        }
                        @Override public void onFailure(int errorCode) {
                            if (cb != null) cb.onBitmap(null);
                        }
                    });
        } catch (Throwable t) {
            if (cb != null) cb.onBitmap(null);
        }
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        try {
            if (event == null || event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
            // 锁屏/息屏期间不处理任何窗口事件，避免通知亮屏后被无障碍事件带着继续跑动画
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            KeyguardManager km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
            if (pm != null && !pm.isInteractive()) return;
            if (km != null && km.isKeyguardLocked()) return;
            CharSequence pkgCs = event.getPackageName();
            if (pkgCs == null) return;
            String pkg = pkgCs.toString();
            if (pkg.equals(getPackageName())) return;
            if (pkg.startsWith("com.android.systemui") || pkg.contains("launcher")
                    || pkg.equals("android") || pkg.contains("inputmethod")) return;
            SettingsStore s = SettingsStore.get(this);
            if (!s.foregroundSense) return;
            if (s.foregroundBlocked(pkg)) return;
            if (s.foregroundBlockSystem) {
                try {
                    ApplicationInfo ai = getPackageManager().getApplicationInfo(pkg, 0);
                    if ((ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0) return;
                } catch (Throwable ignored) {}
            }
            String label = PetManager.appLabel(this, pkg);
            PetManager.get(this).onForegroundApp(pkg, label);
        } catch (Throwable ignored) {}
    }

    @Override public void onInterrupt() { }

    @Override public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        try { PetManager.get(this).onScreenChanged(); } catch (Throwable ignored) {}
    }

    @Override public void onDestroy() {
        inst = null;
        try { PetManager.get(this).stop(); } catch (Throwable ignored) {}
        super.onDestroy();
    }

    @Override public boolean onUnbind(android.content.Intent intent) {
        inst = null;
        try { PetManager.get(this).stop(); } catch (Throwable ignored) {}
        return super.onUnbind(intent);
    }
}
