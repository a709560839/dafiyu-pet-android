package io.dsh.pet;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** 应用感知台词缓存：每个宠物 + 包名缓存几条，避免每次切换都请求模型。 */
public final class AppLineCache {
    private static final String PREF = "app_line_cache";
    private static final long TTL = 7L * 24 * 60 * 60 * 1000;

    private AppLineCache() {}

    private static String key(String petId, String pkg) {
        return "c_" + (petId == null ? "main" : petId) + "_" + (pkg == null ? "" : pkg);
    }

    public static List<String> get(Context ctx, String petId, String pkg) {
        List<String> out = new ArrayList<>();
        if (ctx == null || pkg == null) return out;
        SharedPreferences p = ctx.getSharedPreferences(PREF, 0);
        String raw = p.getString(key(petId, pkg), "");
        if (raw.isEmpty()) return out;
        try {
            JSONObject o = new JSONObject(raw);
            if (System.currentTimeMillis() - o.optLong("at", 0) > TTL) {
                p.edit().remove(key(petId, pkg)).apply();
                return out;
            }
            JSONArray a = o.optJSONArray("lines");
            if (a == null) return out;
            for (int i = 0; i < a.length(); i++) {
                String s = a.optString(i, "").trim();
                if (!s.isEmpty()) out.add(s);
            }
        } catch (Throwable ignored) {}
        return out;
    }

    public static void put(Context ctx, String petId, String pkg, List<String> lines) {
        if (ctx == null || pkg == null || lines == null || lines.isEmpty()) return;
        try {
            JSONArray a = new JSONArray();
            for (String s : lines) if (s != null && !s.trim().isEmpty()) a.put(s.trim());
            if (a.length() == 0) return;
            JSONObject o = new JSONObject();
            o.put("at", System.currentTimeMillis());
            o.put("pkg", pkg);
            o.put("lines", a);
            ctx.getSharedPreferences(PREF, 0).edit().putString(key(petId, pkg), o.toString()).apply();
        } catch (Throwable ignored) {}
    }

    public static void clear(Context ctx) {
        if (ctx == null) return;
        ctx.getSharedPreferences(PREF, 0).edit().clear().apply();
    }
}
