package io.dsh.pet;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 只监听锁屏/息屏，用来触发一句低打扰的语音或通知。 */
public final class ScreenStateReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_SCREEN_OFF.equals(action)) PetManager.onScreenOff(context);
        else if (Intent.ACTION_SCREEN_ON.equals(action)) PetManager.onScreenOn(context);
        else if (Intent.ACTION_USER_PRESENT.equals(action)) PetManager.onUserPresent(context);
    }
}
