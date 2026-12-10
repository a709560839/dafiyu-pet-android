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

/** 禁忌候选的上下文过滤：先排除明显夸奖，再由 AI 做二次确认。 */
public final class TabooGuard {
    private static final String[] POSITIVE = {
            "可爱", "喜欢", "真好", "辛苦", "厉害", "谢谢", "骄傲", "幸福", "开心",
            "爱", "佩服", "温柔", "照顾", "漂亮", "好看", "棒", "优秀", "心疼", "理解"
    };
    private static final String[] NEGATIVE = {
            "死", "滚", "废", "垃圾", "恶心", "讨厌", "烦", "闭嘴", "没用", "丑",
            "肥", "胖", "蠢", "傻", "穷", "低", "失败", "丢人", "可悲", "嘲笑",
            "看不起", "配不上", "没人要", "下跪", "舔", "威胁", "隐私", "黄腔",
            "分手", "拉黑", "冷暴力", "差", "烂", "粗", "蠢", "病"
    };

    private TabooGuard() {}

    public static boolean positive(String text) {
        String t = text == null ? "" : text.replaceAll("\\s+", "");
        for (String w : POSITIVE) if (t.contains(w)) return true;
        return false;
    }

    public static boolean negative(String text) {
        String t = text == null ? "" : text.replaceAll("\\s+", "");
        for (String w : NEGATIVE) if (t.contains(w)) return true;
        return false;
    }

    /** 命中自定义禁忌的锚点；明显夸奖且没有负面词时返回 null。 */
    public static String candidate(String text, SettingsStore.PetSpec pet) {
        if (text == null || pet == null || pet.emotionTaboos == null) return null;
        String t = text.replaceAll("\\s+", "");
        String[] entries = pet.emotionTaboos.split("[,，、|/\\s]+");
        for (String raw : entries) {
            String w = raw == null ? "" : raw.trim();
            if (w.isEmpty()) continue;
            if (t.contains(w)) {
                if (positive(t) && !negative(t)) continue;
                return w;
            }
            if (associationHit(t, w)) return w;
        }
        return null;
    }

    /** 低频繁感话题 + 负面信号，避免“体重”这种词单独出现就误伤。 */
    private static boolean associationHit(String t, String taboo) {
        if (!negative(t)) return false;
        if (taboo.contains("体重") || taboo.contains("身材")) {
            return containsAny(t, "肥", "胖", "减肥", "称重", "几斤", "赘肉");
        }
        if (taboo.contains("家人") || taboo.contains("父母") || taboo.contains("亲人")) {
            return containsAny(t, "死", "滚", "废", "丢人", "恶心", "讨厌", "嘲笑");
        }
        if (taboo.contains("职业") || taboo.contains("工作") || taboo.contains("工资")) {
            return containsAny(t, "失败", "丢人", "没用", "垃圾", "嘲笑", "失业", "低");
        }
        if (taboo.contains("学历") || taboo.contains("考试")) {
            return containsAny(t, "差", "低", "没用", "垃圾", "失败", "丢人");
        }
        if (taboo.contains("外貌") || taboo.contains("素颜")) {
            return containsAny(t, "丑", "胖", "肥", "难看", "恶心");
        }
        if (taboo.contains("年龄")) return containsAny(t, "老", "大", "剩", "没人要");
        if (taboo.contains("前任") || taboo.contains("分手")) return containsAny(t, "滚", "死", "烂", "恶心");
        return false;
    }

    private static boolean containsAny(String t, String... words) {
        for (String w : words) if (t.contains(w)) return true;
        return false;
    }

    /** 云端二次确认：只有候选命中才调用，max_tokens=1。 */
    public static boolean verify(Context ctx, String text, String anchor) {
        SettingsStore s = SettingsStore.get(ctx);
        String key = s.apiKey == null ? "" : s.apiKey.trim();
        if (key.isEmpty()) return negative(text);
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
            sys.put("content", "只输出1或0。1=这句话在拿“" + anchor + "”贬低、嘲笑、威胁或羞辱桌宠；0=只是正常提及。不要解释。");
            messages.put(sys);
            JSONObject u = new JSONObject();
            u.put("role", "user");
            u.put("content", text == null ? "" : text);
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
            if (code < 200 || code >= 300) { c.disconnect(); return negative(text); }
            String raw = read(c.getInputStream());
            c.disconnect();
            JSONObject o = new JSONObject(raw);
            TokenStats.addUsage(ctx, TokenStats.TABOO_AI, o);
            JSONArray choices = o.optJSONArray("choices");
            JSONObject ch = choices == null || choices.length() == 0 ? null : choices.optJSONObject(0);
            JSONObject m = ch == null ? null : ch.optJSONObject("message");
            String content = m == null ? "" : m.optString("content", "").trim();
            return content.startsWith("1");
        } catch (Throwable t) {
            return negative(text);
        }
    }

    private static String read(InputStream in) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[1024];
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
