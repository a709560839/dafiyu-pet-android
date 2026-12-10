package io.dsh.pet;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.regex.Pattern;

/** 可选联网搜索：默认 Tavily，仅在用户问实时/新闻类问题时调用。 */
public final class WebSearch {
    private static final Pattern NEED = Pattern.compile(
            "新闻|热搜|实时|最新|今天.*(发生|新闻|怎么样)|天气|股价|比分|发布会|查一下|搜一下|搜索|刚刚.*(发生|新闻)|现在.*(怎么样|多少)");
    private static final String PREF = "web_brief";

    private WebSearch() {}

    public static boolean shouldSearch(String text) {
        return text != null && NEED.matcher(text).find();
    }

    public static String search(Context c, String query, int max) {
        try {
            SettingsStore s = SettingsStore.get(c);
            if (!s.webSearchEnabled || s.webSearchKey == null || s.webSearchKey.trim().isEmpty()) return "";
            String endpoint = s.webSearchBase == null || s.webSearchBase.trim().isEmpty()
                    ? "https://api.tavily.com/search" : s.webSearchBase.trim();
            JSONObject body = new JSONObject();
            body.put("api_key", s.webSearchKey.trim());
            body.put("query", query);
            body.put("search_depth", "basic");
            body.put("max_results", Math.max(1, Math.min(5, max)));
            body.put("include_answer", false);
            body.put("include_raw_content", false);
            String raw = post(endpoint, body);
            JSONObject o = new JSONObject(raw);
            JSONArray arr = o.optJSONArray("results");
            if (arr == null) return "";
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject r = arr.optJSONObject(i);
                if (r == null) continue;
                String title = r.optString("title", "").trim();
                String content = r.optString("content", "").trim();
                String url = r.optString("url", "").trim();
                if (content.length() > 260) content = content.substring(0, 260) + "…";
                sb.append(i + 1).append(". ").append(title).append("\n")
                        .append(content).append("\n").append(url).append("\n");
                if (sb.length() > 1600) break;
            }
            return sb.toString().trim();
        } catch (Throwable t) {
            return "";
        }
    }

    /** 每天第一次对话时拉一次今日简报；失败不阻塞聊天。 */
    public static String dailyBrief(Context c) {
        try {
            SettingsStore s = SettingsStore.get(c);
            if (!s.webSearchEnabled || !s.dailyBriefEnabled) return "";
            String today = new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(new Date());
            SharedPreferences p = c.getSharedPreferences(PREF, 0);
            String cached = p.getString("brief", "");
            if (today.equals(p.getString("date", "")) && !cached.isEmpty()) return cached;
            String brief = search(c, "今天重要新闻和热点", 3);
            if (brief.isEmpty()) return "";
            p.edit().putString("date", today).putString("brief", brief).apply();
            return brief;
        } catch (Throwable t) {
            return "";
        }
    }

    private static String post(String endpoint, JSONObject body) throws Exception {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(endpoint).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(20000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            byte[] data = body.toString().getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(data.length);
            try (OutputStream out = c.getOutputStream()) { out.write(data); }
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            if (in != null) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                in.close();
            }
            if (code < 200 || code >= 300) throw new Exception("HTTP " + code);
            return out.toString("UTF-8");
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
