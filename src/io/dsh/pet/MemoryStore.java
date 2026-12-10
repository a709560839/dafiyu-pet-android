package io.dsh.pet;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** 对话记忆（全存不删；请求时按轮数截尾），与 dsh-pet memory.json 语义一致。 */
public final class MemoryStore {
    public static final class Msg {
        public final String role;
        public final String content;
        public final String reasoning;
        public final String image;
        public final List<String> parts;
        public final long ts;
        public Msg(String role, String content, long ts) {
            this(role, content, "", "", ts, new ArrayList<>());
        }
        public Msg(String role, String content, String reasoning, String image, long ts) {
            this(role, content, reasoning, image, ts, new ArrayList<>());
        }
        public Msg(String role, String content, String reasoning, String image, long ts,
                   List<String> parts) {
            this.role = role; this.content = content;
            this.reasoning = reasoning; this.image = image; this.ts = ts;
            this.parts = parts == null ? new ArrayList<>() : parts;
        }
    }

    private MemoryStore() {}

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("dsh_pet_memory", Context.MODE_PRIVATE);
    }

    private static String key(String petId) {
        return "mem_" + (petId == null ? "main" : petId);
    }

    private static String summaryKey(String petId) {
        return "summary_" + (petId == null ? "main" : petId);
    }

    private static String coveredKey(String petId) {
        return "summary_covered_" + (petId == null ? "main" : petId);
    }

    /** 已持久化的滚动摘要。 */
    public static synchronized String summary(Context c, String petId) {
        return sp(c).getString(summaryKey(petId), "");
    }

    /** 摘要已经覆盖到第几条消息（不包含该下标）。 */
    public static synchronized int summaryCovered(Context c, String petId) {
        return sp(c).getInt(coveredKey(petId), 0);
    }

    public static synchronized void saveSummary(Context c, String petId, String summary, int covered) {
        sp(c).edit().putString(summaryKey(petId), summary == null ? "" : summary)
                .putInt(coveredKey(petId), Math.max(0, covered)).apply();
    }

    public static synchronized void clearSummary(Context c, String petId) {
        sp(c).edit().remove(summaryKey(petId)).remove(coveredKey(petId)).apply();
    }

    public static synchronized List<Msg> all(Context c, String petId) {
        List<Msg> out = new ArrayList<>();
        try {
            String raw = sp(c).getString(key(petId), "[]");
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                java.util.List<String> parts = new ArrayList<>();
                JSONArray pa = o.optJSONArray("parts");
                if (pa != null) for (int j = 0; j < pa.length(); j++) {
                    String q = pa.optString(j, "").trim();
                    if (!q.isEmpty()) parts.add(q);
                }
                out.add(new Msg(o.optString("role", "user"), o.optString("content", ""),
                        o.optString("reasoning", ""), o.optString("image", ""),
                        o.optLong("ts", 0), parts));
            }
        } catch (Throwable ignored) {}
        return out;
    }

    public static synchronized JSONArray exportJson(Context c, String petId) {
        JSONArray arr = new JSONArray();
        for (Msg m : all(c, petId)) {
            try {
                JSONObject o = new JSONObject();
                o.put("role", m.role);
                o.put("content", m.content);
                if (m.reasoning != null && !m.reasoning.isEmpty()) o.put("reasoning", m.reasoning);
                if (m.image != null && !m.image.isEmpty()) o.put("image", m.image);
                if (m.parts != null && !m.parts.isEmpty()) {
                    JSONArray pa = new JSONArray();
                    for (String q : m.parts) if (q != null && !q.trim().isEmpty()) pa.put(q);
                    o.put("parts", pa);
                }
                o.put("ts", m.ts);
                arr.put(o);
            } catch (Throwable ignored) {}
        }
        return arr;
    }

    public static synchronized void importJson(Context c, String petId, JSONArray arr) {
        clear(c, petId);
        if (arr == null) return;
        List<Msg> list = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            List<String> parts = new ArrayList<>();
            JSONArray pa = o.optJSONArray("parts");
            if (pa != null) for (int j = 0; j < pa.length(); j++) {
                String q = pa.optString(j, "").trim();
                if (!q.isEmpty()) parts.add(q);
            }
            list.add(new Msg(o.optString("role", "user"), o.optString("content", ""),
                    o.optString("reasoning", ""), o.optString("image", ""),
                    o.optLong("ts", System.currentTimeMillis()), parts));
        }
        JSONArray out = new JSONArray();
        for (Msg m : list) {
            try {
                JSONObject o = new JSONObject();
                o.put("role", m.role);
                o.put("content", m.content);
                if (m.reasoning != null && !m.reasoning.isEmpty()) o.put("reasoning", m.reasoning);
                if (m.image != null && !m.image.isEmpty()) o.put("image", m.image);
                if (m.parts != null && !m.parts.isEmpty()) {
                    JSONArray pa = new JSONArray();
                    for (String q : m.parts) if (q != null && !q.trim().isEmpty()) pa.put(q);
                    o.put("parts", pa);
                }
                o.put("ts", m.ts);
                out.put(o);
            } catch (Throwable ignored) {}
        }
        sp(c).edit().putString(key(petId), out.toString()).apply();
    }

    public static synchronized List<Msg> history(Context c, String petId, int rounds) {
        List<Msg> all = all(c, petId);
        if (rounds <= 0) return new ArrayList<>();
        int max = rounds * 2;
        if (all.size() <= max) return all;
        return new ArrayList<>(all.subList(all.size() - max, all.size()));
    }

    public static synchronized void append(Context c, String petId, String role, String content) {
        append(c, petId, role, content, "", "");
    }

    public static synchronized void append(Context c, String petId, String role, String content,
                                           String reasoning, String image) {
        append(c, petId, role, content, reasoning, image, null);
    }

    public static synchronized void append(Context c, String petId, String role, String content,
                                           String reasoning, String image, List<String> parts) {
        if (content == null || content.trim().isEmpty()) return;
        List<Msg> all = all(c, petId);
        all.add(new Msg(role, content, reasoning == null ? "" : reasoning,
                image == null ? "" : image, System.currentTimeMillis(),
                parts == null ? new ArrayList<>() : parts));
        JSONArray arr = new JSONArray();
        for (Msg m : all) {
            JSONObject o = new JSONObject();
            try {
                o.put("role", m.role);
                o.put("content", m.content);
                if (m.reasoning != null && !m.reasoning.isEmpty()) o.put("reasoning", m.reasoning);
                if (m.image != null && !m.image.isEmpty()) o.put("image", m.image);
                if (m.parts != null && !m.parts.isEmpty()) {
                    JSONArray pa = new JSONArray();
                    for (String q : m.parts) if (q != null && !q.trim().isEmpty()) pa.put(q);
                    o.put("parts", pa);
                }
                o.put("ts", m.ts);
            } catch (Throwable ignored) {}
            arr.put(o);
        }
        sp(c).edit().putString(key(petId), arr.toString()).apply();
    }

    public static synchronized void clear(Context c, String petId) {
        sp(c).edit().remove(key(petId)).remove(summaryKey(petId)).remove(coveredKey(petId)).apply();
    }
}
