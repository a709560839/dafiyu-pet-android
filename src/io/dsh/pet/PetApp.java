package io.dsh.pet;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;

public final class PetApp extends Application {
    private static Context app;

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
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(screen, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(screen, filter);
        }
    }

    public static Context ctx() { return app; }
}
