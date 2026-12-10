package io.dsh.pet;

import android.content.Context;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.database.Cursor;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 外部自定义动画：文件放在 files/custom_webm，文件名（不含扩展名）即动画名，优先于内置素材。 */
public final class CustomAnimations {
    private CustomAnimations() {}

    public static File dir(Context c) {
        File d = new File(c.getFilesDir(), "custom_webm");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static List<File> list(Context c) {
        List<File> out = new ArrayList<>();
        File[] fs = dir(c).listFiles();
        if (fs != null) {
            for (File f : fs) {
                if (f.isFile() && f.getName().toLowerCase().endsWith(".webm")) out.add(f);
            }
        }
        Collections.sort(out, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        return out;
    }

    public static String nameOf(File f) {
        String n = f.getName();
        return n.toLowerCase().endsWith(".webm") ? n.substring(0, n.length() - 5) : n;
    }

    public static JSONObject map(Context c) {
        JSONObject o = new JSONObject();
        for (File f : list(c)) {
            try { o.put(nameOf(f), Uri.fromFile(f).toString()); } catch (Throwable ignored) {}
        }
        return o;
    }

    public static int importUri(Context c, Uri uri) {
        if (uri == null) return -1;
        String name = null;
        try (Cursor cur = c.getContentResolver().query(uri, null, null, null, null)) {
            if (cur != null && cur.moveToFirst()) {
                int idx = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) name = cur.getString(idx);
            }
        } catch (Throwable ignored) {}
        if (name == null) name = "custom.webm";
        name = name.replaceAll("[\\\\/:*?\"<>|]", "_");
        if (!name.toLowerCase().endsWith(".webm")) return -2;
        File out = new File(dir(c), name);
        try (InputStream in = c.getContentResolver().openInputStream(uri);
             FileOutputStream fos = new FileOutputStream(out)) {
            if (in == null) return -1;
            byte[] b = new byte[65536];
            int n;
            while ((n = in.read(b)) > 0) fos.write(b, 0, n);
            return 1;
        } catch (Throwable t) {
            try { out.delete(); } catch (Throwable ignored) {}
            return -1;
        }
    }

    public static void delete(File f) {
        try { if (f != null && f.exists()) f.delete(); } catch (Throwable ignored) {}
    }
}
