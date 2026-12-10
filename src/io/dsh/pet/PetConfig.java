package io.dsh.pet;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 只读素材配置：动画名→文件、分类权重、事件档位、表情包描述。 */
public final class PetConfig {
    private static PetConfig inst;

    public String persona = "";
    public final Map<String, String> files = new LinkedHashMap<>();
    public final List<String> idle = new ArrayList<>();
    public final List<String> turn = new ArrayList<>();
    public final List<String> drag = new ArrayList<>();
    public final List<String> clicks = new ArrayList<>();
    public final List<String> impacts = new ArrayList<>();
    public final List<Category> categories = new ArrayList<>();
    public final Map<String, List<String>> events = new LinkedHashMap<>();
    public final List<String> memes = new ArrayList<>();
    public final Map<String, String> memeDesc = new LinkedHashMap<>();
    public final Map<String, String> memeFiles = new LinkedHashMap<>();
    public JSONObject moves = new JSONObject();
    public JSONObject physics = new JSONObject();
    public JSONObject weights = new JSONObject();
    public JSONArray workStatusTexts = new JSONArray();
    public final List<String> allNames = new ArrayList<>();
    public final List<String> customNames = new ArrayList<>();

    public static final class Category {
        public String id;
        public int weight;
        public boolean noMirror;
        public final List<String> actions = new ArrayList<>();
    }

    private PetConfig(Context c) {
        try {
            String raw = read(c, "pet/petconfig.json");
            JSONObject o = new JSONObject(raw);
            persona = o.optString("persona", "");
            JSONObject f = o.optJSONObject("files");
            if (f != null) {
                JSONArray keys = f.names();
                if (keys != null) {
                    for (int i = 0; i < keys.length(); i++) {
                        String k = keys.getString(i);
                        files.put(k, f.optString(k, k + ".webm"));
                    }
                }
            }
            JSONObject a = o.optJSONObject("animations");
            if (a != null) {
                fill(a.optJSONArray("idle"), idle);
                fill(a.optJSONArray("turn"), turn);
                fill(a.optJSONArray("drag"), drag);
                fill(a.optJSONArray("clicks"), clicks);
                fill(a.optJSONArray("impacts"), impacts);
                JSONObject mv = a.optJSONObject("moves");
                if (mv != null) moves = mv;
                JSONArray cats = a.optJSONArray("categories");
                if (cats != null) {
                    for (int i = 0; i < cats.length(); i++) {
                        JSONObject co = cats.getJSONObject(i);
                        Category cat = new Category();
                        cat.id = co.optString("id", "动作");
                        cat.weight = co.optInt("weight", 1);
                        cat.noMirror = co.optBoolean("noMirror", false);
                        fill(co.optJSONArray("actions"), cat.actions);
                        if (!cat.actions.isEmpty()) categories.add(cat);
                    }
                }
                JSONObject ev = a.optJSONObject("events");
                if (ev != null) {
                    JSONArray names = ev.names();
                    if (names != null) {
                        for (int i = 0; i < names.length(); i++) {
                            String k = names.getString(i);
                            List<String> list = new ArrayList<>();
                            fill(ev.optJSONArray(k), list);
                            events.put(k, list);
                        }
                    }
                }
            }
            JSONObject mem = o.optJSONObject("memes");
            JSONArray order = o.optJSONArray("memeOrder");
            if (order != null) {
                for (int i = 0; i < order.length(); i++) {
                    String k = order.optString(i, "");
                    if (k.length() > 0 && mem != null && mem.has(k)) {
                        memes.add(k);
                        memeDesc.put(k, mem.optString(k, ""));
                    }
                }
            } else if (mem != null) {
                JSONArray names = mem.names();
                if (names != null) {
                    for (int i = 0; i < names.length(); i++) {
                        String k = names.getString(i);
                        memes.add(k);
                        memeDesc.put(k, mem.optString(k, ""));
                    }
                }
            }
            JSONObject mf = o.optJSONObject("memeFiles");
            if (mf != null) {
                JSONArray keys = mf.names();
                if (keys != null) {
                    for (int i = 0; i < keys.length(); i++) {
                        String k = keys.getString(i);
                        memeFiles.put(k, mf.optString(k, ""));
                    }
                }
            }
            JSONObject p = o.optJSONObject("physics");
            if (p != null) physics = p;
            JSONObject w = o.optJSONObject("weights");
            if (w != null) weights = w;
            JSONArray ws = o.optJSONArray("workStatusTexts");
            if (ws != null) workStatusTexts = ws;
        } catch (Throwable ignored) {}

        // 所有动画名：先按配置出现顺序，再补上素材目录里剩余的文件
        addNames(idle); addNames(turn); addNames(drag); addNames(clicks);
        for (Category c2 : categories) addNames(c2.actions);
        for (java.io.File f : CustomAnimations.list(c)) {
            String n = CustomAnimations.nameOf(f);
            if (!n.isEmpty() && !customNames.contains(n)) customNames.add(n);
        }
        for (String n : customNames) if (!allNames.contains(n)) allNames.add(n);
        for (List<String> list : events.values()) addNames(list);
        addNames(new ArrayList<>(files.keySet()));
        if (allNames.isEmpty()) {
            idle.add("待机呼吸休闲");
            files.put("待机呼吸休闲", "待机呼吸休闲.webm");
            allNames.add("待机呼吸休闲");
        }
    }

    private void addNames(List<String> src) {
        for (String s : src) if (s != null && !s.isEmpty() && !allNames.contains(s)) allNames.add(s);
    }

    private void fill(JSONArray arr, List<String> out) {
        if (arr == null) return;
        for (int i = 0; i < arr.length(); i++) {
            String s = arr.optString(i, "");
            if (!s.isEmpty()) out.add(s);
        }
    }

    public static synchronized void invalidate() { inst = null; }

    public static synchronized PetConfig get(Context c) {
        if (inst == null) inst = new PetConfig(c.getApplicationContext());
        return inst;
    }

    public static synchronized PetConfig get() { return inst; }

    private static String read(Context c, String name) throws Exception {
        InputStream in = c.getAssets().open(name);
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        return bo.toString("UTF-8");
    }

    public String file(String name) {
        String f = files.get(name);
        return f != null ? f : name + ".webm";
    }

    public String memeFile(String name) {
        String f = memeFiles.get(name);
        if (f == null) return name;
        if (f.endsWith(".png")) return f.substring(0, f.length() - 4);
        return f;
    }

    /** 打开表情包；兼容映射值带/不带 .png 两种情况。 */
    public InputStream openMeme(Context c, String name) throws IOException {
        String f = memeFile(name);
        try {
            return c.getAssets().open("memes/" + f + ".png");
        } catch (IOException e) {
            InputStream custom = CustomMemes.open(c, name);
            if (custom != null) return custom;
            InputStream neko = NekoStickers.open(c, name);
            if (neko != null) return neko;
            return c.getAssets().open("memes/" + f);
        }
    }

    public String memeDesc(String name) {
        String s = memeDesc.get(name);
        return s == null ? "" : s;
    }

    public String randomMeme() {
        if (memes.isEmpty()) return null;
        return memes.get((int) (Math.random() * memes.size()));
    }

    public List<String> memesLimited(int limit) {
        if (limit <= 0 || limit > memes.size()) return new ArrayList<>(memes);
        return new ArrayList<>(memes.subList(0, limit));
    }

    public int balanceEventIndex(int percent) {
        int p = Math.max(0, Math.min(100, percent));
        if (p == 100) return 5;
        int i = p / 20;
        return Math.min(i, 4);
    }

    public List<String> categoryNames() {
        if (!customNames.isEmpty()) {
            List<String> r = new ArrayList<>();
            r.add("自定义");
            r.addAll(categoryNamesBuiltIn());
            return r;
        }
        return categoryNamesBuiltIn();
    }

    private List<String> categoryNamesBuiltIn() {
        List<String> out = new ArrayList<>();
        for (Category c : categories) out.add(c.id);
        return out;
    }

    public List<String> actionsOf(String category) {
        for (Category c : categories) if (c.id.equals(category)) return c.actions;
        return new ArrayList<>();
    }

    public boolean isNoMirror(String category) {
        for (Category c : categories) if (c.id.equals(category)) return c.noMirror;
        return false;
    }

    public String categoryOf(String action) {
        if (customNames.contains(action)) return "自定义";
        for (Category c : categories) if (c.actions.contains(action)) return c.id;
        if (events.get("balance") != null && events.get("balance").contains(action)) return "余额";
        if (events.get("whisper") != null && events.get("whisper").contains(action)) return "碎碎念";
        if (events.get("workStatus") != null && events.get("workStatus").contains(action)) return "工作状态";
        if (clicks.contains(action)) return "点击回应";
        if (idle.contains(action)) return "待机";
        if (turn.contains(action)) return "转向";
        if (drag.contains(action)) return "拖拽";
        return "其他";
    }
}
