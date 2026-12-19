package io.dsh.pet;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.InputStream;
import java.util.List;

/**
 * 悬浮聊天面板：点桌宠菜单「对话」直接在当前屏幕聊，不跳 App。
 * 面板固定在屏幕上方 45% 区域，键盘弹出时输入框仍在键盘上方。
 */
public final class FloatingChat {
    public interface Listener {
        void onClosed();
        void onOpenFull();
        void onReply(String text, String image, boolean sing);
        void onError(String message);
        void onSent();
        void onNeedSettings();
    }

    private final Context ctx;
    private final WindowManager wm;
    private final int type;
    private final PetWindow pet;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());

    private LinearLayout panel;
    private LinearLayout messages;
    private ScrollView scroll;
    private EditText input;
    private TextView sendBtn, headerStatus, keyHint, ttsIcon;
    private View typing;
    private WindowManager.LayoutParams params;
    private boolean added;
    private boolean busy;
    private boolean clearArmed;
    private LinearLayout clearConfirm;
    private int panelW, panelH;
    private int screenW, screenH;
    private float dragRawX, dragRawY;
    private int dragStartX, dragStartY;

    public FloatingChat(Context ctx, WindowManager wm, int type, PetWindow pet, Listener l) {
        this.ctx = ctx;
        this.wm = wm;
        this.type = type;
        this.pet = pet;
        this.listener = l;
        this.screenW = Ui.screenW(ctx);
        this.screenH = Ui.screenH(ctx);
        this.panelW = Math.min(screenW - Ui.dp(ctx, 24), Ui.dp(ctx, 360));
        this.panelH = Math.min((int) (screenH * 0.45f), Ui.dp(ctx, 420));
        build();
        if (input != null) {
            String draft = ChatDraft.load(ctx, pet.id());
            if (draft != null && !draft.isEmpty()) {
                input.setText(draft);
                input.setSelection(input.length());
            }
        }
    }

    private void build() {
        panel = new LinearLayout(ctx);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(Ui.round(0xF2161E2E, 24, 0x447EA6FF, 1));
        panel.setElevation(Ui.dp(ctx, 16));
        panel.setClipToPadding(false);

        // 头部
        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(ctx, 14), Ui.dp(ctx, 9), Ui.dp(ctx, 8), Ui.dp(ctx, 7));

        LinearLayout titleBox = new LinearLayout(ctx);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        titleBox.setPadding(0, 0, Ui.dp(ctx, 4), 0);
        TextView name = Ui.text(ctx, pet.name(), 15, Ui.TEXT, true);
        name.setTypeface(Ui.font(ctx));
        titleBox.addView(name);
        headerStatus = Ui.text(ctx, "", 10.5f, Ui.SUB, false);
        titleBox.addView(headerStatus);
        head.addView(titleBox, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        // 拖动头部
        head.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    dragRawX = e.getRawX();
                    dragRawY = e.getRawY();
                    dragStartX = params.x;
                    dragStartY = params.y;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    params.x = dragStartX + (int) (e.getRawX() - dragRawX);
                    params.y = dragStartY + (int) (e.getRawY() - dragRawY);
                    clampWindow();
                    try { wm.updateViewLayout(panel, params); } catch (Throwable ignored) {}
                    return true;
                default:
                    return true;
            }
        });

        ttsIcon = icon("🔇", v -> toggleTts());
        TextView whisper = icon("💭", v -> doWhisper());
        TextView clear = icon("🗑", v -> doClear());
        TextView full = icon("↗", v -> {
            dismiss();
            listener.onOpenFull();
        });
        TextView close = icon("✕", v -> dismiss());
        head.addView(ttsIcon);
        head.addView(whisper);
        head.addView(clear);
        head.addView(full);
        head.addView(close);
        if (ttsIcon != null) {
            SettingsStore st = SettingsStore.get(ctx);
            ttsIcon.setText(st.ttsAutoChat ? "🔊" : "🔇");
            ttsIcon.setTextColor(st.ttsAutoChat ? Ui.ACCENT : Ui.SUB);
        }
        panel.addView(head);

        // 消息区
        scroll = new ScrollView(ctx);
        scroll.setFillViewport(true);
        messages = new LinearLayout(ctx);
        messages.setOrientation(LinearLayout.VERTICAL);
        messages.setPadding(Ui.dp(ctx, 10), Ui.dp(ctx, 2), Ui.dp(ctx, 10), Ui.dp(ctx, 4));
        scroll.addView(messages, new ScrollView.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        panel.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // 输入区
        LinearLayout inputBar = new LinearLayout(ctx);
        inputBar.setOrientation(LinearLayout.HORIZONTAL);
        inputBar.setGravity(Gravity.CENTER_VERTICAL);
        inputBar.setPadding(Ui.dp(ctx, 9), Ui.dp(ctx, 5), Ui.dp(ctx, 9), Ui.dp(ctx, 9));
        input = Ui.input(ctx, "和她说点什么…", "", InputType.TYPE_CLASS_TEXT);
        input.setTextSize(14);
        input.setMaxLines(3);
        input.setMinHeight(Ui.dp(ctx, 42));
        input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        input.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                send();
                return true;
            }
            return false;
        });
        inputBar.addView(input, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        sendBtn = Ui.primary(ctx, "发送", v -> send());
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(Ui.dp(ctx, 66), Ui.dp(ctx, 42));
        slp.leftMargin = Ui.dp(ctx, 6);
        sendBtn.setLayoutParams(slp);
        sendBtn.setTextSize(13);
        inputBar.addView(sendBtn);
        panel.addView(inputBar);

        params = new WindowManager.LayoutParams(
                panelW, panelH, type,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN;
        if (Build.VERSION.SDK_INT >= 28) {
            params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        params.x = (screenW - panelW) / 2;
        params.y = Ui.statusBarH(ctx) + Ui.dp(ctx, 10);
    }

    private TextView icon(String s, View.OnClickListener l) {
        TextView t = Ui.text(ctx, s, 16, Ui.SUB, false);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(ctx, 9), Ui.dp(ctx, 4), Ui.dp(ctx, 9), Ui.dp(ctx, 4));
        t.setOnClickListener(l);
        t.setClickable(true);
        return t;
    }

    private void clampWindow() {
        params.x = Math.max(-panelW / 3, Math.min(screenW - panelW / 3, params.x));
        params.y = Math.max(Ui.dp(ctx, 4), Math.min(screenH - Ui.dp(ctx, 90), params.y));
    }

    public void show() {
        if (added) return;
        updateStatus();
        loadHistory();
        panel.setAlpha(0f);
        panel.setScaleX(0.96f);
        panel.setScaleY(0.96f);
        panel.setPivotX(panelW / 2f);
        panel.setPivotY(0);
        try {
            wm.addView(panel, params);
            added = true;
        } catch (Throwable t) {
            added = false;
            listener.onClosed();
            Ui.toast(ctx.getApplicationContext(), "悬浮聊天打不开：" + t.getClass().getSimpleName());
            return;
        }
        panel.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(160).start();
        panel.post(() -> {
            input.requestFocus();
        });
    }

    private void updateStatus() {
        SettingsStore s = SettingsStore.get(ctx);
        boolean hasKey = s.apiKey != null && !s.apiKey.trim().isEmpty();
        String line = hasKey ? "在线 · " + s.model : "未配置模型";
        if (s.emotionEnabled && s.emotionP1Enabled && !s.hideEmotionUi) {
            SettingsStore.PetSpec ep = s.getPet(pet.id());
            if (ep != null) line += "\n" + Emotion.visual(ep) + " · 心境 " + Emotion.moodName(ep);
        }
        headerStatus.setText(line);
        headerStatus.setMaxLines(2);
        headerStatus.setTextColor(hasKey ? Ui.GOOD : Ui.WARN);
    }

    private void loadHistory() {
        messages.removeAllViews();
        List<MemoryStore.Msg> all = MemoryStore.all(ctx, pet.id());
        if (all.isEmpty()) {
            addPet("我在呢～想聊点什么？", null);
            return;
        }
        int start = Math.max(0, all.size() - 24);
        for (int i = start; i < all.size(); i++) {
            MemoryStore.Msg m = all.get(i);
            if ("user".equals(m.role)) addUser(m.content);
            else addPet(m.content, null);
        }
        scrollDown();
    }

    private void send() {
        if (busy) return;
        String text = input.getText() == null ? "" : input.getText().toString().trim();
        if (text.isEmpty()) return;
        SettingsStore s = SettingsStore.get(ctx);
        if (s.apiKey == null || s.apiKey.trim().isEmpty()) {
            listener.onError("还没有配置对话模型。点 ↗ 去 App 设置里填 API Key。");
            dismiss();
            return;
        }
        // 原 LSPosed ModifyDoubleTap：开启双击悬浮聊天后，发送不再关闭窗口，
        // 用户消息和回复直接渲染在面板里，宠物头顶气泡照常显示。
        boolean keepOpen = s.doubleTapChat;
        input.setText("");
        ChatDraft.clear(ctx, pet.id());
        if (!keepOpen) hideKeyboard();
        busy = true;
        setSendEnabled(false);
        if (keepOpen) {
            addUser(text);
            showTyping();
        } else {
            listener.onSent();
        }
        ChatEngine.generate(ctx, pet.id(), text, r -> {
            busy = false;
            setSendEnabled(true);
            if (keepOpen) removeTyping();
            if (r.ok) {
                if (keepOpen) addPet(r.text, r.image);
                listener.onReply(r.text, r.image, r.sing);
            } else if (keepOpen) {
                addError(r.error);
            } else {
                listener.onError(r.error);
            }
        });
        // 未开启常驻模式时保持原版：输入完成即收起面板，回复走宠物头顶气泡
        if (!keepOpen) dismiss();
    }

    private void toggleTts() {
        SettingsStore s = SettingsStore.get(ctx);
        s.ttsAutoChat = !s.ttsAutoChat;
        if (s.ttsAutoChat) s.ttsEnabled = true;
        s.save();
        if (ttsIcon != null) {
            ttsIcon.setText(s.ttsAutoChat ? "🔊" : "🔇");
            ttsIcon.setTextColor(s.ttsAutoChat ? Ui.ACCENT : Ui.SUB);
        }
        Ui.toast(ctx, s.ttsAutoChat ? "已开启对话朗读" : "已关闭对话朗读");
    }

    private void doWhisper() {
        if (busy) return;
        SettingsStore s = SettingsStore.get(ctx);
        if (s.apiKey == null || s.apiKey.trim().isEmpty()) {
            addError("碎碎念需要先配置 API Key。");
            return;
        }
        busy = true;
        setSendEnabled(false);
        showTyping();
        ChatEngine.whisper(ctx, pet.id(), r -> {
            busy = false;
            setSendEnabled(true);
            removeTyping();
            if (r.ok) {
                addPet(r.text, r.image);
                listener.onReply(r.text, r.image, false);
            } else {
                addError(r.error);
            }
        });
    }

    private void doClear() {
        if (clearConfirm != null) {
            hideClearConfirm();
            return;
        }
        clearArmed = true;
        clearConfirm = new LinearLayout(ctx);
        clearConfirm.setOrientation(LinearLayout.VERTICAL);
        clearConfirm.setPadding(Ui.dp(ctx, 14), Ui.dp(ctx, 9), Ui.dp(ctx, 14), Ui.dp(ctx, 9));
        clearConfirm.setBackground(Ui.round(0x33FF6B81, 12, 0x66FF6B81, 1));
        clearConfirm.addView(Ui.text(ctx, "确定清空这只宠物的全部对话记忆？", 12.5f, 0xFFFFD7DD, true));
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.END);
        TextView cancel = Ui.smallButton(ctx, "取消", v -> hideClearConfirm());
        row.addView(cancel);
        TextView ok = Ui.smallButton(ctx, "确认清空", v -> {
            hideClearConfirm();
            MemoryStore.clear(ctx, pet.id());
            loadHistory();
        });
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        olp.leftMargin = Ui.dp(ctx, 6);
        row.addView(ok, olp);
        clearConfirm.addView(row);
        panel.addView(clearConfirm, 1);
    }

    private void hideClearConfirm() {
        clearArmed = false;
        if (clearConfirm != null) {
            try { panel.removeView(clearConfirm); } catch (Throwable ignored) {}
            clearConfirm = null;
        }
    }

    /* ---------------- 气泡 ---------------- */

    private void addUser(String text) {
        LinearLayout row = horizontal(Gravity.END);
        row.addView(new View(ctx), new LinearLayout.LayoutParams(0, 1, 1f));
        LinearLayout bubble = bubbleBg(0xFF2E4B85, 0x337EA6FF);
        TextView t = Ui.text(ctx, text, 13.5f, 0xFFF3F8FF, false);
        t.setMaxWidth(panelW - Ui.dp(ctx, 80));
        bubble.addView(t);
        row.addView(bubble);
        messages.addView(row, msgLp());
        scrollDown();
    }

    private void addPet(String text, String image) {
        LinearLayout row = horizontal(Gravity.START);
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView name = Ui.text(ctx, pet.name(), 9.5f, Ui.PINK, true);
        name.setPadding(Ui.dp(ctx, 4), 0, 0, Ui.dp(ctx, 2));
        col.addView(name);
        LinearLayout bubble = bubbleBg(0xFF1B2436, 0x2AFFFFFF);
        TextView t = Ui.text(ctx, text, 13.5f, Ui.TEXT, false);
        t.setMaxWidth(panelW - Ui.dp(ctx, 80));
        bubble.addView(t);
        if (image != null && !image.isEmpty()) {
            ImageView iv = new ImageView(ctx);
            iv.setAdjustViewBounds(true);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(ctx, 100));
            ilp.topMargin = Ui.dp(ctx, 5);
            bubble.addView(iv, ilp);
            loadMeme(iv, image);
        }
        col.addView(bubble);
        row.addView(col);
        row.addView(new View(ctx), new LinearLayout.LayoutParams(0, 1, 1f));
        messages.addView(row, msgLp());
        scrollDown();
    }

    private void addSystem(String text) {
        TextView t = Ui.text(ctx, text, 11, Ui.DIM, false);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Ui.dp(ctx, 4), 0, Ui.dp(ctx, 4));
        messages.addView(t);
        scrollDown();
    }

    private void addError(String text) {
        LinearLayout card = bubbleBg(0xFF2A171B, 0x44FF7C8A);
        card.setPadding(Ui.dp(ctx, 11), Ui.dp(ctx, 8), Ui.dp(ctx, 11), Ui.dp(ctx, 8));
        card.addView(Ui.text(ctx, "✗ " + text, 12, Ui.BAD, false));
        TextView open = Ui.text(ctx, "去 App 设置 →", 11, Ui.ACCENT, true);
        open.setPadding(0, Ui.dp(ctx, 4), 0, 0);
        open.setOnClickListener(v -> listener.onNeedSettings());
        card.addView(open);
        messages.addView(card, msgLp());
        scrollDown();
    }

    private LinearLayout horizontal(int gravity) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(gravity);
        return row;
    }

    private LinearLayout bubbleBg(int color, int stroke) {
        LinearLayout b = new LinearLayout(ctx);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setPadding(Ui.dp(ctx, 11), Ui.dp(ctx, 8), Ui.dp(ctx, 11), Ui.dp(ctx, 8));
        b.setBackground(Ui.round(color, 14, stroke, 1));
        return b;
    }

    private LinearLayout.LayoutParams msgLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(ctx, 6);
        return lp;
    }

    private void loadMeme(ImageView iv, String name) {
        new Thread(() -> {
            Bitmap bmp = null;
            try {
                InputStream in = PetConfig.get(ctx).openMeme(ctx, name);
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeStream(in, null, o);
                in.close();
                int sample = 1;
                while (o.outWidth / sample > 500) sample *= 2;
                in = PetConfig.get(ctx).openMeme(ctx, name);
                BitmapFactory.Options o2 = new BitmapFactory.Options();
                o2.inSampleSize = sample;
                bmp = BitmapFactory.decodeStream(in, null, o2);
                in.close();
            } catch (Throwable ignored) {}
            final Bitmap fb = bmp;
            main.post(() -> {
                if (fb != null) {
                    iv.setImageBitmap(fb);
                    scrollDown();
                } else {
                    iv.setVisibility(View.GONE);
                }
            });
        }, "float-meme").start();
    }

    /* ---------------- 输入 / 键盘 ---------------- */

    private void showTyping() {
        if (typing != null) return;
        LinearLayout row = horizontal(Gravity.START);
        LinearLayout bubble = bubbleBg(0xFF1B2436, 0x2AFFFFFF);
        bubble.addView(Ui.text(ctx, "正在想…", 12, Ui.SUB, false));
        row.addView(bubble);
        typing = row;
        messages.addView(row, msgLp());
        scrollDown();
    }

    private void removeTyping() {
        if (typing == null) return;
        messages.removeView(typing);
        typing = null;
        scrollDown();
    }

    private void setSendEnabled(boolean on) {
        sendBtn.setEnabled(on);
        sendBtn.setAlpha(on ? 1f : 0.5f);
    }

    private void scrollDown() {
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    private void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager) ctx.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
        } catch (Throwable ignored) {}
    }

    public void dismiss() {
        ChatDraft.save(ctx, pet.id(), input == null || input.getText() == null ? "" : input.getText().toString());
        if (!added) {
            listener.onClosed();
            return;
        }
        hideKeyboard();
        panel.animate().alpha(0f).scaleX(0.96f).scaleY(0.96f).setDuration(120)
                .withEndAction(() -> {
                    try { if (added) wm.removeView(panel); } catch (Throwable ignored) {}
                    added = false;
                    listener.onClosed();
                }).start();
    }

    public boolean isShowing() { return added; }
}
