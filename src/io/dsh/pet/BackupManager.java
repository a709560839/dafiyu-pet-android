package io.dsh.pet;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.net.Uri;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** 女仆数据备份：聊天、设置、好感/情绪、饥饿、积分、自定义素材和记忆骨架。 */
public final class BackupManager {
    public interface Callback { void done(boolean ok, String msg); }
    private static final String MAGIC = "dafiyu-backup/1";
    private static final long MAX_IMPORT = 120L * 1024 * 1024;

    private BackupManager() {}

    public static void exportData(Context ctx, Uri uri, Callback cb) {
        exportData(ctx, uri, null, cb);
    }

    public static void exportData(Context ctx, Uri uri, java.util.Set<String> sections, Callback cb) {
        final Context app = ctx.getApplicationContext();
        new Thread(() -> {
            try {
                SoulMemory.close();
                String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.CHINA).format(new Date());
                String version = "";
                try {
                    PackageInfo pi = app.getPackageManager().getPackageInfo(app.getPackageName(), 0);
                    version = pi.versionName == null ? "" : pi.versionName;
                } catch (Throwable ignored) {}
                OutputStream target = app.getContentResolver().openOutputStream(uri);
                if (target == null) throw new Exception("无法写入备份文件");
                try (OutputStream raw = target; ZipOutputStream zip = new ZipOutputStream(raw)) {
                    JSONObject manifest = new JSONObject();
                    manifest.put("magic", MAGIC);
                    manifest.put("created", System.currentTimeMillis());
                    manifest.put("version", version);
                    manifest.put("secretsExcluded", true);
                    manifest.put("sections", sections == null ? "all" : new org.json.JSONArray(sections).toString());
                    put(zip, "manifest.json", manifest.toString().getBytes(StandardCharsets.UTF_8));

                    File prefs = new File(app.getApplicationInfo().dataDir, "shared_prefs");
                    File[] fs = prefs.listFiles();
                    if (fs != null) for (File f : fs) {
                        if (!f.isFile() || !f.getName().endsWith(".xml")) continue;
                        if (!wantedPref(f.getName(), sections)) continue;
                        String xml = readText(f);
                        put(zip, "shared_prefs/" + f.getName(),
                                sanitizePrefs(xml).getBytes(StandardCharsets.UTF_8));
                    }
                    if (selected(sections, "soul")) {
                        File db = app.getDatabasePath("soul_memory.db");
                        if (db.isFile()) putFile(zip, "databases/soul_memory.db", db);
                    }
                    if (selected(sections, "memes")) {
                        addDir(zip, new File(app.getFilesDir(), "custom_memes"), "files/custom_memes");
                    }
                    if (selected(sections, "anims")) {
                        addDir(zip, new File(app.getFilesDir(), "custom_webm"), "files/custom_webm");
                    }
                }
                done(cb, true, "已导出：" + stamp + ".zip（API Key 不包含在备份中）");
            } catch (Throwable t) {
                done(cb, false, "导出失败：" + (t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage()));
            }
        }, "pet-backup-export").start();
    }

    public static void exportPet(Context ctx, Uri uri, String petId, Callback cb) {
        final Context app = ctx.getApplicationContext();
        new Thread(() -> {
            try {
                SoulMemory.close();
                SettingsStore st = SettingsStore.get(app);
                SettingsStore.PetSpec pet = st.getPet(petId);
                if (pet == null) throw new Exception("找不到这只宠物");
                String version = "";
                try {
                    PackageInfo pi = app.getPackageManager().getPackageInfo(app.getPackageName(), 0);
                    version = pi.versionName == null ? "" : pi.versionName;
                } catch (Throwable ignored) {}
                OutputStream target = app.getContentResolver().openOutputStream(uri);
                if (target == null) throw new Exception("无法写入备份文件");
                try (OutputStream raw = target; ZipOutputStream zip = new ZipOutputStream(raw)) {
                    JSONObject manifest = new JSONObject();
                    manifest.put("magic", MAGIC);
                    manifest.put("type", "pet");
                    manifest.put("petId", pet.id);
                    manifest.put("created", System.currentTimeMillis());
                    manifest.put("version", version);
                    manifest.put("secretsExcluded", true);
                    manifest.put("globalPersona", st.persona == null ? "" : st.persona);
                    put(zip, "manifest.json", manifest.toString().getBytes(StandardCharsets.UTF_8));
                    put(zip, "pet.json", pet.toJson().toString().getBytes(StandardCharsets.UTF_8));
                    put(zip, "memory.json", MemoryStore.exportJson(app, petId).toString().getBytes(StandardCharsets.UTF_8));
                    JSONObject summary = new JSONObject();
                    summary.put("summary", MemoryStore.summary(app, petId));
                    summary.put("covered", MemoryStore.summaryCovered(app, petId));
                    put(zip, "summary.json", summary.toString().getBytes(StandardCharsets.UTF_8));
                    put(zip, "soul.json", SoulMemory.exportJson(app, petId).toString().getBytes(StandardCharsets.UTF_8));
                }
                done(cb, true, "已导出单只女仆：" + pet.name);
            } catch (Throwable t) {
                done(cb, false, "导出失败：" + (t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage()));
            }
        }, "pet-backup-export-one").start();
    }

    public static void importData(Context ctx, Uri uri, Callback cb) {
        final Context app = ctx.getApplicationContext();
        new Thread(() -> {
            File temp = new File(app.getCacheDir(), "backup-import-" + System.currentTimeMillis());
            try {
                temp.mkdirs();
                long total = 0;
                InputStream source = app.getContentResolver().openInputStream(uri);
                if (source == null) throw new Exception("无法读取备份文件");
                try (InputStream raw = source; ZipInputStream zip = new ZipInputStream(raw)) {
                    ZipEntry e;
                    byte[] buf = new byte[8192];
                    while ((e = zip.getNextEntry()) != null) {
                        String name = e.getName();
                        if (name == null || name.startsWith("/") || name.contains("..")) continue;
                        File out = new File(temp, name);
                        if (e.isDirectory()) { out.mkdirs(); continue; }
                        File parent = out.getParentFile();
                        if (parent != null) parent.mkdirs();
                        try (FileOutputStream fos = new FileOutputStream(out)) {
                            int n;
                            while ((n = zip.read(buf)) > 0) {
                                total += n;
                                if (total > MAX_IMPORT) throw new Exception("备份文件过大");
                                fos.write(buf, 0, n);
                            }
                        }
                    }
                }
                File manifest = new File(temp, "manifest.json");
                if (!manifest.isFile()) throw new Exception("不是女仆备份文件");
                String raw = readText(manifest);
                JSONObject mo;
                try { mo = new JSONObject(raw); }
                catch (Throwable t) { throw new Exception("备份清单损坏"); }
                // 旧版 JSON 可能把 / 写成 \/，以解析后的字段为准，同时兼容旧清单。
                String magic = mo.optString("magic", "");
                if (!MAGIC.equals(magic) && !raw.contains(MAGIC)) throw new Exception("备份版本不匹配");
                SoulMemory.close();
                if ("pet".equals(mo.optString("type", ""))) {
                    importPet(app, temp, mo);
                    done(cb, true, "单只女仆导入完成。请重启 App 让全部数据生效");
                    return;
                }
                // shared prefs
                copyDir(new File(temp, "shared_prefs"), new File(app.getApplicationInfo().dataDir, "shared_prefs"));
                File db = new File(temp, "databases/soul_memory.db");
                if (db.isFile()) {
                    File target = app.getDatabasePath("soul_memory.db");
                    File p = target.getParentFile();
                    if (p != null) p.mkdirs();
                    copyFile(db, target);
                }
                copyDir(new File(temp, "files/custom_memes"), new File(app.getFilesDir(), "custom_memes"));
                copyDir(new File(temp, "files/custom_webm"), new File(app.getFilesDir(), "custom_webm"));
                done(cb, true, "导入完成。请重启 App 让全部数据生效");
            } catch (Throwable t) {
                done(cb, false, "导入失败：" + (t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage()));
            } finally {
                delete(temp);
            }
        }, "pet-backup-import").start();
    }

    private static boolean selected(java.util.Set<String> sections, String key) {
        return sections == null || sections.contains(key);
    }

    private static boolean wantedPref(String file, java.util.Set<String> sections) {
        if (sections == null) return true;
        if ("dsh_pet_settings.xml".equals(file)) return sections.contains("settings");
        if ("custom_meme_meta.xml".equals(file)) return sections.contains("memes");
        if ("dsh_pet_memory.xml".equals(file) || "chat_drafts.xml".equals(file)
                || "app_line_cache.xml".equals(file) || "token_stats.xml".equals(file)) {
            return sections.contains("memory");
        }
        return false;
    }

    private static void addDir(ZipOutputStream zip, File dir, String prefix) throws Exception {
        if (dir == null || !dir.isDirectory()) return;
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (f.isFile()) putFile(zip, prefix + "/" + f.getName(), f);
        }
    }

    private static void putFile(ZipOutputStream zip, String name, File f) throws Exception {
        if (f == null || !f.isFile()) return;
        zip.putNextEntry(new ZipEntry(name));
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) zip.write(buf, 0, n);
        }
        zip.closeEntry();
    }

    private static void put(ZipOutputStream zip, String name, byte[] data) throws Exception {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(data);
        zip.closeEntry();
    }

    private static String sanitizePrefs(String xml) {
        // 不导出常见密钥字段。
        return xml.replaceAll("(?s)<string name=\\\"[^\\\"]*(?:Key|key|Token|token|Secret|secret|Password|password)[^\\\"]*\\\">.*?</string>",
                "<string name=\"redacted\"></string>");
    }

    private static String readText(File f) throws Exception {
        try (FileInputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            return out.toString("UTF-8");
        }
    }

    private static void copyDir(File src, File dst) throws Exception {
        if (src == null || !src.isDirectory()) return;
        if (!dst.exists()) dst.mkdirs();
        File[] fs = src.listFiles();
        if (fs == null) return;
        for (File f : fs) if (f.isFile()) copyFile(f, new File(dst, f.getName()));
    }

    private static void copyFile(File src, File dst) throws Exception {
        try (FileInputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(dst)) {
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
        }
    }

    private static void delete(File f) {
        if (f == null) return;
        File[] fs = f.listFiles();
        if (fs != null) for (File x : fs) delete(x);
        f.delete();
    }

    private static void importPet(Context app, File temp, JSONObject manifest) throws Exception {
        File pf = new File(temp, "pet.json");
        if (!pf.isFile()) throw new Exception("备份缺少宠物数据");
        SettingsStore st = SettingsStore.get(app);
        SettingsStore.PetSpec pet = SettingsStore.PetSpec.fromJson(new JSONObject(readText(pf)));
        boolean exists = st.getPet(pet.id) != null;
        if (!exists && st.pets.size() >= 3) throw new Exception("当前已有 3 只宠物，先删除一只再导入");
        if (exists) st.pets.removeIf(p -> p.id.equals(pet.id));
        st.pets.add(pet);
        if (st.selectedPet == null || st.selectedPet.isEmpty()) st.selectedPet = pet.id;
        String gp = manifest.optString("globalPersona", "");
        if (!gp.isEmpty()) st.persona = gp;
        st.save();
        File mf = new File(temp, "memory.json");
        if (mf.isFile()) MemoryStore.importJson(app, pet.id, new org.json.JSONArray(readText(mf)));
        File sumf = new File(temp, "summary.json");
        if (sumf.isFile()) {
            JSONObject so = new JSONObject(readText(sumf));
            MemoryStore.saveSummary(app, pet.id, so.optString("summary", ""), so.optInt("covered", 0));
        }
        File sf = new File(temp, "soul.json");
        if (sf.isFile()) SoulMemory.importJson(app, pet.id, new org.json.JSONArray(readText(sf)));
    }

    private static void done(Callback cb, boolean ok, String msg) {
        if (cb != null) new android.os.Handler(android.os.Looper.getMainLooper())
                .post(() -> cb.done(ok, msg));
    }
}
