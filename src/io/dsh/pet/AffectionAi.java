package io.dsh.pet;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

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

/** 极低 token 的好感度判定器：只让模型输出 -5 / 0 / 2。 */
public final class AffectionAi {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Pattern NUM = Pattern.compile("-?\\d+");

    private AffectionAi() {}

    public static void judgeAsync(Context ctx, String petId, String text) {
        final Context app = ctx.getApplicationContext();
        final SettingsStore s = SettingsStore.get(app);
        if (!s.affectionSystem || !s.affectionAiJudge || petId == null || text == null) return;
        final String key = s.apiKey == null ? "" : s.apiKey.trim();
        if (key.isEmpty()) return;
        final String msg = text.length() > 160 ? text.substring(0, 160) : text;
        new Thread(() -> {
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
                sys.put("content", "只输出一个整数：-5=辱骂/恶意，0=普通，2=夸奖/感谢/喜欢。不要解释。");
                messages.put(sys);
                JSONObject u = new JSONObject();
                u.put("role", "user");
                u.put("content", msg);
                messages.put(u);
                body.put("messages", messages);
                body.put("max_tokens", 4);
                body.put("temperature", 0);
                body.put("stream", false);

                HttpURLConnection c = (HttpURLConnection) new URL(endpoint).openConnection();
                c.setRequestMethod("POST");
                c.setConnectTimeout(8000);
                c.setReadTimeout(15000);
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                c.setRequestProperty("Authorization", "Bearer " + key);
                byte[] data = body.toString().getBytes(StandardCharsets.UTF_8);
                c.setFixedLengthStreamingMode(data.length);
                try (OutputStream os = c.getOutputStream()) { os.write(data); }
                int code = c.getResponseCode();
                if (code < 200 || code >= 300) { c.disconnect(); return; }
                String raw = read(c.getInputStream());
                c.disconnect();
                JSONObject o = new JSONObject(raw);
                TokenStats.addUsage(app, TokenStats.AFFECTION_AI, o);
                JSONArray choices = o.optJSONArray("choices");
                JSONObject choice = choices == null || choices.length() == 0 ? null : choices.optJSONObject(0);
                JSONObject m = choice == null ? null : choice.optJSONObject("message");
                String content = m == null ? "" : m.optString("content", "");
                Matcher matcher = NUM.matcher(content);
                if (!matcher.find()) return;
                int v = Integer.parseInt(matcher.group());
                int delta = v <= -5 ? -5 : (v >= 2 ? 2 : 0);
                if (delta == 0) return;
                SettingsStore.PetSpec pet = s.getPet(petId);
                if (pet == null) return;
                int applied = Affection.applyAiDelta(pet, delta);
                if (applied != 0) s.save();
            } catch (Throwable ignored) {}
        }, "affection-ai").start();
    }

    private static String read(InputStream in) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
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
