package io.dsh.pet;

import android.content.Context;
import android.content.pm.PackageInfo;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** 从 GitHub Releases 检查最新版本；只做手动检查，不自动下载安装。 */
public final class UpdateChecker {
    public static final String REPO = "https://github.com/bblliia/dafiyu-pet-android";
    private static final String API = "https://api.github.com/repos/bblliia/dafiyu-pet-android/releases/latest";

    public static final class Result {
        public boolean ok;
        public boolean hasUpdate;
        public String current = "";
        public String latest = "";
        public String pageUrl = REPO + "/releases";
        public String apkUrl = "";
        public String notes = "";
        public String error = "";
    }

    private UpdateChecker() {}

    public static String currentVersion(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            return pi.versionName == null ? "" : pi.versionName.trim();
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static Result check(Context ctx) {
        Result r = new Result();
        r.current = currentVersion(ctx);
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(API).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            c.setRequestMethod("GET");
            c.setRequestProperty("Accept", "application/vnd.github+json");
            c.setRequestProperty("User-Agent", "dafiyu-pet-android-update-check");
            int code = c.getResponseCode();
            String raw = read(code >= 400 ? c.getErrorStream() : c.getInputStream());
            if (code == 404) {
                r.error = "GitHub 仓库还没有发布 Release";
                return r;
            }
            if (code != 200) {
                r.error = "GitHub 返回 HTTP " + code + (code == 403 ? "（API 请求太频繁，稍后再试）" : "");
                return r;
            }
            JSONObject o = new JSONObject(raw);
            r.latest = o.optString("tag_name", "").trim();
            r.pageUrl = o.optString("html_url", REPO + "/releases");
            r.notes = o.optString("body", "");
            JSONArray assets = o.optJSONArray("assets");
            if (assets != null) {
                String fallback = "";
                for (int i = 0; i < assets.length(); i++) {
                    JSONObject a = assets.optJSONObject(i);
                    if (a == null) continue;
                    String name = a.optString("name", "");
                    String url = a.optString("browser_download_url", "");
                    if (url.isEmpty()) continue;
                    if (fallback.isEmpty()) fallback = url;
                    if (name.toLowerCase().endsWith(".apk")) {
                        r.apkUrl = url;
                        break;
                    }
                }
                if (r.apkUrl.isEmpty()) r.apkUrl = fallback;
            }
            r.hasUpdate = isNewer(r.current, r.latest);
            r.ok = true;
        } catch (Throwable t) {
            r.error = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
        } finally {
            if (c != null) c.disconnect();
        }
        return r;
    }

    private static boolean isNewer(String current, String latest) {
        int[] a = parse(current);
        int[] b = parse(latest);
        for (int i = 0; i < 3; i++) {
            if (b[i] != a[i]) return b[i] > a[i];
        }
        return false;
    }

    private static int[] parse(String v) {
        int[] out = new int[3];
        if (v == null) return out;
        String s = v.trim();
        if (s.startsWith("v") || s.startsWith("V")) s = s.substring(1);
        String[] p = s.split("[^0-9]+");
        for (int i = 0; i < 3 && i < p.length; i++) {
            try { out[i] = Integer.parseInt(p[i]); } catch (Throwable ignored) {}
        }
        return out;
    }

    private static String read(InputStream in) throws Exception {
        if (in == null) return "";
        try (InputStream input = in; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] b = new byte[4096];
            int n;
            while ((n = input.read(b)) > 0) out.write(b, 0, n);
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }
}
