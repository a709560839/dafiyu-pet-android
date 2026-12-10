package io.dsh.pet;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

/** 吃白饭全屏触摸层：普通悬浮窗会被输入法/应用窗口限制触摸区域。 */
public final class RiceGameActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            PetManager m = PetManager.get();
            if (m == null || !m.isGameRunning()) { finish(); return; }
            handler.postDelayed(this, 250);
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        AppCtx.init(this);
        getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.TRANSPARENT);
        root.setOnTouchListener((v, e) -> {
            PetManager m = PetManager.get();
            if (m != null) m.onRiceTouchEvent(e);
            return true;
        });
        TextView exit = new TextView(this);
        exit.setText("结束挑战");
        exit.setTextSize(12.5f);
        exit.setTextColor(0xFFEAF2FF);
        exit.setGravity(Gravity.CENTER);
        exit.setPadding(Ui.dp(this, 16), Ui.dp(this, 9), Ui.dp(this, 16), Ui.dp(this, 9));
        exit.setBackground(Ui.round(0xE6241720, 18, 0x55FF9CCB, 1));
        exit.setOnClickListener(v -> {
            PetManager m = PetManager.get();
            if (m != null) m.cancelRiceGame();
            finish();
        });
        FrameLayout.LayoutParams elp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        elp.gravity = Gravity.TOP | Gravity.END;
        elp.topMargin = Ui.statusBarH(this) + Ui.dp(this, 54);
        elp.rightMargin = Ui.dp(this, 14);
        root.addView(exit, elp);
        setContentView(root);
        handler.postDelayed(poll, 250);
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(poll);
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        PetManager m = PetManager.get();
        if (m != null) m.cancelRiceGame();
        finish();
    }
}
