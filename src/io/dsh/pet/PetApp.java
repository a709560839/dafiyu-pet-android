package io.dsh.pet;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;

public final class PetApp extends Application {
    private static Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable rotationRecheck = () -> PetManager.onConfigurationChanged(PetApp.this);

    @Override public void onCreate() {
        super.onCreate();
        app = getApplicationContext();
        AppCtx.init(this);
        SettingsStore.get(this);
        PetConfig.get(this);
        ScreenStateReceiver screen = new ScreenStateReceiver();
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_USER_PRESENT);
        registerComponentCallbacks(new android.content.ComponentCallbacks() {
            @Override public void onConfigurationChanged(android.content.res.Configuration newConfig) {
                PetManager.onConfigurationChanged(PetApp.this);
            }
            @Override public void onLowMemory() {}
        });
        // 兜底：某些机型/场景下 ComponentCallbacks 收不到旋转，改用硬件显示回调
        try {
            DisplayManager dm = (DisplayManager) getSystemService(Context.DISPLAY_SERVICE);
            if (dm != null) {
                dm.registerDisplayListener(new DisplayManager.DisplayListener() {
                    @Override public void onDisplayAdded(int displayId) {}
                    @Override public void onDisplayRemoved(int displayId) {}
                    @Override public void onDisplayChanged(int displayId) {
                        if (displayId != Display.DEFAULT_DISPLAY) return;
                        PetManager.onConfigurationChanged(PetApp.this);
                        // 有些机型回调时 DisplayMetrics 还没更新，稍后再补一次
                        main.removeCallbacks(rotationRecheck);
                        main.postDelayed(rotationRecheck, 250);
                    }
                }, new Handler(Looper.getMainLooper()));
            }
        } catch (Throwable ignored) {}
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(screen, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(screen, filter);
        }
    }

    public static Context ctx() { return app; }
}
