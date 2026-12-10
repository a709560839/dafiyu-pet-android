package io.dsh.pet;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 情绪云端兜底：只在本地规则没判断出来、且消息有情绪线索时发一次极小请求。 */
public final class EmotionAi {
    private static final Pattern JSON = Pattern.compile("\\{[\\s\\S]*\\}");

    private EmotionAi() {}

    public static boolean shouldTry(String text) {
        if (text == null) return false;
        String t = text.replaceAll("\\s+", "");
        if (t.isEmpty() || t.length() > 100) return false;
        String[] cues = {"哼", "呵呵", "行吧", "随便", "无语", "服了", "就这", "厉害", "真会",
                "笑死", "算了", "是吗", "哦", "？", "?", "你", "我", "讨厌", "喜欢", "烦"};
        for (String c : cues) if (t.contains(c)) return true;
        return false;
    }

    public static Emotion.Stimulus classify(Context ctx, String text, SettingsStore.PetSpec pet) {
        if (text == null) return null;
        SettingsStore s = SettingsStore.get(ctx);
        if (!"ai".equals(s.emotionJudgeMode) || !s.emotionEnabled) return null;
        String key = s.apiKey == null ? "" : s.apiKey.trim();
        if (key.isEmpty()) return null;
        try {
            String base = s.apiBase == null || s.apiBase.trim().isEmpty()
                    ? "https://api.deepseek.com/v1" : s.apiBase.trim();
            if (base.endsWith("/")) base = base.substring(0, base.length() - 1);
            String endpoint = base.endsWith("/chat/completions") ? base : base + "/chat/completions";
            JSONObject body = new JSONObject();
            body.put("model", s.model == null || s.model.trim().isEmpty() ? "deepseek-chat" : s.model.trim());
            JSONArray messages = new JSONArray();
            JSONObject sys = new JSONObject();
            sys.put("role", "system");
            sys.put("content", "只输出JSON：{\"e\":\"joy|anger|sad|surprise|disgust|unease|neutral\",\"i\":1-5,\"t\":false}。"
                    + "e=用户这句话让桌宠产生的即时情绪，i=强度，t=是否命中用户自定义禁忌。不要解释。");
            messages.put(sys);
            JSONObject u = new JSONObject();
            u.put("role", "user");
            String custom = pet == null || pet.emotionTaboos == null ? "" : pet.emotionTaboos.trim();
            u.put("content", (custom.isEmpty() ? "" : "用户禁忌：" + custom + "\n") + text);
            messages.put(u);
            body.put("messages", messages);
            body.put("max_tokens", 30);
            body.put("temperature", 0);
            body.put("stream", false);

            HttpURLConnection c = (HttpURLConnection) new URL(endpoint).openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(3000);
            c.setReadTimeout(6000);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Authorization", "Bearer " + key);
            byte[] data = body.toString().getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(data.length);
            try (OutputStream os = c.getOutputStream()) { os.write(data); }
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) { c.disconnect(); return null; }
            String raw = read(c.getInputStream());
            c.disconnect();
            JSONObject o = new JSONObject(raw);
            TokenStats.addUsage(ctx, TokenStats.EMOTION_AI, o);
            JSONArray choices = o.optJSONArray("choices");
            JSONObject choice = choices == null || choices.length() == 0 ? null : choices.optJSONObject(0);
            JSONObject msg = choice == null ? null : choice.optJSONObject("message");
            String content = msg == null ? "" : msg.optString("content", "");
            Matcher m = JSON.matcher(content);
            if (!m.find()) return null;
            JSONObject j = new JSONObject(m.group());
            String e = j.optString("e", "neutral");
            int intensity = Math.max(1, Math.min(5, j.optInt("i", 2)));
            boolean taboo = j.optBoolean("t", false);
            int emotion = emotion(e);
            if (emotion < 0) return null;
            Emotion.Stimulus st = new Emotion.Stimulus();
            st.type = taboo ? "taboo" : "ai";
            st.emotion = emotion;
            st.intensity = taboo ? 5 : intensity;
            st.taboo = taboo;
            return st;
        } catch (Throwable t) {
            return null;
        }
    }

    private static int emotion(String e) {
        if (e == null) return -1;
        switch (e.toLowerCase()) {
            case "joy": return Emotion.JOY;
            case "anger": return Emotion.ANGER;
            case "sad": return Emotion.SAD;
            case "surprise": return Emotion.SURPRISE;
            case "disgust": return Emotion.DISGUST;
            case "unease": return Emotion.UNEASE;
            default: return -1;
        }
    }

    private static String read(InputStream in) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[2048];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            return out.toString("UTF-8");
        } catch (Throwable t) {
            return "";
        } finally {
            try { in.close(); } catch (Throwable ignored) {}
        }
    }
}
