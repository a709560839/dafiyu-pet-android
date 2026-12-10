package io.dsh.pet;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 轻量版 dsh-soul 记忆骨架：
 * 机械抽取约束/决定/产物/进度，按宠物存 SQLite，每轮投影一小段到 system prompt。
 * 不调用模型，不替代滚动摘要。
 */
public final class SoulMemory {
    private static final String DB = "soul_memory.db";
    private static final int VERSION = 1;
    private static final int PROJECT_BYTES = 600;
    private static final Pattern IDENT = Pattern.compile("[A-Za-z0-9_./-]{2,}");

    private static Db db;

    private SoulMemory() {}

    private static final class Node {
        long id;
        String kind;
        String claim;
        int pin;
        int importance;
        long seq;
        long createdAt;
        long lastUsed;
        String source;
        long validTo;
        int score;
    }

    private static final class Db extends SQLiteOpenHelper {
        Db(Context c) { super(c.getApplicationContext(), DB, null, VERSION); }

        @Override public void onCreate(SQLiteDatabase d) {
            d.execSQL("CREATE TABLE node(" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                    "scope TEXT NOT NULL," +
                    "kind TEXT NOT NULL," +
                    "claim TEXT NOT NULL," +
                    "pin INTEGER NOT NULL DEFAULT 0," +
                    "importance INTEGER NOT NULL DEFAULT 0," +
                    "seq INTEGER NOT NULL DEFAULT 0," +
                    "created_at INTEGER NOT NULL," +
                    "last_used INTEGER NOT NULL DEFAULT 0," +
                    "source TEXT NOT NULL DEFAULT ''," +
                    "valid_to INTEGER NOT NULL DEFAULT 0)");
            d.execSQL("CREATE INDEX idx_node_scope ON node(scope, valid_to)");
            d.execSQL("CREATE TABLE edge(" +
                    "src INTEGER NOT NULL," +
                    "dst INTEGER NOT NULL," +
                    "rel TEXT NOT NULL," +
                    "PRIMARY KEY(src,dst,rel))");
        }

        @Override public void onUpgrade(SQLiteDatabase d, int old, int now) {}
    }

    private static Db db(Context c) {
        if (db == null) db = new Db(c);
        return db;
    }

    public static synchronized void close() {
        try { if (db != null) db.close(); } catch (Throwable ignored) {}
        db = null;
    }

    public static JSONArray exportJson(Context c, String petId) {
        JSONArray arr = new JSONArray();
        try {
            SQLiteDatabase d = db(c).getReadableDatabase();
            Cursor cur = d.rawQuery("SELECT kind,claim,pin,importance,seq,created_at,last_used,source,valid_to FROM node WHERE scope=? ORDER BY id",
                    new String[]{scope(petId)});
            while (cur.moveToNext()) {
                JSONObject o = new JSONObject();
                o.put("kind", cur.getString(0));
                o.put("claim", cur.getString(1));
                o.put("pin", cur.getInt(2));
                o.put("importance", cur.getInt(3));
                o.put("seq", cur.getLong(4));
                o.put("created_at", cur.getLong(5));
                o.put("last_used", cur.getLong(6));
                o.put("source", cur.getString(7));
                o.put("valid_to", cur.getLong(8));
                arr.put(o);
            }
            cur.close();
        } catch (Throwable ignored) {}
        return arr;
    }

    public static void importJson(Context c, String petId, JSONArray arr) {
        if (arr == null) return;
        try {
            SQLiteDatabase d = db(c).getWritableDatabase();
            d.delete("node", "scope=?", new String[]{scope(petId)});
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                ContentValues v = new ContentValues();
                v.put("scope", scope(petId));
                v.put("kind", o.optString("kind", "progress"));
                v.put("claim", o.optString("claim", ""));
                v.put("pin", o.optInt("pin", 0));
                v.put("importance", o.optInt("importance", 30));
                v.put("seq", o.optLong("seq", System.currentTimeMillis()));
                v.put("created_at", o.optLong("created_at", System.currentTimeMillis()));
                v.put("last_used", o.optLong("last_used", 0));
                v.put("source", o.optString("source", "import"));
                v.put("valid_to", o.optLong("valid_to", 0));
                d.insert("node", null, v);
            }
        } catch (Throwable ignored) {}
    }

    public static void clear(Context c, String petId) {
        try {
            db(c).getWritableDatabase().delete("node", "scope=?", new String[]{scope(petId)});
            db(c).getWritableDatabase().delete("edge", null, null);
        } catch (Throwable ignored) {}
    }

    private static String scope(String petId) {
        return petId == null ? "main" : petId;
    }

    /** 每轮对话后从用户文本机械抽取；不调用模型。 */
    public static void capture(Context c, String petId, String userText) {
        if (userText == null) return;
        String text = userText.replaceAll("\\s+", " ").trim();
        if (text.length() < 4) return;
        String sc = scope(petId);
        String[] sentences = text.split("[。！？!?；;\\n]+");
        int n = 0;
        for (String sentence : sentences) {
            if (n++ >= 8) break;
            String s = sentence.trim();
            if (s.length() < 4) continue;
            if (s.length() > 200) s = s.substring(0, 200) + "…";
            if (s.endsWith("?") || s.endsWith("？") || s.contains("吗")) continue;
            String kind = kindOf(s);
            if (kind == null) continue;
            addNode(c, sc, kind, s);
        }
    }

    private static String kindOf(String s) {
        if (contains(s, "必须", "不要", "不能", "不准", "禁止", "务必", "只能用", "记得", "以后")) return "constraint";
        if (contains(s, "决定", "就用", "采用", "定了", "选", "改成", "改用", "换成", "方案")) return "decision";
        if (contains(s, "完成", "写好了", "做好了", "已生成", "已保存", "写完了")) return "artifact";
        if (contains(s, "下一步", "接下来", "正在", "还没", "待办", "之后做", "准备做")) return "progress";
        return null;
    }

    private static boolean contains(String s, String... words) {
        for (String w : words) if (s.contains(w)) return true;
        return false;
    }

    private static void addNode(Context c, String scope, String kind, String claim) {
        SQLiteDatabase d = null;
        try {
            d = db(c).getWritableDatabase();
            long now = System.currentTimeMillis();
            Cursor cur = d.rawQuery("SELECT id,importance,seq FROM node WHERE scope=? AND kind=? AND claim=? AND valid_to=0 LIMIT 1",
                    new String[]{scope, kind, claim});
            if (cur.moveToFirst()) {
                long id = cur.getLong(0);
                d.execSQL("UPDATE node SET importance=?, last_used=?, seq=? WHERE id=?",
                        new Object[]{Math.min(100, cur.getInt(1) + 5), now, now, id});
                cur.close();
                return;
            }
            cur.close();

            if ("constraint".equals(kind) || "decision".equals(kind)) {
                supersede(d, scope, kind, claim, now);
            }
            ContentValues v = new ContentValues();
            v.put("scope", scope);
            v.put("kind", kind);
            v.put("claim", claim);
            v.put("pin", "constraint".equals(kind) ? 1 : 0);
            v.put("importance", "constraint".equals(kind) ? 80 : ("decision".equals(kind) ? 60 : 30));
            v.put("seq", now);
            v.put("created_at", now);
            v.put("last_used", now);
            v.put("source", "mechanical");
            d.insert("node", null, v);
        } catch (Throwable ignored) {
            // 记忆失败不影响聊天
        }
    }

    private static void supersede(SQLiteDatabase d, String scope, String kind, String claim, long now) {
        if (!contains(claim, "改成", "改用", "换成", "不再", "不用", "而不是", "替换", "取代")) return;
        List<String[]> olds = new ArrayList<>();
        Cursor cur = d.rawQuery("SELECT id,claim FROM node WHERE scope=? AND kind=? AND valid_to=0 AND claim<>? ORDER BY id DESC LIMIT 40",
                new String[]{scope, kind, claim});
        while (cur.moveToNext()) olds.add(new String[]{String.valueOf(cur.getLong(0)), cur.getString(1)});
        cur.close();
        for (String[] old : olds) {
            if (!sameObject(claim, old[1])) continue;
            d.execSQL("UPDATE node SET valid_to=? WHERE id=?", new Object[]{now, Long.parseLong(old[0])});
        }
    }

    private static boolean sameObject(String a, String b) {
        Set<String> ta = identifiers(a), tb = identifiers(b);
        ta.retainAll(tb);
        if (!ta.isEmpty()) return true;
        Set<String> ba = bigrams(a), bb = bigrams(b);
        ba.retainAll(bb);
        return ba.size() >= 2;
    }

    private static Set<String> identifiers(String s) {
        Set<String> out = new HashSet<>();
        Matcher m = IDENT.matcher(s);
        while (m.find()) out.add(m.group().toLowerCase());
        return out;
    }

    private static Set<String> bigrams(String s) {
        Set<String> out = new HashSet<>();
        String t = s.replaceAll("[^\\u4e00-\\u9fa5]", "");
        for (int i = 0; i + 1 < t.length(); i++) out.add(t.substring(i, i + 2));
        return out;
    }

    /** 每轮投影：约 600 字节，优先约束/高重要/与输入相关。 */
    public static String projection(Context c, String petId, String userText) {
        try {
            SQLiteDatabase d = db(c).getReadableDatabase();
            List<Node> nodes = new ArrayList<>();
            Cursor cur = d.rawQuery("SELECT id,kind,claim,pin,importance,seq,created_at,last_used,source,valid_to " +
                    "FROM node WHERE scope=? AND valid_to=0 ORDER BY id DESC LIMIT 120", new String[]{scope(petId)});
            while (cur.moveToNext()) {
                Node n = new Node();
                n.id = cur.getLong(0); n.kind = cur.getString(1); n.claim = cur.getString(2);
                n.pin = cur.getInt(3); n.importance = cur.getInt(4); n.seq = cur.getLong(5);
                n.createdAt = cur.getLong(6); n.lastUsed = cur.getLong(7); n.source = cur.getString(8);
                n.validTo = cur.getLong(9);
                nodes.add(n);
            }
            cur.close();
            if (nodes.isEmpty()) return "";
            String q = userText == null ? "" : userText;
            for (Node n : nodes) {
                n.score = (n.pin > 0 ? 1000 : 0) + n.importance;
                if (!q.isEmpty() && relevance(q, n.claim) >= 2) n.score += 250;
                if ("progress".equals(n.kind)) n.score -= 80;
            }
            Collections.sort(nodes, (a, b) -> Integer.compare(b.score, a.score));
            StringBuilder sb = new StringBuilder();
            int progress = 0;
            for (Node n : nodes) {
                if ("progress".equals(n.kind) && progress >= 2) continue;
                String line = label(n.kind) + "：" + n.claim + "\n";
                if (sb.toString().getBytes(StandardCharsets.UTF_8).length + line.getBytes(StandardCharsets.UTF_8).length > PROJECT_BYTES) continue;
                sb.append(line);
                if ("progress".equals(n.kind)) progress++;
            }
            return sb.toString().trim();
        } catch (Throwable t) {
            return "";
        }
    }

    private static int relevance(String query, String claim) {
        Set<String> a = bigrams(query), b = bigrams(claim);
        a.retainAll(b);
        return a.size();
    }

    private static String label(String kind) {
        switch (kind) {
            case "constraint": return "约束";
            case "decision": return "决定";
            case "artifact": return "产物";
            case "progress": return "进度";
            default: return "记忆";
        }
    }
}
