package io.dsh.pet;

import android.content.Context;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Nekowhale 表情知识库：远程元数据 + 懒加载 GIF，保留本地缓存。 */
public final class NekoStickers {
    public static final String MARK = "NEKO·";
    private static final String META_URL = "https://kiriyuki.com/meme/kit/nekowhale.json";
    private static final String GIF_BASE = "https://kiriyuki.com/media/gif/";
    private static final Object LOCK = new Object();
    private static Kit kit;
    private static final Map<String, Sticker> BY_DISPLAY = new HashMap<>();

    public static final class Sticker {
        public String id = "";
        public String pack = "";
        public String stem = "";
        public String name = "";
        public String display = "";
        public String hash = "";
        public String emotion = "";
        public String tags = "";
        public String use = "";
        public String desc = "";
        public String meme = "";
        public String dir = "";
    }

    private static final class Kit {
        final List<Sticker> list = new ArrayList<>();
        String version = "";
        String attribution = "";
    }

    private NekoStickers() {}

    public static String attribution() {
        return "表情包作者：B站 可以叫我云大人 / 雾雪 · kiriyuki.com\n"
                + "知识库：github.com/Loping151/dsh-nekowhale-stickers\n"
                + "素材许可：CC BY-NC 4.0（仅非商业使用）";
    }

    public static List<Sticker> all(Context c) {
        if (!enabled(c)) return new ArrayList<>();
        ensure(c);
        return new ArrayList<>(kit.list);
    }

    public static Sticker find(Context c, String display) {
        if (!enabled(c)) return null;
        ensure(c);
        return BY_DISPLAY.get(display);
    }

    public static String tags(Context c, String display) {
        Sticker s = find(c, display);
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.emotion == null ? "" : s.emotion);
        if (s.tags != null && !s.tags.isEmpty()) {
            if (sb.length() > 0) sb.append("，");
            sb.append(s.tags);
        }
        return sb.toString();
    }

    public static List<Sticker> search(Context c, String query, int limit) {
        if (!enabled(c)) return new ArrayList<>();
        ensure(c);
        List<Sticker> out = new ArrayList<>();
        if (kit.list.isEmpty()) return out;
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty() || limit <= 0) {
            for (int i = 0; i < kit.list.size() && i < Math.max(1, limit); i++) out.add(kit.list.get(i));
            return out;
        }
        String[] terms = q.split("[\\s,，。.!！?？、;；:：/|]+");
        List<Sticker> scored = new ArrayList<>();
        Map<Sticker, Double> scores = new HashMap<>();
        for (Sticker s : kit.list) {
            double score = score(s, terms);
            if (score > 0) {
                scored.add(s);
                scores.put(s, score);
            }
        }
        scored.sort((a, b) -> Double.compare(scores.get(b), scores.get(a)));
        for (int i = 0; i < scored.size() && i < limit; i++) out.add(scored.get(i));
        if (out.isEmpty()) {
            for (int i = 0; i < kit.list.size() && i < limit; i++) out.add(kit.list.get(i));
        }
        return out;
    }

    private static double score(Sticker s, String[] terms) {
        String fields = (s.name + " " + s.emotion + " " + s.tags + " " + s.use
                + " " + s.desc + " " + s.meme + " " + s.dir).toLowerCase(Locale.ROOT);
        double total = 0;
        int matched = 0;
        for (String t : terms) {
            if (t.length() == 0) continue;
            double best = fields.contains(t) ? 3 : 0;
            if (best == 0 && t.length() > 2) {
                int hit = 0;
                for (int i = 0; i + 1 < t.length(); i++) {
                    if (fields.contains(t.substring(i, i + 2))) hit++;
                }
                if (hit > 0) best = hit / (double) (t.length() - 1) * 1.4;
            }
            if (best > 0) {
                matched++;
                total += best;
            }
        }
        return terms.length > 1 ? total * Math.pow(matched / (double) terms.length, 2) : total;
    }

    public static InputStream open(Context c, String display) {
        if (!enabled(c)) return null;
        Sticker s = find(c, display);
        if (s == null) return null;
        try {
            File f = cacheFile(c, s);
            if (!f.isFile() || f.length() == 0) {
                if (!download(c, s, f)) return null;
            }
            return new FileInputStream(f);
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean enabled(Context c) {
        return SettingsStore.get(c).nekoEnabled;
    }

    public static void refresh(Context c, Callback cb) {
        if (!enabled(c)) { if (cb != null) cb.done(false, "在线表情库未开启"); return; }
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            String error = null;
            try {
                HttpURLConnection conn = (HttpURLConnection) new URL(META_URL).openConnection();
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(20000);
                conn.setRequestProperty("User-Agent", "dafiyu-pet/1.0 (+https://github.com/Loping151/dsh-nekowhale-stickers)");
                int code = conn.getResponseCode();
                if (code < 200 || code >= 300) throw new Exception("HTTP " + code);
                byte[] data = readAll(conn.getInputStream());
                conn.disconnect();
                synchronized (LOCK) {
                    File dir = new File(app.getFilesDir(), "neko");
                    if (!dir.exists()) dir.mkdirs();
                    try (FileOutputStream out = new FileOutputStream(new File(dir, "nekowhale.json"))) {
                        out.write(data);
                    }
                    BY_DISPLAY.clear();
                    kit = parse(new String(data, StandardCharsets.UTF_8));
                }
            } catch (Throwable t) {
                error = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
            }
            final String err = error;
            if (cb != null) new android.os.Handler(android.os.Looper.getMainLooper())
                    .post(() -> cb.done(err == null, err));
        }, "neko-refresh").start();
    }

    public interface Callback { void done(boolean ok, String error); }

    private static File cacheFile(Context c, Sticker s) {
        File dir = new File(c.getFilesDir(), "neko_gif");
        if (!dir.exists()) dir.mkdirs();
        String key = TextUtils.isEmpty(s.hash) ? String.valueOf(s.id.hashCode()) : s.hash;
        return new File(dir, key + ".gif");
    }

    private static boolean download(Context c, Sticker s, File out) {
        HttpURLConnection conn = null;
        try {
            String path = URLEncoder.encode(s.pack, "UTF-8").replace("+", "%20")
                    + "/" + URLEncoder.encode(s.stem, "UTF-8").replace("+", "%20") + ".gif";
            String url = GIF_BASE + path + (TextUtils.isEmpty(s.hash) ? "" : "?h=" + s.hash);
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(30000);
            conn.setRequestProperty("User-Agent", "dafiyu-pet/1.0 (+https://github.com/Loping151/dsh-nekowhale-stickers)");
            if (conn.getResponseCode() < 200 || conn.getResponseCode() >= 300) return false;
            File tmp = new File(out.getParentFile(), out.getName() + ".part");
            try (InputStream in = conn.getInputStream(); FileOutputStream fos = new FileOutputStream(tmp)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) fos.write(buf, 0, n);
            }
            if (tmp.length() == 0) { tmp.delete(); return false; }
            if (out.exists()) out.delete();
            return tmp.renameTo(out);
        } catch (Throwable t) {
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static byte[] readAll(InputStream in) throws Exception {
        if (in == null) return new byte[0];
        try (InputStream i = in; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = i.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    private static void ensure(Context c) {
        if (kit != null) return;
        synchronized (LOCK) {
            if (kit != null) return;
            JSONObject json = null;
            try {
                File cached = new File(c.getFilesDir(), "neko/nekowhale.json");
                if (cached.isFile()) {
                    json = new JSONObject(new String(readAll(new FileInputStream(cached)), StandardCharsets.UTF_8));
                }
            } catch (Throwable ignored) {}
            if (json == null) {
                try {
                    json = new JSONObject(new String(readAll(c.getAssets().open("neko/nekowhale.json")),
                            StandardCharsets.UTF_8));
                } catch (Throwable ignored) {}
            }
            if (json == null) {
                kit = new Kit();
                return;
            }
            BY_DISPLAY.clear();
            kit = json == null ? new Kit() : parse(json.toString());
        }
    }

    private static Kit parse(String raw) {
        Kit k = new Kit();
        try {
            JSONObject o = new JSONObject(raw);
            k.version = o.optString("version", "");
            JSONObject attr = o.optJSONObject("attribution");
            if (attr != null) k.attribution = attr.optString("text", "");
            JSONArray arr = o.optJSONArray("stickers");
            if (arr == null) return k;
            Map<String, Integer> dup = new HashMap<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject x = arr.optJSONObject(i);
                if (x == null) continue;
                Sticker s = new Sticker();
                s.id = x.optString("id", "");
                int slash = s.id.indexOf('/');
                s.pack = slash > 0 ? s.id.substring(0, slash) : "";
                s.stem = slash > 0 ? s.id.substring(slash + 1) : s.id;
                int under = s.stem.indexOf('_');
                s.name = under >= 0 && under + 1 < s.stem.length() ? s.stem.substring(under + 1) : s.stem;
                s.hash = x.optString("hash", "");
                s.emotion = x.optString("emotion", "");
                JSONArray tags = x.optJSONArray("tags");
                StringBuilder ts = new StringBuilder();
                if (tags != null) for (int j = 0; j < tags.length(); j++) {
                    if (ts.length() > 0) ts.append("，");
                    ts.append(tags.optString(j));
                }
                s.tags = ts.toString();
                s.use = x.optString("use", "");
                s.desc = x.optString("desc", "");
                s.meme = x.optString("meme", "");
                s.dir = x.optString("dir", "");
                if (s.name.isEmpty()) s.name = s.stem;
                String base = MARK + s.name;
                int n = dup.getOrDefault(base, 0) + 1;
                dup.put(base, n);
                s.display = n == 1 ? base : base + "·" + s.stem;
                k.list.add(s);
                BY_DISPLAY.put(s.display, s);
            }
        } catch (Throwable ignored) {}
        return k;
    }
}
