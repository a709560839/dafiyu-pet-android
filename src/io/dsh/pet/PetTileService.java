package io.dsh.pet;

import android.app.PendingIntent;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.view.WindowManager;

/** 系统快捷设置开关：不用打开 App 就能唤醒/收起桌宠。 */
public final class PetTileService extends TileService {

    @Override public void onStartListening() {
        updateTile();
    }

    @Override public void onClick() {
        PetManager m = PetManager.get(this);
        // 开启状态：关闭 = 取消唤醒，不是收纳
        if (m.isStarted()) {
            m.stop();
            updateTile();
            return;
        }
        SettingsStore s = SettingsStore.get(this);
        s.enabled = true;
        SettingsStore.PetSpec main = s.primary();
        if (main != null) main.active = true;
        s.save();
        if (PetAccessibilityService.isConnected()) {
            PetAccessibilityService.showPet();
        } else if (Ui.canOverlay(this)) {
            m.start(this, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY);
        } else {
            openApp();
            updateTile();
            return;
        }
        m.quickWakePrimary();
        updateTile();
    }

    private void updateTile() {
        try {
            Tile t = getQsTile();
            if (t == null) return;
            boolean on = PetManager.get(this).isStarted();
            t.setState(on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
            t.setLabel("唤起/关闭主宠");
            try {
                int id = getResources().getIdentifier("ic_tile", "drawable", getPackageName());
                if (id != 0) t.setIcon(Icon.createWithResource(this, id));
            } catch (Throwable ignored) {}
            t.updateTile();
        } catch (Throwable ignored) {}
    }

    private void openApp() {
        try {
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            if (Build.VERSION.SDK_INT >= 34) {
                PendingIntent pi = PendingIntent.getActivity(this, 0, i,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                startActivityAndCollapse(pi);
            } else {
                startActivityAndCollapse(i);
            }
            Ui.toast(this, "先授予悬浮窗/无障碍权限，再点快捷开关");
        } catch (Throwable ignored) {}
    }
}
