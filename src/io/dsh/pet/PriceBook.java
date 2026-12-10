package io.dsh.pet;

import android.content.Context;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

/** 本地价格表：支持峰谷价，也可从自定义 JSON 地址同步。 */
public final class PriceBook {
    public static final class Rates {
        public final double hit, miss, out;
        public final boolean peak;
        public final String label;
        Rates(double h, double m, double o, boolean p, String l) {
            hit = h; miss = m; out = o; peak = p; label = l;
        }
    }

    private PriceBook() {}

    public static Rates rates(Context ctx) {
        SettingsStore s = SettingsStore.get(ctx);
        boolean hasPeak = s.costPeakHit > 0 || s.costPeakMiss > 0 || s.costPeakOut > 0
                || s.costOffHit > 0 || s.costOffMiss > 0 || s.costOffOut > 0;
        if (!hasPeak) {
            return new Rates(s.costHitPerM, s.costMissPerM, s.costOutputPerM,
                    false, "统一价");
        }
        boolean peak = isPeak(s);
        return peak
                ? new Rates(s.costPeakHit, s.costPeakMiss, s.costPeakOut, true, "峰时")
                : new Rates(s.costOffHit, s.costOffMiss, s.costOffOut, false, "谷时");
    }

    public static boolean isPeak(SettingsStore s) {
        int now = minutesNow(s.priceTimeZone);
        int start = parseMinutes(s.pricePeakStart, 8 * 60 + 30);
        int end = parseMinutes(s.pricePeakEnd, 0);
        if (start == end) return false;
        if (end < start) return now >= start || now < end;
        return now >= start && now < end;
    }

    private static int minutesNow(String zone) {
        try {
            Calendar c = Calendar.getInstance(TimeZone.getTimeZone(
                    zone == null || zone.trim().isEmpty() ? "Asia/Shanghai" : zone.trim()), Locale.CHINA);
            return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
        } catch (Throwable t) {
            Calendar c = Calendar.getInstance();
            return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
        }
    }

    private static int parseMinutes(String s, int def) {
        try {
            String[] p = s.trim().split(":");
            return Math.max(0, Math.min(1439, Integer.parseInt(p[0]) * 60 + Integer.parseInt(p[1])));
        } catch (Throwable t) {
            return def;
        }
    }

    /** 从用户提供 JSON 同步；不做官方网页抓取。 */
    public static String sync(Context ctx, String url) {
        if (url == null || url.trim().isEmpty()) return "请先填价格表地址";
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url.trim()).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(12000);
            c.setRequestProperty("Accept", "application/json");
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) return "同步失败：HTTP " + code;
            String raw = read(c.getInputStream());
            JSONObject o = new JSONObject(raw);
            SettingsStore s = SettingsStore.get(ctx);
            JSONObject peak = o.optJSONObject("peak");
            JSONObject off = o.optJSONObject("offpeak");
            if (peak == null && off == null) {
                s.costHitPerM = (float) o.optDouble("hit", s.costHitPerM);
                s.costMissPerM = (float) o.optDouble("miss", s.costMissPerM);
                s.costOutputPerM = (float) o.optDouble("output", s.costOutputPerM);
            } else {
                if (peak != null) {
                    s.costPeakHit = (float) peak.optDouble("hit", s.costPeakHit);
                    s.costPeakMiss = (float) peak.optDouble("miss", s.costPeakMiss);
                    s.costPeakOut = (float) peak.optDouble("output", s.costPeakOut);
                }
                if (off != null) {
                    s.costOffHit = (float) off.optDouble("hit", s.costOffHit);
                    s.costOffMiss = (float) off.optDouble("miss", s.costOffMiss);
                    s.costOffOut = (float) off.optDouble("output", s.costOffOut);
                }
            }
            s.pricePeakStart = o.optString("peak_start", s.pricePeakStart);
            s.pricePeakEnd = o.optString("peak_end", s.pricePeakEnd);
            s.priceTimeZone = o.optString("timezone", s.priceTimeZone);
            s.priceSyncUrl = url.trim();
            s.priceUpdatedAt = System.currentTimeMillis();
            s.save();
            return "已同步 · 峰时 " + s.pricePeakStart + "-" + s.pricePeakEnd;
        } catch (Throwable t) {
            return "同步失败：" + (t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage());
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String read(InputStream in) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            return out.toString("UTF-8");
        } catch (Throwable t) {
            return "";
        } finally {
            try { in.close(); } catch (Throwable ignored) {}
        }
    }
}
