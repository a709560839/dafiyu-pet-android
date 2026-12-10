package io.dsh.pet;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 开机后如果桌宠是开启状态，发一条通知提醒用户点一下（无障碍服务不能由广播直接拉起）。 */
public final class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        try {
            AppCtx.init(context);
            SettingsStore s = SettingsStore.get(context);
            if (!s.enabled) return;
            Notify.show(context, 1301, "桌宠在等你", "点一下把桌宠叫回来～");
        } catch (Throwable ignored) {}
    }
}
