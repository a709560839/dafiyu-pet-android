package io.dsh.pet;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Calendar;
import java.util.TimeZone;

/** 余额查询：DeepSeek 官方 /user/balance，也兼容 DSH 的 money / windows 叶子结构。 */
public final class BalanceClient {
    public interface Callback { void onResult(Result r); }

    public static final class Result {
        public boolean ok;
        public String provider = "deepseek-official";
        public String shape = "money";
        public String currency = "CNY";
        public double total;
        public double granted;
        public double toppedUp;
        public double fullBalance = 20;
        public int percent = -1;
        public String tier = "";
        public String headline = "";
        public String detail = "";
        public String message = "";
        public long at = System.currentTimeMillis();

        public boolean isPeak() { return "peak".equals(tier); }
    }

    private BalanceClient() {}

    public static void query(final Context ctx, final Callback cb) {
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            Result r = querySync(ctx);
            main.post(() -> {
                try { cb.onResult(r); } catch (Throwable ignored) {}
            });
        }, "pet-balance").start();
    }

    private static Result querySync(Context ctx) {
        Result r = new Result();
        SettingsStore s = SettingsStore.get(ctx);
        String key = s.effectiveBalanceKey();
        if (key == null || key.trim().isEmpty()) {
            r.ok = false;
            r.message = "还没有配置 API Key。到「设置 → 对话模型」填一个 DeepSeek Key 就能查余额。";
            r.headline = "余额查不了";
            r.detail = "缺少 API Key";
            return r;
        }
        String url = s.balanceUrl == null ? "" : s.balanceUrl.trim();
        if (url.isEmpty()) url = "https://api.deepseek.com/user/balance";
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            String base = s.apiBase == null ? "" : s.apiBase.trim();
            if (base.endsWith("/")) base = base.substring(0, base.length() - 1);
            if (url.startsWith("/")) url = base + url;
            else url = base + "/" + url;
        }
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            c.setRequestMethod("GET");
            c.setRequestProperty("Authorization", "Bearer " + key.trim());
            c.setRequestProperty("Accept", "application/json");
            c.setRequestProperty("User-Agent", "dsh-pet-android/2.0");
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String body = read(in);
            if (code == 401 || code == 403) {
                r.ok = false;
                r.message = "API Key 无效或没有余额查询权限（HTTP " + code + "）";
                r.headline = "余额查不了";
                r.detail = "请检查 DeepSeek API Key";
                return r;
            }
            if (code != 200) {
                r.ok = false;
                r.message = "余额接口 HTTP " + code + (body.isEmpty() ? "" : "：" + clip(body, 120));
                r.headline = "余额查询失败";
                r.detail = "接口返回 HTTP " + code;
                return r;
            }
            JSONObject o = new JSONObject(body);
            if (o.has("balance_infos")) {
                JSONArray infos = o.optJSONArray("balance_infos");
                if (infos == null || infos.length() == 0) throw new Exception("响应缺少 balance_infos");
                JSONObject first = infos.getJSONObject(0);
                r.ok = true;
                r.shape = "money";
                r.provider = "deepseek-official";
                r.currency = first.optString("currency", "CNY");
                r.total = num(first.optString("total_balance", "0"), 0);
                r.granted = num(first.optString("granted_balance", "0"), 0);
                r.toppedUp = num(first.optString("topped_up_balance", "0"), 0);
            } else {
                JSONObject data = o.optJSONObject("data");
                JSONObject src = data != null ? data : o;
                if (src.has("monthly") || src.has("rolling") || src.has("weekly")) {
                    r.ok = true;
                    r.shape = "windows";
                    r.provider = o.optString("provider", "dsh");
                    r.percent = (int) Math.round(Math.max(src.optDouble("monthly", 0),
                            Math.max(src.optDouble("rolling", 0), src.optDouble("weekly", 0))));
                    String label = src.optString("rollingLabel", "5h");
                    if (src.has("rolling")) {
                        r.headline = label + "额度已用 " + Math.round(src.optDouble("rolling", 0)) + "%";
                    } else {
                        r.headline = "月额度已用 " + Math.round(src.optDouble("monthly", 0)) + "%";
                    }
                    String reset = src.optString("monthlyResetsAt", "");
                    r.detail = reset.isEmpty() ? "数据来自 DSH" : "重置时间 " + reset;
                    return r;
                }
                if (src.has("total_balance")) {
                    r.ok = true;
                    r.currency = src.optString("currency", "CNY");
                    r.total = num(src.optString("total_balance", "0"), 0);
                    r.granted = num(src.optString("granted_balance", "0"), 0);
                    r.toppedUp = num(src.optString("topped_up_balance", "0"), 0);
                } else if (src.has("total")) {
                    r.ok = true;
                    r.currency = src.optString("currency", "CNY");
                    r.total = num(src.optString("total", "0"), 0);
                    r.granted = num(src.optString("granted", "0"), 0);
                    r.toppedUp = num(src.optString("toppedUp", "0"), 0);
                    r.fullBalance = num(src.optString("fullBalance", s.fullBalance), 20);
                } else {
                    throw new Exception("响应里没有可识别的余额字段");
                }
            }
            if (r.ok && r.shape.equals("money")) {
                r.fullBalance = num(s.fullBalance, 20);
                if (r.fullBalance > 0) {
                    double remaining = Math.max(0, r.total) / r.fullBalance * 100.0;
                    r.percent = (int) Math.round(Math.max(0, Math.min(100, 100 - remaining)));
                }
                r.tier = deepseekTier();
                String symbol = "USD".equalsIgnoreCase(r.currency) ? "$" : "¥";
                String tierTxt = r.tier.isEmpty() ? "" : ("peak".equals(r.tier) ? "（峰）" : "（谷）");
                r.headline = "余额" + tierTxt + " " + symbol + fmt(r.total);
                StringBuilder d = new StringBuilder();
                d.append("赠送 ").append(symbol).append(fmt(r.granted));
                d.append(" · 充值 ").append(symbol).append(fmt(r.toppedUp));
                if (r.percent >= 100) d.append(" · 已用完，记得充值哦");
                else if (r.percent >= 80) d.append(" · 余额告急");
                r.detail = d.toString();
            }
            return r;
        } catch (Throwable t) {
            r.ok = false;
            r.message = friendly(t);
            r.headline = "余额查询失败";
            r.detail = t.getClass().getSimpleName() + (t.getMessage() == null ? "" : "：" + clip(t.getMessage(), 100));
            return r;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String friendly(Throwable t) {
        String m = t.getMessage() == null ? "" : t.getMessage();
        if (t instanceof java.net.SocketTimeoutException) return "余额接口超时，请检查网络";
        if (t instanceof java.net.UnknownHostException) return "找不到余额接口域名，请检查网络";
        if (m.contains("JSON")) return "余额接口返回的不是合法 JSON";
        return m.isEmpty() ? "余额查询失败" : m;
    }

    private static String read(InputStream in) throws Exception {
        if (in == null) return "";
        BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = r.readLine()) != null) sb.append(line);
        r.close();
        return sb.toString();
    }

    private static double num(String s, double def) {
        try { return Double.parseDouble(s); } catch (Throwable t) { return def; }
    }

    public static String fmt(double v) {
        return String.format(java.util.Locale.US, "%.2f", v);
    }

    private static String clip(String s, int n) {
        if (s == null) return "";
        s = s.replace('\n', ' ').replace('\r', ' ');
        return s.length() <= n ? s : s.substring(0, n) + "…";
    }

    /** DeepSeek 峰谷（北京时间；工作日 9-12、14-18 为峰，周末全谷）。 */
    public static String deepseekTier() {
        Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
        int dow = cal.get(Calendar.DAY_OF_WEEK);
        if (dow == Calendar.SATURDAY || dow == Calendar.SUNDAY) return "idle";
        int h = cal.get(Calendar.HOUR_OF_DAY);
        return (h >= 9 && h < 12) || (h >= 14 && h < 18) ? "peak" : "idle";
    }
}
