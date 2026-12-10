package io.dsh.pet;

import android.app.Activity;
import android.app.Dialog;
import android.content.ComponentName;
import android.content.Context;
import android.provider.Settings;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.PorterDuff;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/** 一套轻量的原生 UI 工具：暗色卡片、圆角、大字触屏控件。 */
public final class Ui {
    public static final int BG = 0xFF080C15;
    public static final int BG2 = 0xFF0D1320;
    public static final int CARD = 0xFF141C2B;
    public static final int CARD2 = 0xFF1B2436;
    public static final int LINE = 0xFF2A3448;
    public static final int TEXT = 0xFFEDF3FC;
    public static final int SUB = 0xFF93A2BC;
    public static final int DIM = 0xFF64728A;
    public static final int ACCENT = 0xFF7EA6FF;
    public static final int PINK = 0xFFFF9CCB;
    public static final int GOOD = 0xFF63D8A3;
    public static final int WARN = 0xFFFFC46B;
    public static final int BAD = 0xFFFF7C8A;

    private static Typeface font;

    private Ui() {}

    public static int dp(Context c, float v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    public static float dpf(Context c, float v) {
        return v * c.getResources().getDisplayMetrics().density;
    }

    public static Typeface font(Context c) {
        if (font == null) {
            try {
                font = Typeface.createFromAsset(c.getAssets(), "fonts/candy.ttf");
            } catch (Throwable t) {
                font = Typeface.DEFAULT_BOLD;
            }
        }
        return font;
    }

    public static GradientDrawable round(int color, float radiusDp, int strokeColor, float strokeDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(AppCtx.get(), radiusDp));
        if (strokeDp > 0 && strokeColor != 0) {
            d.setStroke(Math.max(1, dp(AppCtx.get(), strokeDp)), strokeColor);
        }
        return d;
    }

    public static GradientDrawable round(int color, float radiusDp) {
        return round(color, radiusDp, 0, 0);
    }

    public static GradientDrawable gradient(int top, int bottom, float radiusDp) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{top, bottom});
        d.setCornerRadius(dp(AppCtx.get(), radiusDp));
        return d;
    }

    public static RippleDrawable ripple(int color, float radiusDp) {
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), round(color, radiusDp), null);
    }

    public static LinearLayout vbox(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout hbox(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    /** 统一暗色弹窗面板，和设置卡片同一套颜色/圆角/描边。 */
    public static LinearLayout dialogPanel(Context c) {
        LinearLayout box = vbox(c);
        box.setPadding(dp(c, 16), dp(c, 14), dp(c, 16), dp(c, 14));
        box.setBackground(round(BG2, 20, LINE, 1));
        return box;
    }

    public static void styleDialog(Dialog dialog, Context c, View box, float widthRatio, float heightRatio) {
        dialog.setContentView(box);
        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            int w = (int) (c.getResources().getDisplayMetrics().widthPixels * widthRatio);
            int h = heightRatio <= 0 ? WindowManager.LayoutParams.WRAP_CONTENT
                    : (int) (c.getResources().getDisplayMetrics().heightPixels * heightRatio);
            win.setLayout(w, h);
            win.setGravity(Gravity.CENTER);
        }
    }

    public static LinearLayout card(Context c) {
        LinearLayout l = vbox(c);
        l.setPadding(dp(c, 16), dp(c, 14), dp(c, 16), dp(c, 14));
        l.setBackground(round(CARD, 20, LINE, 0.6f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(c, 12);
        l.setLayoutParams(lp);
        return l;
    }

    public static View spacer(Context c, int h) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(c, h)));
        return v;
    }

    public static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(0x1AFFFFFF);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(c, 0.5f)));
        lp.topMargin = dp(c, 8);
        lp.bottomMargin = dp(c, 8);
        v.setLayoutParams(lp);
        return v;
    }

    public static TextView text(Context c, CharSequence s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setLineSpacing(dp(c, 2), 1f);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    public static TextView title(Context c, CharSequence s) {
        TextView t = text(c, s, 20, TEXT, true);
        t.setTypeface(font(c));
        return t;
    }

    public static TextView section(Context c, CharSequence s) {
        TextView t = text(c, s, 13, ACCENT, true);
        t.setLetterSpacing(0.06f);
        t.setPadding(dp(c, 4), dp(c, 10), 0, dp(c, 8));
        return t;
    }

    public static TextView sub(Context c, CharSequence s) {
        return text(c, s, 12.5f, SUB, false);
    }

    public static TextView button(Context c, CharSequence s, View.OnClickListener l) {
        TextView t = text(c, s, 15, TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(c, 48));
        t.setPadding(dp(c, 16), dp(c, 12), dp(c, 16), dp(c, 12));
        t.setBackground(ripple(0xFF23304A, 15));
        t.setOnClickListener(l);
        t.setClickable(true);
        t.setFocusable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, 8);
        t.setLayoutParams(lp);
        return t;
    }

    public static TextView primary(Context c, CharSequence s, View.OnClickListener l) {
        TextView t = text(c, s, 16, 0xFF0B1220, true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(c, 52));
        t.setPadding(dp(c, 16), dp(c, 14), dp(c, 16), dp(c, 14));
        GradientDrawable bg = gradient(0xFFA9C4FF, 0xFF7EA6FF, 16);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33000000), bg, null));
        t.setOnClickListener(l);
        t.setClickable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, 8);
        t.setLayoutParams(lp);
        return t;
    }

    public static TextView smallButton(Context c, CharSequence s, View.OnClickListener l) {
        TextView t = text(c, s, 13, TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 14), dp(c, 9), dp(c, 14), dp(c, 9));
        t.setBackground(ripple(0xFF23304A, 13));
        t.setOnClickListener(l);
        t.setClickable(true);
        t.setMinHeight(dp(c, 40));
        return t;
    }

    public static TextView chip(Context c, CharSequence s, boolean active, View.OnClickListener l) {
        TextView t = text(c, s, 13, active ? 0xFF0B1220 : SUB, active);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 13), dp(c, 8), dp(c, 13), dp(c, 8));
        t.setBackground(active ? ripple(0xFF9DBBFF, 20) : ripple(0xFF1C2537, 20));
        t.setOnClickListener(l);
        t.setClickable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(c, 8);
        t.setLayoutParams(lp);
        return t;
    }

    public interface ToggleChange { void onChange(boolean checked); }

    /** 明确的「开/关」胶囊按钮：开=绿色，关=深灰；不依赖系统 Switch 主题。 */
    public static final class Toggle extends TextView {
        private boolean checked;
        private ToggleChange change;

        Toggle(Context c) {
            super(c);
            setGravity(Gravity.CENTER);
            setTextSize(12);
            setTypeface(Typeface.DEFAULT_BOLD);
            setPadding(dp(c, 12), dp(c, 6), dp(c, 12), dp(c, 6));
            setMinWidth(dp(c, 82));
            setMinHeight(dp(c, 38));
            setClickable(true);
            setFocusable(true);
            setOnClickListener(v -> {
                setCheckedInternal(!checked, true);
                if (change != null) change.onChange(checked);
            });
            apply();
        }

        private void setCheckedInternal(boolean b, boolean notify) {
            checked = b;
            apply();
        }

        public void setChecked(boolean b) {
            setCheckedInternal(b, false);
        }

        public boolean isChecked() { return checked; }

        public void setOnChange(ToggleChange l) { change = l; }

        private void apply() {
            setText(checked ? "● 已开启" : "○ 已关闭");
            setTextColor(checked ? 0xFFC9FBE6 : 0xFF9AA7BA);
            setBackground(round(checked ? 0xFF1E6B4F : 0xFF2A3448, 19,
                    checked ? 0xFF63D8A3 : 0xFF3B475C, 1));
            setContentDescription(checked ? "已开启" : "已关闭");
        }
    }

    public static Toggle toggle(Context c, CharSequence label, boolean checked, ToggleChange l) {
        Toggle t = new Toggle(c);
        t.setChecked(checked);
        t.setOnChange(l);
        return t;
    }

    public static LinearLayout slider(Context c, String label, int min, int max, int value,
                                      String suffix, final OnInt change) {
        LinearLayout box = vbox(c);
        LinearLayout head = hbox(c);
        TextView name = text(c, label, 14, TEXT, true);
        final TextView val = text(c, value + suffix, 14, ACCENT, true);
        val.setGravity(Gravity.END);
        head.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(val);
        box.addView(head);
        SeekBar bar = new SeekBar(c);
        bar.setMax(Math.max(1, max - min));
        bar.setProgress(Math.max(0, Math.min(max - min, value - min)));
        bar.setPadding(0, dp(c, 2), 0, dp(c, 2));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int p, boolean fromUser) {
                int v = min + p;
                val.setText(v + suffix);
                if (change != null) change.on(v);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        box.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        box.setPadding(0, dp(c, 4), 0, dp(c, 4));
        return box;
    }

    public interface OnInt { void on(int value); }

    public static EditText input(Context c, String hint, String value, int type) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setText(value == null ? "" : value);
        e.setTextSize(15);
        e.setTextColor(TEXT);
        e.setHintTextColor(DIM);
        e.setInputType(type);
        e.setBackground(round(0xFF0F1624, 13, LINE, 0.8f));
        e.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12));
        e.setMinHeight(dp(c, 48));
        e.setSelectAllOnFocus(false);
        return e;
    }

    public static TextView label(Context c, String s) {
        TextView t = text(c, s, 12.5f, SUB, false);
        t.setPadding(0, dp(c, 8), 0, dp(c, 4));
        return t;
    }

    public static void toast(Context c, CharSequence s) {
        try { Toast.makeText(c, s, Toast.LENGTH_SHORT).show(); } catch (Throwable ignored) {}
    }

    public static void styleWindow(Activity a) {
        try {
            Window w = a.getWindow();
            w.setStatusBarColor(BG);
            w.setNavigationBarColor(BG);
            if (Build.VERSION.SDK_INT >= 30) {
                w.setDecorFitsSystemWindows(true);
            }
            w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        } catch (Throwable ignored) {}
    }

    public static int screenW(Context c) {
        try {
            WindowManager wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
            DisplayMetrics dm = new DisplayMetrics();
            // 优先真实屏幕尺寸；悬浮窗旋转后 currentWindowMetrics 可能是旧窗口/Insets 尺寸
            wm.getDefaultDisplay().getRealMetrics(dm);
            if (dm.widthPixels > 0) return dm.widthPixels;
        } catch (Throwable ignored) {}
        try {
            WindowManager wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
            if (Build.VERSION.SDK_INT >= 30) return wm.getCurrentWindowMetrics().getBounds().width();
        } catch (Throwable ignored) {}
        return c.getResources().getDisplayMetrics().widthPixels;
    }

    public static int screenH(Context c) {
        try {
            WindowManager wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
            DisplayMetrics dm = new DisplayMetrics();
            wm.getDefaultDisplay().getRealMetrics(dm);
            if (dm.heightPixels > 0) return dm.heightPixels;
        } catch (Throwable ignored) {}
        try {
            WindowManager wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
            if (Build.VERSION.SDK_INT >= 30) return wm.getCurrentWindowMetrics().getBounds().height();
        } catch (Throwable ignored) {}
        return c.getResources().getDisplayMetrics().heightPixels;
    }

    /** 桌宠尺寸上限（dp）。允许超过屏幕宽度，窗口会居中裁切。 */
    public static int maxPetDp(Context c) {
        return 800;
    }

    public static int statusBarH(Context c) {
        int id = c.getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (id > 0) return c.getResources().getDimensionPixelSize(id);
        return dp(c, 28);
    }

    public static boolean accessibilityEnabled(Context c) {
        try {
            String v = Settings.Secure.getString(c.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (v == null) return false;
            ComponentName cn = new ComponentName(c, PetAccessibilityService.class);
            return v.contains(cn.flattenToString());
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean canOverlay(Context c) {
        try { return Settings.canDrawOverlays(c); } catch (Throwable t) { return false; }
    }

    public static void marginBottom(View v, Context c, int dp) {
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp instanceof LinearLayout.LayoutParams) {
            ((LinearLayout.LayoutParams) lp).bottomMargin = dp(c, dp);
        }
    }

    public static void weight(View v, float w) {
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp instanceof LinearLayout.LayoutParams) {
            ((LinearLayout.LayoutParams) lp).weight = w;
            ((LinearLayout.LayoutParams) lp).width = 0;
        }
    }
    /** 陪伴时长：X年X月X日X时X分X秒。 */
    public static String formatDuration(long ms) {
        long sec = Math.max(0, ms / 1000);
        long days = sec / 86400;
        long years = days / 365;
        long months = (days % 365) / 30;
        long day = (days % 365) % 30;
        long hour = (sec % 86400) / 3600;
        long min = (sec % 3600) / 60;
        long second = sec % 60;
        return years + "年" + months + "月" + day + "日" + hour + "时" + min + "分" + second + "秒";
    }

}
