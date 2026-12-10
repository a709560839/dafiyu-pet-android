package io.dsh.pet;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 小游戏结算：半透明卡片，大按钮适合触屏。 */
public final class GameOverActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        AppCtx.init(this);
        Ui.styleWindow(this);
        int score = getIntent().getIntExtra("score", 0);
        int best = getIntent().getIntExtra("best", 0);
        int earned = getIntent().getIntExtra("earned", 0);
        int balance = getIntent().getIntExtra("balance", 0);
        PetManager.get(this).setUiVisible(true);
        PetManager.get(this).setUiMode("game");

        LinearLayout root = Ui.vbox(this);
        root.setBackgroundColor(0xCC080C15);
        root.setGravity(Gravity.CENTER);
        root.setPadding(Ui.dp(this, 24), Ui.dp(this, 24) + Ui.statusBarH(this), Ui.dp(this, 24), Ui.dp(this, 24));

        LinearLayout card = Ui.vbox(this);
        card.setPadding(Ui.dp(this, 22), Ui.dp(this, 22), Ui.dp(this, 22), Ui.dp(this, 20));
        card.setBackground(Ui.gradient(0xFF1E2C49, 0xFF141C2B, 24));
        TextView t = Ui.text(this, "挑战结束", 15, Ui.PINK, true);
        t.setGravity(Gravity.CENTER);
        t.setLetterSpacing(0.1f);
        card.addView(t);
        TextView big = Ui.text(this, String.valueOf(score), 54, Ui.TEXT, true);
        big.setGravity(Gravity.CENTER);
        big.setTypeface(Ui.font(this));
        big.setPadding(0, Ui.dp(this, 6), 0, 0);
        card.addView(big);
        TextView unit = Ui.text(this, "分 · 最高 " + best + " 分", 13, Ui.SUB, false);
        unit.setGravity(Gravity.CENTER);
        card.addView(unit);
        TextView economy = Ui.text(this, "本局获得 " + earned + " 积分 · 当前 " + balance, 12, Ui.ACCENT, true);
        economy.setGravity(Gravity.CENTER);
        economy.setPadding(0, Ui.dp(this, 8), 0, 0);
        card.addView(economy);

        TextView line = Ui.text(this, score >= best && score > 0 ? "新纪录！主人好厉害～" : "再来一局，肯定能更高！",
                12.5f, Ui.SUB, false);
        line.setGravity(Gravity.CENTER);
        line.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 6));
        card.addView(line);

        card.addView(Ui.primary(this, "再来一局", v -> {
            PetManager.get(this).startGame();
            finish();
        }));
        card.addView(Ui.button(this, "回到桌面", v -> finish()));
        root.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(root);
    }

    @Override protected void onPause() {
        super.onPause();
        PetManager.get(this).setUiVisible(false);
        PetManager.get(this).clearUiMode("game");
    }
}
