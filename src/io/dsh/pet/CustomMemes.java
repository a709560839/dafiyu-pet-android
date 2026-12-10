package io.dsh.pet;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** 用户自己添加的表情包：文件保持不变，显示名/标签/描述单独存。 */
public final class CustomMemes {
    public static final class Meta {
        public String file = "";
        public String name = "";
        public String emotion = "";
        public String tags = "";
        public String use = "";
        public String desc = "";
        public long addedAt = 0;
    }

    private static final String PREFS = "custom_meme_meta";
    private CustomMemes() {}

    public static File dir(Context c) {
        File d = new File(c.getApplicationContext().getFilesDir(), "custom_memes");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static List<Meta> entries(Context c) {
        List<Meta> out = new ArrayList<>();
        File[] fs = dir(c).listFiles();
        if (fs == null) return out;
        for (File f : fs) {
            if (!f.isFile() || f.length() <= 0) continue;
            Meta m = meta(c, f.getName());
            m.file = f.getName();
            if (m.name == null || m.name.trim().isEmpty()) m.name = stem(f.getName());
            if (m.addedAt <= 0) m.addedAt = f.lastModified();
            out.add(m);
        }
        out.sort((a, b) -> Long.compare(b.addedAt, a.addedAt));
        return out;
    }

    /** 对外显示名；聊天/AI 用这个名字。 */
    public static List<String> names(Context c) {
        List<String> out = new ArrayList<>();
        for (Meta m : entries(c)) if (!out.contains(m.name)) out.add(m.name);
        return out;
    }

    /** 兼容旧调用：返回实际文件名。 */
    public static List<String> files(Context c) {
        List<String> out = new ArrayList<>();
        for (Meta m : entries(c)) out.add(m.file);
        return out;
    }

    public static InputStream open(Context c, String name) {
        try {
            File f = resolve(c, name);
            if (f != null && f.isFile() && f.length() > 0) return new FileInputStream(f);
        } catch (Throwable ignored) {}
        return null;
    }

    public static void delete(Context c, String name) {
        try {
            File f = resolve(c, name);
            if (f != null && f.isFile()) f.delete();
            if (f != null) metaPrefs(c).edit().remove(f.getName()).apply();
        } catch (Throwable ignored) {}
    }

    /** 只改显示名，不改实际文件，避免旧消息引用失效。 */
    public static String rename(Context c, String oldName, String newName) {
        try {
            File f = resolve(c, oldName);
            if (f == null) return null;
            String nn = newName == null ? "" : newName.trim();
            if (nn.isEmpty()) return null;
            for (Meta m : entries(c)) {
                if (!m.file.equals(f.getName()) && m.name.equalsIgnoreCase(nn)) return null;
            }
            Meta m = meta(c, f.getName());
            m.file = f.getName();
            m.name = nn;
            if (m.addedAt <= 0) m.addedAt = f.lastModified();
            saveMeta(c, m);
            return nn;
        } catch (Throwable t) {
            return null;
        }
    }

    /** 用于 prompt/筛选：主情绪 + 描述标签。 */
    public static String tags(Context c, String name) {
        File f = resolve(c, name);
        if (f == null) return "";
        Meta m = meta(c, f.getName());
        return joinTags(m.emotion, m.tags);
    }

    /** 编辑界面使用：只返回描述标签，不含主情绪。 */
    public static String rawTags(Context c, String name) {
        File f = resolve(c, name);
        return f == null ? "" : meta(c, f.getName()).tags;
    }

    public static String emotion(Context c, String name) {
        File f = resolve(c, name);
        return f == null ? "" : meta(c, f.getName()).emotion;
    }

    public static String use(Context c, String name) {
        File f = resolve(c, name);
        return f == null ? "" : meta(c, f.getName()).use;
    }

    public static String description(Context c, String name) {
        File f = resolve(c, name);
        return f == null ? "" : meta(c, f.getName()).desc;
    }

    public static void updateMeta(Context c, String name, String newName, String tags, String desc) {
        File f = resolve(c, name);
        String emo = f == null ? "其他" : meta(c, f.getName()).emotion;
        String use = f == null ? "" : meta(c, f.getName()).use;
        updateMetaFull(c, name, newName, emo, tags, use, desc);
    }

    public static void updateMetaFull(Context c, String name, String newName, String emotion,
                                      String tags, String use, String desc) {
        try {
            File f = resolve(c, name);
            if (f == null) return;
            Meta m = meta(c, f.getName());
            m.file = f.getName();
            if (newName != null && !newName.trim().isEmpty()) m.name = newName.trim();
            m.emotion = emotion == null || emotion.trim().isEmpty() ? "其他" : emotion.trim();
            m.tags = tags == null ? "" : tags.trim();
            m.use = use == null ? "" : use.trim();
            m.desc = desc == null ? "" : desc.trim();
            saveMeta(c, m);
        } catch (Throwable ignored) {}
    }

    private static String joinTags(String emotion, String tags) {
        String e = emotion == null ? "" : emotion.trim();
        String t = tags == null ? "" : tags.trim();
        if (e.isEmpty()) return t;
        if (t.isEmpty()) return e;
        return e + "，" + t;
    }

    public static File resolve(Context c, String name) {
        if (name == null || name.trim().isEmpty()) return null;
        String safe = new File(name).getName();
        File direct = new File(dir(c), safe);
        if (direct.isFile()) return direct;
        for (File f : dir(c).listFiles() == null ? new File[0] : dir(c).listFiles()) {
            if (!f.isFile()) continue;
            Meta m = meta(c, f.getName());
            String disp = (m.name == null || m.name.trim().isEmpty()) ? stem(f.getName()) : m.name;
            if (disp.equals(name)) return f;
        }
        return null;
    }

    /** 复制选择到的图片，返回显示名；失败抛异常。 */
    public static String add(Context c, Uri uri) throws Exception {
        ContentResolver cr = c.getContentResolver();
        String name = "meme.png";
        try {
            Cursor cur = cr.query(uri, null, null, null, null);
            if (cur != null) {
                int ni = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (cur.moveToFirst() && ni >= 0) {
                    String n = cur.getString(ni);
                    if (n != null && !n.trim().isEmpty()) name = n.trim();
                }
                cur.close();
            }
        } catch (Throwable ignored) {}

        name = name.replaceAll("[\\\\/:*?\"<>|\\r\\n]", "_");
        if (name.length() > 80) name = name.substring(name.length() - 80);
        String ext = ".png";
        String stem = name;
        int dot = name.lastIndexOf('.');
        if (dot > 0 && dot < name.length() - 1) {
            ext = name.substring(dot).toLowerCase();
            stem = name.substring(0, dot);
        }
        if (stem.trim().isEmpty()) stem = "meme";
        File out = new File(dir(c), stem + ext);
        int n = 1;
        while (out.exists()) {
            out = new File(dir(c), stem + "_" + n + ext);
            n++;
        }
        InputStream in = cr.openInputStream(uri);
        if (in == null) throw new Exception("无法读取图片");
        FileOutputStream fos = new FileOutputStream(out);
        byte[] buf = new byte[8192];
        int r;
        long total = 0;
        while ((r = in.read(buf)) > 0) {
            total += r;
            if (total > 15L * 1024 * 1024) {
                in.close(); fos.close(); out.delete();
                throw new Exception("图片不能超过 15MB");
            }
            fos.write(buf, 0, r);
        }
        fos.close(); in.close();
        if (out.length() == 0) {
            out.delete();
            throw new Exception("图片为空");
        }
        Meta m = new Meta();
        m.file = out.getName();
        m.name = stem;
        m.addedAt = System.currentTimeMillis();
        saveMeta(c, m);
        return m.name;
    }

    private static String stem(String file) {
        int dot = file.lastIndexOf('.');
        return dot > 0 ? file.substring(0, dot) : file;
    }

    private static SharedPreferences metaPrefs(Context c) {
        return c.getSharedPreferences(PREFS, 0);
    }

    private static Meta meta(Context c, String file) {
        Meta m = new Meta();
        m.file = file;
        m.name = stem(file);
        String raw = metaPrefs(c).getString(file, "");
        if (raw.isEmpty()) return m;
        try {
            JSONObject o = new JSONObject(raw);
            m.name = o.optString("name", m.name);
            m.emotion = o.optString("emotion", "");
            m.tags = o.optString("tags", "");
            m.use = o.optString("use", "");
            m.desc = o.optString("desc", "");
            m.addedAt = o.optLong("addedAt", 0);
        } catch (Throwable ignored) {}
        if (m.emotion == null || m.emotion.trim().isEmpty()) {
            // 旧数据：第一个标签可能被当作主情绪，迁移到 emotion 字段。
            String[] parts = m.tags == null ? new String[0] : m.tags.split("[,，、]+");
            String first = parts.length == 0 ? "" : parts[0].trim();
            if (MemeTags.isPrimaryEmotion(first)) {
                m.emotion = first;
                StringBuilder rest = new StringBuilder();
                for (int i = 1; i < parts.length; i++) {
                    String q = parts[i].trim();
                    if (q.isEmpty()) continue;
                    if (rest.length() > 0) rest.append("，");
                    rest.append(q);
                }
                m.tags = rest.toString();
            } else {
                m.emotion = "其他";
            }
        }
        return m;
    }

    private static void saveMeta(Context c, Meta m) {
        try {
            JSONObject o = new JSONObject();
            o.put("name", m.name);
            o.put("emotion", m.emotion == null ? "" : m.emotion);
            o.put("tags", m.tags == null ? "" : m.tags);
            o.put("use", m.use == null ? "" : m.use);
            o.put("desc", m.desc == null ? "" : m.desc);
            o.put("addedAt", m.addedAt);
            metaPrefs(c).edit().putString(m.file, o.toString()).apply();
        } catch (Throwable ignored) {}
    }
}
