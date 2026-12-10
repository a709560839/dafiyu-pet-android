package io.dsh.pet;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public final class MainActivity extends Activity {
    private TextView statusTitle, statusSub, permAcc, permOverlay;
    private final Map<String, TextView> petCompanionViews = new HashMap<>();
    private long lastCompanionCommit;
    private final Handler companionHandler = new Handler(Looper.getMainLooper());
    private final Runnable companionTicker = new Runnable() {
        @Override public void run() {
            updateCompanion();
            companionHandler.postDelayed(this, 1000);
        }
    };
    private LinearLayout permCard;
    private LinearLayout petWakeBox;
    private String petWakeSignature = "";
    private View statusDot;
    private TextView wakeBtn;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        AppCtx.init(this);
        PetConfig.get(this);
        SettingsStore.get(this);
        Ui.styleWindow(this);
        setContentView(build());
        maybeOnboarding();
        maybeAskNotifications();
    }

    @Override protected void onResume() {
        super.onResume();
        PetManager.get(this).setUiVisible(true);
        PetManager.get(this).setUiMode("main");
        PetManager.get(this).settleAffection();
        maybeOnboarding();
        refresh();
        companionHandler.removeCallbacks(companionTicker);
        companionHandler.post(companionTicker);
    }

    @Override protected void onPause() {
        super.onPause();
        companionHandler.removeCallbacks(companionTicker);
        try { PetManager.get(this).commitCompanionTotals(); } catch (Throwable ignored) {}
        PetManager.get(this).setUiVisible(false);
        PetManager.get(this).clearUiMode("main");
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) refresh();
    }

    private void maybeAskNotifications() {
        if (!SettingsStore.get(this).onboarded) return;
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            try { requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 7); } catch (Throwable ignored) {}
        }
    }

    private void maybeOnboarding() {
        SettingsStore s = SettingsStore.get(this);
        if (s.onboarded) return;
        s.onboarded = true;
        s.save();
        try { startActivity(new Intent(this, OnboardingActivity.class)); } catch (Throwable ignored) {}
    }

    private View build() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Ui.BG);
        LinearLayout root = Ui.vbox(this);
        root.setPadding(Ui.dp(this, 18), Ui.dp(this, 18) + Ui.statusBarH(this), Ui.dp(this, 18), Ui.dp(this, 30));
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 免费声明：只首次展示，可关闭并记住
        if (!SettingsStore.get(this).freeBannerDismissed) {
            LinearLayout free = Ui.vbox(this);
            free.setPadding(Ui.dp(this, 14), Ui.dp(this, 11), Ui.dp(this, 14), Ui.dp(this, 11));
            free.setBackground(Ui.round(0xFF3A2A12, 14, 0x66FFC46B, 1));
            LinearLayout freeTop = Ui.hbox(this);
            TextView freeTitle = Ui.text(this, "免费软件 · 请勿付费购买", 16, 0xFFFFD08A, true);
            freeTitle.setTypeface(Ui.font(this));
            freeTop.addView(freeTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView close = Ui.text(this, "✕", 18, 0xFFE8C99A, false);
            close.setGravity(Gravity.CENTER);
            close.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 2), 0);
            close.setOnClickListener(v -> {
                SettingsStore st = SettingsStore.get(this);
                st.freeBannerDismissed = true;
                st.save();
                free.setVisibility(View.GONE);
            });
            freeTop.addView(close);
            free.addView(freeTop);
            free.addView(Ui.text(this, "如果花了钱，说明你买到了盗卖包；请从作者发布页免费获取。", 11.5f, 0xFFE8C99A, false));
            free.addView(Ui.text(this, "基于开源项目 dsh-pet（PC2005-cloud）二创 · 感谢原作者", 10.5f, 0xFFC9A978, false));
            free.addView(Ui.text(this, "表情素材：dsh-nekowhale-stickers / 可以叫我云大人 · CC BY-NC 4.0", 10.5f, 0xFFC9A978, false));
            LinearLayout closeRow = Ui.hbox(this);
            closeRow.setPadding(0, Ui.dp(this, 8), 0, 0);
            TextView closeBtn = Ui.smallButton(this, "关闭提示", v -> {
                SettingsStore st = SettingsStore.get(this);
                st.freeBannerDismissed = true;
                st.save();
                free.setVisibility(View.GONE);
            });
            closeRow.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
            closeRow.addView(closeBtn);
            free.addView(closeRow);
            LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            flp.bottomMargin = Ui.dp(this, 14);
            root.addView(free, flp);
        }

        // 品牌
        LinearLayout brand = Ui.hbox(this);
        ImageView logo = new ImageView(this);
        try {
            InputStream in = getAssets().open("logo.png");
            Bitmap bmp = BitmapFactory.decodeStream(in);
            in.close();
            logo.setImageBitmap(bmp);
        } catch (Throwable ignored) {}
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 52));
        llp.rightMargin = Ui.dp(this, 12);
        brand.addView(logo, llp);
        LinearLayout bt = Ui.vbox(this);
        TextView title = Ui.text(this, "大肥鱼桌宠", 24, Ui.TEXT, true);
        title.setTypeface(Ui.font(this));
        bt.addView(title);
        bt.addView(Ui.text(this, "dsh-pet · 安卓悬浮复刻版", 12, Ui.SUB, false));
        brand.addView(bt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView gear = Ui.text(this, "⚙", 22, Ui.SUB, false);
        gear.setGravity(Gravity.CENTER);
        gear.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        gear.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        brand.addView(gear);
        root.addView(brand);

        root.addView(Ui.spacer(this, 16));

        // 在线状态
        LinearLayout hero = Ui.vbox(this);
        hero.setPadding(Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 16));
        hero.setBackground(Ui.gradient(0xFF1D2B49, 0xFF141C2B, 22));
        LinearLayout statusRow = Ui.hbox(this);
        statusDot = new View(this);
        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(Ui.GOOD);
        statusDot.setBackground(dotBg);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Ui.dp(this, 9), Ui.dp(this, 9));
        dlp.rightMargin = Ui.dp(this, 8);
        statusRow.addView(statusDot, dlp);
        statusTitle = Ui.text(this, "桌宠在休息", 18, Ui.TEXT, true);
        statusTitle.setTypeface(Ui.font(this));
        statusRow.addView(statusTitle);
        hero.addView(statusRow);
        statusSub = Ui.text(this, "", 12.5f, Ui.SUB, false);
        statusSub.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 2));
        hero.addView(statusSub);
        root.addView(hero);

        LinearLayout wakeCard = Ui.card(this);
        wakeCard.addView(Ui.text(this, "桌宠窗口", 15, Ui.TEXT, true));
        wakeCard.addView(Ui.text(this, "每一只独立唤醒或收起；互不影响。", 11.5f, Ui.DIM, false));
        petWakeBox = Ui.vbox(this);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wlp.topMargin = Ui.dp(this, 6);
        wakeCard.addView(petWakeBox, wlp);
        LinearLayout allBtns = Ui.hbox(this);
        allBtns.setPadding(0, Ui.dp(this, 10), 0, 0);
        wakeBtn = Ui.smallButton(this, "全部唤醒", v -> wakeAll());
        allBtns.addView(wakeBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView restAll = Ui.smallButton(this, "全部收起", v -> {
            SettingsStore st = SettingsStore.get(this);
            for (SettingsStore.PetSpec spec : st.pets) spec.active = false;
            st.enabled = false;
            st.save();
            PetManager.get(this).stop();
            refresh();
            Ui.toast(this, "全部桌宠已收起");
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        rlp.leftMargin = Ui.dp(this, 8);
        allBtns.addView(restAll, rlp);
        wakeCard.addView(allBtns);
        root.addView(wakeCard);
        refreshPetWakeRows();

        // 权限
        permCard = Ui.card(this);
        TextView ph = Ui.text(this, "权限", 14, Ui.TEXT, true);
        permCard.addView(ph);
        LinearLayout accRow = Ui.hbox(this);
        accRow.addView(Ui.text(this, "♿ 无障碍服务", 14, Ui.TEXT, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        permAcc = Ui.text(this, "", 12.5f, Ui.SUB, true);
        accRow.addView(permAcc);
        TextView accBtn = Ui.smallButton(this, "去开启", v -> {
            try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
            catch (Throwable t) { Ui.toast(this, "打不开无障碍设置"); }
        });
        LinearLayout.LayoutParams ablp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ablp.leftMargin = Ui.dp(this, 8);
        accRow.addView(accBtn, ablp);
        permCard.addView(accRow);
        permCard.addView(Ui.divider(this));

        LinearLayout ovRow = Ui.hbox(this);
        ovRow.addView(Ui.text(this, "🪟 悬浮窗权限", 14, Ui.TEXT, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        permOverlay = Ui.text(this, "", 12.5f, Ui.SUB, true);
        ovRow.addView(permOverlay);
        TextView ovBtn = Ui.smallButton(this, "去授予", v -> {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
            } catch (Throwable t) { Ui.toast(this, "打不开悬浮窗设置"); }
        });
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        olp.leftMargin = Ui.dp(this, 8);
        ovRow.addView(ovBtn, olp);
        permCard.addView(ovRow);
        TextView pnote = Ui.text(this,
                "无障碍只用于创建悬浮层；「前台应用感知」默认关闭，开启后也只读取应用包名/名称，不读取屏幕内容。",
                11.5f, Ui.DIM, false);
        pnote.setPadding(0, Ui.dp(this, 8), 0, 0);
        permCard.addView(pnote);
        root.addView(permCard);

        // 快捷操作
        root.addView(Ui.section(this, "快捷操作"));
        LinearLayout quick1 = Ui.hbox(this);
        quick1.addView(quick("💬", "对话", "和她说两句", () -> quickChat()),
                new LinearLayout.LayoutParams(0, Ui.dp(this, 86), 1f));
        LinearLayout.LayoutParams q1 = new LinearLayout.LayoutParams(0, Ui.dp(this, 86), 1f);
        q1.leftMargin = Ui.dp(this, 10);
        quick1.addView(quick("💰", "查余额", "点开直接显示余额", () -> quickBalance()), q1);
        root.addView(quick1);
        LinearLayout quick2 = Ui.hbox(this);
        LinearLayout.LayoutParams q2 = new LinearLayout.LayoutParams(0, Ui.dp(this, 86), 1f);
        q2.topMargin = Ui.dp(this, 10);
        quick2.addView(quick("🎮", "小游戏", "30 秒弹弓赚积分", () -> {
            if (ensureAwake()) {
                moveTaskToBack(true);
                PetManager.get(this).startGame();
            }
        }), q2);
        LinearLayout.LayoutParams q3 = new LinearLayout.LayoutParams(0, Ui.dp(this, 86), 1f);
        q3.leftMargin = Ui.dp(this, 10);
        q3.topMargin = Ui.dp(this, 10);
        quick2.addView(quick("🎬", "动作", "106 个动画点播", () -> {
            startActivity(new Intent(this, ActionPickerActivity.class));
        }), q3);
        root.addView(quick2);
        LinearLayout quick3 = Ui.hbox(this);
        LinearLayout.LayoutParams q4 = new LinearLayout.LayoutParams(0, Ui.dp(this, 86), 1f);
        q4.topMargin = Ui.dp(this, 10);
        quick3.addView(quick("💭", "碎碎念", "让她说一句", () -> {
            if (ensureAwake()) PetManager.get(this).whisper(true);
        }), q4);
        LinearLayout.LayoutParams q5 = new LinearLayout.LayoutParams(0, Ui.dp(this, 86), 1f);
        q5.leftMargin = Ui.dp(this, 10);
        q5.topMargin = Ui.dp(this, 10);
        quick3.addView(quick("⚙️", "设置", "模型 / 余额 / 物理", () -> {
            startActivity(new Intent(this, SettingsActivity.class));
        }), q5);
        root.addView(quick3);

        // 玩法
        root.addView(Ui.section(this, "怎么玩"));
        LinearLayout guide = Ui.card(this);
        guide.addView(guideLine("👆", "单击摸头，双击更强反应"));
        guide.addView(guideLine("🫳", "拖动跟手，甩出去会撞屏幕反弹"));
        guide.addView(guideLine("📏", "长按菜单 → 调整大小（拖动进度条）"));
        guide.addView(guideLine("🖐️", "长按呼出 9 宫格菜单"));
        guide.addView(guideLine("🎯", "小游戏：拉弹弓发射，撞彩球赚积分"));
        root.addView(guide);

        TextView foot = Ui.text(this, "素材与行为移植自 dsh-pet 0.3.7 · 106 个透明动画 · 本 App 不收集任何数据",
                10.5f, Ui.DIM, false);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, Ui.dp(this, 14), 0, 0);
        root.addView(foot);
        return scroll;
    }

    private LinearLayout quick(String emoji, String title, String sub, Runnable action) {
        LinearLayout box = Ui.vbox(this);
        box.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        box.setBackground(Ui.ripple(0xFF151E2E, 18));
        box.setClickable(true);
        box.setFocusable(true);
        TextView e = Ui.text(this, emoji, 21, Ui.TEXT, false);
        box.addView(e);
        TextView t = Ui.text(this, title, 14, Ui.TEXT, true);
        t.setPadding(0, Ui.dp(this, 2), 0, 0);
        box.addView(t);
        box.addView(Ui.text(this, sub, 10.5f, Ui.DIM, false));
        box.setOnClickListener(v -> action.run());
        return box;
    }

    private void updateCompanion() {
        SettingsStore s = SettingsStore.get(this);
        PetManager m = PetManager.get(this);
        for (SettingsStore.PetSpec spec : s.pets) {
            TextView tv = petCompanionViews.get(spec.id);
            if (tv != null) tv.setText("陪伴 " + Ui.formatDuration(m.companionTotalMs(spec.id)));
        }
        long now = SystemClock.elapsedRealtime();
        if (lastCompanionCommit == 0 || now - lastCompanionCommit >= 30000) {
            lastCompanionCommit = now;
            m.commitCompanionTotals();
        }
        refreshPetWakeRows();
    }

    private LinearLayout guideLine(String emoji, String text) {
        LinearLayout row = Ui.hbox(this);
        TextView e = Ui.text(this, emoji, 15, Ui.TEXT, false);
        e.setPadding(0, Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4));
        row.addView(e);
        row.addView(Ui.text(this, text, 13, Ui.SUB, false));
        return row;
    }

    private boolean ensureAwake() {
        SettingsStore s = SettingsStore.get(this);
        s.enabled = true;
        s.save();
        PetManager m = PetManager.get(this);
        if (m.isStarted()) return true;
        if (PetAccessibilityService.isConnected()) {
            PetAccessibilityService.showPet();
        } else if (Ui.canOverlay(this)) {
            m.start(this, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY);
        } else if (Ui.accessibilityEnabled(this)) {
            Ui.toast(this, "无障碍已开启但服务还没连上，稍等一下再试");
            return false;
        } else {
            Ui.toast(this, "先开启无障碍服务或授予悬浮窗权限");
            return false;
        }
        mainPostRefresh();
        return PetManager.get(this).isStarted();
    }

    private void refreshPetWakeRows() {
        if (petWakeBox == null) return;
        SettingsStore s = SettingsStore.get(this);
        PetManager m = PetManager.get(this);
        StringBuilder sig = new StringBuilder();
        for (SettingsStore.PetSpec spec : s.pets) {
            sig.append(spec.id).append(':').append(m.hasWindow(spec.id) ? 1 : 0)
                    .append(':').append(spec.affection).append(':').append(spec.interactions)
                    .append(':').append(spec.chats).append(';');
        }
        if (sig.toString().equals(petWakeSignature)) return;
        petWakeSignature = sig.toString();
        petCompanionViews.clear();
        petWakeBox.removeAllViews();
        for (SettingsStore.PetSpec spec : s.pets) {
            boolean shown = m.hasWindow(spec.id);
            LinearLayout row = Ui.hbox(this);
            row.setPadding(Ui.dp(this, 10), Ui.dp(this, 7), Ui.dp(this, 10), Ui.dp(this, 7));
            row.setBackground(Ui.round(shown ? 0x221F8AFF : 0x0AFFFFFF, 12,
                    shown ? 0x661F8AFF : 0x1AFFFFFF, 1));
            LinearLayout col = Ui.vbox(this);
            col.addView(Ui.text(this, spec.name == null || spec.name.isEmpty() ? spec.id : spec.name,
                    13.5f, Ui.TEXT, true));
            col.addView(Ui.text(this, shown ? "桌面上陪伴中" : "已收起，点右侧唤醒", 10.5f,
                    shown ? Ui.GOOD : Ui.DIM, false));
            String aff = s.affectionSystem
                    ? spec.affection + "（" + Affection.tierName(spec.affection) + "）"
                    : String.valueOf(spec.affection);
            Affection.refreshWindows(spec);
            if (s.hungerEnabled) Hunger.ensure(spec);
            Affection.refreshFeedWindow(spec);
            col.addView(Ui.text(this, "好感 " + aff
                    + (s.hungerEnabled ? " · 饱腹 " + spec.hunger + "/100" : "")
                    + " · 今日 +" + spec.affectionDayGain + "/15"
                    + " · 本小时 +" + spec.affectionHourGain + "/6"
                    + " · 投喂 +" + spec.feedDayGain + "/8"
                    + " · 积分 " + GameEconomy.points(spec), 10, Ui.DIM, false));
            TextView companion = Ui.text(this, "陪伴 " + Ui.formatDuration(spec.companionMs),
                    10, Ui.SUB, false);
            col.addView(companion);
            petCompanionViews.put(spec.id, companion);
            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView btn = Ui.smallButton(this, shown ? "收起" : "唤醒", v -> {
                if (m.hasWindow(spec.id)) {
                    spec.active = false;
                    s.save();
                    if (m.isStarted()) m.applySettings();
                } else {
                    spec.active = true;
                    s.enabled = true;
                    s.save();
                    if (!m.isStarted()) {
                        if (!ensureAwakeQuiet()) return;
                    } else {
                        m.applySettings();
                    }
                }
                mainPostRefresh();
            });
            row.addView(btn);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = Ui.dp(this, 6);
            petWakeBox.addView(row, rlp);
        }
    }

    private boolean ensureAwakeQuiet() {
        PetManager m = PetManager.get(this);
        if (m.isStarted()) return true;
        if (PetAccessibilityService.isConnected()) {
            PetAccessibilityService.showPet();
        } else if (Ui.canOverlay(this)) {
            m.start(this, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY);
        } else if (Ui.accessibilityEnabled(this)) {
            Ui.toast(this, "无障碍已开启但服务还没连上，稍等一下再试");
            return false;
        } else {
            Ui.toast(this, "先开启无障碍服务或授予悬浮窗权限");
            return false;
        }
        mainPostRefresh();
        return PetManager.get(this).isStarted();
    }

    private void wakeAll() {
        SettingsStore s = SettingsStore.get(this);
        for (SettingsStore.PetSpec spec : s.pets) spec.active = true;
        s.enabled = true;
        s.save();
        PetManager m = PetManager.get(this);
        if (m.isStarted()) m.applySettings();
        else if (!ensureAwakeQuiet()) return;
        refresh();
    }

    private void wake() {
        PetManager m = PetManager.get(this);
        if (m.isStashed()) {
            m.unshelve();
            refresh();
            return;
        }
        if (m.isStarted() && m.primary() != null) {
            m.onTap(m.primary());
        } else {
            ensureAwake();
        }
        refresh();
    }

    private void mainPostRefresh() {
        runOnUiThread(() -> getWindow().getDecorView().postDelayed(this::refresh, 500));
    }

    private void quickChat() {
        SettingsStore s = SettingsStore.get(this);
        if (s.pets.size() <= 1) {
            String id = s.pets.isEmpty() ? "main" : s.pets.get(0).id;
            getWindow().getDecorView().postDelayed(() -> PetManager.get(this).openChatById(id), 350);
            return;
        }
        showChatPicker(s);
    }

    private void showChatPicker(SettingsStore s) {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.vbox(this);
        box.setBackground(Ui.round(Ui.BG2, 20, Ui.LINE, 1));
        box.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14));
        LinearLayout titleRow = Ui.hbox(this);
        titleRow.addView(Ui.text(this, "要和谁对话？", 17, Ui.TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = Ui.text(this, "✕", 20, Ui.SUB, false);
        close.setGravity(Gravity.CENTER);
        close.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 4), 0);
        close.setOnClickListener(v -> dialog.dismiss());
        titleRow.addView(close);
        box.addView(titleRow);
        box.addView(Ui.text(this, "每只宠物有独立的对话、记忆和人设。", 11.5f, Ui.DIM, false));

        Bitmap logo = null;
        try (InputStream in = getAssets().open("logo.png")) {
            logo = BitmapFactory.decodeStream(in);
        } catch (Throwable ignored) {}

        for (SettingsStore.PetSpec p : s.pets) {
            LinearLayout row = Ui.hbox(this);
            row.setPadding(Ui.dp(this, 8), Ui.dp(this, 9), Ui.dp(this, 8), Ui.dp(this, 9));
            row.setBackground(Ui.round(0x221F8AFF, 14, 0x331F8AFF, 1));
            ImageView icon = new ImageView(this);
            if (logo != null) icon.setImageBitmap(logo);
            row.addView(icon, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
            LinearLayout col = Ui.vbox(this);
            col.setPadding(Ui.dp(this, 10), 0, 0, 0);
            col.addView(Ui.text(this, p.name == null || p.name.isEmpty() ? p.id : p.name,
                    14.5f, Ui.TEXT, true));
            col.addView(Ui.text(this, p.id.equals(s.selectedPet) ? "当前主宠" : "点击进入对话",
                    10.5f, Ui.DIM, false));
            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(Ui.text(this, "›", 24, Ui.SUB, false));
            row.setOnClickListener(v -> {
                dialog.dismiss();
                getWindow().getDecorView().postDelayed(
                        () -> PetManager.get(this).openChatById(p.id), 260);
            });
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = Ui.dp(this, 8);
            box.addView(row, rlp);
        }
        TextView cancel = Ui.smallButton(this, "取消", v -> dialog.dismiss());
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = Ui.dp(this, 10);
        box.addView(cancel, clp);

        dialog.setContentView(box);
        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            win.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.9f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            win.setGravity(Gravity.CENTER);
        }
        dialog.show();
    }

    private void quickBalance() {
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.vbox(this);
        box.setBackground(Ui.round(Ui.BG2, 20, Ui.LINE, 1));
        box.setPadding(Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 14));

        LinearLayout head = Ui.hbox(this);
        head.addView(Ui.text(this, "💰 余额", 18, Ui.TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = Ui.text(this, "✕", 20, Ui.SUB, false);
        close.setGravity(Gravity.CENTER);
        close.setOnClickListener(v -> dialog.dismiss());
        head.addView(close);
        box.addView(head);

        TextView amount = Ui.text(this, "查询中…", 32, Ui.TEXT, true);
        amount.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 2));
        box.addView(amount);
        TextView detail = Ui.text(this, "正在连接余额接口", 12, Ui.SUB, false);
        box.addView(detail);
        TextView note = Ui.text(this, "", 11, Ui.DIM, false);
        note.setPadding(0, Ui.dp(this, 8), 0, 0);
        box.addView(note);

        LinearLayout actions = Ui.hbox(this);
        TextView refresh = Ui.button(this, "刷新", v -> {
            amount.setText("查询中…");
            amount.setTextColor(Ui.TEXT);
            detail.setText("正在连接余额接口");
            note.setText("");
            loadBalance(amount, detail, note);
        });
        actions.addView(refresh, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        slp.leftMargin = Ui.dp(this, 8);
        actions.addView(Ui.button(this, "余额设置", v -> {
            dialog.dismiss();
            startActivity(new Intent(this, SettingsActivity.class).putExtra("section", "balance"));
        }), slp);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = Ui.dp(this, 12);
        box.addView(actions, alp);

        dialog.setContentView(box);
        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            win.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.9f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            win.setGravity(Gravity.CENTER);
        }
        dialog.show();
        loadBalance(amount, detail, note);
    }

    private void loadBalance(TextView amount, TextView detail, TextView note) {
        BalanceClient.query(this, r -> {
            if (r == null) return;
            if (!r.ok) {
                amount.setText("—");
                amount.setTextColor(Ui.WARN);
                detail.setText(r.headline == null || r.headline.isEmpty() ? "查询失败" : r.headline);
                note.setText(r.message == null ? "" : r.message);
                note.setTextColor(Ui.BAD);
                return;
            }
            String sym = "USD".equalsIgnoreCase(r.currency) ? "$" : "¥";
            amount.setText(sym + String.format(Locale.CHINA, "%.2f", r.total));
            amount.setTextColor(Ui.TEXT);
            detail.setText("可用余额 · " + (r.provider == null || r.provider.isEmpty() ? "DeepSeek" : r.provider));
            StringBuilder sb = new StringBuilder();
            if (r.granted > 0) sb.append("赠送 ").append(sym).append(String.format(Locale.CHINA, "%.2f", r.granted));
            if (r.toppedUp > 0) {
                if (sb.length() > 0) sb.append(" · ");
                sb.append("充值 ").append(sym).append(String.format(Locale.CHINA, "%.2f", r.toppedUp));
            }
            if (r.at > 0) {
                if (sb.length() > 0) sb.append(" · ");
                sb.append("更新于 ").append(new java.text.SimpleDateFormat("HH:mm", Locale.CHINA).format(new java.util.Date(r.at)));
            }
            note.setText(sb.toString());
            note.setTextColor(Ui.DIM);
        });
    }

    private void refresh() {
        SettingsStore s = SettingsStore.get(this);
        boolean acc = Ui.accessibilityEnabled(this) || PetAccessibilityService.isConnected();
        boolean ov = Ui.canOverlay(this);
        boolean run = PetManager.get(this).isStarted();

        statusTitle.setText(run ? "桌宠在线" : "桌宠在休息");
        StringBuilder sub = new StringBuilder();
        sub.append(run ? PetManager.get(this).statusLine() : "在下方「桌宠窗口」里单独唤醒");
        if (run) sub.append(" · ").append(s.sizeDp).append(" dp");
        String dshLine = PetManager.get(this).dshStatusLine();
        if (!dshLine.isEmpty()) sub.append(" · ").append(dshLine);
        statusSub.setText(sub.toString());
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(run ? Ui.GOOD : Ui.DIM);
        statusDot.setBackground(dot);
        wakeBtn.setText("全部唤醒");
        refreshPetWakeRows();

        permAcc.setText(acc ? "已开启" : "未开启");
        permAcc.setTextColor(acc ? Ui.GOOD : Ui.WARN);
        permOverlay.setText(ov ? "已授予" : "未授予");
        permOverlay.setTextColor(ov ? Ui.GOOD : Ui.WARN);
        permCard.setVisibility(acc || ov ? View.GONE : View.VISIBLE);

        updateCompanion();
    }
}
