package io.dsh.pet;

import android.content.Context;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** 可选：用支持视觉的对话模型为自定义表情生成名称、标签和描述。 */
public final class MemeTagger {
    public interface Callback { void onResult(boolean ok, String msg); }

    public static volatile String lastRaw = "";

    private MemeTagger() {}

    public static void tag(Context ctx, String name, Callback cb) {
        final Context app = ctx.getApplicationContext();
        new Thread(() -> {
            try {
                SettingsStore s = SettingsStore.get(app);
                String key = s.apiKey == null ? "" : s.apiKey.trim();
                if (key.isEmpty()) { done(cb, false, "先配置对话模型 API Key"); return; }
                byte[] jpeg = MemeImage.firstFrameJpeg(app, name, 512);
                if (jpeg == null) { done(cb, false, "图片读取失败"); return; }
                String b64 = Base64.encodeToString(jpeg, Base64.NO_WRAP);
                String base = s.apiBase == null || s.apiBase.trim().isEmpty()
                        ? "https://api.deepseek.com/v1" : s.apiBase.trim();
                if (base.endsWith("/")) base = base.substring(0, base.length() - 1);
                String endpoint = base.endsWith("/chat/completions") ? base : base + "/chat/completions";

                JSONObject body = buildBody(s, name, b64);
                JSONObject parsed;
                try {
                    parsed = parse(post(endpoint, key, body), app);
                } catch (Throwable first) {
                    done(cb, false, "模型不支持识图或请求失败：" + first.getMessage());
                    return;
                }
                if (parsed == null) {
                    // 有些模型需要明确 JSON 模式；失败时再试一次，不改变图片内容。
                    try {
                        JSONObject retry = new JSONObject(body.toString());
                        retry.put("max_tokens", 360);
                        retry.put("response_format", new JSONObject().put("type", "json_object"));
                        JSONArray msgs = retry.optJSONArray("messages");
                        if (msgs != null && msgs.length() > 0) {
                            JSONObject sys = msgs.optJSONObject(0);
                            if (sys != null) sys.put("content",
                                    "只输出一个 JSON 对象，第一个字符必须是 {，最后一个字符必须是 }。"
                                            + "只填 name、emotion、tags、use；emotion 必须是（" + MemeTags.emotionHint()
                                            + "）之一，tags 为 4-7 个描述标签。不要生成描述或解释。");
                        }
                        parsed = parse(post(endpoint, key, retry), app);
                    } catch (Throwable ignored) {}
                }
                if (parsed == null) {
                    done(cb, false, "模型没有返回可解析的 JSON：" + shortErr(lastRaw)
                        + "（当前模型可能不支持图片输入）");
                    return;
                }
                String nn = parsed.optString("name", "").trim();
                String emo = parsed.optString("emotion", "").trim();
                String tags = tagsOf(parsed);
                String use = parsed.optString("use", "").trim();
                if (nn.isEmpty()) nn = name;
                if (emo.isEmpty() && !tags.isEmpty()) {
                    String first = tags.split("[,，、]+")[0].trim();
                    if (MemeTags.isPrimaryEmotion(first)) {
                        emo = first;
                        tags = tags.substring(Math.min(tags.length(), tags.indexOf(first) + first.length()))
                                .replaceFirst("^[,，、]+", "").trim();
                    }
                }
                if (!MemeTags.isPrimaryEmotion(emo)) {
                    done(cb, false, "主情绪必须是：" + MemeTags.emotionHint());
                    return;
                }
                if (tags.isEmpty()) {
                    done(cb, false, "模型返回了 JSON，但没有场景标签");
                    return;
                }
                if (isPlaceholder(nn) || isPlaceholder(tags) || isPlaceholder(emo)) {
                    done(cb, false, "模型只返回了格式占位符，没有真正识别图片。当前模型可能不支持识图。");
                    return;
                }
                java.util.List<String> parts = new java.util.ArrayList<>();
                for (String t : tags.split("[,，、]+")) {
                    String q = t.trim();
                    if (!q.isEmpty() && !q.equals(emo) && !parts.contains(q)) parts.add(q);
                }
                if (parts.size() < 4 || parts.size() > 7) {
                    done(cb, false, "场景标签需要 4-7 个，当前是 " + parts.size() + " 个");
                    return;
                }
                StringBuilder tagLine = new StringBuilder();
                for (String q : parts) {
                    if (tagLine.length() > 0) tagLine.append("，");
                    tagLine.append(q);
                }
                CustomMemes.updateMetaFull(app, name, nn, emo, tagLine.toString(), use,
                        CustomMemes.description(app, name));
                done(cb, true, "已生成：" + nn);
            } catch (Throwable t) {
                done(cb, false, "识别失败：" + (t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage()));
            }
        }, "meme-tag").start();
    }

    private static JSONObject buildBody(SettingsStore s, String name, String b64) throws Exception {
        JSONObject body = new JSONObject();
        body.put("model", s.model == null || s.model.trim().isEmpty() ? "deepseek-chat" : s.model.trim());
        JSONArray messages = new JSONArray();
        JSONObject sys = new JSONObject();
        sys.put("role", "system");
        sys.put("content", "你是表情包整理助手。只输出一个 JSON 对象，不要 markdown，不要解释。"
                + "格式：{\"name\":\"图片的实际显示名\",\"emotion\":\"主情绪\","
                + "\"tags\":[\"场景标签\"],\"use\":\"什么时候用\"}。"
                + "emotion 只能从：" + MemeTags.emotionHint() + " 中选一个；"
                + "tags 为 4-7 个描述标签。不要生成画面描述，不要照抄字段说明或占位符。");
        messages.put(sys);
        JSONObject user = new JSONObject();
        user.put("role", "user");
        JSONArray parts = new JSONArray();
        JSONObject text = new JSONObject();
        text.put("type", "text");
        text.put("text", "识别这张图片。");
        parts.put(text);
        JSONObject img = new JSONObject();
        img.put("type", "image_url");
        JSONObject url = new JSONObject();
        url.put("url", "data:image/jpeg;base64," + b64);
        img.put("image_url", url);
        parts.put(img);
        user.put("content", parts);
        messages.put(user);
        body.put("messages", messages);
        body.put("max_tokens", 300);
        body.put("temperature", 0.2);
        body.put("stream", false);
        return body;
    }

    private static JSONObject parse(String raw, Context ctx) {
        try {
            JSONObject o = new JSONObject(raw);
            TokenStats.addUsage(ctx, TokenStats.MEME_AI, o);
            JSONArray choices = o.optJSONArray("choices");
            JSONObject ch = choices == null || choices.length() == 0 ? null : choices.optJSONObject(0);
            JSONObject m = ch == null ? null : ch.optJSONObject("message");
            String content = m == null ? "" : m.optString("content", "");
            if (content.trim().isEmpty() && m != null) content = m.optString("reasoning_content", "");
            lastRaw = content;
            content = content.replace("```json", "").replace("```", "").trim();
            int first = content.indexOf('{');
            int last = content.lastIndexOf('}');
            if (first >= 0 && last > first) {
                try {
                    return new JSONObject(content.substring(first, last + 1));
                } catch (Throwable ignored) {}
            }
            // 兜底：模型把 JSON 写坏/截断时，逐字段提取。
            JSONObject j = new JSONObject();
            String nm = field(content, "name");
            if (nm.isEmpty()) nm = field(content, "名称");
            String emo = field(content, "emotion");
            if (emo.isEmpty()) emo = field(content, "主情绪");
            String tg = field(content, "tags");
            if (tg.isEmpty()) tg = field(content, "标签");
            String us = field(content, "use");
            if (us.isEmpty()) us = field(content, "使用场景");
            String ds = field(content, "desc");
            if (ds.isEmpty()) ds = field(content, "描述");
            if (!ds.isEmpty()) j.put("desc", ds);
            if (!us.isEmpty()) j.put("use", us);
            if (!nm.isEmpty()) j.put("name", nm);
            if (!emo.isEmpty()) j.put("emotion", emo);
            if (!tg.isEmpty()) j.put("tags", tg);
            return (nm.isEmpty() && tg.isEmpty()) ? null : j;
        } catch (Throwable t) {
            return null;
        }
    }

    private static String post(String endpoint, String key, JSONObject body) throws Exception {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(endpoint).openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(10000);
            c.setReadTimeout(30000);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Authorization", "Bearer " + key);
            byte[] data = body.toString().getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(data.length);
            try (OutputStream os = c.getOutputStream()) { os.write(data); }
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new Exception("HTTP " + code + " " + shortErr(read(c.getErrorStream())));
            }
            return read(c.getInputStream());
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static boolean isPlaceholder(String s) {
        if (s == null) return false;
        String t = s.replaceAll("\\s+", "");
        return t.contains("不超过10字") || t.contains("3-5个") || t.contains("一句话描述")
                || t.equals("显示名") || t.equals("标签") || t.equals("描述")
                || t.contains("字段说明") || t.contains("实际显示名")
                || t.contains("实际标签") || t.contains("实际画面描述");
    }

    private static String tagsOf(JSONObject o) {
        try {
            Object v = o.opt("tags");
            if (v instanceof JSONArray) {
                JSONArray a = (JSONArray) v;
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < a.length(); i++) {
                    String q = a.optString(i, "").trim();
                    if (q.isEmpty()) continue;
                    if (sb.length() > 0) sb.append("，");
                    sb.append(q);
                }
                return sb.toString();
            }
            return o.optString("tags", "");
        } catch (Throwable t) {
            return "";
        }
    }

    private static String field(String text, String key) {
        try {
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("\"" + key + "\"\\s*:\\s*\"([^\"]*)\"")
                    .matcher(text);
            return m.find() ? m.group(1).trim() : "";
        } catch (Throwable t) {
            return "";
        }
    }

    private static void done(Callback cb, boolean ok, String msg) {
        if (cb != null) new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> cb.onResult(ok, msg));
    }

    private static String read(InputStream in) {
        if (in == null) return "";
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

    private static String shortErr(String s) {
        return s == null ? "" : (s.length() > 180 ? s.substring(0, 180) + "…" : s);
    }
}
