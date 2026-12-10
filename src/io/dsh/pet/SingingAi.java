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

/** 只判断“这句是不是要我唱歌”，最多 1 token；没有“唱”字不请求。 */
public final class SingingAi {
    private SingingAi() {}

    public static boolean classify(Context ctx, String text) {
        if (text == null || !text.contains("唱")) return false;
        SettingsStore s = SettingsStore.get(ctx);
        if (!s.ttsSinging || !"mimo".equals(s.ttsEngine)) return false;
        String key = s.apiKey == null ? "" : s.apiKey.trim();
        if (key.isEmpty()) return SingingIntent.isRequest(text);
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
            sys.put("content", "只输出1或0：1=用户明确要求你唱歌，0=不是。");
            messages.put(sys);
            JSONObject u = new JSONObject();
            u.put("role", "user");
            u.put("content", text.length() > 120 ? text.substring(0, 120) : text);
            messages.put(u);
            body.put("messages", messages);
            body.put("max_tokens", 1);
            body.put("temperature", 0);
            body.put("stream", false);

            HttpURLConnection c = (HttpURLConnection) new URL(endpoint).openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(3000);
            c.setReadTimeout(5000);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Authorization", "Bearer " + key);
            byte[] data = body.toString().getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(data.length);
            try (OutputStream os = c.getOutputStream()) { os.write(data); }
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) { c.disconnect(); return SingingIntent.isRequest(text); }
            String raw = read(c.getInputStream());
            c.disconnect();
            JSONObject o = new JSONObject(raw);
            TokenStats.addUsage(ctx, TokenStats.SINGING_AI, o);
            JSONArray choices = o.optJSONArray("choices");
            JSONObject choice = choices == null || choices.length() == 0 ? null : choices.optJSONObject(0);
            JSONObject m = choice == null ? null : choice.optJSONObject("message");
            String content = (m == null ? "" : m.optString("content", "")).trim();
            return content.startsWith("1");
        } catch (Throwable t) {
            return SingingIntent.isRequest(text);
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
