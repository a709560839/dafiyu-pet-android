package io.dsh.pet;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** 本地 token 消耗统计：按系统分开记，只存在本机。 */
public final class TokenStats {
    public static final String CHAT = "chat";
    public static final String WHISPER = "whisper";
    public static final String APPLINE = "appline";
    public static final String AFFECTION_AI = "affection_ai";
    public static final String EMOTION_AI = "emotion_ai";
    public static final String TABOO_AI = "taboo_ai";
    public static final String MEME_AI = "meme_ai";
    public static final String MEMORY = "memory";
    public static final String SINGING_AI = "singing_ai";
    public static final String TTS_MIMO = "tts_mimo";
    public static final String TTS_SYSTEM = "tts_system";

    private static final String PREF = "token_stats";
    private static final Map<String, String> NAMES = new LinkedHashMap<>();
    static {
        NAMES.put(CHAT, "对话回复");
        NAMES.put(WHISPER, "碎碎念");
        NAMES.put(APPLINE, "应用感知");
        NAMES.put(AFFECTION_AI, "好感度 AI 判断");
        NAMES.put(EMOTION_AI, "情绪 AI 判断");
        NAMES.put(TABOO_AI, "禁忌 AI 确认");
        NAMES.put(MEME_AI, "表情包 AI 识别");
        NAMES.put(MEMORY, "长期记忆摘要");
        NAMES.put(SINGING_AI, "唱歌识别 AI");
        NAMES.put(TTS_MIMO, "MiMo 语音");
        NAMES.put(TTS_SYSTEM, "系统 TTS");
    }

    private TokenStats() {}

    public static synchronized void add(Context ctx, String cat, int prompt, int completion, int total) {
        addWithCache(ctx, cat, prompt, completion, total, 0, 0, 0);
    }

    private static synchronized void addWithCache(Context ctx, String cat, int prompt, int completion,
                                                  int total, int cacheHit, int cacheMiss, double cost) {
        if (ctx == null || cat == null) return;
        if (total <= 0) total = prompt + completion;
        SharedPreferences p = ctx.getSharedPreferences(PREF, 0);
        SharedPreferences.Editor e = p.edit();
        e.putInt(cat + "_requests", p.getInt(cat + "_requests", 0) + 1);
        e.putInt(cat + "_prompt", p.getInt(cat + "_prompt", 0) + prompt);
        e.putInt(cat + "_completion", p.getInt(cat + "_completion", 0) + completion);
        e.putInt(cat + "_total", p.getInt(cat + "_total", 0) + total);
        e.putInt(cat + "_cache_hit", p.getInt(cat + "_cache_hit", 0) + Math.max(0, cacheHit));
        e.putInt(cat + "_cache_miss", p.getInt(cat + "_cache_miss", 0) + Math.max(0, cacheMiss));
        e.putFloat(cat + "_cost", p.getFloat(cat + "_cost", 0f) + (float) cost);
        e.apply();
    }

    /** 语音按字符计费/计量；若接口返回 usage，再额外记 token。 */
    public static synchronized void voice(Context ctx, String cat, int chars) {
        if (ctx == null || cat == null) return;
        SharedPreferences p = ctx.getSharedPreferences(PREF, 0);
        p.edit()
                .putInt(cat + "_requests", p.getInt(cat + "_requests", 0) + 1)
                .putInt(cat + "_chars", p.getInt(cat + "_chars", 0) + Math.max(0, chars))
                .apply();
    }

    public static synchronized void addVoiceTokens(Context ctx, String cat, int prompt, int completion, int total) {
        if (ctx == null || cat == null) return;
        if (total <= 0) total = prompt + completion;
        if (total <= 0) return;
        SharedPreferences p = ctx.getSharedPreferences(PREF, 0);
        SharedPreferences.Editor e = p.edit();
        e.putInt(cat + "_prompt", p.getInt(cat + "_prompt", 0) + prompt);
        e.putInt(cat + "_completion", p.getInt(cat + "_completion", 0) + completion);
        e.putInt(cat + "_total", p.getInt(cat + "_total", 0) + total);
        e.apply();
    }

    public static synchronized String report(Context ctx) {
        SharedPreferences p = ctx.getSharedPreferences(PREF, 0);
        int baseTotal = 0, basePrompt = 0, baseCompletion = 0, baseReq = 0;
        int voiceTotal = 0, voiceChars = 0, voiceReq = 0;
        int cacheHit = 0, cacheMiss = 0, cacheCompletion = 0;
        double cost = 0;
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> en : NAMES.entrySet()) {
            String c = en.getKey();
            int req = p.getInt(c + "_requests", 0);
            int prompt = p.getInt(c + "_prompt", 0);
            int completion = p.getInt(c + "_completion", 0);
            int total = p.getInt(c + "_total", 0);
            int chars = p.getInt(c + "_chars", 0);
            int hit = p.getInt(c + "_cache_hit", 0);
            int miss = p.getInt(c + "_cache_miss", 0);
            float ccost = p.getFloat(c + "_cost", 0f);
            boolean voice = c.equals(TTS_MIMO) || c.equals(TTS_SYSTEM);
            if (voice) {
                voiceTotal += total;
                voiceChars += chars;
                voiceReq += req;
            } else {
                baseTotal += total;
                basePrompt += prompt;
                baseCompletion += completion;
                baseReq += req;
                cacheHit += hit;
                cacheMiss += miss;
                cacheCompletion += completion;
                cost += ccost;
            }
            sb.append(String.format(Locale.CHINA, "%-16s 请求 %d 次  %d token", en.getValue(), req, total));
            if (voice && chars > 0) sb.append("  ").append(chars).append(" 字符");
            sb.append('\n');
        }
        sb.append("\n基础合计：").append(baseTotal).append(" token（请求 ").append(baseReq)
                .append(" 次，输入 ").append(basePrompt).append(" / 输出 ").append(baseCompletion).append("）\n");
        sb.append("语音合计：").append(voiceTotal).append(" token（请求 ").append(voiceReq)
                .append(" 次，字符 ").append(voiceChars).append("）\n");
        sb.append("本地关键词：好感度 0 token · 唱歌 0 token\n");
        sb.append(String.format(Locale.CHINA, "缓存命中率：%.1f%%（命中 %d / 未命中 %d）\n",
                (cacheHit + cacheMiss) <= 0 ? 0f : cacheHit * 100f / (cacheHit + cacheMiss),
                cacheHit, cacheMiss));
        PriceBook.Rates rates = PriceBook.rates(ctx);
        boolean priced = rates.hit > 0 || rates.miss > 0 || rates.out > 0;
        if (!priced) {
            sb.append("费用估算：未设置单价（调试页可填 元/百万 token）");
        } else {
            sb.append(String.format(Locale.CHINA, "费用估算：¥%.4f（按请求时峰谷价）", cost));
        }
        sb.append(String.format(Locale.CHINA, "\n当前计费：%s（%s-%s，%s）",
                rates.label, SettingsStore.get(ctx).pricePeakStart, SettingsStore.get(ctx).pricePeakEnd,
                SettingsStore.get(ctx).priceTimeZone));
        sb.append("\n说明：语音接口通常按字符/请求计费，token 只有接口返回 usage 时才计入。");
        return sb.toString();
    }

    public static synchronized void reset(Context ctx) {
        SharedPreferences p = ctx.getSharedPreferences(PREF, 0);
        SharedPreferences.Editor e = p.edit();
        for (String c : NAMES.keySet()) {
            e.remove(c + "_requests");
            e.remove(c + "_prompt");
            e.remove(c + "_completion");
            e.remove(c + "_total");
            e.remove(c + "_chars");
            e.remove(c + "_cache_hit");
            e.remove(c + "_cache_miss");
            e.remove(c + "_cost");
        }
        e.apply();
    }

    public static synchronized void addUsage(Context ctx, String cat, org.json.JSONObject response) {
        if (ctx == null || response == null) return;
        org.json.JSONObject u = response.optJSONObject("usage");
        if (u == null) { add(ctx, cat, 0, 0, 0); return; }
        int prompt = u.optInt("prompt_tokens", 0);
        int completion = u.optInt("completion_tokens", 0);
        int total = u.optInt("total_tokens", prompt + completion);
        int hit = u.optInt("prompt_cache_hit_tokens", -1);
        int miss = u.optInt("prompt_cache_miss_tokens", -1);
        org.json.JSONObject details = u.optJSONObject("prompt_tokens_details");
        if (hit < 0 && details != null) hit = details.optInt("cached_tokens", -1);
        if (hit < 0) hit = 0;
        if (miss < 0) miss = Math.max(0, prompt - hit);
        PriceBook.Rates rates = PriceBook.rates(ctx);
        double cost = hit / 1_000_000.0 * rates.hit
                + miss / 1_000_000.0 * rates.miss
                + completion / 1_000_000.0 * rates.out;
        addWithCache(ctx, cat, prompt, completion, total, hit, miss, cost);
    }
}
