package io.dsh.pet;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** 把桌宠对话发给本机 dsh-pet-sync 的 DSH Agent 端点。 */
public final class DshChat {
    public static final class Reply {
        public boolean ok;
        public String text = "";
        public String error = "";
        public String reasoning = "";
        public String sessionId = "";
    }

    public static final class Screen {
        public boolean ok;
        public String error = "";
        public String platform = "";
        public String mime = "image/png";
        public byte[] data;
    }

    private DshChat() {}

    public static Screen screen(SettingsStore s) {
        Screen out = new Screen();
        HttpURLConnection c = null;
        try {
            String base = s.dshChatUrl == null ? "" : s.dshChatUrl.trim();
            if (base.isEmpty()) base = "http://127.0.0.1:3921";
            if (base.endsWith("/pet-state")) base = base.substring(0, base.length() - "/pet-state".length());
            while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
            String endpoint = base + "/pet/screen";
            c = (HttpURLConnection) new URL(endpoint).openConnection();
            c.setConnectTimeout(5000);
            c.setReadTimeout(30000);
            c.setRequestMethod("GET");
            c.setRequestProperty("Accept", "application/json");
            int code = c.getResponseCode();
            if (code >= 200 && code < 300) DshConnection.set(true);
            String raw = read(code >= 400 ? c.getErrorStream() : c.getInputStream());
            JSONObject o = new JSONObject(raw);
            out.platform = o.optString("platform", "");
            out.mime = o.optString("mime", "image/png");
            String data = o.optString("data", "");
            if (code >= 200 && code < 300 && o.optBoolean("ok", false) && !data.isEmpty()) {
                out.data = android.util.Base64.decode(data, android.util.Base64.DEFAULT);
                out.ok = out.data != null && out.data.length > 0;
            } else {
                out.error = o.optString("error", "DSH 主机截屏失败");
            }
        } catch (Throwable t) {
            DshConnection.set(false);
            out.ok = false;
            out.error = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
        } finally {
            if (c != null) c.disconnect();
        }
        return out;
    }

    public static Reply ask(SettingsStore s, String petId, String petName, String text, String context) {
        return ask(s, petId, petName, text, context, "chat");
    }

    public static Reply ask(SettingsStore s, String petId, String petName, String text, String context, String mode) {
        return ask(s, petId, petName, text, context, mode, null, null, null);
    }

    public static Reply ask(SettingsStore s, String petId, String petName, String text, String context, String mode,
                            String imageData, String imageMime, String imageName) {
        Reply r = new Reply();
        HttpURLConnection c = null;
        try {
            String base = s.dshChatUrl == null ? "" : s.dshChatUrl.trim();
            if (base.isEmpty()) base = "http://127.0.0.1:3921";
            if (base.endsWith("/pet-state")) base = base.substring(0, base.length() - "/pet-state".length());
            while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
            String endpoint = base.endsWith("/pet/chat") ? base : base + "/pet/chat";
            JSONObject body = new JSONObject();
            String safeContext = context == null ? "" : context;
            // 图片 base64 会让本地 HTTP 请求体积暴涨；DSH 联动当前按文字上下文处理
            safeContext = safeContext.replaceAll(
                    "data:image/[a-zA-Z0-9.+-]+;base64,[A-Za-z0-9+/=\\r\\n]+", "[图片附件]");
            if (safeContext.length() > 12000) safeContext = safeContext.substring(0, 12000);
            body.put("text", text == null ? "" : text);
            body.put("context", safeContext);
            body.put("petId", petId == null ? "" : petId);
            body.put("petName", petName == null ? "" : petName);
            body.put("mode", mode == null ? "chat" : mode);
            if (imageData != null && !imageData.isEmpty() && imageMime != null && !imageMime.isEmpty()) {
                JSONObject img = new JSONObject();
                img.put("data", imageData);
                img.put("mediaType", imageMime);
                if (imageName != null && !imageName.isEmpty()) img.put("name", imageName);
                body.put("image", img);
            }
            body.put("reasoningEffort", !s.deepThink ? "off"
                    : (s.thinkLevel <= 0 ? "low" : (s.thinkLevel >= 2 ? "max" : "high")));
            c = (HttpURLConnection) new URL(endpoint).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(130000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            c.setRequestProperty("Accept", "application/json");
            try (OutputStream out = c.getOutputStream()) {
                out.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            int code = c.getResponseCode();
            if (code >= 200 && code < 300) DshConnection.set(true);
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String raw = read(in);
            JSONObject o = new JSONObject(raw);
            r.text = o.optString("text", "");
            r.reasoning = o.optString("reasoning", "");
            r.sessionId = o.optString("sessionId", "");
            r.ok = code >= 200 && code < 300 && o.optBoolean("ok", false) && !r.text.trim().isEmpty();
            if (!r.ok) r.error = o.optString("error", "DSH 没有返回内容");
        } catch (Throwable t) {
            DshConnection.set(false);
            r.ok = false;
            r.error = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
        } finally {
            if (c != null) c.disconnect();
        }
        return r;
    }

    private static String read(InputStream in) throws Exception {
        if (in == null) return "";
        try (InputStream input = in; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] b = new byte[4096];
            int n;
            while ((n = input.read(b)) > 0) out.write(b, 0, n);
            return out.toString("UTF-8");
        }
    }
}
