package io.dsh.pet;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.InputStream;

/** 首次引导：权限 → 对话/语音 → 性格/好感 → DSH → 手势。 */
public final class OnboardingActivity extends Activity {
    private final int TOTAL = 7;
    private int step = 0;
    private SettingsStore s;
    private LinearLayout content;
    private TextView stepLabel, nextBtn, prevBtn;
    private EditText apiBase, apiKey, model;
    private TextView aiStatus, dshStatus;
    private Ui.Toggle dshSwitch;
    private Ui.Toggle dshActionSwitch;
    private LinearLayout personalityRow;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        AppCtx.init(this);
        PetConfig.get(this);
        s = SettingsStore.get(this);
        Ui.styleWindow(this);
        setContentView(build());
        showStep(0);
    }

    @Override protected void onResume() {
        super.onResume();
        PetManager.get(this).setUiMode("onboarding");
        if (step == 1) showStep(1);
    }

    @Override protected void onPause() {
        super.onPause();
        PetManager.get(this).clearUiMode("onboarding");
    }

    private View build() {
        LinearLayout root = Ui.vbox(this);
        root.setBackgroundColor(Ui.BG);

        LinearLayout top = Ui.hbox(this);
        top.setPadding(Ui.dp(this, 18), Ui.dp(this, 12) + Ui.statusBarH(this), Ui.dp(this, 18), Ui.dp(this, 2));
        TextView brand = Ui.text(this, "大肥鱼桌宠", 15, Ui.SUB, true);
        brand.setTypeface(Ui.font(this));
        top.addView(brand, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView skip = Ui.text(this, "跳过", 13, Ui.DIM, false);
        skip.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), 0, Ui.dp(this, 6));
        skip.setOnClickListener(v -> finishOnboarding(false));
        top.addView(skip);
        root.addView(top);

        stepLabel = Ui.text(this, "", 11, Ui.DIM, false);
        stepLabel.setGravity(Gravity.CENTER);
        stepLabel.setPadding(0, 0, 0, Ui.dp(this, 2));
        root.addView(stepLabel);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        content = Ui.vbox(this);
        content.setPadding(Ui.dp(this, 22), Ui.dp(this, 8), Ui.dp(this, 22), Ui.dp(this, 20));
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout bottom = Ui.hbox(this);
        bottom.setPadding(Ui.dp(this, 18), Ui.dp(this, 8), Ui.dp(this, 18), Ui.dp(this, 16) + Ui.dp(this, 6));
        prevBtn = Ui.button(this, "上一步", v -> {
            if (step > 0) showStep(step - 1);
        });
        prevBtn.setLayoutParams(new LinearLayout.LayoutParams(0, Ui.dp(this, 50), 0.36f));
        bottom.addView(prevBtn);
        nextBtn = Ui.primary(this, "下一步", v -> next());
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, Ui.dp(this, 50), 0.64f);
        nlp.leftMargin = Ui.dp(this, 10);
        nextBtn.setLayoutParams(nlp);
        bottom.addView(nextBtn);
        root.addView(bottom);
        return root;
    }

    private void showStep(int n) {
        step = Math.max(0, Math.min(TOTAL - 1, n));
        content.removeAllViews();
        prevBtn.setVisibility(step == 0 ? View.INVISIBLE : View.VISIBLE);
        nextBtn.setText(step == TOTAL - 1 ? "完成并唤醒" : "下一步");
        stepLabel.setText("第 " + (step + 1) + " / " + TOTAL + " 步");
        switch (step) {
            case 0: stepWelcome(); break;
            case 1: stepPermissions(); break;
            case 2: stepChatAndVoice(); break;
            case 3: stepPetType(); break;
            case 4: stepPersonality(); break;
            case 5: stepDsh(); break;
            case 6: stepTutorial(); break;
        }
    }

    /* ---------------- 0 欢迎 ---------------- */

    private void stepWelcome() {
        ImageView logo = new ImageView(this);
        try {
            InputStream in = getAssets().open("logo.png");
            Bitmap bmp = BitmapFactory.decodeStream(in);
            in.close();
            logo.setImageBitmap(bmp);
        } catch (Throwable ignored) {}
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(Ui.dp(this, 92), Ui.dp(this, 92));
        llp.gravity = Gravity.CENTER_HORIZONTAL;
        llp.topMargin = Ui.dp(this, 18);
        content.addView(logo, llp);

        TextView title = Ui.text(this, "你的桌面小女仆", 26, Ui.TEXT, true);
        title.setTypeface(Ui.font(this));
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, Ui.dp(this, 14), 0, 0);
        content.addView(title);
        TextView sub = Ui.text(this, "会说话 · 有性格 · 有情绪 · 会记事 · 会陪你看 DSH", 12.5f, Ui.SUB, false);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 18));
        content.addView(sub);

        feature("🎙️", "会说话的桌宠", "MiMo TTS / 系统 TTS，音色、唱歌、性格和好感度都能影响语气");
        feature("🎭", "六种性格", "温柔、傲娇、活泼、慵懒、毒舌、黏人；每只宠物独立设置");
        feature("❤️", "好感度", "每日/每小时上限，本地或 AI 判断，态度会跟着分数变化");
        feature("🫳", "拖动与漫游", "过阻尼跟手、抛物线飞行、八方向漫游、撞墙掉头");
        feature("📊", "宠物设置", "最多 3 只；各自的位置、大小、性格、人设、好感和陪伴数据");
        feature("🖼️", "表情包", "Nekowhale 322 张在线库 + 我的表情，支持 GIF、搜索、标签筛选");
        feature("🧠", "长期记忆", "超过记忆轮数后自动生成滚动摘要，记得你说过的事和约定");
        feature("🖱️", "鼠标与手势", "鼠标右键呼出菜单；触屏长按；拖动、漫游、撞墙掉头");

        TextView note = Ui.text(this,
                "接下来 6 步：授予悬浮层权限 → 配置对话/语音 → 选择桌宠类型 → 选择性格 → 可选 DSH → 学手势。\n"
                        + "所有选项都能稍后在设置里修改。",
                11.5f, Ui.DIM, false);
        note.setPadding(0, Ui.dp(this, 16), 0, 0);
        content.addView(note);
    }

    private void feature(String emoji, String title, String desc) {
        LinearLayout card = Ui.card(this);
        LinearLayout row = Ui.hbox(this);
        TextView e = Ui.text(this, emoji, 22, Ui.TEXT, false);
        e.setPadding(0, 0, Ui.dp(this, 12), 0);
        row.addView(e);
        LinearLayout col = Ui.vbox(this);
        col.addView(Ui.text(this, title, 14, Ui.TEXT, true));
        TextView d = Ui.text(this, desc, 11.5f, Ui.DIM, false);
        d.setPadding(0, Ui.dp(this, 2), 0, 0);
        col.addView(d);
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(row);
        content.addView(card);
    }

    /* ---------------- 1 权限 ---------------- */

    private void stepPermissions() {
        TextView t = Ui.text(this, "先让桌宠住到屏幕最上层", 22, Ui.TEXT, true);
        t.setTypeface(Ui.font(this));
        content.addView(t);
        TextView d = Ui.text(this,
                "无障碍服务和悬浮窗权限二选一即可。\n"
                        + "· 无障碍：悬浮层更稳定，支持息屏控制和前台应用感知\n"
                        + "· 悬浮窗权限：不需要无障碍，但部分系统会半透明合成，应用感知不可用",
                12, Ui.SUB, false);
        d.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 14));
        content.addView(d);

        boolean acc = Ui.accessibilityEnabled(this) || PetAccessibilityService.isConnected();
        boolean ov = Ui.canOverlay(this);
        boolean notif = Notify.allowed(this);

        permissionCard("♿", "无障碍服务", "创建 TYPE_ACCESSIBILITY_OVERLAY 悬浮层；不读屏幕内容",
                acc, "去开启", v -> {
                    try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
                    catch (Throwable ex) { Ui.toast(this, "打不开无障碍设置"); }
                });
        permissionCard("🪟", "悬浮窗权限", "无障碍关闭时的兜底通道",
                ov, "去授予", v -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:" + getPackageName())));
                    } catch (Throwable ex) { Ui.toast(this, "打不开悬浮窗设置"); }
                });
        permissionCard("🔔", "通知权限", "DSH 完成/出错、后台聊天提醒（可选）",
                notif, "允许", v -> requestNotification());

        TextView note = Ui.text(this,
                "隐私：无障碍只用于建悬浮层；「应用感知」必须有无障碍权限，未授予时保持禁用，开启后也只读应用包名。\n"
                        + "对话会发往你配置的 API；在线表情库开启后只向 kiriyuki.com 请求元数据和 GIF，不上传对话。\n"
                        + "Shizuku / Shevery 属于可选高级权限，高级功能仍在开发中、暂未支持。",
                11, Ui.DIM, false);
        note.setPadding(0, Ui.dp(this, 12), 0, 0);
        content.addView(note);
    }

    private void permissionCard(String emoji, String title, String desc, boolean granted,
                                String btn, View.OnClickListener l) {
        LinearLayout card = Ui.card(this);
        LinearLayout row = Ui.hbox(this);
        TextView e = Ui.text(this, emoji, 20, Ui.TEXT, false);
        e.setPadding(0, 0, Ui.dp(this, 10), 0);
        row.addView(e);
        LinearLayout col = Ui.vbox(this);
        col.addView(Ui.text(this, title, 14, Ui.TEXT, true));
        TextView dd = Ui.text(this, desc, 11, Ui.DIM, false);
        dd.setPadding(0, Ui.dp(this, 2), 0, 0);
        col.addView(dd);
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView state = Ui.text(this, granted ? "已开启" : "未开启", 11.5f,
                granted ? Ui.GOOD : Ui.WARN, true);
        row.addView(state);
        if (!granted) {
            TextView b = Ui.smallButton(this, btn, l);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.leftMargin = Ui.dp(this, 6);
            row.addView(b, blp);
        }
        card.addView(row);
        content.addView(card);
    }

    private void requestNotification() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 21);
        } else {
            Ui.toast(this, "通知权限已开启");
            showStep(1);
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        super.onRequestPermissionsResult(code, p, r);
        if (step == 1) showStep(1);
    }

    /* ---------------- 2 对话 / 语音 ---------------- */

    private void stepChatAndVoice() {
        TextView t = Ui.text(this, "让她有脑子，也有声音", 22, Ui.TEXT, true);
        t.setTypeface(Ui.font(this));
        content.addView(t);
        TextView d = Ui.text(this,
                "对话、碎碎念需要一个 OpenAI 兼容 Key（默认 DeepSeek）。\n"
                        + "长期记忆摘要默认开启，会复用同一个模型整理早期对话。\n"
                        + "语音是独立可选项：可以先用系统 TTS，或填 MiMo Key 获得音色和唱歌。\n"
                        + "联网搜索/每日简报是可选功能：设置 → 互动与提醒 → 联网信息，需要搜索 API Key。",
                12, Ui.SUB, false);
        d.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 12));
        content.addView(d);

        LinearLayout ai = Ui.card(this);
        ai.addView(Ui.text(this, "对话模型", 14, Ui.TEXT, true));
        ai.addView(Ui.label(this, "API 地址"));
        apiBase = Ui.input(this, "https://api.deepseek.com/v1", s.apiBase, InputType.TYPE_CLASS_TEXT);
        ai.addView(apiBase);
        ai.addView(Ui.label(this, "API Key（只存本机）"));
        apiKey = Ui.input(this, "sk-…", s.apiKey,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        ai.addView(apiKey);
        ai.addView(Ui.label(this, "模型"));
        model = Ui.input(this, "deepseek-chat", s.model, InputType.TYPE_CLASS_TEXT);
        ai.addView(model);
        aiStatus = Ui.text(this, "", 11.5f, Ui.SUB, false);
        aiStatus.setPadding(0, Ui.dp(this, 6), 0, 0);
        ai.addView(aiStatus);
        ai.addView(Ui.button(this, "测试连接（可稍后再试）", v -> testAi()));
        content.addView(ai);

        LinearLayout voice = Ui.card(this);
        voice.addView(Ui.text(this, "语音生成 · 可选", 14, Ui.TEXT, true));
        voice.addView(Ui.text(this,
                "MiMo 在线：支持 8 种音色、唱歌、性格和好感度语气。\n"
                        + "系统 TTS：离线可用，但不会唱歌/变调。\n"
                        + "现在不配置也没关系，之后可在设置 → 语音生成里慢慢调。",
                11.5f, Ui.SUB, false));
        voice.addView(Ui.button(this, "🎙️ 去配置语音生成", v -> {
            saveAi();
            Intent i = new Intent(this, SettingsActivity.class);
            i.putExtra("section", "tts");
            startActivity(i);
        }));
        content.addView(voice);
    }

    private void saveAi() {
        if (apiBase != null) s.apiBase = text(apiBase);
        if (apiKey != null) s.apiKey = text(apiKey);
        if (model != null) s.model = text(model);
        s.save();
    }

    private String text(EditText e) {
        return e.getText() == null ? "" : e.getText().toString().trim();
    }

    private void testAi() {
        saveAi();
        if (s.apiKey.isEmpty()) {
            aiStatus.setTextColor(Ui.WARN);
            aiStatus.setText("还没有填 Key；也可以先跳过");
            return;
        }
        aiStatus.setTextColor(Ui.SUB);
        aiStatus.setText("测试中…");
        ChatEngine.test(this, r -> runOnUiThread(() -> {
            if (r.ok) {
                aiStatus.setTextColor(Ui.GOOD);
                aiStatus.setText("✓ " + r.text);
            } else {
                aiStatus.setTextColor(Ui.BAD);
                aiStatus.setText("✗ " + r.error);
            }
        }));
    }

    /* ---------------- 3 桌宠类型 ---------------- */

    private void stepPetType() {
        TextView t = Ui.text(this, "你希望她是哪种桌宠？", 22, Ui.TEXT, true);
        t.setTypeface(Ui.font(this));
        content.addView(t);
        TextView d = Ui.text(this,
                "这只决定好感度和情绪系统默认开不开；之后都能在设置里改。",
                12, Ui.SUB, false);
        d.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 14));
        content.addView(d);

        boolean realistic = s.affectionSystem && s.emotionEnabled;
        content.addView(typeCard("🐟", "乖乖型",
                "默认关闭好感度和情绪系统。\n安心陪伴，不会生气，也不会闹别扭。",
                !realistic, v -> applyPetType(false)));
        content.addView(typeCard("🎭", "拟真型",
                "默认开启好感度和情绪系统。\n会开心、会生气、会委屈，也会记住你的态度。",
                realistic, v -> applyPetType(true)));

        TextView note = Ui.text(this,
                "注：以上都可以在 设置 → 互动与提醒 → 好感度与情绪 里自行修改。",
                11, Ui.WARN, false);
        note.setPadding(0, Ui.dp(this, 12), 0, 0);
        content.addView(note);
    }

    private LinearLayout typeCard(String emoji, String title, String desc, boolean selected,
                                  View.OnClickListener click) {
        LinearLayout card = Ui.card(this);
        if (selected) card.setBackground(Ui.round(0x221F8AFF, 16, 0x661F8AFF, 1));
        LinearLayout row = Ui.hbox(this);
        row.addView(Ui.text(this, emoji, 22, Ui.TEXT, false));
        LinearLayout col = Ui.vbox(this);
        col.setPadding(Ui.dp(this, 10), 0, 0, 0);
        col.addView(Ui.text(this, title, 15, selected ? Ui.ACCENT : Ui.TEXT, true));
        TextView dd = Ui.text(this, desc, 11.5f, Ui.SUB, false);
        dd.setPadding(0, Ui.dp(this, 3), 0, 0);
        col.addView(dd);
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(Ui.text(this, selected ? "✓" : "", 16, Ui.ACCENT, true));
        card.addView(row);
        card.setOnClickListener(click);
        return card;
    }

    private void applyPetType(boolean realistic) {
        s.affectionSystem = realistic;
        s.emotionEnabled = realistic;
        if (!realistic) s.emotionP1Enabled = false;
        if (realistic) EmotionTabooPool.ensureForAll(s);
        s.save();
        showStep(3);
    }

    /* ---------------- 3 性格 / 好感 ---------------- */

    private void stepPersonality() {
        TextView t = Ui.text(this, "她是什么性格？", 22, Ui.TEXT, true);
        t.setTypeface(Ui.font(this));
        content.addView(t);
        TextView d = Ui.text(this,
                "性格会影响对话语气和 MiMo 朗读风格；好感度决定她当前对你亲近还是冷淡。\n"
                        + "每只宠物都能在「宠物设置」里单独改，这里先给主宠选一个。",
                12, Ui.SUB, false);
        d.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 12));
        content.addView(d);

        SettingsStore.PetSpec p = s.primary();
        personalityRow = Ui.vbox(this);
        content.addView(personalityRow);
        refreshPersonalityRow(p);

        LinearLayout aff = Ui.card(this);
        aff.addView(Ui.text(this, "好感度规则", 14, Ui.TEXT, true));
        aff.addView(Ui.text(this,
                "正向每天最多 +15，每小时最多 +6；扣分不设上限。\n"
                        + "可以用本地关键词或 AI 判断态度；聊天辱骂、夸奖都会影响分数。\n"
                        + "具体可以在设置 → 互动与提醒 → 好感度系统里调整。",
                11.5f, Ui.SUB, false));
        content.addView(aff);
    }

    private void refreshPersonalityRow(SettingsStore.PetSpec p) {
        if (personalityRow == null || p == null) return;
        personalityRow.removeAllViews();
        LinearLayout row = Ui.hbox(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (String name : Personality.BUILTINS) {
            boolean on = name.equals(Personality.normalize(p.personality));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(this, 6);
            row.addView(Ui.chip(this, name, on, v -> {
                p.personality = name;
                s.save();
                refreshPersonalityRow(p);
            }), lp);
        }
        android.widget.HorizontalScrollView hsv = new android.widget.HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.addView(row);
        personalityRow.addView(hsv);
        TextView desc = Ui.text(this, Personality.chat(p.personality).replace("性格：", ""),
                11.5f, Ui.SUB, false);
        desc.setPadding(0, Ui.dp(this, 8), 0, 0);
        personalityRow.addView(desc);
    }

    /* ---------------- 4 DSH 可选 ---------------- */

    private void stepDsh() {
        TextView t = Ui.text(this, "可选：看见 DSH 在忙什么", 22, Ui.TEXT, true);
        t.setTypeface(Ui.font(this));
        content.addView(t);
        TextView d = Ui.text(this,
                "只玩桌宠、聊天、语音、余额：不需要 DSHA，也不需要 dsh-pet。\n"
                        + "想同步 DSH 的思考/执行/完成状态，只需要安装同步插件；插件电脑和手机通用。",
                12, Ui.SUB, false);
        d.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 12));
        content.addView(d);

        LinearLayout pre = Ui.card(this);
        pre.addView(Ui.text(this, "同步前置", 14, Ui.WARN, true));
        pre.addView(Ui.text(this,
                "① 手机或电脑上运行 DSHA / DSH\n"
                        + "② 设置 → DSH 监听 → 导出 dsh-pet-sync，在 DSHA 里安装\n"
                        + "③ 重启 DSH Web，再让 App 自动探测本机或局域网 3921/3922",
                11.5f, Ui.SUB, false));
        pre.addView(Ui.button(this, "下载 DSHA", v ->
                openUrl("https://github.com/DSH-APP/DSHA/releases/latest")));
        pre.addView(Ui.button(this, "去安装 dsh-pet-sync 插件", v -> {
            Intent i = new Intent(this, SettingsActivity.class);
            i.putExtra("section", "dsh");
            startActivity(i);
        }));
        pre.addView(Ui.button(this, "DSH 官网 dsha.cc", v -> openUrl("https://dsha.cc")));
        content.addView(pre);

        LinearLayout dsh = Ui.card(this);
        LinearLayout dshRow = Ui.hbox(this);
        LinearLayout dshCol = Ui.vbox(this);
        dshCol.addView(Ui.text(this, "自动检测本地 DSH", 14, Ui.TEXT, true));
        dshCol.addView(Ui.text(this, "精准同步：思考 / 工作 / 整理 / 等待 / 成功 / 出错", 11, Ui.DIM, false));
        dshRow.addView(dshCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        dshSwitch = Ui.toggle(this, "", s.dshSync, c -> { s.dshSync = c; s.save(); });
        dshRow.addView(dshSwitch);
        dsh.addView(dshRow);

        LinearLayout actRow = Ui.hbox(this);
        LinearLayout actCol = Ui.vbox(this);
        actCol.addView(Ui.text(this, "状态变化时播动作", 13.5f, Ui.TEXT, true));
        actCol.addView(Ui.text(this, "六档状态变化时自动换动作", 10.5f, Ui.DIM, false));
        actRow.addView(actCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        dshActionSwitch = Ui.toggle(this, "", s.dshActionLink, c -> { s.dshActionLink = c; s.save(); });
        actRow.addView(dshActionSwitch);
        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actLp.topMargin = Ui.dp(this, 8);
        dsh.addView(actRow, actLp);

        dshStatus = Ui.text(this, "默认端口 3921（dsh-pet-sync 随 DSH 启动）", 11, Ui.SUB, false);
        dshStatus.setPadding(0, Ui.dp(this, 6), 0, 0);
        dsh.addView(dshStatus);
        dsh.addView(Ui.button(this, "🔍 自动探测并启用", v -> detectDsh()));
        content.addView(dsh);
    }

    private void detectDsh() {
        dshStatus.setTextColor(Ui.SUB);
        dshStatus.setText("正在探测 3921 / 3922 / 3923…");
        final String[] candidates = {
                "http://127.0.0.1:3921/pet-state",
                "http://127.0.0.1:3922/pet-state",
                "http://127.0.0.1:3923/pet-state"
        };
        new Thread(() -> {
            String hit = null, detail = "";
            for (String c : candidates) {
                try {
                    org.json.JSONObject o = DshSync.fetch(c, false);
                    hit = c;
                    detail = o.optString("pose", "?") + " · " + o.optString("tool", "");
                    break;
                } catch (Throwable ignored) {}
            }
            final String fh = hit, fd = detail;
            runOnUiThread(() -> {
                if (fh == null) {
                    dshStatus.setTextColor(Ui.BAD);
                    dshStatus.setText("没找到状态源；可以先跳过，之后在设置里再试");
                    return;
                }
                s.dshSync = true;
                s.dshUrl = fh;
                s.save();
                if (dshSwitch != null) dshSwitch.setChecked(true);
                dshStatus.setTextColor(Ui.GOOD);
                dshStatus.setText("✓ 已连接 " + fh + "（" + fd + "）");
            });
        }, "onboard-dsh").start();
    }

    /* ---------------- 5 教程 ---------------- */

    private void stepTutorial() {
        TextView t = Ui.text(this, "最后，学会这几招", 22, Ui.TEXT, true);
        t.setTypeface(Ui.font(this));
        content.addView(t);
        TextView d = Ui.text(this, "这些功能都在设置或宠物设置页面里，随时可以改。", 12, Ui.SUB, false);
        d.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 12));
        content.addView(d);

        tutorial("👆", "单击 / 双击", "摸头随机回应；双击反应更强");
        tutorial("🫳", "拖动 / 甩出", "弹簧跟手；快速甩会飞行、撞边反弹、落地 Q 弹");
        tutorial("🖐️", "长按 9 宫格", "对话 / 碎碎念 / 查余额 / 动作 / 投喂 / 弹弓小游戏 / 状态 / 设置 / 收起");
        tutorial("🎙️", "语音生成", "设置 → 语音生成：MiMo 音色/唱歌，或系统 TTS 离线朗读");
        tutorial("🎭", "性格与好感", "宠物设置给每只选性格；互动、聊天、AI 判断都会影响好感");
        tutorial("🖼️", "表情包", "设置 → 表情包：在线 Nekowhale 按需开启；我的表情支持 GIF、预览、主情绪和标签");
        tutorial("🧠", "长期记忆", "设置 → 聊天 → 长期记忆摘要；默认开启，让她记得之前聊过的事");
        tutorial("🌐", "联网信息", "设置 → 互动与提醒 → 联网信息；开启 Tavily 后可查实时新闻，也可每日简报");
        tutorial("🖱️", "鼠标右键", "鼠标操作时禁用长按，右键呼出菜单；触屏仍用长按");
        tutorial("⚙️", "快捷开关", "通知栏快捷开关可唤起/关闭主宠；锁屏时会静音暂停碎碎念");
        tutorial("🌙", "息屏显示", "外观 → 息屏/锁屏显示桌宠；默认关闭，避免 AOD 烧屏");

        TextView done = Ui.text(this,
                "之后想重看：设置 → 隐私与关于 → 重新查看首次引导。",
                11, Ui.DIM, false);
        done.setPadding(0, Ui.dp(this, 14), 0, 0);
        content.addView(done);
    }

    private void tutorial(String emoji, String title, String desc) {
        LinearLayout card = Ui.card(this);
        LinearLayout row = Ui.hbox(this);
        TextView e = Ui.text(this, emoji, 20, Ui.TEXT, false);
        e.setPadding(0, 0, Ui.dp(this, 10), 0);
        row.addView(e);
        LinearLayout col = Ui.vbox(this);
        col.addView(Ui.text(this, title, 13.5f, Ui.TEXT, true));
        TextView dd = Ui.text(this, desc, 11, Ui.DIM, false);
        dd.setPadding(0, Ui.dp(this, 2), 0, 0);
        col.addView(dd);
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(row);
        content.addView(card);
    }

    /* ---------------- 导航 ---------------- */

    private void next() {
        if (step == 2) saveAi();
        if (step == 3 || step == 4 || step == 5) s.save();
        if (step < TOTAL - 1) showStep(step + 1);
        else finishOnboarding(true);
    }

    private void openUrl(String url) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            Ui.toast(this, "没有可打开链接的浏览器");
        }
    }

    private void finishOnboarding(boolean wake) {
        saveAi();
        s.onboarded = true;
        s.enabled = true;
        s.save();
        if (wake) {
            try {
                if (PetAccessibilityService.isConnected()) {
                    PetAccessibilityService.showPet();
                } else if (Ui.canOverlay(this)) {
                    PetManager.get(this).start(this, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY);
                } else if (Ui.accessibilityEnabled(this)) {
                    Ui.toast(this, "无障碍已开启，回到桌面后桌宠会自动出现");
                } else {
                    Ui.toast(this, "还没有授予悬浮层权限，之后可在设置里开启");
                }
            } catch (Throwable ignored) {}
        }
        finish();
    }

    @Override public void onBackPressed() {
        if (step > 0) showStep(step - 1);
        else finishOnboarding(false);
    }
}
