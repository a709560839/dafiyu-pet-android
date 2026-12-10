package io.dsh.pet;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Insets;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.List;

/** 对话页：触屏优先的聊天气泡、快捷短语、表情包、记忆与碎碎念。 */
public final class ChatActivity extends Activity {
    private String petId;
    private String petName;
    private ScrollView scroll;
    private LinearLayout messages;
    private EditText input;
    private TextView sendBtn, status, thinkDeepChip, thinkLevelChip, ttsChip, petChip;
    private View typing;
    private View thinkingRow;
    private TextView thinkingBody;
    private long thinkStart;
    private View keyBanner;
    private LinearLayout attachRow;
    private TextView attachChip;
    private File attachFile;
    private String attachName = "";
    private String attachMime = "";
    private boolean busy;
    private int msgCount;
    private long lastMsgTs = 0;
    private LinearLayout rootView;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        AppCtx.init(this);
        PetConfig.get(this);
        Ui.styleWindow(this);
        petId = getIntent().getStringExtra("petId");
        SettingsStore s = SettingsStore.get(this);
        if (petId == null) {
            SettingsStore.PetSpec p = s.primary();
            petId = p.id;
        }
        SettingsStore.PetSpec spec = s.getPet(petId);
        petName = spec == null ? "蓝毛小女仆" : spec.name;
        setContentView(build());
        applyImeInsets();
        restoreDraft();
        loadHistory();
        if (s.apiKey == null || s.apiKey.trim().isEmpty()) {
            addKeyBanner();
        }
    }

    @Override protected void onResume() {
        super.onResume();
        PetManager.get(this).setUiVisible(true);
        PetManager.get(this).setOverlayVisible(SettingsStore.get(this).showPetInChat);
        PetManager.get(this).setUiMode("chat");
        updateStatus();
        updatePetChip();
        updateTtsChip();
        updateThinkControls();
    }

    @Override protected void onPause() {
        saveDraft();
        super.onPause();
        PetManager.get(this).setUiVisible(false);
        PetManager.get(this).setOverlayVisible(true);
        PetManager.get(this).clearUiMode("chat");
    }

    @Override protected void onDestroy() {
        saveDraft();
        super.onDestroy();
        try { PetManager.get(this).resumeAll(); } catch (Throwable ignored) {}
    }

    private void applyImeInsets() {
        try {
            if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
            rootView.setOnApplyWindowInsetsListener((v, insets) -> {
                int bottom;
                if (Build.VERSION.SDK_INT >= 30) {
                    Insets bars = insets.getInsets(WindowInsets.Type.navigationBars());
                    Insets ime = insets.getInsets(WindowInsets.Type.ime());
                    bottom = Math.max(bars.bottom, ime.bottom);
                } else {
                    bottom = insets.getSystemWindowInsetBottom();
                }
                v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), bottom);
                return insets;
            });
            rootView.requestApplyInsets();
        } catch (Throwable ignored) {}
    }

    private View build() {
        LinearLayout root = Ui.vbox(this);
        rootView = root;
        root.setBackgroundColor(Ui.BG);

        LinearLayout bar = Ui.hbox(this);
        bar.setPadding(Ui.dp(this, 12), Ui.dp(this, 10) + Ui.statusBarH(this), Ui.dp(this, 12), Ui.dp(this, 8));
        TextView back = Ui.text(this, "‹", 28, Ui.TEXT, false);
        back.setGravity(Gravity.CENTER);
        back.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), Ui.dp(this, 4));
        back.setOnClickListener(v -> finish());
        bar.addView(back);

        ImageView avatar = new ImageView(this);
        try {
            InputStream in = getAssets().open("logo.png");
            Bitmap bmp = BitmapFactory.decodeStream(in);
            in.close();
            avatar.setImageBitmap(bmp);
        } catch (Throwable ignored) {}
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38));
        bar.addView(avatar, alp);

        LinearLayout who = Ui.vbox(this);
        who.setPadding(Ui.dp(this, 10), 0, 0, 0);
        TextView name = Ui.text(this, petName, 16, Ui.TEXT, true);
        name.setTypeface(Ui.font(this));
        who.addView(name);
        status = Ui.text(this, "", 11, Ui.SUB, false);
        who.addView(status);
        bar.addView(who, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView whisper = Ui.smallButton(this, "💭", v -> doWhisper());
        bar.addView(whisper);
        petChip = Ui.smallButton(this, "🐟", v -> togglePetInChat());
        bar.addView(petChip);
        ttsChip = Ui.smallButton(this, "🔇", v -> toggleTts());
        bar.addView(ttsChip);
        TextView clear = Ui.smallButton(this, "🗑", v -> confirmClear());
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.leftMargin = Ui.dp(this, 6);
        bar.addView(clear, clp);
        root.addView(bar);

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        messages = Ui.vbox(this);
        messages.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 10));
        scroll.addView(messages, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // 快捷短语
        android.widget.HorizontalScrollView chips = new android.widget.HorizontalScrollView(this);
        chips.setHorizontalScrollBarEnabled(false);
        LinearLayout chipRow = Ui.hbox(this);
        chipRow.setPadding(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4));
        String[] quick = {"摸摸头", "今天也要加油", "你在干嘛", "讲个笑话"};
        for (String q : quick) {
            chipRow.addView(Ui.chip(this, q, false, v -> {
                input.setText(q);
                send();
            }));
        }
        chips.addView(chipRow);
        root.addView(chips);

        // 深度思考：与设置共享同一份配置
        LinearLayout thinkBar = Ui.hbox(this);
        thinkBar.setPadding(Ui.dp(this, 12), Ui.dp(this, 2), Ui.dp(this, 12), Ui.dp(this, 2));
        thinkDeepChip = Ui.chip(this, "", false, v -> {
            SettingsStore st = SettingsStore.get(this);
            st.deepThink = !st.deepThink;
            st.save();
            updateThinkControls();
        });
        thinkBar.addView(thinkDeepChip);
        thinkLevelChip = Ui.chip(this, "", false, v -> chooseThinkLevel());
        thinkBar.addView(thinkLevelChip);
        root.addView(thinkBar);
        updateThinkControls();

        // 附件预览
        attachRow = Ui.hbox(this);
        attachRow.setVisibility(View.GONE);
        attachRow.setPadding(Ui.dp(this, 12), Ui.dp(this, 0), Ui.dp(this, 12), Ui.dp(this, 2));
        attachChip = Ui.chip(this, "", false, v -> clearAttachment());
        attachRow.addView(attachChip);
        root.addView(attachRow);

        // 输入栏
        LinearLayout inputBar = Ui.hbox(this);
        inputBar.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 12));
        input = Ui.input(this, "和她说点什么…", "", InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setMaxLines(4);
        input.setMinHeight(Ui.dp(this, 46));
        input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        input.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                send();
                return true;
            }
            return false;
        });
        TextView attachBtn = Ui.smallButton(this, "📎", v -> openAttach());
        LinearLayout.LayoutParams ablp = new LinearLayout.LayoutParams(
                Ui.dp(this, 44), Ui.dp(this, 48));
        ablp.rightMargin = Ui.dp(this, 6);
        inputBar.addView(attachBtn, ablp);
        inputBar.addView(input, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sendBtn = Ui.primary(this, "发送", v -> send());
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                Ui.dp(this, 78), Ui.dp(this, 48));
        slp.leftMargin = Ui.dp(this, 8);
        sendBtn.setLayoutParams(slp);
        sendBtn.setTextSize(14);
        inputBar.addView(sendBtn);
        root.addView(inputBar);
        return root;
    }

    private void updatePetChip() {
        if (petChip == null) return;
        boolean show = SettingsStore.get(this).showPetInChat;
        petChip.setText(show ? "🙈" : "🐟");
        petChip.setContentDescription(show ? "隐藏桌宠" : "显示桌宠");
    }

    private void togglePetInChat() {
        SettingsStore s = SettingsStore.get(this);
        s.showPetInChat = !s.showPetInChat;
        s.save();
        PetManager.get(this).setOverlayVisible(s.showPetInChat);
        updatePetChip();
        Ui.toast(this, s.showPetInChat ? "桌宠已显示，可拖动" : "桌宠已隐藏");
    }

    private void updateStatus() {
        SettingsStore s = SettingsStore.get(this);
        boolean hasKey = s.apiKey != null && !s.apiKey.trim().isEmpty();
        String line = hasKey ? "在线 · " + s.model : "还没配置模型 · 点这里去设置";
        SettingsStore.PetSpec ep = s.getPet(petId);
        if (s.emotionEnabled && s.emotionP1Enabled && !s.hideEmotionUi && ep != null) {
            line += "\n" + Emotion.visual(ep) + " · 心境 " + Emotion.moodName(ep);
        }
        status.setText(line);
        status.setTextColor(hasKey ? Ui.GOOD : Ui.WARN);
        status.setOnClickListener(v -> {
            if (!hasKey) startActivity(new Intent(this, SettingsActivity.class));
        });
        if (hasKey && keyBanner != null) {
            messages.removeView(keyBanner);
            keyBanner = null;
        }
    }

    private void loadHistory() {
        messages.removeAllViews();
        msgCount = 0;
        lastMsgTs = 0;
        List<MemoryStore.Msg> all = MemoryStore.all(this, petId);
        if (all.isEmpty()) {
            addPetMessage("你来啦～我是" + petName + "，今天想聊点什么？", null);
            return;
        }
        int start = Math.max(0, all.size() - 60);
        for (int i = start; i < all.size(); i++) {
            MemoryStore.Msg m = all.get(i);
            maybeAddTime(m.ts);
            if ("user".equals(m.role)) addUserMessage(m.content, m.ts, m.image);
            else {
                if (m.parts != null && !m.parts.isEmpty()) {
                    for (int j = 0; j < m.parts.size(); j++) {
                        addPetMessage(m.parts.get(j), null,
                                j == m.parts.size() - 1 ? m.reasoning : "");
                    }
                    if (m.image != null && !m.image.isEmpty()) {
                        addPetMessage("", m.image, "");
                    }
                } else {
                    addPetMessage(m.content, m.image, m.reasoning);
                }
            }
        }
        scrollDown();
    }

    private void addKeyBanner() {
        LinearLayout card = Ui.card(this);
        card.setBackground(Ui.round(0xFF2A2117, 16, 0x44FFC46B, 1));
        card.addView(Ui.text(this, "还没有配置对话模型", 14, Ui.WARN, true));
        card.addView(Ui.text(this, "填一个 DeepSeek API Key 就能聊天和碎碎念了。不配置也可以点右上角 💭 看提示。",
                12, Ui.SUB, false));
        card.addView(Ui.button(this, "去设置 →", v -> startActivity(new Intent(this, SettingsActivity.class))));
        keyBanner = card;
        messages.addView(card);
    }

    private void toggleTts() {
        SettingsStore st = SettingsStore.get(this);
        st.ttsAutoChat = !st.ttsAutoChat;
        if (st.ttsAutoChat) st.ttsEnabled = true;
        st.save();
        updateTtsChip();
        Ui.toast(this, st.ttsAutoChat ? "已开启对话朗读" : "已关闭对话朗读");
    }

    private void updateTtsChip() {
        if (ttsChip == null) return;
        SettingsStore st = SettingsStore.get(this);
        ttsChip.setText(st.ttsAutoChat ? "🔊" : "🔇");
        ttsChip.setTextColor(st.ttsAutoChat ? Ui.ACCENT : Ui.SUB);
    }

    private void updateThinkControls() {
        if (thinkDeepChip == null || thinkLevelChip == null) return;
        SettingsStore s = SettingsStore.get(this);
        thinkDeepChip.setText(s.deepThink ? "🧠 深度思考：开" : "🧠 深度思考：关");
        thinkDeepChip.setBackground(s.deepThink ? Ui.ripple(0xFF9DBBFF, 20) : Ui.ripple(0xFF1C2537, 20));
        thinkDeepChip.setTextColor(s.deepThink ? 0xFF0B1220 : Ui.SUB);
        String[] levels = {"短", "中", "长"};
        thinkLevelChip.setText("强度：" + levels[Math.max(0, Math.min(2, s.thinkLevel))]);
    }

    private void chooseThinkLevel() {
        SettingsStore s = SettingsStore.get(this);
        String[] levels = {"短", "中", "长"};
        new AlertDialog.Builder(this)
                .setTitle("思考强度")
                .setSingleChoiceItems(levels, Math.max(0, Math.min(2, s.thinkLevel)), (d, which) -> {
                    s.thinkLevel = which;
                    s.save();
                    updateThinkControls();
                    d.dismiss();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void restoreDraft() {
        if (input == null) return;
        String draft = ChatDraft.load(this, petId);
        if (draft == null || draft.isEmpty()) return;
        input.setText(draft);
        input.setSelection(input.length());
    }

    private void saveDraft() {
        if (input == null) return;
        ChatDraft.save(this, petId, input.getText() == null ? "" : input.getText().toString());
    }

    private void send() {
        if (busy) return;
        String text = input.getText() == null ? "" : input.getText().toString().trim();
        if (text.isEmpty() && attachFile == null) return;
        if (text.isEmpty()) text = "看看这个";
        SettingsStore s = SettingsStore.get(this);
        if (s.apiKey == null || s.apiKey.trim().isEmpty()) {
            addUserMessage(text);
            input.setText("");
            ChatDraft.clear(this, petId);
            addError("还没有配置对话模型。到「设置 → 对话模型」填一个 DeepSeek Key，就能聊天了。");
            startActivity(new Intent(this, SettingsActivity.class));
            return;
        }
        input.setText("");
        ChatDraft.clear(this, petId);
        hideKeyboard();
        addUserMessage(attachName.isEmpty() ? text : text + "\n📎 " + attachName);
        busy = true;
        setSendEnabled(false);
        thinkStart = SystemClock.uptimeMillis();
        if (s.deepThink) {
            showThinking();
            PetManager.get(this).say("思考中…", null, 60000);
        } else {
            showTyping(false);
        }
        final File upFile = attachFile;
        final String upName = attachName;
        final String upMime = attachMime;
        clearAttachment(false);
        ChatEngine.generate(this, petId, text, upFile, upName, upMime, new ChatEngine.ThinkCallback() {
            @Override public void onThinking(String reasoning) {
                updateThinking(reasoning);
            }
            @Override public void onResult(ChatEngine.Result r) {
                if (upFile != null) {
                    try { upFile.delete(); } catch (Throwable ignored) {}
                }
                long sec = Math.max(1, (SystemClock.uptimeMillis() - thinkStart) / 1000);
                removeTyping();
                if (r.ok) {
                    PetManager.get(ChatActivity.this).onChatReply(petId, r.text, r.image, r.sing);
                    showPetReply(r, sec);
                } else {
                    busy = false;
                    setSendEnabled(true);
                    addError(r.error);
                    updateStatus();
                }
            }
        });
    }

    private void doWhisper() {
        if (busy) return;
        SettingsStore s = SettingsStore.get(this);
        if (s.apiKey == null || s.apiKey.trim().isEmpty()) {
            addError("碎碎念需要先配置 API Key。");
            startActivity(new Intent(this, SettingsActivity.class));
            return;
        }
        busy = true;
        setSendEnabled(false);
        showTyping(false);
        ChatEngine.whisper(this, petId, r -> {
            busy = false;
            setSendEnabled(true);
            removeTyping();
            if (r.ok) {
                addPetMessage(r.text, r.image);
                PetManager.get(ChatActivity.this).onChatReply(petId, r.text, r.image);
            } else {
                addError(r.error);
            }
        });
    }

    private void confirmClear() {
        new AlertDialog.Builder(this)
                .setTitle("清空记忆？")
                .setMessage("这只宠物的全部对话历史都会删掉。")
                .setPositiveButton("清空", (d, w) -> {
                    MemoryStore.clear(this, petId);
                    loadHistory();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /* ---------------- 消息气泡 ---------------- */

    private void addUserMessage(String text) {
        addUserMessage(text, System.currentTimeMillis(), "");
    }

    private void maybeAddTime(long ts) {
        if (ts <= 0) return;
        if (lastMsgTs > 0 && ts - lastMsgTs < 5L * 60 * 1000) return;
        lastMsgTs = ts;
        String label;
        try {
            java.util.Calendar now = java.util.Calendar.getInstance();
            java.util.Calendar at = java.util.Calendar.getInstance();
            at.setTimeInMillis(ts);
            boolean sameDay = now.get(java.util.Calendar.YEAR) == at.get(java.util.Calendar.YEAR)
                    && now.get(java.util.Calendar.DAY_OF_YEAR) == at.get(java.util.Calendar.DAY_OF_YEAR);
            label = new java.text.SimpleDateFormat(sameDay ? "HH:mm" : "MM-dd HH:mm",
                    java.util.Locale.CHINA).format(new java.util.Date(ts));
        } catch (Throwable t) {
            label = "";
        }
        if (label.isEmpty()) return;
        TextView t = Ui.text(this, label, 10.5f, Ui.DIM, false);
        t.setGravity(Gravity.CENTER);
        LinearLayout row = Ui.hbox(this);
        row.setGravity(Gravity.CENTER);
        row.addView(t);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 10);
        messages.addView(row, lp);
    }

    private void addUserMessage(String text, long ts) {
        addUserMessage(text, ts, "");
    }

    private void addUserMessage(String text, long ts, String image) {
        maybeAddTime(ts);
        LinearLayout row = Ui.hbox(this);
        row.setGravity(Gravity.END);
        View spacer = new View(this);
        row.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        LinearLayout bubble = Ui.vbox(this);
        bubble.setPadding(Ui.dp(this, 13), Ui.dp(this, 10), Ui.dp(this, 13), Ui.dp(this, 10));
        bubble.setBackground(Ui.round(0xFF2E4B85, 18, 0x337EA6FF, 1));
        TextView t = Ui.text(this, text, 14.5f, 0xFFF2F7FF, false);
        t.setMinWidth(Ui.dp(this, 90));
        t.setMaxWidth((int) (Ui.screenW(this) * 0.68f));
        t.setTextIsSelectable(true);
        bubble.addView(t);
        if (image != null && !image.isEmpty()) {
            Bitmap bmp = BitmapFactory.decodeFile(image);
            if (bmp != null) {
                ImageView iv = new ImageView(this);
                iv.setAdjustViewBounds(true);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                iv.setImageBitmap(bmp);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 130));
                ilp.topMargin = Ui.dp(this, 6);
                bubble.addView(iv, ilp);
                bubble.addView(Ui.text(this, "🖼 屏幕截图", 10, Ui.DIM, false));
            }
        }
        row.addView(bubble);
        messages.addView(row, msgLp());
        scrollDown();
        msgCount++;
    }

    private void addPetMessage(String text, String image) {
        addPetMessage(text, image, "", 0);
    }

    private void addPetMessage(String text, String image, String reasoning) {
        addPetMessage(text, image, reasoning, 0);
    }

    private void addPetMessage(String text, String image, String reasoning, long sec) {
        if (text != null) text = text.replace("null", "");
        LinearLayout row = Ui.hbox(this);
        row.setGravity(Gravity.START);
        LinearLayout col = Ui.vbox(this);
        TextView name = Ui.text(this, petName, 10.5f, Ui.PINK, true);
        name.setPadding(Ui.dp(this, 4), 0, 0, Ui.dp(this, 3));
        col.addView(name);
        LinearLayout bubble = Ui.vbox(this);
        bubble.setPadding(Ui.dp(this, 13), Ui.dp(this, 10), Ui.dp(this, 13), Ui.dp(this, 10));
        bubble.setBackground(Ui.round(0xFF192233, 18, 0x2AFFFFFF, 1));
        bubble.setMinimumWidth(Ui.dp(this, 168));
        if (text != null && !text.trim().isEmpty()) {
            TextView t = Ui.text(this, text, 14.5f, Ui.TEXT, false);
            t.setMinWidth(Ui.dp(this, 148));
            t.setMaxWidth((int) (Ui.screenW(this) * 0.68f));
            t.setTextIsSelectable(true);
            bubble.addView(t);
        }
        if (image != null && !image.isEmpty()) {
            ImageView iv = new ImageView(this);
            iv.setAdjustViewBounds(true);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 130));
            ilp.topMargin = Ui.dp(this, 6);
            bubble.addView(iv, ilp);
            TextView cap = Ui.text(this, "🖼 " + image, 10, Ui.DIM, false);
            cap.setPadding(0, Ui.dp(this, 3), 0, 0);
            bubble.addView(cap);
            View.OnClickListener preview = v -> MemeViewer.show(this, image);
            iv.setOnClickListener(preview);
            cap.setOnClickListener(preview);
            loadMeme(iv, image, cap);
        }
        col.addView(bubble);
        col.setMinimumWidth(Ui.dp(this, 178));
        row.addView(col, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        messages.addView(row, msgLp());
        if (reasoning != null && !reasoning.trim().isEmpty()) addThinkToggle(reasoning, sec);
        scrollDown();
        msgCount++;
    }

    private void showPetReply(final ChatEngine.Result r, final long sec) {
        SettingsStore st = SettingsStore.get(this);
        final boolean split = st.chatSplitEnabled;
        final boolean separateImage = st.chatImageSeparate;
        final boolean typing = st.chatTypingEnabled;
        final long gap = Math.max(300, Math.min(1500, st.chatSplitDelayMs));
        final List<String> parts = split && r.parts != null && !r.parts.isEmpty()
                ? r.parts : java.util.Collections.singletonList(r.text);
        final Handler handler = new Handler(Looper.getMainLooper());
        long delay = 0;
        for (int i = 0; i < parts.size(); i++) {
            final int idx = i;
            final boolean last = i == parts.size() - 1;
            final String img = last && !separateImage ? r.image : null;
            handler.postDelayed(() -> {
                if (isFinishing() || isDestroyed()) return;
                removeTyping();
                addPetMessage(parts.get(idx), img,
                        last ? r.reasoning : "", sec);
                if (!last && typing) showTyping(false);
            }, delay);
            if (!last) delay += gap;
        }
        if (separateImage && r.image != null && !r.image.isEmpty()) {
            handler.postDelayed(() -> {
                if (isFinishing() || isDestroyed()) return;
                removeTyping();
                addPetMessage("", r.image, "");
            }, delay + 150);
            delay += 800;
        }
        handler.postDelayed(() -> {
            if (isFinishing() || isDestroyed()) return;
            busy = false;
            setSendEnabled(true);
            updateStatus();
            scrollDown();
        }, delay + 100);
    }

    private void addError(String text) {
        LinearLayout card = Ui.card(this);
        card.setBackground(Ui.round(0xFF2A171B, 16, 0x44FF7C8A, 1));
        card.addView(Ui.text(this, "✗ " + text, 13, Ui.BAD, false));
        card.addView(Ui.button(this, "去设置 →", v -> startActivity(new Intent(this, SettingsActivity.class))));
        messages.addView(card, msgLp());
        scrollDown();
    }

    private LinearLayout.LayoutParams msgLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 8);
        return lp;
    }

    private void loadMeme(ImageView iv, String name, TextView cap) {
        new Thread(() -> {
            android.graphics.drawable.Drawable d = MemeImage.load(this, name, 600);
            runOnUiThread(() -> {
                if (d != null) {
                    iv.setImageDrawable(d);
                    scrollDown();
                } else {
                    iv.setVisibility(View.GONE);
                    if (cap != null) cap.setText("🖼 " + name + "（图片没加载出来）");
                }
            });
        }, "chat-meme").start();
    }

    private void showTyping(boolean thinking) {
        if (typing != null) return;
        LinearLayout row = Ui.hbox(this);
        LinearLayout bubble = Ui.vbox(this);
        bubble.setPadding(Ui.dp(this, 13), Ui.dp(this, 9), Ui.dp(this, 13), Ui.dp(this, 9));
        bubble.setBackground(Ui.round(0xFF192233, 18, 0x2AFFFFFF, 1));
        bubble.addView(Ui.text(this, thinking ? "思考中…" : "正在想…", 13, Ui.SUB, false));
        row.addView(bubble);
        typing = row;
        messages.addView(row, msgLp());
        scrollDown();
    }

    private static final int REQ_ATTACH = 43;

    private void openAttach() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                    "image/*", "text/*", "application/pdf", "application/json",
                    "application/xml", "text/csv"
            });
            startActivityForResult(i, REQ_ATTACH);
        } catch (Throwable t) {
            Ui.toast(this, "打不开文件选择器");
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_ATTACH || res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            String name = "附件";
            long size = -1;
            Cursor c = getContentResolver().query(uri, null, null, null, null);
            if (c != null) {
                int ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int si = c.getColumnIndex(OpenableColumns.SIZE);
                if (c.moveToFirst()) {
                    if (ni >= 0) name = c.getString(ni);
                    if (si >= 0) size = c.getLong(si);
                }
                c.close();
            }
            if (size > 12L * 1024 * 1024) {
                Ui.toast(this, "附件不能超过 12MB");
                return;
            }
            String mime = getContentResolver().getType(uri);
            if (mime == null || mime.isEmpty()) {
                String ln = name.toLowerCase();
                if (ln.endsWith(".png")) mime = "image/png";
                else if (ln.endsWith(".jpg") || ln.endsWith(".jpeg")) mime = "image/jpeg";
                else if (ln.endsWith(".webp")) mime = "image/webp";
                else if (ln.endsWith(".gif")) mime = "image/gif";
                else if (ln.endsWith(".txt") || ln.endsWith(".md") || ln.endsWith(".json")
                        || ln.endsWith(".csv") || ln.endsWith(".log")) mime = "text/plain";
                else mime = "application/octet-stream";
            }
            File f = new File(getCacheDir(), "upload_" + System.currentTimeMillis());
            InputStream in = getContentResolver().openInputStream(uri);
            if (in == null) { Ui.toast(this, "读取附件失败"); return; }
            FileOutputStream out = new FileOutputStream(f);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.close();
            in.close();
            attachFile = f;
            attachName = name;
            attachMime = mime;
            attachChip.setText("📎 " + name + "  ×");
            attachRow.setVisibility(View.VISIBLE);
        } catch (Throwable t) {
            Ui.toast(this, "附件读取失败：" + t.getMessage());
        }
    }

    private void clearAttachment() {
        clearAttachment(true);
    }

    private void clearAttachment(boolean deleteFile) {
        if (deleteFile && attachFile != null) {
            try { attachFile.delete(); } catch (Throwable ignored) {}
        }
        attachFile = null;
        attachName = "";
        attachMime = "";
        if (attachChip != null) attachChip.setText("");
        if (attachRow != null) attachRow.setVisibility(View.GONE);
    }

    private void showThinking() {
        if (thinkingRow != null) return;
        LinearLayout row = Ui.hbox(this);
        LinearLayout col = Ui.vbox(this);
        TextView title = Ui.text(this, "深度思考中…", 11, Ui.ACCENT, true);
        title.setPadding(Ui.dp(this, 4), 0, 0, Ui.dp(this, 4));
        col.addView(title);
        LinearLayout box = Ui.vbox(this);
        box.setPadding(Ui.dp(this, 12), Ui.dp(this, 9), Ui.dp(this, 12), Ui.dp(this, 9));
        box.setBackground(Ui.round(0xFF141C2B, 14, 0x2AFFFFFF, 1));
        thinkingBody = Ui.text(this, "思考中…", 12, Ui.SUB, false);
        thinkingBody.setMaxLines(10);
        thinkingBody.setTextIsSelectable(false);
        box.addView(thinkingBody);
        col.addView(box);
        row.addView(col, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        thinkingRow = row;
        messages.addView(row, msgLp());
        scrollDown();
    }

    private void updateThinking(String text) {
        if (thinkingRow == null || thinkingBody == null) return;
        String t = text == null ? "" : text.trim();
        if (t.length() > 1200) t = "…" + t.substring(t.length() - 1200);
        thinkingBody.setText(t.isEmpty() ? "思考中…" : t);
        scrollDown();
    }

    private void addThinkToggle(String reasoning, long sec) {
        LinearLayout row = Ui.vbox(this);
        String label = sec > 0 ? "▸ 已深度思考（用时 " + sec + " 秒）" : "▸ 已深度思考";
        TextView head = Ui.text(this, label, 11.5f, Ui.SUB, true);
        head.setPadding(Ui.dp(this, 6), Ui.dp(this, 4), 0, Ui.dp(this, 4));
        TextView body = Ui.text(this, reasoning, 11.5f, Ui.DIM, false);
        body.setTextIsSelectable(true);
        body.setPadding(Ui.dp(this, 12), Ui.dp(this, 9), Ui.dp(this, 12), Ui.dp(this, 9));
        body.setBackground(Ui.round(0xFF141C2B, 12, 0x1FFFFFFF, 1));
        body.setVisibility(View.GONE);
        head.setOnClickListener(v -> {
            boolean show = body.getVisibility() != View.VISIBLE;
            body.setVisibility(show ? View.VISIBLE : View.GONE);
            head.setText((show ? "▾ " : "▸ ") + (sec > 0 ? "已深度思考（用时 " + sec + " 秒）" : "已深度思考"));
            scrollDown();
        });
        row.addView(head);
        row.addView(body);
        messages.addView(row, msgLp());
        scrollDown();
    }

    private void removeTyping() {
        if (typing != null) {
            messages.removeView(typing);
            typing = null;
        }
        if (thinkingRow != null) {
            messages.removeView(thinkingRow);
            thinkingRow = null;
            thinkingBody = null;
        }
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
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
        } catch (Throwable ignored) {}
    }
}
