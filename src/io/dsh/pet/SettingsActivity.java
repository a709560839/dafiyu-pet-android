package io.dsh.pet;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.text.TextUtils;
import android.os.BatteryManager;
import android.os.Environment;
import android.os.Bundle;
import android.os.Debug;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.os.SystemClock;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.URL;
import java.net.Socket;
import java.util.Enumeration;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import rikka.shizuku.Shizuku;

/** 设置：外观 / 物理 / 互动 / 模型 / 余额 / DSH 同步 / 多宠 / 隐私。 */
public final class SettingsActivity extends Activity {
    private SettingsStore s;
    private LinearLayout petsBox;
    private EditText apiBase, apiKey, model, persona, balanceUrl, balanceKey, fullBalance, dshUrl, foregroundBlock;
    private EditText ttsBase, ttsKey, ttsVoiceDesign, ttsStyle, ttsTest;
    private EditText webKeyInput, webBaseInput;
    private EditText dshChatUrlInput;
    private TextView dshChatStatus;
    private TextView updateStatus;
    private TextView updateButton;
    private String updateUrl;
    private TextView ttsStatus;
    private TextView chatStatus, balanceStatus, dshStatus;
    private Ui.Toggle dshSwitch;
    private final Map<String, TextView> dshActionLabels = new HashMap<>();
    private TextView sizeLabel, alphaLabel;
    private LinearLayout customMemeList;
    private LinearLayout customMemeFilterRow;
    private String customMemeFilter = "";
    private java.util.Set<String> pendingBackupSections = new java.util.HashSet<>();
    private String pendingBackupPetId = "";
    private LinearLayout dshSourceList;
    private LinearLayout customAnimList;
    private TextView deviceMemory, deviceNetwork, debugText;
    private final Handler roamDebugHandler = new Handler(Looper.getMainLooper());
    private final Runnable roamDebugTicker = new Runnable() {
        @Override public void run() {
            refreshRoamDebug();
            roamDebugHandler.postDelayed(this, 1000);
        }
    };
    private final Handler deviceHandler = new Handler(Looper.getMainLooper());
    private final Runnable deviceTicker = new Runnable() {
        @Override public void run() {
            updateDeviceDynamic();
            deviceHandler.postDelayed(this, 2000);
        }
    };
    private boolean dshOnly;
    private String sectionOnly;
    private ScrollView outerScroll;
    private final Shizuku.OnRequestPermissionResultListener shizukuListener =
            (requestCode, grantResult) -> {
                if (requestCode == REQ_SHIZUKU) runOnUiThread(this::recreate);
            };
    private static int restoreScrollY = -1;
    private static final int REQ_CUSTOM_MEME = 55;
    private static final int REQ_EXPORT_PLUGIN = 56;
    private static final int REQ_CUSTOM_ANIM = 57;
    private static final int REQ_SHIZUKU = 58;
    private static final int REQ_BACKUP_EXPORT = 60;
    private static final int REQ_BACKUP_IMPORT = 61;
    private static final int REQ_BACKUP_EXPORT_PET = 62;
    private static final String SYNC_PLUGIN_ASSET = "dsh-pet-sync-0.9.1.tgz";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        AppCtx.init(this);
        dshOnly = getIntent().getBooleanExtra("dsh_only", false);
        sectionOnly = getIntent().getStringExtra("section");
        if (dshOnly) sectionOnly = "dsh";
        PetConfig.get(this);
        s = SettingsStore.get(this);
        Ui.styleWindow(this);
        setContentView(build());
        if (restoreScrollY >= 0) {
            final int y = restoreScrollY;
            restoreScrollY = -1;
            if (outerScroll != null) outerScroll.post(() -> outerScroll.scrollTo(0, y));
        }
        try { Shizuku.addRequestPermissionResultListener(shizukuListener); } catch (Throwable ignored) {}
        PetManager.get(this).setOverlayVisible(true);
        PetManager.get(this).setUiMode("settings");
    }

    @Override protected void onPause() {
        super.onPause();
        PetManager.get(this).setOverlayVisible(true);
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        deviceHandler.removeCallbacks(deviceTicker);
        roamDebugHandler.removeCallbacks(roamDebugTicker);
        try { Shizuku.removeRequestPermissionResultListener(shizukuListener); } catch (Throwable ignored) {}
        PetManager.get(this).setOverlayVisible(true);
        try { PetManager.get(this).clearUiMode("settings"); } catch (Throwable ignored) {}
        try { PetManager.get(this).resumeAll(); } catch (Throwable ignored) {}
    }

    private View build() {
        LinearLayout outer = Ui.vbox(this);
        outer.setBackgroundColor(Ui.BG);

        LinearLayout bar = Ui.hbox(this);
        bar.setPadding(Ui.dp(this, 12), Ui.dp(this, 12) + Ui.statusBarH(this), Ui.dp(this, 12), Ui.dp(this, 6));
        TextView back = Ui.text(this, "‹", 28, Ui.TEXT, false);
        back.setGravity(Gravity.CENTER);
        back.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 12), Ui.dp(this, 4));
        back.setOnClickListener(v -> finish());
        bar.addView(back);
        TextView title = Ui.text(this, pageTitle(), 20, Ui.TEXT, true);
        title.setTypeface(Ui.font(this));
        bar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView saveTop = Ui.smallButton(this, "保存", v -> saveAll());
        bar.addView(saveTop);
        outer.addView(bar);

        ScrollView scroll = new ScrollView(this);
        outerScroll = scroll;
        scroll.setFillViewport(true);
        LinearLayout root = Ui.vbox(this);
        root.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 28));
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        outer.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        if (sectionOnly == null || sectionOnly.isEmpty()) {
            buildMainMenu(root);
        } else {
            switch (sectionOnly) {
                case "permissions": buildPermissions(root); break;
                case "appearance": buildAppearance(root); break;
                case "animations": buildCustomAnimations(root); break;
                case "behavior": buildBehavior(root); break;
                case "behavior_emotion": buildAffectionEmotion(root); break;
                case "tts": buildTts(root); break;
                case "physics": buildPhysics(root); break;
                case "model": buildModel(root); break;
                case "chat_realism": buildChatRealism(root); break;
                case "memes": buildCustomMemes(root); break;
                case "balance": buildBalance(root); break;
                case "pets": buildPets(root); break;
                case "about": buildAbout(root); break;
                case "debug": buildDebugOptions(root); break;
                case "debug_roam": buildRoamDebug(root); break;
                case "debug_tts": buildTtsDebug(root); break;
                case "debug_affection": buildAffectionDebug(root); break;
                case "debug_tokens": buildTokenDebug(root); break;
                case "device": buildDeviceInfo(root); break;
                case "dsh_chat": buildDshChat(root); break;
                case "dsh": default: buildDshPage(root); break;
            }
        }
        return outer;
    }

    private String pageTitle() {
        if (sectionOnly == null || sectionOnly.isEmpty()) return "设置";
        switch (sectionOnly) {
            case "permissions": return "权限与状态";
            case "appearance": return "桌宠外观";
            case "animations": return "自定义动画";
            case "behavior": return "互动与提醒";
            case "behavior_emotion": return "好感度与情绪";
            case "tts": return "语音生成";
            case "physics": return "物理拖动";
            case "model": return "对话模型";
            case "chat_realism": return "拟真对话";
            case "memes": return "表情包";
            case "balance": return "余额";
            case "dsh": return "DSH 监听";
            case "dsh_chat": return "DSH 联动";
            case "pets": return "宠物设置";
            case "debug": return "调试选项";
            case "debug_roam": return "漫游调试";
            case "debug_tts": return "语音链路调试";
            case "debug_affection": return "好感度结算调试";
            case "debug_tokens": return "Token 消耗统计";
            case "device": return "设备信息";
            case "about": return "隐私与关于";
            default: return "设置";
        }
    }

    private void openSection(String key) {
        startActivity(new Intent(this, SettingsActivity.class).putExtra("section", key));
    }

    private void buildMainMenu(LinearLayout root) {
        LinearLayout card = Ui.card(this);
        addMenuRow(card, "permissions", "权限与状态", "无障碍、悬浮窗、前台感知");
        card.addView(Ui.divider(this));
        addMenuRow(card, "appearance", "桌宠外观", "大小、透明度、点击穿透、随机动作");
        card.addView(Ui.divider(this));
        addMenuRow(card, "animations", "自定义动画", "外部 webm 优先，同名覆盖内置");
        card.addView(Ui.divider(this));
        addMenuRow(card, "behavior", "互动与提醒", "碎碎念、余额、通知、触摸间隔、快捷开关");
        card.addView(Ui.divider(this));
        addMenuRow(card, "tts", "语音生成", "MiMo-V2.5-TTS：把对话和碎碎念读出来");
        card.addView(Ui.divider(this));
        addMenuRow(card, "physics", "物理拖动", "重力、弹性、摩擦、甩抛、顶部反弹");
        card.addView(Ui.divider(this));
        addMenuRow(card, "model", "对话模型", "API、模型、深度思考、上下文、人设");
        root.addView(card);

        LinearLayout more = Ui.card(this);
        addMenuRow(more, "memes", "表情包", "Nekowhale 在线库 + 我的表情");
        more.addView(Ui.divider(this));
        addMenuRow(more, "balance", "余额", "DeepSeek 钱包查询");
        more.addView(Ui.divider(this));
        addMenuRow(more, "dsh", "DSH 监听（可选）", "状态同步、局域网、同步插件");
        more.addView(Ui.divider(this));
        addMenuRow(more, "pets", "宠物设置", "最多 3 只，位置与外观");
        more.addView(Ui.divider(this));
        addMenuRow(more, "debug", "调试选项", "漫游 / 语音链路 / 好感度结算");
        more.addView(Ui.divider(this));
        addMenuRow(more, "device", "设备信息", "型号、CPU、GPU、内存、网络、系统");
        more.addView(Ui.divider(this));
        addMenuRow(more, "about", "隐私与关于", "二创作者、免费声明、清除记忆");
        root.addView(more);
    }

    private void addMenuRow(LinearLayout card, String section, String title, String desc) {
        LinearLayout row = Ui.hbox(this);
        row.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        LinearLayout col = Ui.vbox(this);
        col.addView(Ui.text(this, title, 15, Ui.TEXT, true));
        col.addView(Ui.text(this, desc, 11.5f, Ui.DIM, false));
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView arrow = Ui.text(this, "›", 24, Ui.SUB, false);
        arrow.setGravity(Gravity.CENTER);
        arrow.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 4), 0);
        row.addView(arrow);
        row.setOnClickListener(v -> openSection(section));
        card.addView(row);
    }

    /* ---------------- 权限 ---------------- */

    private void buildPermissions(LinearLayout root) {
        root.addView(Ui.section(this, "权限与状态"));
        LinearLayout archCard = Ui.card(this);
        boolean is64 = android.os.Process.is64Bit();
        String osArch = System.getProperty("os.arch", "unknown");
        String abis = Build.SUPPORTED_ABIS == null || Build.SUPPORTED_ABIS.length == 0
                ? "unknown" : TextUtils.join(", ", Build.SUPPORTED_ABIS);
        archCard.addView(Ui.text(this, "App 运行架构", 14, Ui.TEXT, true));
        archCard.addView(Ui.text(this, (is64 ? "64 位" : "32 位") + " · " + osArch,
                18, Ui.ACCENT, true));
        archCard.addView(Ui.text(this, "当前进程位数：" + (is64 ? "64-bit" : "32-bit")
                + "\n系统支持 ABI：" + abis
                + "\n通用包会根据系统自动选择运行位数。", 11, Ui.DIM, false));
        root.addView(archCard);

        LinearLayout card = Ui.card(this);
        boolean acc = Ui.accessibilityEnabled(this) || PetAccessibilityService.isConnected();
        boolean ov = Ui.canOverlay(this);
        card.addView(Ui.text(this, "悬浮窗显示权限 · 二选一", 14, Ui.TEXT, true));
        card.addView(Ui.text(this, "无障碍和悬浮窗权限二选一即可，不需要两个都开。它们只用于创建桌宠悬浮层。",
                11.5f, Ui.DIM, false));
        card.addView(Ui.divider(this));
        card.addView(statusRow("♿ 无障碍服务", acc ? "已开启" : "未开启", acc,
                "去开启", v -> {
                    try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
                    catch (Throwable t) { Ui.toast(this, "打不开无障碍设置"); }
                }));
        card.addView(Ui.text(this, "用途：仅创建/维持桌宠悬浮层，不读取屏幕内容，不监听输入。",
                11, Ui.DIM, false));
        card.addView(Ui.divider(this));
        card.addView(statusRow("🪟 悬浮窗权限", ov ? "已授予" : "未授予", ov,
                "去授予", v -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:" + getPackageName())));
                    } catch (Throwable t) { Ui.toast(this, "打不开悬浮窗设置"); }
                }));
        card.addView(Ui.text(this, "用途：直接在其它 App 上方显示桌宠，不需要开启无障碍。",
                11, Ui.DIM, false));
        card.addView(Ui.text(this, "注意：仅开悬浮窗权限时，部分系统会把普通悬浮窗做半透明合成，App 无法保证完全不透明。"
                + "需要完整不透明度时请改用无障碍权限。", 11, Ui.WARN, false));
        root.addView(card);

        root.addView(Ui.section(this, "高级权限 · 可选（Shizuku / 开发中）"));
        LinearLayout shizukuCard = Ui.card(this);
        final String shizukuPkg = shizukuManagerPackage();
        boolean installed = shizukuPkg != null;
        boolean binder = false;
        boolean granted = false;
        try {
            binder = installed && Shizuku.pingBinder();
            granted = binder && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable ignored) {}
        final boolean fbinder = binder;
        final boolean fgranted = granted;
        String state = !installed ? "未安装" : (!fbinder ? "未运行/未连接" : (fgranted ? "已授权" : "未授权"));
        shizukuCard.addView(Ui.text(this, "Shizuku / Shevery", 14, Ui.TEXT, true));
        shizukuCard.addView(Ui.text(this, "高级功能开发中 · 暂未支持", 13, Ui.WARN, true));
        shizukuCard.addView(Ui.text(this,
                "目前仅显示安装/连接状态，作为后续能力预留；暂时不提供启动应用、执行命令等高级操作。",
                11.5f, Ui.DIM, false));
        shizukuCard.addView(statusRow("🦾 状态", state, fgranted,
                "查看", v -> {
                    if (!installed) {
                        Ui.toast(this, "未安装 Shizuku / Shevery");
                        return;
                    }
                    try {
                        Intent i = getPackageManager().getLaunchIntentForPackage(shizukuPkg);
                        if (i != null) { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i); }
                    } catch (Throwable t) { Ui.toast(this, "打不开 Shizuku / Shevery"); }
                }));
        shizukuCard.addView(Ui.text(this,
                "说明：Shizuku 只能做安卓本机设备级操作。不能控制电脑上的 DSH、不能替代 dsh:// 协议、不能实现跨端记忆同步。",
                11, Ui.DIM, false));
        shizukuCard.addView(Ui.text(this, "它是可选项；不使用 Shizuku 不影响桌宠、聊天、悬浮窗和动画。",
                11, Ui.DIM, false));
        root.addView(shizukuCard);
    }

    private void openSheveryPermission() {
        try {
            Intent i = new Intent("moe.shizuku.manager.intent.action.REQUEST_PERMISSION");
            i.setPackage("com.hamondev.shevery");
            i.putExtra("android.intent.extra.PACKAGE_NAME", getPackageName());
            i.putExtra("moe.shizuku.manager.intent.extra.PACKAGE_NAME", getPackageName());
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            try {
                Intent fallback = getPackageManager().getLaunchIntentForPackage("com.hamondev.shevery");
                if (fallback != null) { fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(fallback); }
            } catch (Throwable ignored) { Ui.toast(this, "打不开 Shevery"); }
        }
    }

    private void runShizukuTest() {
        if (!ShizukuShell.ready()) {
            Ui.toast(this, "Shizuku 未运行或未授权");
            return;
        }
        Ui.toast(this, "正在通过 Shizuku 执行…");
        new Thread(() -> {
            String out = ShizukuShell.run("id");
            runOnUiThread(() -> showShizukuResult("Shizuku 执行结果", out));
        }, "shizuku-test").start();
    }

    private void runShizukuDsha() {
        if (!ShizukuShell.ready()) {
            Ui.toast(this, "Shizuku 未运行或未授权");
            return;
        }
        Ui.toast(this, "正在尝试前置 DSHA…");
        new Thread(() -> {
            String out = ShizukuShell.run("am start -n com.dsh.client/com.deepseekharness.app.ui.MainActivity");
            runOnUiThread(() -> showShizukuResult("前置 DSHA", out));
        }, "shizuku-dsha").start();
    }

    private void showShizukuResult(String title, String text) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(text == null || text.isEmpty() ? "没有输出" : text)
                .setPositiveButton("知道了", null)
                .show();
    }

    private String shizukuManagerPackage() {
        if (isPackageInstalled("com.hamondev.shevery")) return "com.hamondev.shevery";
        if (isPackageInstalled("moe.shizuku.privileged.api")) return "moe.shizuku.privileged.api";
        return null;
    }

    private boolean isPackageInstalled(String pkg) {
        try { getPackageManager().getPackageInfo(pkg, 0); return true; }
        catch (Throwable t) { return false; }
    }

    private LinearLayout statusRow(String title, String state, boolean ok, String btn, View.OnClickListener l) {
        LinearLayout row = Ui.hbox(this);
        row.addView(Ui.text(this, title, 14, Ui.TEXT, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView st = Ui.text(this, state, 12.5f, ok ? Ui.GOOD : Ui.WARN, true);
        row.addView(st);
        TextView b = Ui.smallButton(this, btn, l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = Ui.dp(this, 8);
        row.addView(b, lp);
        return row;
    }

    /* ---------------- 外观 ---------------- */

    private void buildAppearance(LinearLayout root) {
        root.addView(Ui.section(this, "桌宠外观"));
        LinearLayout card = Ui.card(this);
        card.addView(switchRow("显示桌宠", "关掉后悬浮层会收起，点主界面可再唤醒", s.enabled, v -> {
            s.enabled = v;
            s.save();
            applyAppearanceLive();
        }));
        card.addView(Ui.divider(this));
        sizeLabel = Ui.text(this, "", 12, Ui.SUB, false);
        card.addView(sizeLabel);
        card.addView(Ui.slider(this, "默认大小", 92, Ui.maxPetDp(this), s.sizeDp, " dp", v -> {
            s.sizeDp = v;
            sizeLabel.setText("当前：" + v + " dp（可在长按菜单里调）");
            s.save();
            applyAppearanceLive();
        }));
        alphaLabel = Ui.text(this, "", 12, Ui.SUB, false);
        card.addView(alphaLabel);
        card.addView(Ui.slider(this, "不透明度", 40, 100, Math.round(s.alpha * 100f / 255f), "%", v -> {
            s.alpha = Math.round(v * 255f / 100f);
            alphaLabel.setText("当前：" + v + "%");
            s.save();
            applyAppearanceLive();
        }));
        sizeLabel.setText("当前：" + s.sizeDp + " dp（可在长按菜单里调）");
        alphaLabel.setText("当前：" + Math.round(s.alpha * 100f / 255f) + "%");
        card.addView(Ui.text(this, "仅悬浮窗权限时，部分系统会把普通悬浮窗做半透明合成；无障碍悬浮层可保持设置的不透明度。",
                10.5f, Ui.DIM, false));
        card.addView(Ui.divider(this));
        card.addView(switchRow("息屏/锁屏显示桌宠", "关闭后息屏/锁屏自动隐藏；悬浮窗和无障碍权限都生效",
                s.showOnAod, v -> {
                    s.showOnAod = v;
                    s.save();
                }));
        card.addView(switchRow("拖到右上角收纳", "关闭后拖动不再触发右上角收纳；悬浮菜单收纳仍然可用",
                s.dragStashEnabled, v -> {
                    s.dragStashEnabled = v;
                    s.save();
                }));
        card.addView(Ui.divider(this));
        card.addView(switchRow("减少动效", "跳过 Q 弹挤压和动画淡入，适合晕动敏感", s.reducedMotion, v -> {
            s.reducedMotion = v;
            s.save();
            applyAppearanceLive();
        }));
        card.addView(switchRow("点击穿透", "开启后宠物不挡触摸，但也不能点它", s.passthrough, v -> {
            s.passthrough = v;
            s.save();
            applyAppearanceLive();
        }));
        card.addView(switchRow("随机动作", "待机时按 dsh-pet 原版权重随机播动画", s.randomActions, v -> {
            s.randomActions = v;
            s.save();
            applyAppearanceLive();
        }));
        root.addView(card);
    }

    private void buildAffectionEmotion(LinearLayout root) {
        root.addView(Ui.section(this, "好感度与情绪"));
        LinearLayout relation = Ui.card(this);
        relation.addView(Ui.text(this, "长期关系", 15, Ui.TEXT, true));
        relation.addView(switchRow("好感度系统", "按互动加减分，档位会注入对话语气；关闭则保留旧累计", s.affectionSystem,
                v -> {
                    s.affectionSystem = v;
                    if (v) {
                        for (SettingsStore.PetSpec p : s.pets) p.affection = Affection.clamp(p.affection);
                    }
                    s.save();
                }));
        relation.addView(Ui.text(this, "正向好感上限：每天 +15、每小时 +6；负向扣分不受此限制。",
                11, Ui.WARN, false));
        relation.addView(Ui.text(this, "好感度判断方式", 13, Ui.TEXT, true));
        LinearLayout judgeRow = Ui.hbox(this);
        boolean aiMode = "ai".equals(s.affectionJudgeMode);
        judgeRow.addView(Ui.chip(this, "本地关键词", !aiMode, v -> setAffectionJudgeMode("local")));
        judgeRow.addView(Ui.chip(this, "AI 云端", aiMode, v -> setAffectionJudgeMode("ai")));
        relation.addView(judgeRow);
        relation.addView(Ui.text(this, aiMode
                        ? "云端：本地关键词没判断出来时，才发一次最多 4 token 的小请求；辱骂/夸奖直接结算。"
                        : "本地：只用内置关键词判断，不消耗 token。",
                11, Ui.DIM, false));
        relation.addView(Ui.text(this, "情绪系统开启后，聊天中的关键词/AI 好感判断会自动暂停，避免和即时情绪重复扣分。",
                11, Ui.DIM, false));
        root.addView(relation);

        LinearLayout emotion = Ui.card(this);
        emotion.addView(Ui.text(this, "即时情绪", 15, Ui.TEXT, true));
        emotion.addView(switchRow("情绪系统（即时情绪）", "开启后聊天按当前情绪回应；好感由情绪反哺和互动结算",
                s.emotionEnabled, v -> {
                    s.emotionEnabled = v;
                    if (v) EmotionTabooPool.ensureForAll(s);
                    s.save();
                }));
        emotion.addView(switchRow("情绪增强（P1）", "开启每日心境、情绪表情、自定义敏感度和禁忌词",
                s.emotionP1Enabled, v -> {
                    s.emotionP1Enabled = v;
                    if (v) EmotionTabooPool.ensureForAll(s);
                    s.save();
                }));
        emotion.addView(switchRow("情绪影响碎碎念", "关闭后碎碎念仍受性格/好感影响，但不吃当前即时情绪",
                s.emotionAffectWhisper, v -> {
                    s.emotionAffectWhisper = v;
                    s.save();
                }));
        emotion.addView(switchRow("隐藏对话框情绪 UI", "隐藏完整聊天和悬浮聊天里的情绪表情/心境；多宠和调试页仍可见",
                s.hideEmotionUi, v -> {
                    s.hideEmotionUi = v;
                    s.save();
                }));
        emotion.addView(Ui.text(this, "情绪判断方式", 13, Ui.TEXT, true));
        LinearLayout ejudge = Ui.hbox(this);
        boolean eai = "ai".equals(s.emotionJudgeMode);
        ejudge.addView(Ui.chip(this, "本地规则", !eai, v -> setEmotionJudgeMode("local")));
        ejudge.addView(Ui.chip(this, "AI 云端", eai, v -> setEmotionJudgeMode("ai")));
        emotion.addView(ejudge);
        emotion.addView(Ui.text(this, eai
                        ? "云端：情绪模糊时最多 30 token；禁忌候选再发一次 1 token 确认。像“你家人真可爱”这种明显夸奖会本地跳过。"
                        : "本地：关键词规则判断，不消耗 token；禁忌只在负面语境触发。",
                11, Ui.DIM, false));
        emotion.addView(Ui.text(this, "情绪会随对话衰减，道歉可安抚；禁忌会直接扣好感。"
                + "与旧聊天关键词扣分互斥，不会重复结算。", 11, Ui.WARN, false));
        root.addView(emotion);
    }

    private void buildTts(LinearLayout root) {
        boolean mimo = !"system".equals(s.ttsEngine);
        boolean design = "mimo-v2.5-tts-voicedesign".equals(s.ttsModel);
        root.addView(Ui.section(this, mimo ? "语音生成 · MiMo-V2.5-TTS" : "语音生成 · 系统 TTS"));
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, mimo
                        ? "使用 MiMo-V2.5-TTS 把宠物的话生成语音。API Key 只保存在本机。"
                        : "使用手机系统自带的 TTS 引擎朗读，不需要 API Key。",
                11.5f, Ui.DIM, false));
        card.addView(switchRow("启用语音生成", "关闭后不请求 TTS，也不播报；自动唱歌还需要打开下面两项", s.ttsEnabled, v -> {
            s.ttsEnabled = v; s.save();
        }));
        card.addView(switchRow("自动朗读对话回复", "聊天回复生成后自动读出来", s.ttsAutoChat, v -> {
            s.ttsAutoChat = v; s.save();
        }));
        card.addView(switchRow("自动朗读碎碎念", "自动碎碎念生成后读出来", s.ttsAutoWhisper, v -> {
            s.ttsAutoWhisper = v; s.save();
        }));
        card.addView(Ui.divider(this));
        card.addView(Ui.text(this, "语音引擎", 13, Ui.TEXT, true));
        LinearLayout engineRow = Ui.hbox(this);
        engineRow.addView(Ui.chip(this, "MiMo 在线", mimo, v -> setTtsEngine("mimo")));
        engineRow.addView(Ui.chip(this, "系统 TTS", !mimo, v -> setTtsEngine("system")));
        card.addView(engineRow);
        card.addView(Ui.text(this, mimo
                        ? "MiMo 支持音色、风格标签和好感度语气联动。"
                        : "系统 TTS 离线可用，但只有系统音色；不使用 MiMo 音色/标签，好感度语气联动仅在 MiMo 下生效。",
                11, mimo ? Ui.DIM : Ui.WARN, false));
        card.addView(Ui.divider(this));
        if (mimo) {
            card.addView(Ui.label(this, "API 地址"));
            ttsBase = Ui.input(this, "https://api.xiaomimimo.com/v1", s.ttsBase, InputType.TYPE_CLASS_TEXT);
            card.addView(ttsBase);
            card.addView(Ui.label(this, "API Key"));
            ttsKey = Ui.input(this, "sk-…", s.ttsKey,
                    InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            card.addView(ttsKey);
            card.addView(Ui.label(this, "模型"));
            LinearLayout modelRow = Ui.hbox(this);
            modelRow.addView(Ui.chip(this, "预置音色", !design, v -> setTtsModel("mimo-v2.5-tts")));
            modelRow.addView(Ui.chip(this, "文本设计音色", design, v -> setTtsModel("mimo-v2.5-tts-voicedesign")));
            card.addView(modelRow);
            card.addView(Ui.text(this, design
                    ? "文本设计音色：用文字描述生成音色；不支持唱歌、预置音色和音色复刻。"
                    : "预置音色：支持唱歌和音色列表；不支持文本设计音色。", 11, design ? Ui.WARN : Ui.DIM, false));
            card.addView(Ui.button(this, "申请 MiMo API Key / 控制台", v -> openUrl("https://mimo.mi.com/")));
            card.addView(switchRow("好感/情绪影响语音", "开启后，好感度和即时情绪会改变语气；关闭则只保留性格和风格",
                    s.ttsAffectEnabled, v -> { s.ttsAffectEnabled = v; s.save(); }));
            if (design) {
                card.addView(Ui.label(this, "音色设计描述（必填，放进 user message）"));
                ttsVoiceDesign = Ui.input(this, "动漫女声，音色清亮，略带笑意，语速稍快",
                        s.ttsVoiceDesign, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                ttsVoiceDesign.setMinLines(3);
                ttsVoiceDesign.setGravity(Gravity.TOP);
                card.addView(ttsVoiceDesign);
            } else {
                card.addView(Ui.label(this, "音色"));
                card.addView(Ui.button(this, "音色：" + s.ttsVoice + "  ›", v -> showTtsVoicePicker()));
                card.addView(switchRow("允许自动唱歌（仅 MiMo）", "AI 判断是否在要求唱歌；只有消息带“唱”字才请求，max_tokens=1",
                        s.ttsSinging, v -> { s.ttsSinging = v; s.save(); }));
            }
            card.addView(Ui.label(this, design ? "表演要求（可选，放进 user message）" : "风格指令（放进 user message）"));
            ttsStyle = Ui.input(this, "10-12岁少女，语气元气活泼，还有点小傲娇。", s.ttsStyle,
                    InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            ttsStyle.setMinLines(2);
            ttsStyle.setGravity(Gravity.TOP);
            card.addView(ttsStyle);
            card.addView(Ui.button(this, "恢复默认音色描述和表演要求", v -> {
                showDangerConfirm("恢复默认语音设置？",
                        "音色设计描述和表演要求会恢复默认，当前修改会丢失。",
                        "确认恢复", () -> {
                            s.ttsVoiceDesign = SettingsStore.DEFAULT_TTS_VOICE_DESIGN;
                            s.ttsStyle = SettingsStore.DEFAULT_TTS_STYLE;
                            s.save();
                            if (ttsVoiceDesign != null) ttsVoiceDesign.setText(s.ttsVoiceDesign);
                            if (ttsStyle != null) ttsStyle.setText(s.ttsStyle);
                            Ui.toast(this, "已恢复默认语音设置");
                        });
            }));
            card.addView(Ui.divider(this));
        }
        card.addView(Ui.label(this, "测试文本"));
        ttsTest = Ui.input(this, "你好呀，我是蓝毛小女仆。", "你好呀，我是蓝毛小女仆。", InputType.TYPE_CLASS_TEXT);
        card.addView(ttsTest);
        card.addView(Ui.button(this, "▶ 测试语音", v -> {
            readTexts();
            s.save();
            ttsStatus.setText("正在生成语音…");
            TtsClient.speak(this, s.selectedPet, ttsTest.getText() == null ? "" : ttsTest.getText().toString(),
                    (ok, msg) -> {
                        if (ttsStatus == null) return;
                        ttsStatus.setTextColor(ok ? Ui.GOOD : Ui.BAD);
                        ttsStatus.setText((ok ? "✓ " : "✗ ") + msg);
                    });
        }));
        ttsStatus = Ui.text(this, "未测试", 11.5f, Ui.SUB, false);
        card.addView(ttsStatus);
        if (mimo) {
            if (!design) {
                card.addView(Ui.text(this, "唱歌需要同时满足：启用语音生成 + 自动朗读对话回复 + 允许自动唱歌 + MiMo 在线。",
                        11, Ui.WARN, false));
            }
            card.addView(Ui.text(this, s.ttsAffectEnabled
                            ? "好感度/情绪会以自然语言表演要求注入；不会把标签文字念出来。"
                            : "好感度/情绪语音联动已关闭，只保留性格和表演要求。",
                    11, Ui.ACCENT, false));
            card.addView(Ui.text(this, "MiMo 接口：POST /chat/completions；stream=true；"
                    + "model=" + s.ttsModel + "；audio.format=pcm16。", 10.5f, Ui.DIM, false));
        } else {
            card.addView(Ui.text(this, "系统 TTS 只读文字，不支持 MiMo 的音色、标签、唱歌和好感度语气联动。",
                    11, Ui.WARN, false));
        }
        root.addView(card);
    }

    private void setEmotionJudgeMode(String mode) {
        s.emotionJudgeMode = mode;
        s.save();
        recreate();
    }

    private void setAffectionJudgeMode(String mode) {
        s.affectionJudgeMode = mode;
        s.affectionAiJudge = "ai".equals(mode);
        s.save();
        recreate();
    }

    private void setTtsModel(String model) {
        s.ttsModel = model;
        if ("mimo-v2.5-tts-voicedesign".equals(model)) s.ttsSinging = false;
        s.save();
        recreate();
    }

    private void setTtsEngine(String engine) {
        s.ttsEngine = engine;
        s.save();
        recreate();
    }

    private void showPersonalityPicker(SettingsStore.PetSpec pet) {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.vbox(this);
        box.setBackground(Ui.round(Ui.BG2, 20, Ui.LINE, 1));
        box.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14));
        LinearLayout titleRow = Ui.hbox(this);
        titleRow.addView(Ui.text(this, "选择性格 · " + pet.name, 16, Ui.TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = Ui.text(this, "✕", 20, Ui.SUB, false);
        close.setGravity(Gravity.CENTER);
        close.setOnClickListener(v -> dialog.dismiss());
        titleRow.addView(close);
        box.addView(titleRow);
        for (String name : Personality.NAMES) {
            boolean checked = name.equals(Personality.normalize(pet.personality));
            LinearLayout row = Ui.hbox(this);
            row.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
            row.setBackground(Ui.round(checked ? 0x221F8AFF : 0x00000000, 12,
                    checked ? 0x661F8AFF : 0x00000000, 1));
            LinearLayout col = Ui.vbox(this);
            col.addView(Ui.text(this, name, 14, checked ? Ui.ACCENT : Ui.TEXT, true));
            String pdesc = "自定义".equals(name)
                    ? "写一段自己的性格，完全按你的设定来"
                    : Personality.chat(name).replace("性格：", "");
            col.addView(Ui.text(this, pdesc, 10.5f, Ui.DIM, false));
            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(Ui.text(this, checked ? "✓" : "", 16, Ui.ACCENT, true));
            row.setOnClickListener(v -> {
                pet.personality = name;
                s.save();
                dialog.dismiss();
                buildPetRows();
            });
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = Ui.dp(this, 6);
            box.addView(row, rlp);
        }
        box.addView(Ui.button(this, "取消", v -> dialog.dismiss()));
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

    private void showTtsVoicePicker() {
        final String[] voiceList = {"冰糖", "茉莉", "苏打", "白桦", "Mia", "Chloe", "Milo", "Dean"};
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.vbox(this);
        box.setBackground(Ui.round(Ui.BG2, 20, Ui.LINE, 1));
        box.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14));
        LinearLayout titleRow = Ui.hbox(this);
        titleRow.addView(Ui.text(this, "选择 MiMo 音色", 16, Ui.TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = Ui.text(this, "✕", 20, Ui.SUB, false);
        close.setGravity(Gravity.CENTER);
        close.setOnClickListener(v -> dialog.dismiss());
        titleRow.addView(close);
        box.addView(titleRow);
        for (String voice : voiceList) {
            boolean checked = voice.equals(s.ttsVoice);
            LinearLayout row = Ui.hbox(this);
            row.setPadding(Ui.dp(this, 10), Ui.dp(this, 11), Ui.dp(this, 10), Ui.dp(this, 11));
            row.setBackground(Ui.round(checked ? 0x221F8AFF : 0x00000000, 12,
                    checked ? 0x661F8AFF : 0x00000000, 1));
            row.addView(Ui.text(this, voice, 14, checked ? Ui.ACCENT : Ui.TEXT, true),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(Ui.text(this, checked ? "✓" : "", 16, Ui.ACCENT, true));
            row.setOnClickListener(v -> {
                s.ttsVoice = voice;
                s.save();
                dialog.dismiss();
                recreate();
            });
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = Ui.dp(this, 6);
            box.addView(row, rlp);
        }
        box.addView(Ui.button(this, "取消", v -> dialog.dismiss()));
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

    /* ---------------- 互动 ---------------- */

    private void buildBehavior(LinearLayout root) {
        boolean acc = Ui.accessibilityEnabled(this) || PetAccessibilityService.isConnected();
        if (!acc && s.foregroundSense) {
            s.foregroundSense = false;
            s.save();
        }
        root.addView(Ui.section(this, "互动与提醒"));
        LinearLayout card = Ui.card(this);
        addMenuRow(card, "behavior_emotion", "好感度与情绪", "长期好感、即时情绪、P1、判断方式");
        card.addView(Ui.divider(this));
        card.addView(switchRow("饱腹感系统", "关闭后不消耗饥饿，投喂不受饥饿/虚弱影响；食物口味、积分和投喂好感仍保留",
                s.hungerEnabled, v -> {
                    s.hungerEnabled = v;
                    s.save();
                }));
        card.addView(Ui.divider(this));
        // 两个漫游开关互斥：打开一个自动关掉另一个
        if (s.disableAutoMove && s.roamGuarantee) {
            s.roamGuarantee = false;
            s.save();
        }
        final Ui.Toggle[] roamSw = new Ui.Toggle[1];
        final Ui.Toggle[] moveSw = new Ui.Toggle[1];
        LinearLayout roamRow = switchRow("漫游保底",
                "随机动作长时间没抽到移动时，约一分钟自动漫游一次；打开会自动关闭「禁止自动移动」",
                s.roamGuarantee, v -> {
                    s.roamGuarantee = v;
                    if (v && s.disableAutoMove) {
                        s.disableAutoMove = false;
                        if (moveSw[0] != null) moveSw[0].setChecked(false);
                    }
                    s.save();
                    PetManager.get(this).applySettings();
                });
        card.addView(roamRow);
        LinearLayout moveRow = switchRow("禁止自动移动",
                "桌宠不再自动漫游走动，手动拖动和甩飞不受影响；打开会自动关闭「漫游保底」",
                s.disableAutoMove, v -> {
                    s.disableAutoMove = v;
                    if (v && s.roamGuarantee) {
                        s.roamGuarantee = false;
                        if (roamSw[0] != null) roamSw[0].setChecked(false);
                    }
                    s.save();
                    PetManager.get(this).applySettings();
                });
        card.addView(moveRow);
        roamSw[0] = toggleInRow(roamRow);
        moveSw[0] = toggleInRow(moveRow);
        card.addView(switchRow("双击打开悬浮聊天", "双击桌宠直接在当前屏幕弹出悬浮聊天窗；发送后保持打开并即时显示回复",
                s.doubleTapChat, v -> {
                    s.doubleTapChat = v;
                    s.save();
                }));
        card.addView(switchRow("长按直接打开聊天页面", "开启后长按桌宠直接进入对话页；关闭时长按仍是九宫格菜单",
                s.longPressChat, v -> {
                    s.longPressChat = v;
                    s.save();
                }));
        card.addView(switchRow("通话时收起桌宠", "打电话或微信语音/视频通话时彻底收起桌宠，通话结束自动恢复",
                s.hideOnCall, v -> {
                    s.hideOnCall = v;
                    s.save();
                    PetManager.get(this).applySettings();
                }));
        card.addView(switchRow("自动碎碎念", "按间隔调用模型说一句（只在到点时才请求）", s.whisperEnabled, v -> s.whisperEnabled = v));
        card.addView(Ui.slider(this, "碎碎念间隔", 60, 1800, Math.max(60, Math.min(1800, s.whisperSec)), " 秒",
                v -> s.whisperSec = v));
        card.addView(Ui.divider(this));
        card.addView(switchRow("自动查余额", "按间隔刷新余额并播档位动画", s.balanceAuto, v -> s.balanceAuto = v));
        card.addView(Ui.slider(this, "余额刷新间隔", 300, 3600, Math.max(300, Math.min(3600, s.balanceSec)), " 秒",
                v -> s.balanceSec = v));
        card.addView(Ui.divider(this));
        if (acc) {
            card.addView(switchRow("前台应用感知", "切到别的 App 时她说一句话；只读包名/应用名", s.foregroundSense,
                    v -> s.foregroundSense = v));
            card.addView(switchRow("应用感知随机台词", "按应用名/包名随机换话；关闭后使用固定台词", s.foregroundVaried,
                    v -> s.foregroundVaried = v));
            card.addView(switchRow("用对话模型感知应用", "未知应用首次生成 3 条台词并缓存；同应用 7 天内不再请求", s.foregroundAi,
                    v -> s.foregroundAi = v));
            card.addView(Ui.smallButton(this, "清空应用台词缓存", v -> {
                AppLineCache.clear(this);
                Ui.toast(this, "已清空应用台词缓存");
            }));
            card.addView(switchRow("屏蔽系统应用", "桌面、系统设置、输入法等系统应用不触发说话", s.foregroundBlockSystem,
                    v -> s.foregroundBlockSystem = v));
            TextView pickBlocked = Ui.smallButton(this, "＋ 选择要屏蔽的应用", v -> pickBlockedApps());
            LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pblp.topMargin = Ui.dp(this, 4);
            card.addView(pickBlocked, pblp);
            foregroundBlock = input(card, "自定义屏蔽包名", "每行一个包名，例如 com.tencent.mm", s.foregroundBlockList,
                    InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            foregroundBlock.setMinLines(2);
        } else {
            card.addView(switchRow("前台应用感知", "仅无障碍权限可开启；未开启时此功能禁用", false, v -> {}, false));
            card.addView(Ui.text(this, "当前没有无障碍权限，应用感知不会运行。授予后返回本页即可开启。",
                    11, Ui.WARN, false));
            card.addView(Ui.button(this, "去开启无障碍权限", v -> {
                try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
                catch (Throwable t) { Ui.toast(this, "打不开无障碍设置"); }
            }));
        }
        card.addView(switchRow("点击音效", "点桌宠时播放短音效；素材来自 dsh-pet 0.4.13", s.clickSoundEnabled,
                v -> s.clickSoundEnabled = v));
        card.addView(switchRow("系统通知", "窗口不在前台时，对话回复/失败会发通知", s.notifications, v -> s.notifications = v));
        card.addView(Ui.text(this, "锁屏/息屏时会自动暂停碎碎念、自动余额和语音，亮屏后恢复。",
                11, Ui.DIM, false));
        card.addView(Ui.slider(this, "单次触摸间隔", 100, 1000, s.touchIntervalMs, " ms", v -> s.touchIntervalMs = v));
        card.addView(Ui.text(this, "两次单次触摸之间的最小间隔；间隔内的点击会全部忽略。双击需要把间隔调到 100–200ms 左右。", 11, Ui.DIM, false));
        TextView addTile = Ui.smallButton(this, "＋ 添加到系统快捷开关", v -> addQuickTile());
        LinearLayout.LayoutParams atlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        atlp.topMargin = Ui.dp(this, 8);
        card.addView(addTile, atlp);
        card.addView(Ui.text(this, "添加后下拉通知栏 → 编辑快捷开关，就能一键唤醒桌宠，不用打开 App。", 11, Ui.DIM, false));
        root.addView(card);

        LinearLayout web = Ui.card(this);
        web.addView(Ui.text(this, "联网信息 · 可选", 14, Ui.TEXT, true));
        web.addView(Ui.text(this, "让桌宠知道今天发生什么。使用 Tavily 搜索 API；只有开启后才会联网。",
                11.5f, Ui.DIM, false));
        web.addView(switchRow("联网搜索", "问新闻/实时信息时检索网页摘要，再把结果交给模型", s.webSearchEnabled,
                v -> {
                    s.webSearchEnabled = v;
                    s.save();
                    recreate();
                }));
        if (s.webSearchEnabled) {
            web.addView(Ui.text(this, "搜索服务：Tavily（也可填兼容的 /search 接口）", 11, Ui.SUB, false));
            web.addView(Ui.label(this, "Tavily API Key"));
            webKeyInput = Ui.input(this, "tvly-…", s.webSearchKey,
                    InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            web.addView(webKeyInput);
            web.addView(Ui.label(this, "搜索接口"));
            webBaseInput = Ui.input(this, "https://api.tavily.com/search", s.webSearchBase, InputType.TYPE_CLASS_TEXT);
            web.addView(webBaseInput);
            web.addView(switchRow("每日新闻简报", "每天第一次对话时拉一次今日热点并缓存；会产生一次搜索费用", s.dailyBriefEnabled,
                    v -> {
                        s.dailyBriefEnabled = v;
                        s.save();
                    }));
            web.addView(Ui.text(this, "隐私：搜索词会发给所选搜索服务；不会上传聊天记录或应用列表。",
                    10.5f, Ui.WARN, false));
        }
        root.addView(web);
    }

    private static final class AppEntry {
        final String label;
        final String pkg;
        final Bitmap icon;
        AppEntry(String label, String pkg, Bitmap icon) {
            this.label = label;
            this.pkg = pkg;
            this.icon = icon;
        }
    }

    private Bitmap appIcon(Drawable d, int sizePx) {
        try {
            Bitmap bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bmp);
            d.setBounds(0, 0, sizePx, sizePx);
            d.draw(canvas);
            return bmp;
        } catch (Throwable t) {
            return null;
        }
    }

    private void pickBlockedApps() {
        try {
            PackageManager pm = getPackageManager();
            Intent main = new Intent(Intent.ACTION_MAIN);
            main.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> apps = pm.queryIntentActivities(main, 0);
            List<AppEntry> entries = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            int iconSize = Ui.dp(this, 36);
            for (ResolveInfo ri : apps) {
                if (ri.activityInfo == null) continue;
                String pkg = ri.activityInfo.packageName;
                if (pkg.equals(getPackageName()) || seen.contains(pkg)) continue;
                seen.add(pkg);
                String label = String.valueOf(ri.loadLabel(pm));
                Drawable d = null;
                try { d = ri.loadIcon(pm); } catch (Throwable ignored) {}
                entries.add(new AppEntry(label, pkg, d == null ? null : appIcon(d, iconSize)));
            }
            if (entries.isEmpty()) { Ui.toast(this, "没有可选择的启动应用"); return; }
            Collections.sort(entries, (a, b) -> a.label.compareToIgnoreCase(b.label));

            String current = foregroundBlock == null || foregroundBlock.getText() == null
                    ? "" : foregroundBlock.getText().toString();
            final Set<String> selected = new HashSet<>();
            for (AppEntry e : entries) if (current.contains(e.pkg)) selected.add(e.pkg);

            Dialog dialog = new Dialog(this);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            LinearLayout root = Ui.vbox(this);
            root.setBackground(Ui.round(Ui.BG2, 20, Ui.LINE, 1));
            root.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14));

            LinearLayout titleRow = Ui.hbox(this);
            titleRow.addView(Ui.text(this, "选择要屏蔽的应用", 16, Ui.TEXT, true),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView close = Ui.text(this, "✕", 20, Ui.SUB, false);
            close.setGravity(Gravity.CENTER);
            close.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 4), 0);
            close.setOnClickListener(v -> dialog.dismiss());
            titleRow.addView(close);
            root.addView(titleRow);
            root.addView(Ui.text(this, "选中后加入屏蔽列表；带图标的都是已安装应用。",
                    11.5f, Ui.DIM, false));

            EditText search = Ui.input(this, "搜索应用名或包名", "", InputType.TYPE_CLASS_TEXT);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = Ui.dp(this, 8);
            root.addView(search, slp);

            ScrollView scroll = new ScrollView(this);
            LinearLayout list = Ui.vbox(this);
            scroll.addView(list);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            llp.topMargin = Ui.dp(this, 6);
            root.addView(scroll, llp);

            final Runnable[] rebuild = new Runnable[1];
            rebuild[0] = () -> {
                list.removeAllViews();
                String q = search.getText() == null ? "" : search.getText().toString().trim().toLowerCase();
                for (AppEntry e : entries) {
                    if (!q.isEmpty() && !e.label.toLowerCase().contains(q)
                            && !e.pkg.toLowerCase().contains(q)) continue;
                    LinearLayout row = Ui.hbox(this);
                    row.setPadding(Ui.dp(this, 8), Ui.dp(this, 7), Ui.dp(this, 8), Ui.dp(this, 7));
                    row.setBackground(Ui.round(selected.contains(e.pkg) ? 0x221F8AFF : 0x00000000, 12,
                            selected.contains(e.pkg) ? 0x661F8AFF : 0x00000000, 1));
                    ImageView icon = new ImageView(this);
                    if (e.icon != null) icon.setImageBitmap(e.icon);
                    LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(iconSize, iconSize);
                    ilp.rightMargin = Ui.dp(this, 10);
                    row.addView(icon, ilp);
                    LinearLayout col = Ui.vbox(this);
                    col.addView(Ui.text(this, e.label, 13.5f, Ui.TEXT, true));
                    col.addView(Ui.text(this, e.pkg, 10, Ui.DIM, false));
                    row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    TextView check = Ui.text(this, selected.contains(e.pkg) ? "✓" : "○",
                            18, selected.contains(e.pkg) ? Ui.ACCENT : Ui.DIM, true);
                    check.setGravity(Gravity.CENTER);
                    check.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 2), 0);
                    row.addView(check);
                    row.setOnClickListener(v -> {
                        if (selected.contains(e.pkg)) selected.remove(e.pkg);
                        else selected.add(e.pkg);
                        rebuild[0].run();
                    });
                    list.addView(row);
                }
                if (list.getChildCount() == 0) {
                    list.addView(Ui.text(this, "没有匹配的应用", 12, Ui.DIM, false));
                }
            };
            rebuild[0].run();
            search.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
                @Override public void onTextChanged(CharSequence c, int a, int b, int d) {}
                @Override public void afterTextChanged(android.text.Editable e) { rebuild[0].run(); }
            });

            LinearLayout actions = Ui.hbox(this);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            alp.topMargin = Ui.dp(this, 10);
            TextView cancel = Ui.smallButton(this, "取消", v -> dialog.dismiss());
            actions.addView(cancel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView ok = Ui.primary(this, "保存选择", v -> {
                StringBuilder sb = new StringBuilder();
                for (AppEntry e : entries) {
                    if (!selected.contains(e.pkg)) continue;
                    if (sb.length() > 0) sb.append('\n');
                    sb.append(e.pkg);
                }
                if (foregroundBlock != null) foregroundBlock.setText(sb.toString());
                dialog.dismiss();
            });
            LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            olp.leftMargin = Ui.dp(this, 8);
            actions.addView(ok, olp);
            root.addView(actions, alp);

            dialog.setContentView(root);
            Window win = dialog.getWindow();
            if (win != null) {
                win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                win.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.92f),
                        (int) (getResources().getDisplayMetrics().heightPixels * 0.82f));
                win.setGravity(Gravity.CENTER);
            }
            dialog.show();
        } catch (Throwable t) {
            Ui.toast(this, "读取应用列表失败");
        }
    }

    private void addQuickTile() {
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                android.app.StatusBarManager sbm = getSystemService(android.app.StatusBarManager.class);
                if (sbm == null) { Ui.toast(this, "请在通知栏编辑里手动添加「大肥鱼桌宠」"); return; }
                sbm.requestAddTileService(
                        new ComponentName(this, PetTileService.class),
                        "大肥鱼桌宠",
                        android.graphics.drawable.Icon.createWithResource(this,
                                getResources().getIdentifier("ic_tile", "drawable", getPackageName())),
                        getMainExecutor(),
                        result -> Ui.toast(this, result == android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED
                                ? "已添加到快捷开关" : "请在通知栏编辑里手动添加「大肥鱼桌宠」"));
                return;
            } catch (Throwable ignored) {}
        }
        Ui.toast(this, "下拉通知栏 → 编辑快捷开关，添加「大肥鱼桌宠」");
    }

    /* ---------------- 物理 ---------------- */

    private void buildPhysics(LinearLayout root) {
        root.addView(Ui.section(this, "物理拖动"));
        LinearLayout card = Ui.card(this);
        card.addView(switchRow("低配模式", "物理 30fps、关闭拖尾/Q 弹和多宠碰撞；默认关闭，不影响高配体验",
                s.lowPerfMode, v -> {
                    s.lowPerfMode = v;
                    s.save();
                    PetManager.get(this).applySettings();
                }));
        card.addView(Ui.text(this, "参数移植自 dsh-pet physics.ts，保存后全部宠物立即生效。", 11.5f, Ui.DIM, false));
        card.addView(Ui.slider(this, "重力", 0, 3000, Math.round(s.gravity), "", v -> s.gravity = v));
        card.addView(Ui.slider(this, "碰边弹性", 30, 100, Math.round(s.restitution * 100), "%",
                v -> s.restitution = v / 100f));
        card.addView(Ui.slider(this, "地面摩擦", 0, 100, Math.round(s.friction * 10), " ×0.1",
                v -> s.friction = v / 10f));
        card.addView(Ui.slider(this, "抛掷力度", 40, 200, Math.round(s.throwPower * 100), "%",
                v -> s.throwPower = v / 100f));
        card.addView(Ui.divider(this));
        card.addView(switchRow("顶部反弹", "关闭后可以把她甩出屏幕顶部再落回来", s.ceilingBounce, v -> s.ceilingBounce = v));
        card.addView(switchRow("多宠碰撞", "飞行中的宠物撞到另一只会按动量守恒弹开", s.collision, v -> s.collision = v));
        root.addView(card);
    }

    /* ---------------- 模型 ---------------- */

    private void buildModel(LinearLayout root) {
        root.addView(Ui.section(this, "对话模型 · OpenAI 兼容"));
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "默认 DeepSeek。对话、碎碎念、表情包选图都走这里；不填 Key 时对话会提示去配置。",
                11.5f, Ui.DIM, false));
        apiBase = input(card, "API 地址", "https://api.deepseek.com/v1", s.apiBase, InputType.TYPE_CLASS_TEXT);
        apiKey = input(card, "API Key", "sk-…（只保存在本机）", s.apiKey,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        model = input(card, "模型", "deepseek-chat", s.model, InputType.TYPE_CLASS_TEXT);
        TextView queryModels = Ui.smallButton(this, "🔍 查询可用模型", v -> queryModels());
        LinearLayout.LayoutParams qmlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qmlp.topMargin = Ui.dp(this, 4);
        card.addView(queryModels, qmlp);
        card.addView(switchRow("深度思考模式", "开启后按 thinking / reasoning_effort 思考；只影响对话", s.deepThink,
                v -> {
                    s.deepThink = v;
                    s.save();
                }));
        TextView thinkLabel = Ui.text(this, "思考长度（短 / 中 / 长）", 12, Ui.SUB, false);
        thinkLabel.setPadding(0, Ui.dp(this, 6), 0, 0);
        card.addView(thinkLabel);
        android.widget.RadioGroup rg = new android.widget.RadioGroup(this);
        rg.setOrientation(android.widget.RadioGroup.HORIZONTAL);
        String[] levels = {"短", "中", "长"};
        for (int i = 0; i < levels.length; i++) {
            android.widget.RadioButton rb = new android.widget.RadioButton(this);
            rb.setId(i);
            rb.setText(levels[i]);
            rb.setTextColor(Ui.TEXT);
            rb.setTextSize(13);
            rg.addView(rb, new android.widget.RadioGroup.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        rg.check(Math.max(0, Math.min(2, s.thinkLevel)));
        rg.setOnCheckedChangeListener((group, checkedId) -> {
            s.thinkLevel = checkedId;
            s.save();
        });
        card.addView(rg);
        card.addView(switchRow("长期记忆摘要", "超过记忆轮数时，用模型把更早对话整理成滚动摘要并保存；默认开启", s.contextCompress,
                v -> s.contextCompress = v));
        persona = input(card, "人设提示词", "只写身份、经历、关系；性格请在「宠物设置」里单独选择", s.effectivePersona(),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        persona.setMinLines(3);
        persona.setGravity(Gravity.TOP);
        card.addView(Ui.text(this, "人设只写身份/背景，不要重复性格；性格由「宠物设置」页的角色性格控制。",
                10.5f, Ui.DIM, false));
        card.addView(Ui.smallButton(this, "恢复默认人设", v -> {
            s.persona = "";
            s.save();
            if (persona != null) persona.setText(PetConfig.get(this).persona);
            Ui.toast(this, "已恢复默认人设");
        }));
        card.addView(Ui.slider(this, "记忆轮数", 0, 20, s.memoryRounds, " 轮", v -> s.memoryRounds = v));
        card.addView(Ui.divider(this));
        card.addView(switchRow("对话配图", "让模型按语境从表情包清单里选一张", s.chatImage, v -> s.chatImage = v));
        card.addView(Ui.slider(this, "配图上限", 0, 27, s.chatImageLimit, " 张（0=不限）", v -> s.chatImageLimit = v));
        card.addView(switchRow("碎碎念配图", "每次随机抽一张表情包", s.whisperImage, v -> s.whisperImage = v));
        chatStatus = Ui.text(this, "", 12, Ui.SUB, false);
        chatStatus.setPadding(0, Ui.dp(this, 8), 0, 0);
        card.addView(chatStatus);
        card.addView(Ui.button(this, "测试对话连接", v -> testChat()));
        card.addView(Ui.button(this, "打开 DeepSeek 开放平台", v -> {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://platform.deepseek.com/api_keys"))); }
            catch (Throwable ignored) {}
        }));
        root.addView(card);

        LinearLayout dshCard = Ui.card(this);
        dshCard.addView(Ui.text(this, "DSH 联动", 14, Ui.TEXT, true));
        dshCard.addView(Ui.text(this, "让桌宠直接调用 DSH Agent；人设、好感、情绪、TTS 仍由 App 处理。",
                11.5f, Ui.DIM, false));
        dshCard.addView(Ui.button(this, "打开 DSH 联动设置", v -> openSection("dsh_chat")));
        root.addView(dshCard);

        LinearLayout realism = Ui.card(this);
        realism.addView(Ui.text(this, "拟真对话", 14, Ui.TEXT, true));
        realism.addView(Ui.text(this, "分条、表情冷却、图片气泡和聊天桌宠，都可以独立开关。",
                11.5f, Ui.DIM, false));
        realism.addView(Ui.button(this, "打开拟真对话设置", v -> openSection("chat_realism")));
        root.addView(realism);
    }

    private void buildChatRealism(LinearLayout root) {
        root.addView(Ui.section(this, "拟真对话"));
        LinearLayout card = Ui.card(this);
        card.addView(switchRow("App 内分条回复", "模型想分两条说时，App 内拆成多个气泡；桌宠气泡仍整段", s.chatSplitEnabled, v -> {
            s.chatSplitEnabled = v;
            s.save();
        }));
        card.addView(Ui.slider(this, "分条间隔", 300, 1500, s.chatSplitDelayMs, " ms", v -> {
            s.chatSplitDelayMs = v;
            s.save();
        }));
        card.addView(switchRow("分条时显示正在输入", "两条之间显示“正在想…”", s.chatTypingEnabled, v -> {
            s.chatTypingEnabled = v;
            s.save();
        }));
        card.addView(Ui.divider(this));
        card.addView(switchRow("表情包 3 轮冷却", "最近 3 条回复内出现过图片，就不再配图；关闭后完全交给模型", s.chatImageCooldown, v -> {
            s.chatImageCooldown = v;
            s.save();
        }));
        card.addView(switchRow("图片单独气泡", "App 内图片不塞进文字气泡，单独发一张", s.chatImageSeparate, v -> {
            s.chatImageSeparate = v;
            s.save();
        }));
        card.addView(Ui.divider(this));
        card.addView(switchRow("记忆骨架（SoulMemory）", "机械抽取明确约束/决定/产物/进度，每轮投影约 600 字节；不替代滚动摘要",
                s.soulMemoryEnabled, v -> {
                    s.soulMemoryEnabled = v;
                    s.save();
                }));
        card.addView(Ui.smallButton(this, "清除当前宠物的记忆骨架", v -> {
            SettingsStore.PetSpec p = s.primary();
            SoulMemory.clear(this, p == null ? "main" : p.id);
            Ui.toast(this, "已清除记忆骨架");
        }));
        card.addView(Ui.text(this, "与「长期记忆摘要」是两层：摘要保留故事，骨架保留硬约束和决定。关闭只停用骨架。",
                10.5f, Ui.DIM, false));
        card.addView(Ui.divider(this));
        card.addView(switchRow("进入聊天时显示桌宠", "打开 App 对话时默认显示桌宠；关闭后只显示聊天", s.showPetInChat, v -> {
            s.showPetInChat = v;
            s.save();
        }));
        card.addView(Ui.text(this, "这些开关只影响 App 内完整聊天；桌宠气泡、悬浮聊天保持整段。",
                11, Ui.DIM, false));
        root.addView(card);
    }

    /* ---------------- 自定义表情包 ---------------- */

    private void buildCustomAnimations(LinearLayout root) {
        root.addView(Ui.section(this, "自定义动画"));
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "放入 VP9-Alpha 的 .webm，文件名就是动画名。同名文件优先于内置素材，例如：",
                12, Ui.SUB, false));
        card.addView(Ui.text(this, "待机呼吸休闲.webm · 工作状态-思考冒泡.webm", 11.5f, Ui.ACCENT, false));
        card.addView(Ui.button(this, "＋ 导入 webm 动画", v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("video/*");
            i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            try { startActivityForResult(i, REQ_CUSTOM_ANIM); }
            catch (Throwable t) { Ui.toast(this, "打不开文件选择器"); }
        }));
        customAnimList = Ui.vbox(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 8);
        card.addView(customAnimList, lp);
        card.addView(Ui.button(this, "刷新预览", v -> {
            PetManager.get(this).reloadCustomAnimations();
            refreshCustomAnimList();
            Ui.toast(this, "已重新加载自定义动画");
        }));
        root.addView(card);
        refreshCustomAnimList();
    }

    private void refreshCustomAnimList() {
        if (customAnimList == null) return;
        customAnimList.removeAllViews();
        List<java.io.File> files = CustomAnimations.list(this);
        if (files.isEmpty()) {
            customAnimList.addView(Ui.text(this, "还没有自定义动画", 12, Ui.DIM, false));
            return;
        }
        for (java.io.File f : files) {
            LinearLayout row = Ui.hbox(this);
            row.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
            LinearLayout col = Ui.vbox(this);
            col.addView(Ui.text(this, CustomAnimations.nameOf(f), 13, Ui.TEXT, true));
            col.addView(Ui.text(this, (f.length() / 1024) + " KB · 覆盖同名内置动画", 10.5f, Ui.DIM, false));
            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView del = Ui.smallButton(this, "删除", v -> {
                CustomAnimations.delete(f);
                PetConfig.invalidate();
                PetManager.get(this).reloadCustomAnimations();
                refreshCustomAnimList();
            });
            row.addView(del);
            customAnimList.addView(row);
        }
    }

    private void buildCustomMemes(LinearLayout root) {
        buildNekoSettings(root);
        root.addView(Ui.section(this, "表情包"));
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "用于对话/碎碎念配图。点击名称可预览，重命名后 AI 会按新名称理解。AI 识别需要当前对话模型支持图片输入。",
                11.5f, Ui.DIM, false));
        card.addView(Ui.button(this, "＋ 添加表情包", v -> pickCustomMeme()));
        card.addView(Ui.label(this, "按标签筛选"));
        android.widget.HorizontalScrollView filterScroll = new android.widget.HorizontalScrollView(this);
        filterScroll.setHorizontalScrollBarEnabled(false);
        customMemeFilterRow = Ui.hbox(this);
        filterScroll.addView(customMemeFilterRow);
        card.addView(filterScroll);
        customMemeList = Ui.vbox(this);
        card.addView(customMemeList);
        root.addView(card);

        refreshCustomMemeList();
    }

    private void buildNekoSettings(LinearLayout root) {
        root.addView(Ui.section(this, "内置表情库 · Nekowhale"));
        LinearLayout neko = Ui.card(this);
        neko.addView(switchRow("启用在线表情库", "默认关闭。开启后才会加载 322 张预标注表情、搜索和下载 GIF；会增加网络访问。",
                s.nekoEnabled, v -> {
                    s.nekoEnabled = v;
                    s.save();
                    recreate();
                }));
        if (s.nekoEnabled) {
            int nekoCount = NekoStickers.all(this).size();
            neko.addView(Ui.text(this, "Nekowhale 预标注表情库：主情绪、场景标签、画面描述、梗和双人方向都由原作者整理。"
                    + "当前已加载 " + nekoCount + " 张。", 11.5f, Ui.DIM, false));
            neko.addView(Ui.button(this, "浏览 / 搜索表情库", v -> showNekoBrowser()));
            neko.addView(Ui.button(this, "刷新远程元数据", v -> {
                Ui.toast(this, "正在刷新表情库元数据…");
                NekoStickers.refresh(this, (ok, err) -> {
                    Ui.toast(this, ok ? "表情库已刷新" : "刷新失败：" + err);
                    if (ok) recreate();
                });
            }));
            neko.addView(Ui.text(this, NekoStickers.attribution(), 10.5f, Ui.DIM, false));
        } else {
            neko.addView(Ui.text(this, "关闭时不会请求表情库数据，也不会参与聊天选图。", 11, Ui.DIM, false));
        }
        root.addView(neko);
    }

    private void showNekoBrowser() {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.vbox(this);
        box.setBackground(Ui.round(Ui.BG2, 20, Ui.LINE, 1));
        box.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        box.addView(Ui.text(this, "Nekowhale 表情库", 16, Ui.TEXT, true));
        box.addView(Ui.text(this, "搜情绪、场景或梗；点表情下载并预览。素材仅限非商业使用。",
                10.5f, Ui.DIM, false));
        EditText q = Ui.input(this, "例如：开心 / 摸鱼 / 生气 / 打招呼", "", InputType.TYPE_CLASS_TEXT);
        box.addView(q);
        LinearLayout list = Ui.vbox(this);
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.addView(list);
        box.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        TextView count = Ui.text(this, "", 10.5f, Ui.SUB, false);
        box.addView(count);
        Runnable[] reload = new Runnable[1];
        reload[0] = () -> {
            list.removeAllViews();
            String query = q.getText() == null ? "" : q.getText().toString();
            java.util.List<NekoStickers.Sticker> hits = NekoStickers.search(this, query, 40);
            count.setText("显示 " + hits.size() + " 张" + (query.trim().isEmpty() ? "" : " · 搜索：" + query.trim()));
            for (NekoStickers.Sticker s : hits) {
                LinearLayout row = Ui.vbox(this);
                row.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
                row.setBackground(Ui.round(0x0AFFFFFF, 12, 0x1AFFFFFF, 1));
                TextView title = Ui.text(this, s.display + "　" + s.emotion, 12.5f, Ui.TEXT, true);
                title.setSingleLine(true);
                title.setEllipsize(android.text.TextUtils.TruncateAt.END);
                row.addView(title);
                String sub = s.tags + (s.dir.isEmpty() ? "" : " · " + s.dir);
                if (!sub.isEmpty()) row.addView(Ui.text(this, sub, 10.5f, Ui.DIM, false));
                row.setOnClickListener(v -> MemeViewer.show(this, s.display));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.topMargin = Ui.dp(this, 6);
                list.addView(row, lp);
            }
        };
        LinearLayout actions = Ui.hbox(this);
        actions.addView(Ui.button(this, "搜索", v -> reload[0].run()));
        actions.addView(Ui.button(this, "全部", v -> {
            q.setText("");
            reload[0].run();
        }));
        box.addView(actions);
        box.addView(Ui.button(this, "关闭", v -> dialog.dismiss()));
        reload[0].run();
        dialog.setContentView(box);
        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            win.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.94f),
                    (int) (getResources().getDisplayMetrics().heightPixels * 0.86f));
            win.setGravity(Gravity.CENTER);
        }
        dialog.show();
    }

    private void refreshCustomMemeFilter() {
        if (customMemeFilterRow == null) return;
        customMemeFilterRow.removeAllViews();
        java.util.List<String> tags = new java.util.ArrayList<>();
        for (CustomMemes.Meta m : CustomMemes.entries(this)) {
            if (m.emotion != null && !m.emotion.trim().isEmpty() && !tags.contains(m.emotion)) {
                tags.add(m.emotion);
            }
            if (m.tags == null) continue;
            for (String t : m.tags.split("[,，、]+")) {
                String q = t.trim();
                if (!q.isEmpty() && !tags.contains(q)) tags.add(q);
            }
        }
        customMemeFilterRow.addView(Ui.chip(this, "全部", customMemeFilter.isEmpty(), v -> {
            customMemeFilter = "";
            refreshCustomMemeList();
        }));
        for (String tag : tags) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = Ui.dp(this, 6);
            customMemeFilterRow.addView(Ui.chip(this, tag, tag.equals(customMemeFilter), v -> {
                customMemeFilter = tag;
                refreshCustomMemeList();
            }), lp);
        }
    }

    private void pickCustomMeme() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("image/*");
            startActivityForResult(i, REQ_CUSTOM_MEME);
        } catch (Throwable t) {
            Ui.toast(this, "打不开图片选择器");
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_CUSTOM_ANIM) {
            if (res == RESULT_OK && data != null) {
                final java.util.List<Uri> uris = new ArrayList<>();
                if (data.getClipData() != null) {
                    for (int i = 0; i < data.getClipData().getItemCount(); i++) {
                        uris.add(data.getClipData().getItemAt(i).getUri());
                    }
                } else if (data.getData() != null) {
                    uris.add(data.getData());
                }
                new Thread(() -> {
                    int ok = 0, bad = 0;
                    for (Uri u : uris) {
                        int r = CustomAnimations.importUri(this, u);
                        if (r == 1) ok++; else bad++;
                    }
                    final int fok = ok, fbad = bad;
                    runOnUiThread(() -> {
                        PetConfig.invalidate();
                        PetManager.get(this).reloadCustomAnimations();
                        refreshCustomAnimList();
                        Ui.toast(this, fok > 0 ? "已导入 " + fok + " 个动画" + (fbad > 0 ? "，跳过 " + fbad + " 个非 webm" : "") : "未导入 webm");
                    });
                }, "custom-anim-import").start();
            }
            return;
        }
        if (req == REQ_EXPORT_PLUGIN) {
            if (res == RESULT_OK && data != null && data.getData() != null) writePluginTo(data.getData());
            return;
        }
        if (req == REQ_BACKUP_EXPORT) {
            if (res == RESULT_OK && data != null && data.getData() != null) {
                BackupManager.exportData(this, data.getData(), pendingBackupSections, (ok, msg) -> {
                    Ui.toast(this, msg);
                });
            }
            return;
        }
        if (req == REQ_BACKUP_EXPORT_PET) {
            if (res == RESULT_OK && data != null && data.getData() != null) {
                BackupManager.exportPet(this, data.getData(), pendingBackupPetId, (ok, msg) -> Ui.toast(this, msg));
            }
            return;
        }
        if (req == REQ_BACKUP_IMPORT) {
            if (res == RESULT_OK && data != null && data.getData() != null) {
                BackupManager.importData(this, data.getData(), (ok, msg) -> {
                    if (!ok) { Ui.toast(this, msg); return; }
                    new AlertDialog.Builder(this)
                            .setTitle("导入完成")
                            .setMessage("数据已导入。必须重启 App 才能生效。\n\nAPI Key 不会包含在备份中，请重新填写。")
                            .setCancelable(false)
                            .setPositiveButton("立即重启", (d, w) -> {
                                try { PetManager.get(this).stop(); } catch (Throwable ignored) {}
                                finishAffinity();
                                android.os.Process.killProcess(android.os.Process.myPid());
                            })
                            .show();
                });
            }
            return;
        }
        if (req != REQ_CUSTOM_MEME || res != RESULT_OK || data == null || data.getData() == null) return;
        try {
            String name = CustomMemes.add(this, data.getData());
            Ui.toast(this, "已添加：" + name);
            refreshCustomMemeList();
        } catch (Throwable t) {
            Ui.toast(this, "添加失败：" + t.getMessage());
        }
    }

    private void showRenameMemeDialog(String oldName) {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.vbox(this);
        box.setBackground(Ui.round(Ui.BG2, 20, Ui.LINE, 1));
        box.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
        box.addView(Ui.text(this, "编辑表情包", 16, Ui.TEXT, true));
        box.addView(Ui.text(this, "项目规则：一个主情绪 + 4–7 个场景标签；描述和用途不进入普通聊天 prompt。", 11, Ui.DIM, false));
        box.addView(Ui.label(this, "显示名称"));
        EditText name = Ui.input(this, "例如：开心打招呼", oldName, InputType.TYPE_CLASS_TEXT);
        box.addView(name);
        box.addView(Ui.label(this, "主情绪"));
        EditText emotion = Ui.input(this, "例如：开心", CustomMemes.emotion(this, oldName), InputType.TYPE_CLASS_TEXT);
        box.addView(emotion);
        emotion.setHint("项目主情绪：" + MemeTags.emotionHint());
        box.addView(Ui.label(this, "场景标签（4–7 个，逗号分隔）"));
        EditText tags = Ui.input(this, "例如：招手，元气，问候，可爱",
                CustomMemes.rawTags(this, oldName), InputType.TYPE_CLASS_TEXT);
        box.addView(tags);
        box.addView(Ui.label(this, "使用场景"));
        EditText use = Ui.input(this, "例如：打招呼或开心回应时",
                CustomMemes.use(this, oldName), InputType.TYPE_CLASS_TEXT);
        box.addView(use);
        box.addView(Ui.label(this, "画面描述（只用于展示）"));
        EditText desc = Ui.input(this, "例如：蓝发小女仆笑着挥手",
                CustomMemes.description(this, oldName),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        desc.setMinLines(2);
        desc.setGravity(Gravity.TOP);
        box.addView(desc);
        box.addView(Ui.button(this, "保存", v -> {
            String nn = name.getText() == null ? "" : name.getText().toString().trim();
            if (nn.isEmpty()) { Ui.toast(this, "名称不能为空"); return; }
            for (String exists : CustomMemes.names(this)) {
                if (!exists.equals(oldName) && exists.equalsIgnoreCase(nn)) {
                    Ui.toast(this, "名称已存在，换一个吧");
                    return;
                }
            }
            String emo = emotion.getText() == null ? "" : emotion.getText().toString().trim();
            if (!MemeTags.isPrimaryEmotion(emo)) {
                Ui.toast(this, "主情绪必须是：" + MemeTags.emotionHint());
                return;
            }
            java.util.List<String> parts = new java.util.ArrayList<>();
            String rawTags = tags.getText() == null ? "" : tags.getText().toString();
            for (String t : rawTags.split("[,，、]+")) {
                String q = t.trim();
                if (!q.isEmpty() && !parts.contains(q)) parts.add(q);
            }
            if (parts.size() < 4 || parts.size() > 7) {
                Ui.toast(this, "场景标签需要 4–7 个，当前 " + parts.size() + " 个");
                return;
            }
            StringBuilder tagLine = new StringBuilder();
            for (String q : parts) {
                if (tagLine.length() > 0) tagLine.append("，");
                tagLine.append(q);
            }
            CustomMemes.updateMetaFull(this, oldName, nn, emo, tagLine.toString(),
                    use.getText() == null ? "" : use.getText().toString(),
                    desc.getText() == null ? "" : desc.getText().toString());
            dialog.dismiss();
            refreshCustomMemeList();
            Ui.toast(this, "已保存：" + nn);
        }));
        box.addView(Ui.button(this, "取消", v -> dialog.dismiss()));
        dialog.setContentView(box);
        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            win.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.9f),
                    (int) (getResources().getDisplayMetrics().heightPixels * 0.82f));
            win.setGravity(Gravity.CENTER);
        }
        dialog.show();
    }

    private void refreshCustomMemeList() {
        if (customMemeList == null) return;
        customMemeList.removeAllViews();
        refreshCustomMemeFilter();
        java.util.List<CustomMemes.Meta> items = CustomMemes.entries(this);
        if (!customMemeFilter.isEmpty()) {
            java.util.List<CustomMemes.Meta> filtered = new java.util.ArrayList<>();
            for (CustomMemes.Meta m : items) {
                if (customMemeFilter.equals(m.emotion)) { filtered.add(m); continue; }
                if (m.tags != null) for (String t : m.tags.split("[,，、]+")) {
                    if (customMemeFilter.equals(t.trim())) { filtered.add(m); break; }
                }
            }
            items = filtered;
        }
        if (items.isEmpty()) {
            customMemeList.addView(Ui.text(this, customMemeFilter.isEmpty() ? "还没有添加表情" : "没有匹配这个标签的图片", 12, Ui.SUB, false));
            return;
        }
        for (CustomMemes.Meta m : items) {
            LinearLayout item = Ui.vbox(this);
            item.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
            item.setBackground(Ui.round(0x0AFFFFFF, 12, 0x1AFFFFFF, 1));
            LinearLayout top = Ui.hbox(this);
            TextView label = Ui.text(this, "🖼 " + m.name, 12.5f, Ui.TEXT, true);
            label.setSingleLine(true);
            label.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            label.setOnClickListener(v -> MemeViewer.show(this, m.name));
            top.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView preview = Ui.smallButton(this, "预览", v -> MemeViewer.show(this, m.name));
            top.addView(preview);
            item.addView(top);
            if ((m.emotion != null && !m.emotion.trim().isEmpty())
                    || (m.tags != null && !m.tags.trim().isEmpty())
                    || (m.use != null && !m.use.trim().isEmpty())) {
                String detail = (m.emotion == null ? "" : m.emotion)
                        + (m.tags == null || m.tags.trim().isEmpty() ? "" : " · " + m.tags)
                        + (m.use == null || m.use.trim().isEmpty() ? "" : "\n" + m.use)
                        + (m.desc == null || m.desc.trim().isEmpty() ? "" : "\n" + m.desc);
                item.addView(Ui.text(this, detail, 10.5f, Ui.DIM, false));
            }
            LinearLayout actions = Ui.hbox(this);
            actions.addView(Ui.smallButton(this, "编辑标签", v -> showRenameMemeDialog(m.name)));
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            alp.leftMargin = Ui.dp(this, 6);
            actions.addView(Ui.smallButton(this, "🤖 AI 识别", v -> {
                Ui.toast(this, "正在识别名称和标签，请稍候…");
                MemeTagger.tag(this, m.name, (ok, msg) -> {
                    Ui.toast(this, msg);
                    if (ok) refreshCustomMemeList();
                });
            }), alp);
            TextView del = Ui.smallButton(this, "删除", v -> new AlertDialog.Builder(this)
                    .setTitle("删除这张表情包？")
                    .setMessage(m.name)
                    .setPositiveButton("删除", (d, w) -> {
                        CustomMemes.delete(this, m.name);
                        refreshCustomMemeList();
                    })
                    .setNegativeButton("取消", null)
                    .show());
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.leftMargin = Ui.dp(this, 8);
            actions.addView(del, dlp);
            item.addView(actions);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ilp.topMargin = Ui.dp(this, 6);
            customMemeList.addView(item, ilp);
        }
    }

    /* ---------------- 余额 ---------------- */

    private void buildBalance(LinearLayout root) {
        root.addView(Ui.section(this, "余额"));
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "默认查询 DeepSeek 官方 /user/balance；也可以填一个返回 total / monthly 字段的兼容接口。",
                11.5f, Ui.DIM, false));
        balanceUrl = input(card, "余额接口", "https://api.deepseek.com/user/balance", s.balanceUrl,
                InputType.TYPE_CLASS_TEXT);
        balanceKey = input(card, "余额专用 Key（可留空）", "留空则复用对话 Key", s.balanceKey,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        fullBalance = input(card, "满额基准（元）", "20", s.fullBalance,
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        balanceStatus = Ui.text(this, "", 12, Ui.SUB, false);
        balanceStatus.setPadding(0, Ui.dp(this, 8), 0, 0);
        card.addView(balanceStatus);
        card.addView(Ui.button(this, "立即查询余额", v -> testBalance()));
        root.addView(card);
    }

    private void queryModels() {
        String base = apiBase.getText() == null ? "" : apiBase.getText().toString().trim();
        String key = apiKey.getText() == null ? "" : apiKey.getText().toString().trim();
        if (key.isEmpty()) {
            Ui.toast(this, "先填 API Key，再查询模型");
            return;
        }
        Ui.toast(this, "正在查询模型…");
        ChatEngine.listModels(this, base, key, (models, error) -> {
            if (error != null && !error.isEmpty()) {
                Ui.toast(this, "查询失败：" + error);
                return;
            }
            if (models == null || models.isEmpty()) {
                Ui.toast(this, "没有查到模型");
                return;
            }
            showModelDialog(models);
        });
    }

    private void showModelDialog(java.util.List<String> models) {
        String current = model.getText() == null ? "" : model.getText().toString().trim();
        int checked = models.indexOf(current);
        String[] items = models.toArray(new String[0]);
        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle("选择模型（共 " + items.length + " 个）");
        b.setSingleChoiceItems(items, checked, (d, which) -> {
            model.setText(items[which]);
            d.dismiss();
        });
        b.setNegativeButton("取消", null);
        b.show();
    }

    /* ---------------- DSH 同步 ---------------- */

    private static void openDshPage(Activity a) {
        a.startActivity(new android.content.Intent(a, SettingsActivity.class)
                .putExtra("dsh_only", true));
    }

    private void buildDsh(LinearLayout root) {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "DSH 监听（可选）", 16, Ui.TEXT, true));
        card.addView(Ui.text(this, "前置同步插件在页面顶部，电脑/手机 DSHA 通用。", 11.5f, Ui.DIM, false));
        card.addView(Ui.button(this, "进入 DSH 监听设置", v -> openDshPage(this)));
        root.addView(card);
    }

    private void buildDshPage(LinearLayout root) {
        root.addView(Ui.section(this, "DSH 监听（可选）"));
        buildDshContent(root);
    }

    private void buildDshContent(LinearLayout body) {
        // 前置插件放最上面：打开 DSH 监听先看到它
        buildPluginPackage(body);
        boolean precise = true;
        LinearLayout mode = Ui.card(this);
        mode.addView(Ui.text(this, "精准监听", 14, Ui.ACCENT, true));
        mode.addView(Ui.text(this, "思考 / 工作 / 整理 / 等待 / 成功 / 出错六档 + 任务详情。"
                + "简单监听已移除，所有状态源统一走精准解析。", 11.5f, Ui.DIM, false));
        mode.addView(Ui.divider(this));
        boolean lan = "lan".equals(s.dshScope);
        LinearLayout scopeRow = Ui.hbox(this);
        TextView localScope = Ui.text(this, "本机", 13.5f, lan ? Ui.SUB : Ui.ACCENT, !lan);
        localScope.setGravity(Gravity.CENTER);
        localScope.setPadding(0, Ui.dp(this, 9), 0, Ui.dp(this, 9));
        localScope.setBackground(Ui.round(lan ? 0x00000000 : 0x331F8AFF, 12,
                lan ? 0x00000000 : 0x661F8AFF, 1));
        localScope.setOnClickListener(v -> setDshScope("local"));
        scopeRow.addView(localScope, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView lanScope = Ui.text(this, "局域网", 13.5f, lan ? Ui.ACCENT : Ui.SUB, lan);
        lanScope.setGravity(Gravity.CENTER);
        lanScope.setPadding(0, Ui.dp(this, 9), 0, Ui.dp(this, 9));
        lanScope.setBackground(Ui.round(lan ? 0x331F8AFF : 0x00000000, 12,
                lan ? 0x661F8AFF : 0x00000000, 1));
        lanScope.setOnClickListener(v -> setDshScope("lan"));
        LinearLayout.LayoutParams lslp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lslp.leftMargin = Ui.dp(this, 8);
        scopeRow.addView(lanScope, lslp);
        mode.addView(scopeRow);
        mode.addView(Ui.text(this, lan
                        ? "局域网：扫描同一 Wi-Fi 下的 3080 / 3921 / 3922 状态源。"
                        : "本机：只扫描 127.0.0.1 上的状态源。",
                11.5f, Ui.DIM, false));
        body.addView(mode);

        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this,
                precise
                        ? "精准监听需要状态源输出 thinking / working / result / waiting / success / error 六档；"
                        + "可用 bridge/dsha-pet-bridge.mjs 或新版 dsh-pet-sync。只读轮询，不写 DSH。"
                        : "简单监听只读取 pose：工作中 / 完成 / 出错；兼容旧版 dsh-pet-sync，配置最简单。"
                        + "只读轮询，不写 DSH。",
                11.5f, Ui.DIM, false));
        card.addView(Ui.text(this, "前置同步插件已放在页面最上方；导出后在电脑或手机 DSHA 里安装。", 11.5f, Ui.DIM, false));

        LinearLayout links = Ui.hbox(this);
        links.addView(Ui.smallButton(this, "DSHA 下载", v ->
                openUrl("https://github.com/DSH-APP/DSHA/releases/latest")),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView dp = Ui.smallButton(this, "dsh-pet 项目", v ->
                openUrl("https://github.com/PC2005-cloud/dsh-pet"));
        LinearLayout.LayoutParams dplp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        dplp.leftMargin = Ui.dp(this, 8);
        links.addView(dp, dplp);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = Ui.dp(this, 8);
        card.addView(links, llp);
        LinearLayout dshRow = Ui.hbox(this);
        LinearLayout dshCol = Ui.vbox(this);
        dshCol.addView(Ui.text(this, "启用 DSH 同步", 14, Ui.TEXT, true));
        dshCol.addView(Ui.text(this, "轮询 /pet-state，不修改 DSH 会话；联动对话由 /pet/chat 单独处理", 11.5f, Ui.DIM, false));
        dshRow.addView(dshCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        dshSwitch = Ui.toggle(this, "", s.dshSync, c -> s.dshSync = c);
        dshRow.addView(dshSwitch);
        card.addView(dshRow);
        card.addView(switchRow("完成/出错保持到交互", "成功或出错动画、气泡一直保留，直到摸她/拖她一次", s.dshHoldTerminal,
                v -> s.dshHoldTerminal = v));
        card.addView(switchRow("显示工作状态条", "小女仆脚下的 DSH 状态胶囊，可单独关闭", s.dshBadge, v -> {
            s.dshBadge = v;
            s.save();
            PetManager.get(this).refreshDshBadge();
        }));
        dshUrl = input(card, precise ? "状态源地址（/pet-state）" : "同步地址",
                "http://127.0.0.1:3921/pet-state", s.dshUrl, InputType.TYPE_CLASS_TEXT);
        dshStatus = Ui.text(this, "", 12, Ui.SUB, false);
        dshStatus.setPadding(0, Ui.dp(this, 8), 0, 0);
        card.addView(dshStatus);
        LinearLayout dshBtns = Ui.hbox(this);
        dshBtns.addView(Ui.button(this,
                        "lan".equals(s.dshScope) ? "📡 扫描局域网状态源" : "🔍 自动探测本机 DSH",
                        v -> autoDetectDsh()),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView test = Ui.button(this, "测试连接", v -> testDsh());
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = Ui.dp(this, 8);
        dshBtns.addView(test, tlp);
        card.addView(dshBtns);
        TextView tip = Ui.text(this,
                "默认端口 3921（dsh-pet-sync 会随 DSH 一起启动）。如果换了端口，也可以用项目里的 bridge/dsha-pet-bridge.mjs 起一个 3922。",
                10.5f, Ui.DIM, false);
        tip.setPadding(0, Ui.dp(this, 6), 0, 0);
        card.addView(tip);
        body.addView(card);
        buildDshSourceCard(body);
        buildDshActionCard(body);
    }

    private void buildDshChat(LinearLayout root) {
        root.addView(Ui.section(this, "DSH 联动"));
        LinearLayout card = Ui.card(this);
        card.addView(switchRow("DSH 联动模式", "对话交给 DSH Agent 执行指令；人设、好感、情绪、TTS 仍由 App 处理",
                s.dshChatEnabled, v -> {
                    s.dshChatEnabled = v;
                    s.save();
                }));
        boolean full = !"command".equals(s.dshChatMode);
        card.addView(Ui.label(this, "接入模式"));
        LinearLayout mode = Ui.hbox(this);
        mode.addView(Ui.chip(this, "接管模式", full, v -> setDshChatMode("full")));
        mode.addView(Ui.chip(this, "仅命令", !full, v -> setDshChatMode("command")));
        card.addView(mode);
        card.addView(Ui.text(this, full
                        ? "接管模式：所有普通聊天、碎碎念都交给 DSH，使用「名称-对话 / 名称-碎碎念」。"
                        : "仅命令：普通聊天和碎碎念走 App 自己的模型；只有任务/控制指令进入 DSH「名称-命令」。",
                11, Ui.DIM, false));
        card.addView(Ui.text(this, "需要 dsh-pet-sync 0.9.1+。", 10.5f, Ui.DIM, false));
        card.addView(switchRow("自动连接 DSH", "启动时静默探测本机/局域网已运行的 dsh-pet-sync，不再手动点连接",
                s.dshAutoConnect, v -> {
                    s.dshAutoConnect = v;
                    s.save();
                    if (v) DshAutoConnect.ensure(this);
                }));
        card.addView(switchRow("深度思考", "由 App 控制 DSH 的 reasoning effort；关闭时发送 off",
                s.deepThink, v -> {
                    s.deepThink = v;
                    s.save();
                }));
        card.addView(Ui.label(this, "思考长度（短 / 中 / 长）"));
        LinearLayout levels = Ui.hbox(this);
        String[] labels = {"短", "中", "长"};
        for (int i = 0; i < labels.length; i++) {
            final int level = i;
            levels.addView(Ui.chip(this, labels[i], s.thinkLevel == i, v -> {
                s.thinkLevel = level;
                s.save();
                recreate();
            }));
        }
        card.addView(levels);
        card.addView(Ui.text(this, "每只桌宠固定一个 chat 会话和一个碎碎念会话；思考强度会即时应用到下一次 DSH 请求。\n"
                + "关闭 DSH 联动后，普通聊天和碎碎念完全回到 App 自己的对话模型，不再调用 DSH。",
                10.5f, Ui.DIM, false));
        card.addView(Ui.divider(this));

        boolean lan = "lan".equals(s.dshChatScope);
        card.addView(Ui.label(this, "探测范围"));
        LinearLayout scope = Ui.hbox(this);
        scope.addView(Ui.chip(this, "本机", !lan, v -> setDshChatScope("local")));
        scope.addView(Ui.chip(this, "局域网", lan, v -> setDshChatScope("lan")));
        card.addView(scope);
        card.addView(Ui.label(this, "DSH 联动地址"));
        dshChatUrlInput = Ui.input(this, "http://127.0.0.1:3921", s.dshChatUrl,
                InputType.TYPE_CLASS_TEXT);
        dshChatUrlInput.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
            @Override public void onTextChanged(CharSequence c, int a, int b, int d) {}
            @Override public void afterTextChanged(android.text.Editable e) {
                s.dshChatUrl = e.toString().trim();
                s.save();
            }
        });
        card.addView(dshChatUrlInput);
        dshChatStatus = Ui.text(this, "", 11.5f, Ui.SUB, false);
        dshChatStatus.setPadding(0, Ui.dp(this, 8), 0, 0);
        card.addView(dshChatStatus);
        LinearLayout buttons = Ui.hbox(this);
        buttons.addView(Ui.button(this, lan ? "📡 扫描局域网 DSH" : "🔍 自动探测本机 DSH",
                        v -> autoDetectDshChat()),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView test = Ui.button(this, "测试连接", v -> testDshChat());
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = Ui.dp(this, 8);
        buttons.addView(test, tlp);
        card.addView(buttons);
        card.addView(Ui.text(this, "会自动优先复用 DSH 监听里已配置的地址；扫描到 /health 即可用。",
                10.5f, Ui.DIM, false));
        root.addView(card);

        LinearLayout shot = Ui.card(this);
        shot.addView(Ui.text(this, "读屏吐槽", 16, Ui.TEXT, true));
        shot.addView(Ui.text(this, "DSH 所在系统自动截图：Windows 用 PowerShell，Linux 用 grim/gnome-screenshot，macOS 用 screencapture。",
                11, Ui.DIM, false));
        String src = s.screenCommentSource == null ? "auto" : s.screenCommentSource;
        shot.addView(Ui.label(this, "读屏来源"));
        LinearLayout srcRow = Ui.hbox(this);
        srcRow.addView(Ui.chip(this, "自动", "auto".equals(src), v -> setScreenCommentSource("auto")));
        srcRow.addView(Ui.chip(this, "本机", "local".equals(src), v -> setScreenCommentSource("local")));
        srcRow.addView(Ui.chip(this, "DSH 主机", "dsh".equals(src), v -> setScreenCommentSource("dsh")));
        shot.addView(srcRow);
        shot.addView(switchRow("读屏吐槽", "定时截屏并让桌宠看图说一句；图片进入对话，参与情绪与好感",
                s.screenCommentEnabled, v -> {
                    s.screenCommentEnabled = v;
                    s.save();
                    PetManager.get(this).refreshScreenCommentSchedule();
                }));
        shot.addView(Ui.slider(this, "触发间隔", 1, 60, s.screenCommentIntervalMin, " 分钟", v -> {
            s.screenCommentIntervalMin = v;
            s.save();
            PetManager.get(this).refreshScreenCommentSchedule();
        }));
        shot.addView(switchRow("点击读屏时先问一句", "弹出「想对桌宠说什么」，留空就用默认指令",
                s.screenCommentAskText, v -> {
                    s.screenCommentAskText = v;
                    s.save();
                }));
        shot.addView(Ui.label(this, "自定义读屏指令"));
        EditText promptInput = Ui.input(this, SettingsStore.DEFAULT_SCREEN_COMMENT_PROMPT,
                s.screenCommentPrompt == null ? "" : s.screenCommentPrompt,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        promptInput.setMinLines(3);
        promptInput.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        promptInput.setMaxLines(6);
        promptInput.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
            @Override public void onTextChanged(CharSequence c, int a, int b, int d) {}
            @Override public void afterTextChanged(android.text.Editable e) {
                s.screenCommentPrompt = e.toString().trim();
                s.save();
            }
        });
        shot.addView(promptInput);
        shot.addView(Ui.text(this, "影响自动读屏和手动读屏；留空使用默认指令。", 10.5f, Ui.DIM, false));
        shot.addView(Ui.button(this, "立即测试读屏吐槽", v -> PetManager.get(this).screenComment(true)));
        shot.addView(Ui.text(this, "自动：优先 DSH 主机，失败回退本机。本机截图需要开启无障碍；Windows 锁屏/UAC 安全桌面无法截图。",
                10.5f, Ui.DIM, false));
        root.addView(shot);
    }

    private void setScreenCommentSource(String source) {
        if (source == null || source.equals(s.screenCommentSource)) return;
        s.screenCommentSource = source;
        s.save();
        if (outerScroll != null) restoreScrollY = outerScroll.getScrollY();
        recreate();
    }

    private void setDshChatMode(String mode) {
        if (mode == null || mode.equals(s.dshChatMode)) return;
        s.dshChatMode = mode;
        s.save();
        if (outerScroll != null) restoreScrollY = outerScroll.getScrollY();
        recreate();
    }

    private void setDshChatScope(String scope) {
        if (scope == null || scope.equals(s.dshChatScope)) return;
        s.dshChatScope = scope;
        s.save();
        if (outerScroll != null) restoreScrollY = outerScroll.getScrollY();
        recreate();
    }

    private void autoDetectDshChat() {
        if (dshChatStatus == null) return;
        String current = dshChatUrlInput == null ? s.dshChatUrl : dshChatUrlInput.getText().toString().trim();
        dshChatStatus.setTextColor(Ui.SUB);
        dshChatStatus.setText("正在探测 DSH 联动端点…");
        final boolean lan = "lan".equals(s.dshChatScope);
        final String prefix = lan ? lanPrefix() : null;
        if (lan && prefix == null) {
            dshChatStatus.setTextColor(Ui.BAD);
            dshChatStatus.setText("✗ 没有检测到局域网 IPv4，请先连接同一 Wi-Fi");
            return;
        }
        new Thread(() -> {
            String hit = probeChatBase(current);
            if (hit == null && !lan) {
                for (int port = 3921; port <= 3930 && hit == null; port++) {
                    hit = probeChatBase("http://127.0.0.1:" + port);
                }
            }
            if (hit == null && lan) {
                java.util.List<String> candidates = new java.util.ArrayList<>();
                String fromStatus = baseFromUrl(s.dshUrl);
                if (fromStatus != null) candidates.add(fromStatus);
                // 先扫 3921/3922，这两个是插件常用端口
                ExecutorService pool = Executors.newFixedThreadPool(24);
                CompletionService<String> cs = new ExecutorCompletionService<>(pool);
                int submitted = 0;
                for (int i = 1; i <= 254; i++) {
                    String host = prefix + i;
                    for (int port : new int[]{3921, 3922}) {
                        if (!portOpen(host, port, 90)) continue;
                        String base = "http://" + host + ":" + port;
                        if (candidates.contains(base)) continue;
                        submitted++;
                        cs.submit(() -> probeChatBase(base));
                    }
                }
                if (!candidates.isEmpty()) {
                    for (String c : candidates) {
                        hit = probeChatBase(c);
                        if (hit != null) break;
                    }
                }
                for (int i = 0; i < submitted && hit == null; i++) {
                    try {
                        String got = cs.take().get();
                        if (got != null) hit = got;
                    } catch (Throwable ignored) {}
                }
                pool.shutdownNow();
            }
            final String fh = hit;
            runOnUiThread(() -> {
                if (fh == null) {
                    dshChatStatus.setTextColor(Ui.BAD);
                    dshChatStatus.setText(lan
                            ? "✗ 局域网没找到 DSH 联动端点；确认 dsh-pet-sync 监听 0.0.0.0 且同一 Wi-Fi"
                            : "✗ 本机没找到 DSH 联动端点；确认插件已安装并运行");
                    return;
                }
                s.dshChatUrl = fh;
                s.dshChatEnabled = true;
                s.save();
                if (dshChatUrlInput != null) dshChatUrlInput.setText(fh);
                dshChatStatus.setTextColor(Ui.GOOD);
                dshChatStatus.setText("✓ 已连接 " + fh);
                Ui.toast(this, "已连接 DSH 联动");
            });
        }, "dsh-chat-detect").start();
    }

    private String probeChatBase(String base) {
        if (base == null) return null;
        String b = base.trim();
        if (b.isEmpty()) return null;
        if (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        if (b.endsWith("/pet/chat")) b = b.substring(0, b.length() - "/pet/chat".length());
        if (b.endsWith("/pet-state")) b = b.substring(0, b.length() - "/pet-state".length());
        return httpOk(b + "/health") ? b : null;
    }

    private void testDshChat() {
        if (dshChatStatus == null) return;
        String b = dshChatUrlInput == null ? s.dshChatUrl : dshChatUrlInput.getText().toString().trim();
        dshChatStatus.setTextColor(Ui.SUB);
        dshChatStatus.setText("连接中…");
        new Thread(() -> {
            boolean ok = httpOk((b.endsWith("/") ? b.substring(0, b.length() - 1) : b) + "/health");
            runOnUiThread(() -> {
                dshChatStatus.setTextColor(ok ? Ui.GOOD : Ui.BAD);
                dshChatStatus.setText(ok ? "✓ DSH 联动端点正常" : "✗ 连不上，检查地址和插件状态");
            });
        }, "dsh-chat-test").start();
    }

    private static String baseFromUrl(String url) {
        if (url == null) return null;
        try {
            java.net.URI u = java.net.URI.create(url.trim());
            if (u.getHost() == null) return null;
            int port = u.getPort() > 0 ? u.getPort() : 3921;
            return u.getScheme() + "://" + u.getHost() + ":" + port;
        } catch (Throwable t) { return null; }
    }

    private static boolean httpOk(String url) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(700);
            c.setReadTimeout(900);
            c.setRequestMethod("GET");
            return c.getResponseCode() == 200;
        } catch (Throwable t) {
            return false;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private void setDshScope(String scope) {
        if (scope == null || scope.equals(s.dshScope)) return;
        if (outerScroll != null) restoreScrollY = outerScroll.getScrollY();
        s.dshScope = scope;
        s.save();
        try { PetManager.get(this).applySettings(); } catch (Throwable ignored) {}
        recreate();
    }

    private void setDshMode(String mode) {
        if (mode == null || mode.equals(s.dshMode)) return;
        if (outerScroll != null) restoreScrollY = outerScroll.getScrollY();
        s.dshMode = mode;
        s.save();
        try { PetManager.get(this).applySettings(); } catch (Throwable ignored) {}
        recreate();
    }

    private void buildDshSourceCard(LinearLayout root) {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "已发现的状态源", 14, Ui.TEXT, true));
        card.addView(Ui.text(this, "局域网扫描会收集多个地址；可给每个地址写备注并切换使用。",
                11.5f, Ui.DIM, false));
        dshSourceList = Ui.vbox(this);
        card.addView(dshSourceList);
        TextView add = Ui.smallButton(this, "＋ 手动添加地址", v -> addDshSourceManually());
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = Ui.dp(this, 6);
        card.addView(add, alp);
        root.addView(card);
        refreshDshSourceList();
    }

    private void refreshDshSourceList() {
        if (dshSourceList == null) return;
        dshSourceList.removeAllViews();
        if (s.dshSources.isEmpty()) {
            dshSourceList.addView(Ui.text(this, "还没有记录，点自动探测或手动添加", 12, Ui.SUB, false));
            return;
        }
        for (SettingsStore.DshSource src : new ArrayList<>(s.dshSources)) {
            boolean selected = src.url.equals(s.dshUrl);
            LinearLayout row = Ui.vbox(this);
            row.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
            row.setBackground(Ui.round(selected ? 0x221F8AFF : 0x0AFFFFFF, 12,
                    selected ? 0x661F8AFF : 0x1AFFFFFF, 1));
            TextView title = Ui.text(this, src.note == null || src.note.isEmpty() ? src.url : src.note,
                    13, selected ? Ui.ACCENT : Ui.TEXT, true);
            title.setSingleLine(true);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.addView(title);
            TextView url = Ui.text(this, src.url, 10.5f, Ui.DIM, false);
            url.setSingleLine(true);
            url.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            row.addView(url);
            LinearLayout btns = Ui.hbox(this);
            btns.setPadding(0, Ui.dp(this, 4), 0, 0);
            TextView use = Ui.smallButton(this, selected ? "✓ 使用中" : "使用", v -> selectDshSource(src));
            btns.addView(use);
            TextView note = Ui.smallButton(this, "备注", v -> editDshSourceNote(src));
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            nlp.leftMargin = Ui.dp(this, 6);
            btns.addView(note, nlp);
            TextView del = Ui.smallButton(this, "删除", v -> {
                s.removeDshSource(src.url);
                if (src.url.equals(s.dshUrl) && !s.dshSources.isEmpty()) s.dshUrl = s.dshSources.get(0).url;
                s.save();
                if (dshUrl != null) dshUrl.setText(s.dshUrl);
                refreshDshSourceList();
            });
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.leftMargin = Ui.dp(this, 6);
            btns.addView(del, dlp);
            row.addView(btns);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = Ui.dp(this, 6);
            dshSourceList.addView(row, rlp);
        }
    }

    private void selectDshSource(SettingsStore.DshSource src) {
        if (src == null) return;
        s.dshUrl = src.url;
        s.dshSync = true;
        s.save();
        if (dshUrl != null) dshUrl.setText(src.url);
        if (dshSwitch != null) dshSwitch.setChecked(true);
        refreshDshSourceList();
        if (dshStatus != null) {
            dshStatus.setTextColor(Ui.GOOD);
            dshStatus.setText("✓ 已切换 " + src.url);
        }
        try { PetManager.get(this).applySettings(); } catch (Throwable ignored) {}
    }

    private void editDshSourceNote(SettingsStore.DshSource src) {
        if (src == null) return;
        EditText input = new EditText(this);
        input.setText(src.note == null ? "" : src.note);
        input.setHint("例如：家里主力机 / 书房电脑");
        input.setTextColor(Ui.TEXT);
        input.setHintTextColor(Ui.DIM);
        input.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        new AlertDialog.Builder(this)
                .setTitle("给状态源写备注")
                .setView(input)
                .setPositiveButton("保存", (d, w) -> {
                    src.note = input.getText() == null ? "" : input.getText().toString().trim();
                    s.save();
                    refreshDshSourceList();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void addDshSourceManually() {
        LinearLayout box = Ui.vbox(this);
        EditText url = new EditText(this);
        url.setHint("http://192.168.1.23:3922/pet-state");
        url.setTextColor(Ui.TEXT);
        url.setHintTextColor(Ui.DIM);
        url.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        EditText note = new EditText(this);
        note.setHint("备注（可选）");
        note.setTextColor(Ui.TEXT);
        note.setHintTextColor(Ui.DIM);
        note.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        box.addView(url);
        box.addView(note);
        new AlertDialog.Builder(this)
                .setTitle("手动添加状态源")
                .setView(box)
                .setPositiveButton("添加", (d, w) -> {
                    String u = url.getText() == null ? "" : url.getText().toString().trim();
                    if (u.isEmpty()) return;
                    s.rememberDshSource(u, note.getText() == null ? "" : note.getText().toString().trim());
                    s.dshUrl = u;
                    s.dshSync = true;
                    s.save();
                    if (dshUrl != null) dshUrl.setText(u);
                    refreshDshSourceList();
                    try { PetManager.get(this).applySettings(); } catch (Throwable ignored) {}
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void buildPluginPackage(LinearLayout root) {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "前置：dsh-pet-sync 同步插件", 14, Ui.ACCENT, true));
        card.addView(Ui.text(this, "这是 App 配套的 dsh-pet-sync 0.9.1（不是原版 dsh-pet 本体），"
                + "标准 npm 包，电脑和手机上的 DSHA/DSH 都能安装。\n"
                + "作用：把 DSH 状态转成 /pet-state，并提供 /pet/chat 让桌宠直接调用 DSH Agent。\n"
                + "0.9.1 支持接管/仅命令、固定会话、Windows/Linux/macOS 主机截图，不再每次新建对话。",
                11.5f, Ui.DIM, false));
        TextView export = Ui.button(this, "导出插件包（电脑/手机通用）", v -> exportSyncPluginByPicker());
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        elp.topMargin = Ui.dp(this, 6);
        card.addView(export, elp);
        root.addView(card);
    }

    private void exportSyncPluginByPicker() {
        try {
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/gzip");
            i.putExtra(Intent.EXTRA_TITLE, "dsh-pet-sync-0.9.1.tgz");
            startActivityForResult(i, REQ_EXPORT_PLUGIN);
        } catch (Throwable t) {
            Ui.toast(this, "打不开文件选择器");
        }
    }

    private void writePluginTo(Uri uri) {
        if (uri == null) return;
        try (InputStream in = getAssets().open(SYNC_PLUGIN_ASSET);
             OutputStream out = getContentResolver().openOutputStream(uri)) {
            if (out == null) throw new IllegalStateException("无法写入");
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            Ui.toast(this, "已导出 dsh-pet-sync-0.9.1.tgz");
        } catch (Throwable t) {
            Ui.toast(this, "导出失败：" + t.getMessage());
        }
    }

    private void buildDshActionCard(LinearLayout root) {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "状态动作联动", 14, Ui.TEXT, true));
        card.addView(Ui.text(this,
                "开启后，DSH 状态变化时自动点播下面选的动作；关闭后只显示气泡和状态条，不打断当前动画。",
                11.5f, Ui.DIM, false));
        LinearLayout swRow = Ui.hbox(this);
        LinearLayout swCol = Ui.vbox(this);
        swCol.addView(Ui.text(this, "启用动作联动", 14, Ui.TEXT, true));
        swCol.addView(Ui.text(this, "按需开启", 11, Ui.DIM, false));
        swRow.addView(swCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Ui.Toggle sw = Ui.toggle(this, "", s.dshActionLink, c -> {
            s.dshActionLink = c;
            s.save();
        });
        swRow.addView(sw);
        LinearLayout.LayoutParams swlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        swlp.topMargin = Ui.dp(this, 8);
        card.addView(swRow, swlp);
        card.addView(Ui.divider(this));
        dshActionLabels.clear();
        dshActionRow(card, "think", "思考", 0);
        dshActionRow(card, "busy", "执行", 1);
        if ("precise".equals(s.dshMode)) {
            dshActionRow(card, "tidy", "整理", 2);
            dshActionRow(card, "wait", "等待", 3);
        }
        dshActionRow(card, "ok", "完成", 4);
        dshActionRow(card, "error", "出错", 5);
        root.addView(card);
    }

    private void dshActionRow(LinearLayout card, String key, String label, int eventIndex) {
        LinearLayout row = Ui.hbox(this);
        TextView name = Ui.text(this, label, 13, Ui.SUB, true);
        name.setMinWidth(Ui.dp(this, 46));
        row.addView(name);
        TextView val = Ui.text(this, dshActionText(key), 12, Ui.TEXT, false);
        val.setMaxLines(1);
        val.setEllipsize(android.text.TextUtils.TruncateAt.END);
        val.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
        row.addView(val, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        dshActionLabels.put(key, val);
        TextView preview = Ui.smallButton(this, "预览", v -> previewDshAction(key, eventIndex));
        row.addView(preview);
        TextView pick = Ui.smallButton(this, "选择", v -> chooseDshAction(key, label));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.leftMargin = Ui.dp(this, 6);
        row.addView(pick, plp);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = Ui.dp(this, 7);
        card.addView(row, rlp);
    }

    private String dshActionText(String key) {
        String v = s.dshActionFor(key);
        if ("__none__".equals(v)) return "不播放";
        if (v == null || v.isEmpty()) {
            String def;
            switch (key) {
                case "think": def = "工作状态-思考冒泡"; break;
                case "busy": def = "工作状态-忙碌点按"; break;
                case "tidy": def = "工作状态-清点归档"; break;
                case "wait": def = "工作状态-原地踱步张望"; break;
                case "ok": def = "工作状态-雀跃庆祝"; break;
                default: def = "工作状态-垂头叹气冒汗"; break;
            }
            return "默认：" + def;
        }
        return v;
    }

    private void chooseDshAction(String key, String label) {
        List<String> names = PetConfig.get(this).allNames;
        String[] items = new String[names.size() + 2];
        items[0] = "使用默认工作状态动画";
        items[1] = "不播放动作";
        for (int i = 0; i < names.size(); i++) items[i + 2] = names.get(i);
        int checked = 0;
        String cur = s.dshActionFor(key);
        if ("__none__".equals(cur)) checked = 1;
        else if (cur != null && !cur.isEmpty()) {
            int idx = names.indexOf(cur);
            if (idx >= 0) checked = idx + 2;
        }
        new AlertDialog.Builder(this)
                .setTitle(label + "时播放什么动作")
                .setSingleChoiceItems(items, checked, (d, which) -> {
                    String value;
                    if (which == 0) value = "";
                    else if (which == 1) value = "__none__";
                    else value = names.get(which - 2);
                    s.setDshActionFor(key, value);
                    TextView tv = dshActionLabels.get(key);
                    if (tv != null) tv.setText(dshActionText(key));
                    d.dismiss();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void previewDshAction(String key, int eventIndex) {
        String v = s.dshActionFor(key);
        if ("__none__".equals(v)) {
            Ui.toast(this, "这个状态设为不播放");
            return;
        }
        if (v == null || v.isEmpty()) PetManager.get(this).playEvent("workStatus", eventIndex);
        else PetManager.get(this).playAction(v);
    }

    /* ---------------- 多宠 ---------------- */

    private void buildPets(LinearLayout root) {
        root.addView(Ui.section(this, "宠物设置 · 最多 3 只"));
        petsBox = Ui.vbox(this);
        root.addView(petsBox);
        buildPetRows();
    }

    private void buildPetRows() {
        petsBox.removeAllViews();
        for (int i = 0; i < s.pets.size(); i++) {
            final SettingsStore.PetSpec p = s.pets.get(i);
            LinearLayout card = Ui.card(this);
            LinearLayout top = Ui.hbox(this);
            EditText name = Ui.input(this, "名字", p.name, InputType.TYPE_CLASS_TEXT);
            name.setTextSize(15);
            name.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
                @Override public void onTextChanged(CharSequence c, int a, int b, int d) {}
                @Override public void afterTextChanged(android.text.Editable e) {
                    p.name = e.toString().trim().isEmpty() ? p.id : e.toString().trim();
                }
            });
            top.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            boolean isMain = p.id.equals(s.selectedPet);
            TextView main = Ui.chip(this, isMain ? "主宠" : "设为主宠", isMain, v -> {
                s.selectedPet = p.id;
                s.save();
                buildPetRows();
            });
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mlp.leftMargin = Ui.dp(this, 6);
            top.addView(main, mlp);
            card.addView(top);
            card.addView(Ui.button(this, "性格：" + Personality.normalize(p.personality) + "  ›",
                    v -> showPersonalityPicker(p)));
            card.addView(Ui.text(this, "性格会影响对话语气和 MiMo 朗读风格；好感度决定当前亲近/冷淡程度，两者叠加。",
                    10.5f, Ui.DIM, false));
            if ("自定义".equals(Personality.normalize(p.personality))) {
                card.addView(Ui.label(this, "自定义性格描述"));
                EditText cp = Ui.input(this, "例如：表面冷淡，其实会偷偷关心主人；说话简短，偶尔嘴硬",
                        p.customPersonality == null ? "" : p.customPersonality,
                        InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                cp.setMinLines(2);
                cp.setGravity(Gravity.TOP);
                cp.addTextChangedListener(new android.text.TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
                    @Override public void onTextChanged(CharSequence c, int a, int b, int d) {}
                    @Override public void afterTextChanged(android.text.Editable e) {
                        p.customPersonality = e.toString();
                        s.save();
                    }
                });
                card.addView(cp);
            }
            if (s.emotionEnabled) {
                card.addView(Ui.text(this, "当前情绪：" + Emotion.visual(p)
                        + " · 今日心境：" + Emotion.moodName(p)
                        + "\n" + Emotion.summary(p), 11, Ui.SUB, false));
                if (s.emotionP1Enabled) {
                    card.addView(Ui.slider(this, "情绪敏感度", 60, 140,
                            Math.round((p.emotionSens <= 0 ? 1f : p.emotionSens) * 100), "%",
                            v -> {
                                p.emotionSens = v / 100f;
                                s.save();
                            }));
                    card.addView(Ui.label(this, "自定义禁忌词（逗号分隔）"));
                    EditText tb = Ui.input(this, "例如：讨厌烟味，不要提加班",
                            p.emotionTaboos == null ? "" : p.emotionTaboos,
                            InputType.TYPE_CLASS_TEXT);
                    tb.addTextChangedListener(new android.text.TextWatcher() {
                        @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
                        @Override public void onTextChanged(CharSequence c, int a, int b, int d) {}
                        @Override public void afterTextChanged(android.text.Editable e) {
                            p.emotionTaboos = e.toString();
                            s.save();
                        }
                    });
                    card.addView(tb);
                    card.addView(Ui.smallButton(this, "🎲 随机三个禁忌词", v -> {
                        p.emotionTaboos = EmotionTabooPool.randomThree();
                        s.save();
                        tb.setText(p.emotionTaboos);
                        Ui.toast(this, "已随机生成三个禁忌词");
                    }));
                }
            }
            card.addView(switchRow("显示余额", "按余额档位播动画 + 头顶气泡", p.balance, v -> p.balance = v));
            card.addView(switchRow("自动碎碎念", "这一只是否参与到点碎碎念", p.whisper, v -> p.whisper = v));
            card.addView(switchRow("显示 DSH 状态", "这只宠物是否显示 DSH 工作状态胶囊/气泡", p.dshStatus,
                    v -> { p.dshStatus = v; s.save(); }));
            Affection.refreshWindows(p);
            if (s.hungerEnabled) Hunger.ensure(p);
            Affection.refreshFeedWindow(p);
            String aff = s.affectionSystem
                    ? p.affection + "（" + Affection.tierName(p.affection) + "）"
                    : String.valueOf(p.affection);
            card.addView(Ui.text(this, "好感 " + aff + " · 互动 " + p.interactions
                    + " · 对话 " + p.chats + " 句\n" + (s.hungerEnabled ? Hunger.summary(p) + " · " : "") + "陪伴 " + Ui.formatDuration(p.companionMs)
                    + "\n今日正向 +" + p.affectionDayGain + "/15 · 本小时 +" + p.affectionHourGain + "/6"
                    + " · 投喂 +" + p.feedDayGain + "/8"
                    + " · 积分 " + GameEconomy.points(p),
                    11.5f, Ui.SUB, false));
            int petSize = p.sizeDp > 0 ? p.sizeDp : s.sizeDp;
            card.addView(Ui.slider(this, "这只的大小", 92, Ui.maxPetDp(this), petSize, " dp", v -> {
                p.sizeDp = v;
                s.save();
                for (PetWindow w : PetManager.get(this).windows()) {
                    if (w.id().equals(p.id)) { w.setSizeDp(v, false); break; }
                }
            }));
            if (!isMain) {
                card.addView(switchRow("独立人设", "只给这只宠物用自己的人设；关闭则跟随主宠全局人设",
                        p.usePersona, v -> {
                            p.usePersona = v;
                            s.save();
                            buildPetRows();
                        }));
                if (p.usePersona) {
                    card.addView(Ui.label(this, "这只宠物的人设（只写身份/背景）"));
                    EditText ep = Ui.input(this, "例如：她来自深海，负责照顾主人的起居；性格请在卡片上方单独选择",
                            p.persona == null ? "" : p.persona,
                            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                    ep.setMinLines(3);
                    ep.setGravity(Gravity.TOP);
                    ep.addTextChangedListener(new android.text.TextWatcher() {
                        @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
                        @Override public void onTextChanged(CharSequence c, int a, int b, int d) {}
                        @Override public void afterTextChanged(android.text.Editable e) {
                            p.persona = e.toString();
                        }
                    });
                    card.addView(ep);
                    card.addView(Ui.text(this, "不要在 persona 里重复性格；否则会和上方的性格系统互相打架。",
                            10.5f, Ui.DIM, false));
                    card.addView(Ui.smallButton(this, "恢复默认人设", v -> {
                        p.usePersona = false;
                        p.persona = "";
                        s.save();
                        buildPetRows();
                        Ui.toast(this, "已恢复为跟随全局默认人设");
                    }));
                }
            }
            LinearLayout tools = Ui.hbox(this);
            tools.addView(Ui.text(this, "id: " + p.id + " · 位置会记住", 11, Ui.DIM, false),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView del = Ui.smallButton(this, "删除", v -> {
                if (s.pets.size() <= 1) {
                    Ui.toast(this, "至少留一只哦");
                    return;
                }
                new AlertDialog.Builder(this).setTitle("删除这只？")
                        .setMessage("「" + p.name + "」会从桌面消失，设置与位置一并删除。")
                        .setPositiveButton("删除", (d, w) -> {
                            s.removePet(p.id);
                            buildPetRows();
                            PetManager.get(this).applySettings();
                        })
                        .setNegativeButton("取消", null).show();
            });
            tools.addView(del);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = Ui.dp(this, 8);
            card.addView(tools, tlp);
            petsBox.addView(card);
        }
        if (s.pets.size() < 3) {
            petsBox.addView(Ui.button(this, "＋ 再放一只", v -> {
                if (s.addPet() == null) Ui.toast(this, "最多 3 只哦");
                buildPetRows();
            }));
        }
    }

    private void buildDeviceInfo(LinearLayout root) {
        root.addView(Ui.section(this, "设备信息"));
        LinearLayout device = Ui.card(this);
        device.addView(Ui.text(this, "设备", 14, Ui.TEXT, true));
        infoRow(device, "型号", Build.MANUFACTURER + " " + Build.MODEL);
        infoRow(device, "品牌 / 设备", Build.BRAND + " / " + Build.DEVICE);
        infoRow(device, "主板 / 硬件", Build.BOARD + " / " + Build.HARDWARE);
        infoRow(device, "Android", Build.VERSION.RELEASE + "（API " + Build.VERSION.SDK_INT + "）");
        infoRow(device, "安全补丁", Build.VERSION.SECURITY_PATCH == null ? "未知" : Build.VERSION.SECURITY_PATCH);
        infoRow(device, "64 位支持", Build.SUPPORTED_64_BIT_ABIS.length > 0 ? "是" : "否");
        infoRow(device, "主 ABI", Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "未知");
        infoRow(device, "ABI 列表", Arrays.toString(Build.SUPPORTED_ABIS).replace("[", "").replace("]", ""));
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        infoRow(device, "屏幕", dm.widthPixels + " × " + dm.heightPixels + " · " + dm.densityDpi + " dpi");
        root.addView(device);

        LinearLayout cpu = Ui.card(this);
        cpu.addView(Ui.text(this, "处理器 / 图形", 14, Ui.TEXT, true));
        infoRow(cpu, "CPU 核心", String.valueOf(Runtime.getRuntime().availableProcessors()));
        infoRow(cpu, "CPU 频率", cpuMaxFreq());
        infoRow(cpu, "GPU 渲染器", gpuInfo());
        root.addView(cpu);

        LinearLayout mem = Ui.card(this);
        mem.addView(Ui.text(this, "内存 / 存储", 14, Ui.TEXT, true));
        ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        infoRow(mem, "运行内存", formatBytes(mi.totalMem) + " · 可用 " + formatBytes(mi.availMem));
        deviceMemory = infoRow(mem, "当前占用", "");
        ActivityManager.MemoryInfo ignored = mi;
        infoRow(mem, "App 内存", appMemory());
        try {
            StatFs st = new StatFs(Environment.getDataDirectory().getPath());
            infoRow(mem, "机身存储", formatBytes(st.getAvailableBytes()) + " 可用 / "
                    + formatBytes(st.getTotalBytes()) + " 总");
        } catch (Throwable ignored2) {}
        root.addView(mem);

        LinearLayout net = Ui.card(this);
        net.addView(Ui.text(this, "网络", 14, Ui.TEXT, true));
        deviceNetwork = infoRow(net, "当前网络", "");
        infoRow(net, "IP 地址", ipAddress());
        root.addView(net);

        LinearLayout other = Ui.card(this);
        other.addView(Ui.text(this, "其他", 14, Ui.TEXT, true));
        infoRow(other, "开机时长", Ui.formatDuration(SystemClock.elapsedRealtime()));
        try {
            Intent battery = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (battery != null) {
                int level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
                int pct = level >= 0 && scale > 0 ? level * 100 / scale : -1;
                int temp = battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1);
                infoRow(other, "电池", (pct >= 0 ? pct + "%" : "未知")
                        + (temp > 0 ? " · " + String.format(java.util.Locale.US, "%.1f", temp / 10f) + "°C" : ""));
            }
        } catch (Throwable ignored3) {}
        root.addView(other);

        updateDeviceDynamic();
        deviceHandler.removeCallbacks(deviceTicker);
        roamDebugHandler.removeCallbacks(roamDebugTicker);
        deviceHandler.post(deviceTicker);
    }

    private void updateDeviceDynamic() {
        try {
            ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            long used = Math.max(0, mi.totalMem - mi.availMem);
            int pct = mi.totalMem <= 0 ? 0 : (int) (used * 100 / mi.totalMem);
            if (deviceMemory != null) {
                deviceMemory.setText(formatBytes(used) + " / " + formatBytes(mi.totalMem) + "（" + pct + "%）");
            }
            if (deviceNetwork != null) deviceNetwork.setText(networkStatus());
        } catch (Throwable ignored) {}
    }

    private TextView infoRow(LinearLayout card, String label, String value) {
        LinearLayout row = Ui.hbox(this);
        row.setPadding(0, Ui.dp(this, 7), 0, Ui.dp(this, 7));
        TextView k = Ui.text(this, label, 12.5f, Ui.DIM, false);
        row.addView(k, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.38f));
        TextView v = Ui.text(this, value, 12.5f, Ui.TEXT, false);
        v.setMaxLines(4);
        v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        row.addView(v, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.62f));
        card.addView(row);
        return v;
    }

    private static String formatBytes(long b) {
        if (b <= 0) return "0 B";
        double gb = b / 1073741824.0;
        if (gb >= 1) return String.format(java.util.Locale.US, "%.1f GB", gb);
        return String.format(java.util.Locale.US, "%.0f MB", b / 1048576.0);
    }

    private String cpuMaxFreq() {
        try {
            String s = new String(java.nio.file.Files.readAllBytes(
                    java.nio.file.Paths.get("/sys/devices/system/cpu/cpu0/cpufreq/cpuinfo_max_freq"))).trim();
            long khz = Long.parseLong(s);
            return String.format(java.util.Locale.US, "%.2f GHz", khz / 1000000.0);
        } catch (Throwable t) {
            return "未知";
        }
    }

    private String gpuInfo() {
        EGLDisplay display = EGL14.EGL_NO_DISPLAY;
        EGLContext context = EGL14.EGL_NO_CONTEXT;
        EGLSurface surface = EGL14.EGL_NO_SURFACE;
        try {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            if (display == null || display == EGL14.EGL_NO_DISPLAY) return "未知";
            int[] ver = new int[2];
            EGL14.eglInitialize(display, ver, 0, ver, 1);
            int[] attrib = {EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_NONE};
            EGLConfig[] configs = new EGLConfig[1];
            int[] num = new int[1];
            EGL14.eglChooseConfig(display, attrib, 0, configs, 0, 1, num, 0);
            if (num[0] == 0) return "未知";
            int[] ctxAttr = {EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE};
            context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttr, 0);
            surface = EGL14.eglCreatePbufferSurface(display, configs[0],
                    new int[]{EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE}, 0);
            if (context == null || surface == null) return "未知";
            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) return "未知";
            String renderer = GLES20.glGetString(GLES20.GL_RENDERER);
            String vendor = GLES20.glGetString(GLES20.GL_VENDOR);
            String version = GLES20.glGetString(GLES20.GL_VERSION);
            return (renderer == null ? "未知 GPU" : renderer)
                    + (vendor == null ? "" : " · " + vendor)
                    + (version == null ? "" : "\n" + version);
        } catch (Throwable t) {
            return "未知";
        } finally {
            try { EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_CONTEXT); } catch (Throwable ignored) {}
            try { if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface); } catch (Throwable ignored) {}
            try { if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context); } catch (Throwable ignored) {}
            try { if (display != EGL14.EGL_NO_DISPLAY) EGL14.eglTerminate(display); } catch (Throwable ignored) {}
        }
    }

    private String appMemory() {
        try {
            Debug.MemoryInfo info = new Debug.MemoryInfo();
            Debug.getMemoryInfo(info);
            return formatBytes(info.getTotalPss() * 1024L);
        } catch (Throwable t) {
            long used = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
            return formatBytes(used);
        }
    }

    private String networkStatus() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            Network n = cm == null ? null : cm.getActiveNetwork();
            if (n == null) return "未连接";
            NetworkCapabilities c = cm.getNetworkCapabilities(n);
            if (c == null) return "未连接";
            String type = c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? "Wi-Fi"
                    : c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ? "移动数据"
                    : c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ? "以太网"
                    : c.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ? "VPN" : "其他";
            if (c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) type += " · 已联网";
            return type;
        } catch (Throwable t) {
            return "未知";
        }
    }

    private String ipAddress() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            Network n = cm == null ? null : cm.getActiveNetwork();
            LinkProperties lp = n == null ? null : cm.getLinkProperties(n);
            if (lp == null) return "未知";
            StringBuilder sb = new StringBuilder();
            for (android.net.LinkAddress la : lp.getLinkAddresses()) {
                java.net.InetAddress a = la.getAddress();
                if (a == null || a.isLoopbackAddress()) continue;
                if (sb.length() > 0) sb.append("\n");
                sb.append(a.getHostAddress());
            }
            return sb.length() == 0 ? "未知" : sb.toString();
        } catch (Throwable t) {
            return "未知";
        }
    }

    private void buildDebugOptions(LinearLayout root) {
        root.addView(Ui.section(this, "调试选项"));
        LinearLayout card = Ui.card(this);
        addMenuRow(card, "debug_roam", "漫游调试", "方向、边界探测、自动掉头、终点位置");
        card.addView(Ui.divider(this));
        addMenuRow(card, "debug_tts", "语音链路调试", "唱歌识别、引擎、首音耗时、错误原文");
        card.addView(Ui.divider(this));
        addMenuRow(card, "debug_affection", "好感度结算调试", "每只上限、实际加分、拦截原因、结算日志");
        card.addView(Ui.divider(this));
        addMenuRow(card, "debug_tokens", "Token 消耗统计", "对话、好感、唱歌、语音分类统计");
        root.addView(card);
        LinearLayout shot = Ui.card(this);
        shot.addView(Ui.button(this, "立即触发读屏吐槽", v -> PetManager.get(this).screenComment(true)));
        shot.addView(Ui.text(this, "需要开启无障碍服务，并在 DSH 联动设置里配置读屏吐槽。", 10.5f, Ui.DIM, false));
        root.addView(shot);
    }

    private void buildTtsDebug(LinearLayout root) {
        root.addView(Ui.section(this, "语音链路调试"));
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "当前引擎：" + ("system".equals(s.ttsEngine) ? "系统 TTS" : "MiMo 在线")
                + "\n模型：" + s.ttsModel + ("mimo-v2.5-tts-voicedesign".equals(s.ttsModel) ? "" : " · 音色：" + s.ttsVoice)
                + "\n启用：" + s.ttsEnabled + " · 自动对话：" + s.ttsAutoChat
                + ("mimo-v2.5-tts-voicedesign".equals(s.ttsModel)
                    ? "\n唱歌：不支持（文本设计音色）"
                    : "\n自动唱歌：" + s.ttsSinging + " · 唱歌识别：本地明确请求优先，AI 1 token 兜底"),
                12, Ui.SUB, false));
        card.addView(Ui.divider(this));
        card.addView(Ui.button(this, "刷新日志", v -> recreate()));
        card.addView(Ui.button(this, "清空日志", v -> {
            TtsDebug.clear();
            recreate();
        }));
        root.addView(card);
        root.addView(Ui.section(this, "最近语音链路"));
        LinearLayout log = Ui.card(this);
        TextView text = Ui.text(this, TtsDebug.dump(), 10.5f, Ui.SUB, false);
        text.setTextIsSelectable(true);
        log.addView(text);
        root.addView(log);
    }

    private void buildAffectionDebug(LinearLayout root) {
        root.addView(Ui.section(this, "好感度结算调试"));
        LinearLayout rules = Ui.card(this);
        rules.addView(Ui.text(this, "每只独立：今日正向 " + Affection.DAILY_CAP
                + " · 每小时正向 " + Affection.HOURLY_CAP
                + " · 投喂正向 " + Affection.FEED_DAILY_CAP
                + " · 扣分不受上限限制\n饥饿每小时 -3，饱腹 ≤35 时投喂好感减半，虚弱时投喂不加好感。"
                + "\n判断方式：" + ("ai".equals(s.affectionJudgeMode) ? "AI 云端" : "本地关键词"),
                12, Ui.SUB, false));
        root.addView(rules);
        for (SettingsStore.PetSpec p : s.pets) {
            LinearLayout card = Ui.card(this);
            Affection.refreshWindows(p);
            card.addView(Ui.text(this, p.name + " · " + Affection.tierName(p.affection)
                    + " " + p.affection, 14, Ui.TEXT, true));
            card.addView(Ui.text(this, "今日正向 +" + p.affectionDayGain + "/" + Affection.DAILY_CAP
                    + " · 本小时 +" + p.affectionHourGain + "/" + Affection.HOURLY_CAP
                    + " · 投喂 +" + p.feedDayGain + "/" + Affection.FEED_DAILY_CAP
                    + "\n" + Hunger.summary(p) + "\n" + Emotion.summary(p)
                    + "\n禁忌：" + (s.emotionP1Enabled ? (p.emotionTaboos == null || p.emotionTaboos.trim().isEmpty() ? "未设置" : p.emotionTaboos) : "P1 未开启")
                    + "\n互动 " + p.interactions + " · 对话 " + p.chats + " 句", 11, Ui.DIM, false));
            card.addView(Ui.button(this, "重置这只的今日/小时上限", v -> {
                p.affectionDayKey = 0;
                p.affectionDayGain = 0;
                p.affectionHourKey = 0;
                p.affectionHourGain = 0;
                p.feedDayKey = 0;
                p.feedDayGain = 0;
                s.save();
                AffectionDebug.log(p.id + " 手动重置今日/小时上限");
                recreate();
            }));
            card.addView(Ui.button(this, "⚠ 重置这只好感度", v -> confirmResetAffection(p)));
            root.addView(card);
        }
        LinearLayout tools = Ui.card(this);
        tools.addView(Ui.button(this, "刷新日志", v -> recreate()));
        tools.addView(Ui.button(this, "清空日志", v -> {
            AffectionDebug.clear();
            recreate();
        }));
        tools.addView(Ui.button(this, "⚠ 重置全部好感度", v -> confirmResetAllAffection()));
        root.addView(tools);
        root.addView(Ui.section(this, "最近结算"));
        LinearLayout log = Ui.card(this);
        TextView text = Ui.text(this, AffectionDebug.dump(), 10.5f, Ui.SUB, false);
        text.setTextIsSelectable(true);
        log.addView(text);
        root.addView(log);
    }

    private void buildTokenDebug(LinearLayout root) {
        root.addView(Ui.section(this, "Token 消耗统计"));
        LinearLayout card = Ui.card(this);
        TextView report = Ui.text(this, TokenStats.report(this), 11, Ui.SUB, false);
        report.setTextIsSelectable(true);
        card.addView(report);
        card.addView(Ui.button(this, "设置费用单价（元/百万 token）", v -> showTokenPriceDialog()));
        card.addView(Ui.button(this, "刷新", v -> recreate()));
        card.addView(Ui.button(this, "清空统计", v -> {
            TokenStats.reset(this);
            recreate();
        }));
        card.addView(Ui.text(this, "统计只存在本机；基础与语音分开，语音按字符计费时看字符数。",
                10.5f, Ui.DIM, false));
        root.addView(card);
    }

    private void confirmResetAffection(SettingsStore.PetSpec pet) {
        showDangerConfirm("重置好感度？",
                "「" + pet.name + "」的好感度将从 " + pet.affection
                        + " 变为 0，档位回到普通。\n\n今日/小时上限也会清空。\n此操作不可撤销。",
                "确认重置", () -> {
                    pet.affection = 0;
                    pet.affectionDayKey = 0;
                    pet.affectionDayGain = 0;
                    pet.affectionHourKey = 0;
                    pet.affectionHourGain = 0;
                    pet.lastPraiseAt = 0;
                    pet.lastInsultAt = 0;
                    pet.lastDirectPenaltyAt = 0;
                    pet.lastAiBonusAt = 0;
                    s.save();
                    AffectionDebug.log(pet.id + " 手动重置好感度为 0");
                    recreate();
                });
    }

    private void confirmResetAllAffection() {
        showDangerConfirm("重置全部好感度？",
                "所有宠物的好感度都会变为 0，档位回到普通，今日/小时上限清空。\n\n此操作不可撤销。",
                "确认全部重置", () -> {
                    for (SettingsStore.PetSpec pet : s.pets) {
                        pet.affection = 0;
                        pet.affectionDayKey = 0;
                        pet.affectionDayGain = 0;
                        pet.affectionHourKey = 0;
                        pet.affectionHourGain = 0;
                        pet.lastPraiseAt = 0;
                        pet.lastInsultAt = 0;
                        pet.lastDirectPenaltyAt = 0;
                        pet.lastAiBonusAt = 0;
                    }
                    s.save();
                    AffectionDebug.log("手动重置全部好感度为 0");
                    recreate();
                });
    }

    private void showDangerConfirm(String title, String message, String confirmText, Runnable onConfirm) {
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.vbox(this);
        box.setBackground(Ui.round(Ui.BG2, 20, Ui.BAD, 1));
        box.setPadding(Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 14));

        LinearLayout head = Ui.hbox(this);
        head.addView(Ui.text(this, "⚠", 22, Ui.BAD, true));
        TextView titleView = Ui.text(this, title, 17, Ui.TEXT, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = Ui.dp(this, 8);
        head.addView(titleView, tlp);
        TextView close = Ui.text(this, "✕", 20, Ui.SUB, false);
        close.setGravity(Gravity.CENTER);
        close.setOnClickListener(v -> dialog.dismiss());
        head.addView(close);
        box.addView(head);

        TextView body = Ui.text(this, message, 12, Ui.SUB, false);
        body.setLineSpacing(Ui.dp(this, 3), 1f);
        body.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 14));
        box.addView(body);

        LinearLayout actions = Ui.hbox(this);
        TextView cancel = Ui.button(this, "取消", v -> dialog.dismiss());
        actions.addView(cancel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp.leftMargin = Ui.dp(this, 8);
        TextView confirm = Ui.button(this, confirmText, v -> {
            dialog.dismiss();
            onConfirm.run();
        });
        confirm.setTextColor(0xFFFF6B7A);
        actions.addView(confirm, clp);
        box.addView(actions);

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

    private void showTokenPriceDialog() {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.vbox(this);
        box.setBackground(Ui.round(Ui.BG2, 20, Ui.LINE, 1));
        box.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
        box.addView(Ui.text(this, "费用单价 · 元 / 百万 token", 16, Ui.TEXT, true));
        box.addView(Ui.text(this, "API 不返回实际金额，费用为本地估算。可手填峰谷价，也可从你维护的 JSON 地址同步。",
                11, Ui.DIM, false));
        box.addView(Ui.label(this, "价格表 JSON 地址（可选）"));
        EditText syncUrl = Ui.input(this, "https://example.com/deepseek-price.json", s.priceSyncUrl, InputType.TYPE_CLASS_TEXT);
        box.addView(syncUrl);
        TextView syncStatus = Ui.text(this, s.priceUpdatedAt > 0
                ? "上次同步：" + new java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA)
                    .format(new java.util.Date(s.priceUpdatedAt))
                : "尚未同步", 10.5f, Ui.DIM, false);
        box.addView(syncStatus);
        box.addView(Ui.smallButton(this, "同步价格表", v -> {
            String u = syncUrl.getText() == null ? "" : syncUrl.getText().toString().trim();
            s.priceSyncUrl = u;
            s.save();
            syncStatus.setText("同步中…");
            new Thread(() -> {
                String msg = PriceBook.sync(this, u);
                runOnUiThread(() -> {
                    syncStatus.setText(msg);
                    Ui.toast(this, msg);
                });
            }, "price-sync").start();
        }));

        box.addView(Ui.divider(this));
        box.addView(Ui.text(this, "峰时", 13, Ui.ACCENT, true));
        EditText ph = Ui.input(this, "命中输入", String.valueOf(s.costPeakHit), InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText pm = Ui.input(this, "未命中输入", String.valueOf(s.costPeakMiss), InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText po = Ui.input(this, "输出", String.valueOf(s.costPeakOut), InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        box.addView(ph); box.addView(pm); box.addView(po);
        box.addView(Ui.text(this, "谷时", 13, Ui.GOOD, true));
        EditText oh = Ui.input(this, "命中输入", String.valueOf(s.costOffHit), InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText om = Ui.input(this, "未命中输入", String.valueOf(s.costOffMiss), InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText oo = Ui.input(this, "输出", String.valueOf(s.costOffOut), InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        box.addView(oh); box.addView(om); box.addView(oo);
        box.addView(Ui.label(this, "峰时开始 / 结束（HH:mm）"));
        LinearLayout times = Ui.hbox(this);
        EditText startAt = Ui.input(this, "08:30", s.pricePeakStart, InputType.TYPE_CLASS_TEXT);
        EditText endAt = Ui.input(this, "00:30", s.pricePeakEnd, InputType.TYPE_CLASS_TEXT);
        times.addView(startAt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        elp.leftMargin = Ui.dp(this, 8);
        times.addView(endAt, elp);
        box.addView(times);
        box.addView(Ui.text(this, "时区：" + s.priceTimeZone + " · 跨午夜时间段也支持", 10.5f, Ui.DIM, false));
        box.addView(Ui.button(this, "保存峰谷价", v -> {
            try { s.costPeakHit = Float.parseFloat(ph.getText().toString().trim()); } catch (Throwable ignored) {}
            try { s.costPeakMiss = Float.parseFloat(pm.getText().toString().trim()); } catch (Throwable ignored) {}
            try { s.costPeakOut = Float.parseFloat(po.getText().toString().trim()); } catch (Throwable ignored) {}
            try { s.costOffHit = Float.parseFloat(oh.getText().toString().trim()); } catch (Throwable ignored) {}
            try { s.costOffMiss = Float.parseFloat(om.getText().toString().trim()); } catch (Throwable ignored) {}
            try { s.costOffOut = Float.parseFloat(oo.getText().toString().trim()); } catch (Throwable ignored) {}
            s.pricePeakStart = startAt.getText().toString().trim();
            s.pricePeakEnd = endAt.getText().toString().trim();
            s.save();
            dialog.dismiss();
            recreate();
        }));
        box.addView(Ui.button(this, "取消", v -> dialog.dismiss()));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        dialog.setContentView(scroll);
        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            win.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.92f),
                    (int) (getResources().getDisplayMetrics().heightPixels * 0.78f));
            win.setGravity(Gravity.CENTER);
        }
        dialog.show();
    }

    private void buildRoamDebug(LinearLayout root) {
        root.addView(Ui.section(this, "漫游调试"));
        LinearLayout card = Ui.card(this);
        card.addView(switchRow("漫游调试日志", "记录 JS 请求移动、边界探测、自动掉头、终点位置",
                s.roamDebug, v -> {
                    s.roamDebug = v;
                    s.save();
                    RoamDebug.enabled = v;
                }));
        RoamDebug.enabled = s.roamDebug;
        card.addView(Ui.button(this, "立即触发一次漫游", v -> {
            RoamDebug.enabled = true;
            PetManager.get(this).debugRoam();
            refreshRoamDebug();
        }));
        card.addView(Ui.button(this, "刷新状态", v -> refreshRoamDebug()));
        card.addView(Ui.button(this, "清空日志", v -> {
            RoamDebug.clear();
            refreshRoamDebug();
        }));
        root.addView(card);
        root.addView(Ui.section(this, "漫游状态 / 日志"));
        LinearLayout logCard = Ui.card(this);
        debugText = Ui.text(this, "", 11, Ui.SUB, false);
        debugText.setTextIsSelectable(true);
        logCard.addView(debugText);
        root.addView(logCard);
        refreshRoamDebug();
        roamDebugHandler.removeCallbacks(roamDebugTicker);
        roamDebugHandler.post(roamDebugTicker);
    }

    private void refreshRoamDebug() {
        if (debugText == null) return;
        String state = "";
        try { state = PetManager.get(this).roamDebugInfo(); } catch (Throwable ignored) {}
        debugText.setText(state + "\n\n" + RoamDebug.dump());
    }

    /* ---------------- 关于 ---------------- */

    private void showSinglePetExportDialog() {
        java.util.List<SettingsStore.PetSpec> pets = new java.util.ArrayList<>(s.pets);
        if (pets.isEmpty()) { Ui.toast(this, "还没有宠物"); return; }
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.dialogPanel(this);
        box.addView(Ui.text(this, "导出指定女仆", 16, Ui.TEXT, true));
        box.addView(Ui.text(this, "只导出这只的人设、宠物数据、聊天记忆和 SoulMemory；不包含自定义表情/全局设置。",
                10.5f, Ui.DIM, false));
        for (SettingsStore.PetSpec pet : pets) {
            LinearLayout row = Ui.hbox(this);
            row.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
            row.setBackground(Ui.round(0x0AFFFFFF, 12, 0x1AFFFFFF, 1));
            LinearLayout col = Ui.vbox(this);
            col.addView(Ui.text(this, pet.name == null ? pet.id : pet.name, 14, Ui.TEXT, true));
            col.addView(Ui.text(this, pet.id + " · 好感 " + pet.affection + " · 积分 " + GameEconomy.points(pet),
                    10.5f, Ui.DIM, false));
            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(Ui.text(this, "›", 22, Ui.SUB, false));
            row.setOnClickListener(v -> {
                dialog.dismiss();
                pendingBackupPetId = pet.id;
                startPetDocument(pet.id);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 8);
            box.addView(row, lp);
        }
        box.addView(Ui.button(this, "取消", v -> dialog.dismiss()));
        Ui.styleDialog(dialog, this, box, 0.92f, -1);
        dialog.show();
    }

    private void startPetDocument(String petId) {
        String stamp = new java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.CHINA)
                .format(new java.util.Date());
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/zip");
        i.putExtra(Intent.EXTRA_TITLE, "dafiyu-pet-" + petId + "-" + stamp + ".zip");
        try { startActivityForResult(i, REQ_BACKUP_EXPORT_PET); }
        catch (Throwable t) { Ui.toast(this, "打不开文件选择器"); }
    }

    private void showBackupExportDialog() {
        final String[] labels = {"设置、人设与宠物数据", "聊天、草稿与长期摘要", "SoulMemory 记忆骨架", "自定义表情", "自定义动画"};
        final String[] keys = {"settings", "memory", "soul", "memes", "anims"};
        final boolean[] checked = {true, true, true, true, true};
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.dialogPanel(this);
        box.addView(Ui.text(this, "导出全部女仆", 16, Ui.TEXT, true));
        box.addView(Ui.text(this, "选择要打包的内容；API Key 永远不会导出。", 10.5f, Ui.DIM, false));
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            LinearLayout row = Ui.hbox(this);
            row.setPadding(0, Ui.dp(this, 7), 0, Ui.dp(this, 7));
            row.addView(Ui.text(this, labels[i], 12.5f, Ui.TEXT, false),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            Ui.Toggle sw = Ui.toggle(this, "", checked[i], v -> checked[idx] = v);
            row.addView(sw);
            box.addView(row);
            if (i < labels.length - 1) box.addView(Ui.divider(this));
        }
        LinearLayout actions = Ui.hbox(this);
        actions.addView(Ui.button(this, "取消", v -> dialog.dismiss()),
                new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1f));
        TextView export = Ui.primary(this, "导出", v -> {
            pendingBackupSections.clear();
            for (int i = 0; i < keys.length; i++) if (checked[i]) pendingBackupSections.add(keys[i]);
            if (pendingBackupSections.isEmpty()) { Ui.toast(this, "至少选择一项"); return; }
            dialog.dismiss();
            String stamp = new java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.CHINA)
                    .format(new java.util.Date());
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/zip");
            i.putExtra(Intent.EXTRA_TITLE, "dafiyu-backup-" + stamp + ".zip");
            try { startActivityForResult(i, REQ_BACKUP_EXPORT); }
            catch (Throwable t) { Ui.toast(this, "打不开文件选择器"); }
        });
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1f);
        elp.leftMargin = Ui.dp(this, 8);
        actions.addView(export, elp);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = Ui.dp(this, 10);
        box.addView(actions, alp);
        Ui.styleDialog(dialog, this, box, 0.92f, -1);
        dialog.show();
    }

    private void buildAbout(LinearLayout root) {
        root.addView(Ui.section(this, "二创"));
        LinearLayout credit = Ui.card(this);
        credit.addView(Ui.text(this, "二创制作：风似乎轻吹过", 16, Ui.TEXT, true));
        credit.addView(Ui.text(this, "哔哩哔哩个人空间：https://b23.tv/lF0P4iG", 11.5f, Ui.SUB, false));
        credit.addView(Ui.text(this, "本 App 为免费二创，请勿付费购买；若你是付费获得的，请立即退款并向发布者举报。",
                11.5f, Ui.DIM, false));
        credit.addView(Ui.button(this, "打开二创制作者主页", v -> openUrl("https://b23.tv/lF0P4iG")));
        root.addView(credit);

        root.addView(Ui.section(this, "致谢"));
        LinearLayout thanks = Ui.card(this);
        thanks.addView(Ui.text(this, "dsh-pet 原项目", 15, Ui.TEXT, true));
        thanks.addView(Ui.text(this, "作者：PC2005-cloud · MIT License", 11.5f, Ui.SUB, false));
        thanks.addView(Ui.text(this, "没有 dsh-pet 的开源素材与实现，就没有这个安卓二创。感谢原作者。",
                11.5f, Ui.DIM, false));
        thanks.addView(Ui.button(this, "打开 dsh-pet 原项目", v -> openUrl("https://github.com/PC2005-cloud/dsh-pet")));
        thanks.addView(Ui.divider(this));
        thanks.addView(Ui.text(this, "Nekowhale 表情知识库", 15, Ui.TEXT, true));
        thanks.addView(Ui.text(this, "项目：dsh-nekowhale-stickers · Loping151", 11.5f, Ui.SUB, false));
        thanks.addView(Ui.text(this, "表情作者：可以叫我云大人 / 雾雪 · kiriyuki.com", 11.5f, Ui.SUB, false));
        thanks.addView(Ui.text(this, "知识库代码 Apache-2.0；表情素材与标注数据 CC BY-NC 4.0，仅限非商业使用。"
                + "本项目额外提供了 322 张表情的预标注、搜索规则和 GIF 素材。", 11.5f, Ui.DIM, false));
        thanks.addView(Ui.button(this, "打开 dsh-nekowhale-stickers", v -> openUrl("https://github.com/Loping151/dsh-nekowhale-stickers")));
        thanks.addView(Ui.button(this, "打开表情作者 kiriyuki.com", v -> openUrl("https://kiriyuki.com")));
        root.addView(thanks);

        root.addView(Ui.section(this, "女仆搬家"));
        LinearLayout backup = Ui.card(this);
        backup.addView(Ui.text(this, "导出/导入女仆数据", 15, Ui.TEXT, true));
        backup.addView(Ui.text(this, "可单独选择：设置/人设/宠物、聊天与记忆、SoulMemory、自定义表情、自定义动画。\n"
                + "人设、宠物人设和自定义性格都包含在“设置、人设与宠物数据”里。\n"
                + "不包含：API Key、在线表情缓存。导入会覆盖当前数据，完成后需要重启 App。",
                11, Ui.DIM, false));
        backup.addView(Ui.button(this, "导出全部女仆备份", v -> showBackupExportDialog()));
        backup.addView(Ui.button(this, "导出指定女仆", v -> showSinglePetExportDialog()));
        backup.addView(Ui.button(this, "导入女仆备份", v -> new AlertDialog.Builder(this)
                .setTitle("导入并覆盖？")
                .setMessage("当前设置、聊天记忆和自定义素材会被备份内容覆盖。\n此操作不可撤销。")
                .setPositiveButton("选择备份文件", (d, w) -> {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    try { startActivityForResult(i, REQ_BACKUP_IMPORT); }
                    catch (Throwable t) { Ui.toast(this, "打不开文件选择器"); }
                })
                .setNegativeButton("取消", null)
                .show()));
        root.addView(backup);

        root.addView(Ui.section(this, "隐私与关于"));
        LinearLayout card = Ui.card(this);
        String verName = "";
        int verCode = 0;
        try {
            android.content.pm.PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            verName = pi.versionName == null ? "" : pi.versionName;
            verCode = (int) (android.os.Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode);
        } catch (Throwable ignored) {}
        infoRow(card, "软件版本", verName + "（versionCode " + verCode + "）");
        updateStatus = Ui.text(this, "检查 GitHub 上是否有新版本", 11.5f, Ui.DIM, false);
        card.addView(updateStatus);
        updateButton = Ui.button(this, "检查更新", v -> {
            if (updateUrl != null && !updateUrl.isEmpty()) openUrl(updateUrl);
            else checkForUpdate();
        });
        card.addView(updateButton);
        card.addView(Ui.button(this, "打开发布页", v -> openUrl(UpdateChecker.REPO + "/releases")));
        card.addView(Ui.divider(this));
        card.addView(Ui.text(this,
                "· 不收集任何数据；对话/余额请求直连你配置的 API\n"
                        + "· 无障碍不读取屏幕内容；前台感知默认关闭，只读包名\n"
                        + "· 在线表情库默认关闭；开启后仅向 kiriyuki.com 请求表情元数据和 GIF，不上传对话或记忆\n"
                        + "· 动画素材来自 dsh-pet 0.3.7（MIT）",
                12.5f, Ui.SUB, false));
        card.addView(Ui.divider(this));
        card.addView(Ui.button(this, "重新查看首次引导", v -> {
            s.onboarded = false;
            s.save();
            startActivity(new Intent(this, OnboardingActivity.class));
        }));
        card.addView(Ui.button(this, "清除对话记忆", v -> new AlertDialog.Builder(this)
                .setTitle("清除记忆？")
                .setMessage("所有宠物的对话历史都会删掉，无法恢复。")
                .setPositiveButton("清除", (d, w) -> {
                    for (SettingsStore.PetSpec p : s.pets) MemoryStore.clear(this, p.id);
                    Ui.toast(this, "记忆已清空");
                }).setNegativeButton("取消", null).show()));
        card.addView(Ui.button(this, "恢复默认设置", v -> new AlertDialog.Builder(this)
                .setTitle("恢复默认？")
                .setMessage("外观、物理、模型、余额和宠物设置都会重置；对话记忆也会清空。")
                .setPositiveButton("恢复", (d, w) -> {
                    PetManager.get(this).stop();
                    s.resetAll();
                    recreate();
                }).setNegativeButton("取消", null).show()));
        String vn = "";
        try { vn = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Throwable ignored) {}
        TextView ver = Ui.text(this, "大肥鱼桌宠 " + vn + " · 106 个动画 · dsh-pet 安卓悬浮复刻", 10.5f, Ui.DIM, false);
        ver.setGravity(Gravity.CENTER);
        ver.setPadding(0, Ui.dp(this, 14), 0, 0);
        card.addView(ver);
        root.addView(card);
    }

    private void checkForUpdate() {
        if (updateStatus == null) return;
        updateStatus.setTextColor(Ui.SUB);
        updateStatus.setText("正在检查 GitHub Release…");
        if (updateButton != null) updateButton.setEnabled(false);
        new Thread(() -> {
            UpdateChecker.Result r = UpdateChecker.check(this);
            runOnUiThread(() -> {
                if (updateButton != null) updateButton.setEnabled(true);
                if (!r.ok) {
                    updateUrl = null;
                    updateStatus.setTextColor(Ui.BAD);
                    updateStatus.setText("检查失败：" + r.error);
                    if (updateButton != null) updateButton.setText("重试");
                    return;
                }
                if (r.hasUpdate) {
                    updateUrl = r.apkUrl != null && !r.apkUrl.isEmpty() ? r.apkUrl : r.pageUrl;
                    updateStatus.setTextColor(Ui.GOOD);
                    updateStatus.setText("发现新版本 " + r.latest + "（当前 " + r.current + "）"
                            + (r.apkUrl.isEmpty() ? "\n这个 Release 没有 APK 附件，将打开发布页" : "\n点击下面按钮下载 APK"));
                    if (updateButton != null) updateButton.setText("下载 " + r.latest);
                } else {
                    updateUrl = null;
                    updateStatus.setTextColor(Ui.GOOD);
                    updateStatus.setText("已是最新版本（" + r.current + "）");
                    if (updateButton != null) updateButton.setText("再检查一次");
                }
            });
        }, "github-update-check").start();
    }

    /* ---------------- 通用控件 ---------------- */

    private Ui.Toggle toggleInRow(LinearLayout row) {
        for (int i = 0; i < row.getChildCount(); i++) {
            if (row.getChildAt(i) instanceof Ui.Toggle) return (Ui.Toggle) row.getChildAt(i);
        }
        return null;
    }

    private LinearLayout switchRow(String title, String desc, boolean value, Consumer<Boolean> change) {
        return switchRow(title, desc, value, change, true);
    }

    private LinearLayout switchRow(String title, String desc, boolean value, Consumer<Boolean> change,
                                   boolean enabled) {
        LinearLayout row = Ui.hbox(this);
        row.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        LinearLayout col = Ui.vbox(this);
        col.addView(Ui.text(this, title, 14, Ui.TEXT, true));
        if (desc != null && !desc.isEmpty()) {
            TextView d = Ui.text(this, desc, 11.5f, Ui.DIM, false);
            d.setPadding(0, Ui.dp(this, 2), Ui.dp(this, 8), 0);
            col.addView(d);
        }
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Ui.Toggle sw = Ui.toggle(this, "", value, checked -> {
            if (enabled) change.accept(checked);
        });
        sw.setEnabled(enabled);
        sw.setAlpha(enabled ? 1f : 0.45f);
        row.addView(sw);
        return row;
    }

    private EditText input(LinearLayout card, String label, String hint, String value, int type) {
        TextView l = Ui.label(this, label);
        card.addView(l);
        EditText e = Ui.input(this, hint, value, type);
        card.addView(e);
        return e;
    }

    /* ---------------- 保存 / 测试 ---------------- */

    private void readTexts() {
        if (apiBase != null) s.apiBase = text(apiBase);
        if (apiKey != null) s.apiKey = text(apiKey);
        if (model != null) s.model = text(model);
        if (persona != null) s.persona = text(persona);
        if (ttsBase != null) s.ttsBase = text(ttsBase);
        if (ttsKey != null) s.ttsKey = text(ttsKey);
        if (ttsVoiceDesign != null) s.ttsVoiceDesign = text(ttsVoiceDesign);
        if (ttsStyle != null) s.ttsStyle = text(ttsStyle);
        if (webKeyInput != null) s.webSearchKey = text(webKeyInput);
        if (webBaseInput != null) s.webSearchBase = text(webBaseInput);
        if (balanceUrl != null) s.balanceUrl = text(balanceUrl);
        if (balanceKey != null) s.balanceKey = text(balanceKey);
        if (fullBalance != null) s.fullBalance = text(fullBalance);
        if (dshUrl != null) s.dshUrl = text(dshUrl);
        if (foregroundBlock != null) s.foregroundBlockList = text(foregroundBlock);
    }

    private String text(EditText e) {
        return e.getText() == null ? "" : e.getText().toString().trim();
    }

    private void applyAppearanceLive() {
        PetManager m = PetManager.get(this);
        if (!s.enabled) {
            m.stop();
            return;
        }
        if (m.isStarted()) {
            for (PetWindow p : m.windows()) p.onGlobalSettingsChanged();
            return;
        }
        if (PetAccessibilityService.isConnected()) {
            PetAccessibilityService.showPet();
        } else if (Ui.canOverlay(this)) {
            m.start(this, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY);
        }
    }

    private void saveAll() {
        readTexts();
        s.save();
        PetManager m = PetManager.get(this);
        if (!s.enabled) {
            m.stop();
        } else if (m.isStarted()) {
            m.applySettings();
        } else if (Ui.accessibilityEnabled(this) || Ui.canOverlay(this)) {
            if (PetAccessibilityService.isConnected()) {
                PetAccessibilityService.showPet();
            } else if (Ui.canOverlay(this)) {
                m.start(this, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY);
            }
        }
        Ui.toast(this, "已保存并应用");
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

    private void testChat() {
        readTexts();
        s.save();
        chatStatus.setTextColor(Ui.SUB);
        chatStatus.setText("测试中…（最多 60 秒）");
        ChatEngine.test(this, r -> runOnUiThread(() -> {
            if (r.ok) {
                chatStatus.setTextColor(Ui.GOOD);
                chatStatus.setText("✓ 连接成功：" + r.text);
            } else {
                chatStatus.setTextColor(Ui.BAD);
                chatStatus.setText("✗ " + r.error);
            }
        }));
    }

    private void testBalance() {
        readTexts();
        s.save();
        balanceStatus.setTextColor(Ui.SUB);
        balanceStatus.setText("查询中…");
        BalanceClient.query(this, r -> runOnUiThread(() -> {
            if (r.ok) {
                balanceStatus.setTextColor(Ui.GOOD);
                balanceStatus.setText("✓ " + r.headline + (r.detail.isEmpty() ? "" : " · " + r.detail));
            } else {
                balanceStatus.setTextColor(Ui.BAD);
                balanceStatus.setText("✗ " + (r.message == null ? "查询失败" : r.message));
            }
        }));
    }

    private String lanPrefix() {
        try {
            Enumeration<NetworkInterface> ifs = NetworkInterface.getNetworkInterfaces();
            String fallback = null;
            while (ifs != null && ifs.hasMoreElements()) {
                NetworkInterface ni = ifs.nextElement();
                if (ni == null || !ni.isUp() || ni.isLoopback()) continue;
                Enumeration<InetAddress> addrs = ni.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress a = addrs.nextElement();
                    if (!(a instanceof Inet4Address) || a.isLoopbackAddress()) continue;
                    String ip = a.getHostAddress();
                    if (ip == null || ip.startsWith("169.254.")) continue;
                    int dot = ip.lastIndexOf('.');
                    if (dot <= 0) continue;
                    String prefix = ip.substring(0, dot + 1);
                    String name = ni.getName() == null ? "" : ni.getName().toLowerCase();
                    if (name.contains("wlan") || name.contains("wifi") || name.contains("ap")) return prefix;
                    if (fallback == null) fallback = prefix;
                }
            }
            return fallback;
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean portOpen(String host, int port, int timeoutMs) {
        Socket sock = null;
        try {
            sock = new Socket();
            sock.connect(new InetSocketAddress(host, port), timeoutMs);
            return true;
        } catch (Throwable t) {
            return false;
        } finally {
            if (sock != null) try { sock.close(); } catch (Throwable ignored) {}
        }
    }

    private static boolean validDshSource(org.json.JSONObject o, boolean precise) {
        if (o == null) return false;
        if (!precise) return true;
        String pose = o.optString("pose", "");
        org.json.JSONObject sections = o.optJSONObject("sections");
        org.json.JSONObject ws = sections == null ? null : sections.optJSONObject("workStatus");
        boolean bridgeLike = o.has("session") || o.has("events") || o.has("task");
        boolean uniqueSix = pose.equals("thinking") || pose.equals("working")
                || pose.equals("result") || pose.equals("waiting");
        return ws != null || bridgeLike || uniqueSix;
    }

    private void detectLanDsh() {
        final String prefix = lanPrefix();
        if (prefix == null) {
            dshStatus.setTextColor(Ui.BAD);
            dshStatus.setText("✗ 没有检测到 Wi-Fi/局域网 IPv4 地址，请先连接同一 Wi-Fi");
            return;
        }
        final boolean precise = "precise".equals(s.dshMode);
        dshStatus.setTextColor(Ui.SUB);
        dshStatus.setText("正在扫描 " + prefix + "0/24 的 3080/3921/3922…");
        new Thread(() -> {
            final java.util.List<String[]> found = new java.util.ArrayList<>();
            final String[] candidates = new String[]{
                    "http://%s:3080/dsh-pet-7340/state",
                    "http://%s:3922/pet-state",
                    "http://%s:3921/pet-state"
            };
            final int[] ports = {3080, 3922, 3921};
            ExecutorService pool = Executors.newFixedThreadPool(32);
            CompletionService<String[]> cs = new ExecutorCompletionService<>(pool);
            int submitted = 0;
            for (int i = 1; i <= 254; i++) {
                final String host = prefix + i;
                for (int j = 0; j < candidates.length; j++) {
                    final String url = String.format(candidates[j], host);
                    final int port = ports[j];
                    submitted++;
                    cs.submit(() -> {
                        if (!portOpen(host, port, 140)) return null;
                        try {
                            org.json.JSONObject o = DshSync.fetch(url, false);
                            if (!validDshSource(o, precise)) return null;
                            String pose = o.optString("pose", "");
                            org.json.JSONObject sec = o.optJSONObject("sections");
                            org.json.JSONObject ws = sec == null ? null : sec.optJSONObject("workStatus");
                            String d = ws != null ? ws.optString("state", "idle") : pose;
                            return new String[]{url, d};
                        } catch (Throwable ignored) {
                            return null;
                        }
                    });
                }
            }
            try {
                for (int i = 0; i < submitted; i++) {
                    java.util.concurrent.Future<String[]> f = cs.take();
                    String[] got = f.get();
                    if (got != null) {
                        boolean exists = false;
                        for (String[] h : found) if (h[0].equals(got[0])) { exists = true; break; }
                        if (!exists) found.add(got);
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                pool.shutdownNow();
            }
            runOnUiThread(() -> {
                if (found.isEmpty()) {
                    dshStatus.setTextColor(Ui.BAD);
                    dshStatus.setText("✗ 局域网 " + prefix + "0/24 没找到状态源。确认另一台设备已监听 0.0.0.0、同一 Wi-Fi、防火墙放行");
                    return;
                }
                for (String[] h : found) s.rememberDshSource(h[0], "局域网 · " + h[1]);
                s.dshSync = true;
                s.dshUrl = found.get(0)[0];
                s.save();
                if (dshUrl != null) dshUrl.setText(s.dshUrl);
                if (dshSwitch != null) dshSwitch.setChecked(true);
                refreshDshSourceList();
                dshStatus.setTextColor(Ui.GOOD);
                dshStatus.setText("✓ 发现 " + found.size() + " 个状态源，已选 " + s.dshUrl);
                PetManager.get(this).applySettings();
                Ui.toast(this, "发现 " + found.size() + " 个局域网状态源，可在列表切换");
            });
        }, "dsh-lan-scan").start();
    }

    private void autoDetectDsh() {
        readTexts();
        if ("lan".equals(s.dshScope)) {
            detectLanDsh();
            return;
        }
        String current = dshUrl == null ? "" : dshUrl.getText().toString().trim();
        boolean precise = "precise".equals(s.dshMode);
        final String[] candidates = precise
                ? new String[]{
                    "http://127.0.0.1:3080/dsh-pet-7340/state",
                    "http://127.0.0.1:3100/dsh-pet-7340/state",
                    "http://127.0.0.1:3922/pet-state",
                    "http://127.0.0.1:3923/pet-state",
                    current
                }
                : new String[]{
                    current,
                    "http://127.0.0.1:3080/dsh-pet-7340/state",
                    "http://127.0.0.1:3100/dsh-pet-7340/state",
                    "http://127.0.0.1:3921/pet-state",
                    "http://127.0.0.1:3922/pet-state"
                };
        dshStatus.setTextColor(Ui.SUB);
        dshStatus.setText("正在探测本机 DSH…");
        new Thread(() -> {
            String hit = null;
            String detail = "";
            for (String c : candidates) {
                if (c == null || c.isEmpty() || c.equals(hit)) continue;
                try {
                    org.json.JSONObject o = DshSync.fetch(c, false);
                    String pose = o.optString("pose", "");
                    org.json.JSONObject sections = o.optJSONObject("sections");
                    org.json.JSONObject ws = sections == null ? null : sections.optJSONObject("workStatus");
                    boolean uniqueSix = pose.equals("thinking") || pose.equals("working")
                            || pose.equals("result") || pose.equals("waiting");
                    // bridge / dsh-pet 会带 session/events/task；旧版 pet-sync 只有 busy/ok，不能当精准源
                    boolean bridgeLike = o.has("session") || o.has("events") || o.has("task");
                    boolean sixSource = ws != null || uniqueSix || bridgeLike;
                    // 精准模式不接受只有 busy/ok 的旧 pet-state
                    if (precise && !sixSource) continue;
                    hit = c;
                    detail = (ws != null ? ws.optString("state", "idle") : pose)
                            + (o.optString("tool", "").isEmpty() ? "" : " · " + o.optString("tool", ""));
                    break;
                } catch (Throwable ignored) {}
            }
            final String fh = hit;
            final String fd = detail;
            runOnUiThread(() -> {
                if (fh == null) {
                    dshStatus.setTextColor(Ui.BAD);
                    dshStatus.setText(precise
                            ? "✗ 没找到精准状态源。3080 的 dsh-pet 未加载；可启动 bridge/dsha-pet-bridge.mjs --port 3922，或启用 dsh-pet 插件"
                            : "✗ 没找到状态源。确认状态源正在运行，或先启动 bridge/dsha-pet-bridge.mjs");
                    return;
                }
                dshUrl.setText(fh);
                s.dshSync = true;
                s.dshUrl = fh;
                s.rememberDshSource(fh, "本机");
                s.save();
                refreshDshSourceList();
                if (dshSwitch != null) dshSwitch.setChecked(true);
                dshStatus.setTextColor(Ui.GOOD);
                dshStatus.setText("✓ 已连接 " + fh + "（" + fd + "）");
                PetManager.get(this).applySettings();
                Ui.toast(this, "已连接本地 DSH");
            });
        }, "dsh-detect").start();
    }

    private void testDsh() {
        readTexts();
        s.save();
        dshStatus.setTextColor(Ui.SUB);
        dshStatus.setText("连接中…");
        final String url = s.dshUrl;
        new Thread(() -> {
            String msg;
            boolean ok = false;
            try {
                org.json.JSONObject o = DshSync.fetch(url, false);
                ok = true;
                msg = "✓ " + o.optString("pose", "?") + " · " + o.optString("tool", "")
                        + (o.optString("text", "").isEmpty() ? "" : " · " + o.optString("text", ""))
                        + (o.optJSONObject("balance") != null ? " · 有余额" : "");
            } catch (Throwable t) {
                msg = "✗ 连不上：" + (t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage());
            }
            final boolean fok = ok;
            final String fm = msg;
            runOnUiThread(() -> {
                dshStatus.setTextColor(fok ? Ui.GOOD : Ui.BAD);
                dshStatus.setText(fm);
            });
        }, "dsh-test").start();
    }
}
