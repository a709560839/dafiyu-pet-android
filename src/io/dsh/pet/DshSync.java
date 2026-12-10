package io.dsh.pet;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** 可选：轮询 dsh-pet-sync 的 /pet-state，把 DSH 的忙碌/思考/完成状态和余额同步到桌宠。 */
public final class DshSync {
    public interface Listener {
        void onState(String pose, String text, String tool, int running, JSONObject balance, String task);
        void onOffline();
        void onBalance(JSONObject balance);
    }

    private final Context ctx;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean running;
    private Thread thread;

    public DshSync(Context ctx, Listener l) {
        this.ctx = ctx.getApplicationContext();
        this.listener = l;
    }

    public void start() {
        if (running) return;
        running = true;
        thread = new Thread(() -> {
            boolean online = false;
            String lastPose = "";
            String lastText = "";
            String lastTool = "";
            String lastTask = "";
            long lastBalance = 0;
            while (running) {
                SettingsStore s = SettingsStore.get(ctx);
                if (!s.dshSync || s.dshUrl == null || s.dshUrl.trim().isEmpty()) {
                    sleep(2500);
                    continue;
                }
                try {
                    JSONObject o = fetch(s.dshUrl.trim(), false);
                    online = true;
                    String pose = o.optString("pose", "");
                    String text = o.optString("text", "");
                    String tool = o.optString("tool", "");
                    String task = o.optString("task", "");
                    JSONObject work = o.optJSONObject("workStatus");
                    if (work == null) {
                        JSONObject sections = o.optJSONObject("sections");
                        if (sections != null) work = sections.optJSONObject("workStatus");
                    }
                    if (work != null) {
                        String st = work.optString("state", "");
                        if (!st.isEmpty()) pose = st;
                        String wt = work.optString("task", "");
                        if (!wt.isEmpty()) task = wt;
                    }
                    if (pose.isEmpty()) pose = "idle";
                    int running = o.optInt("running", 0);
                    JSONObject balance = o.optJSONObject("balance");
                    long now = System.currentTimeMillis();
                    String key = pose + "\u0000" + text + "\u0000" + tool + "\u0000" + task;
                    if (!key.equals(lastPose + "\u0000" + lastText + "\u0000" + lastTool + "\u0000" + lastTask)) {
                        lastPose = pose;
                        lastText = text;
                        lastTool = tool;
                        lastTask = task;
                        final String fp = pose, ft = text, fTool = tool, fTask = task;
                        final int fRun = running;
                        final JSONObject fb = balance;
                        main.post(() -> {
                            try { listener.onState(fp, ft, fTool, fRun, fb, fTask); } catch (Throwable ignored) {}
                        });
                    }
                    if (balance != null && balance.optBoolean("ok") && now - lastBalance > 60000) {
                        lastBalance = now;
                        final JSONObject fb = balance;
                        main.post(() -> { try { listener.onBalance(fb); } catch (Throwable ignored) {} });
                    }
                } catch (Throwable t) {
                    if (online) {
                        online = false;
                        lastPose = "";
                        lastText = "";
                        lastTool = "";
                        lastTask = "";
                        main.post(() -> { try { listener.onOffline(); } catch (Throwable ignored) {} });
                    }
                }
                sleep(1100);
            }
        }, "pet-dsh-sync");
        thread.setDaemon(true);
        thread.start();
    }

    public void stop() {
        running = false;
        if (thread != null) thread.interrupt();
        thread = null;
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    public static JSONObject fetch(String base, boolean refresh) throws Exception {
        String url = base;
        boolean dshPetState = url.contains("/dsh-pet-7340/state");
        if (!dshPetState && (url.contains(":3080") || url.contains("token=") || url.contains("/?"))) {
            throw new IllegalStateException("这是 DSH 网页地址，不是状态源；可填 http://127.0.0.1:3921/pet-state、3922/pet-state，或 dsh-pet 的 /dsh-pet-7340/state");
        }
        if (!dshPetState && !url.contains("/pet-state")) {
            if (url.endsWith("/")) url = url.substring(0, url.length() - 1);
            url = url + "/pet-state";
        }
        if (refresh) url += (url.contains("?") ? "&" : "?") + "refresh=1";
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(1200);
            c.setReadTimeout(2500);
            c.setRequestMethod("GET");
            int code = c.getResponseCode();
            if (code != 200) throw new IllegalStateException("HTTP " + code);
            InputStream in = c.getInputStream();
            BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
            r.close();
            return new JSONObject(sb.toString());
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
