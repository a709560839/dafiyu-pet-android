package io.dsh.pet;

import java.util.Calendar;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 好感度规则：分数 -100~100，按互动事件结算；AI 只负责语气和可选标记。 */
public final class Affection {
    private Affection() {}

    private static final Pattern MARK = Pattern.compile("\\[(加分|扣分)([+-]?\\d+)\\]");
    public static final int DAILY_CAP = 15;
    public static final int HOURLY_CAP = 6;
    public static final int FEED_DAILY_CAP = 8;

    public static int clamp(int v) {
        return Math.max(-100, Math.min(100, v));
    }

    public static String tierName(int score) {
        if (score <= -40) return "疏离";
        if (score <= 0) return "冷淡";
        if (score <= 40) return "普通";
        if (score <= 80) return "亲近";
        return "依赖";
    }

    public static String tierDesc(int score) {
        if (score <= -40) return "爱答不理，回复很短，语气疏远，常找借口拒绝互动";
        if (score <= 0) return "正常回答但带点刺，不主动，也不太关心";
        if (score <= 40) return "客气礼貌，偶尔主动搭话";
        if (score <= 80) return "主动关心，愿意聊心里话，语气活泼";
        return "撒娇、黏人，把主人当唯一，容易被哄好";
    }

    /** TTS 标题标签：放在 assistant 文本开头，由 MiMo 识别。 */
    public static String ttsTag(int score) {
        if (score <= -40) return "（冷漠，疏离）";
        if (score <= 0) return "（冷淡，平静）";
        if (score <= 40) return "（自然，温和）";
        if (score <= 80) return "（温柔，亲近，轻快）";
        return "（撒娇，黏人，甜）";
    }

    /** TTS 自然语言导演指令；只影响语气，不改台词。 */
    public static String ttsInstruction(int score) {
        if (score <= -40) return "用疏离、爱答不理、句子很短的语气，像不想多说话";
        if (score <= 0) return "用冷淡、平静、稍微带刺的语气，不主动示好";
        if (score <= 40) return "用自然、礼貌、温和的语气，保持一点距离感";
        if (score <= 80) return "用温柔、亲近、轻快的语气，像很信任主人";
        return "用撒娇、黏人、甜腻的语气，尾音软一点，像舍不得离开";
    }

    public static String prompt(int score) { return prompt(score, true); }

    public static String prompt(int score, boolean allowMarks) {
        return "当前好感度 " + score + "，处于「" + tierName(score) + "」档。\n"
                + tierDesc(score) + "。\n"
                + "规则：说话简短口语化，严格符合当前档位语气；不要主动报好感度数值，除非被问。"
                + (allowMarks
                    ? "如果主人夸你/摸你/喂你好吃的，可在回复末尾写 [加分+2]；"
                      + "如果主人骂你/喂坏东西，可写 [扣分-5] 供程序结算。"
                    : "本轮不要输出任何好感度加减标记，情绪由程序结算。");
    }

    private static int today() {
        Calendar c = Calendar.getInstance();
        return c.get(Calendar.YEAR) * 10000 + (c.get(Calendar.MONTH) + 1) * 100 + c.get(Calendar.DAY_OF_MONTH);
    }

    private static long hourKey() {
        Calendar c = Calendar.getInstance();
        return c.get(Calendar.YEAR) * 1000000L
                + (c.get(Calendar.MONTH) + 1) * 10000L
                + c.get(Calendar.DAY_OF_MONTH) * 100L
                + c.get(Calendar.HOUR_OF_DAY);
    }

    /** 跨天/跨小时时清零容量，即使本次没有产生正向加分也要刷新显示。 */
    public static void refreshWindows(SettingsStore.PetSpec p) {
        if (p == null) return;
        long day = today();
        long hour = hourKey();
        if (p.affectionDayKey != day) {
            p.affectionDayKey = day;
            p.affectionDayGain = 0;
        }
        if (p.affectionHourKey != hour) {
            p.affectionHourKey = hour;
            p.affectionHourGain = 0;
        }
    }

    /** 正向加分统一受每日/每小时上限约束；负向不走这里。 */
    static int applyPositive(SettingsStore.PetSpec p, int requested) {
        if (p == null) return 0;
        refreshWindows(p);
        if (requested <= 0) return 0;
        int room = Math.min(DAILY_CAP - p.affectionDayGain, HOURLY_CAP - p.affectionHourGain);
        if (room <= 0) {
            AffectionDebug.log(p.id + " 正向被上限拦截 请求+" + requested
                    + " 今日" + p.affectionDayGain + "/" + DAILY_CAP
                    + " 小时" + p.affectionHourGain + "/" + HOURLY_CAP);
            return 0;
        }
        int delta = Math.min(requested, room);
        p.affection = clamp(p.affection + delta);
        p.affectionDayGain += delta;
        p.affectionHourGain += delta;
        AffectionDebug.log(p.id + " 正向 请求+" + requested + " 实际+" + delta
                + " 今日" + p.affectionDayGain + "/" + DAILY_CAP
                + " 小时" + p.affectionHourGain + "/" + HOURLY_CAP
                + " 当前" + p.affection);
        return delta;
    }

    /** 每日首次互动 +5；抚摸 +2 每分钟一次；短时间连点超过 10 次后每次 -1；生气期间不加分。 */
    public static int onTouch(SettingsStore.PetSpec p) {
        if (p == null) return 0;
        refreshWindows(p);
        long now = System.currentTimeMillis();
        int delta = 0;
        boolean angry = p.angryUntil > now;
        if (now - p.clickBurstAt > 5000) {
            p.clickBurst = 0;
            p.clickBurstAt = now;
        }
        p.clickBurst++;
        if (p.clickBurst > 10) delta -= 1;

        if (!angry && (p.lastTouchAt == 0 || now - p.lastTouchAt >= 60000)) {
            delta += 2;
            p.lastTouchAt = now;
        }
        int day = today();
        if (!angry && p.lastGreetingDay != day) {
            p.lastGreetingDay = day;
            delta += 5;
        }
        if (delta < 0) {
            p.affection = clamp(p.affection + delta);
            AffectionDebug.log(p.id + " 连点扣分 " + delta + " 当前" + p.affection);
            return delta;
        }
        return applyPositive(p, delta);
    }

    /** kind: 0 普通食物 +8；1 讨厌 -10；2 变质 -15 并生气 1 小时。 */
    public static int onFeed(SettingsStore.PetSpec p, int kind) {
        if (p == null) return 0;
        refreshWindows(p);
        long now = System.currentTimeMillis();
        if (p.angryUntil > now) return 0;
        if (now - p.lastFeedAt < 30000) return 0;
        p.lastFeedAt = now;
        int delta;
        if (kind == 2) {
            delta = -15;
            p.angryUntil = now + 3600000L;
            p.feedBadCount++;
        } else if (kind == 1) {
            delta = -2;
            p.feedBadCount++;
        } else {
            delta = 8;
            p.feedBadCount = 0;
            int day = today();
            if (p.lastGreetingDay != day) {
                p.lastGreetingDay = day;
                delta += 5;
            }
        }
        if (delta > 0) return applyPositive(p, delta);
        p.affection = clamp(p.affection + delta);
        AffectionDebug.log(p.id + " 喂食 " + delta + " 当前" + p.affection);
        return delta;
    }

    /** 菜单投喂：喜欢 +4，普通 +2，不喜欢 -1；饥饿减半，虚弱不涨好感。 */
    public static int onFeedChoice(SettingsStore.PetSpec p, int pref) {
        return onFeedChoice(p, pref, true);
    }

    public static int onFeedChoice(SettingsStore.PetSpec p, int pref, boolean hungerEnabled) {
        if (p == null) return 0;
        refreshWindows(p);
        refreshFeedWindow(p);
        long now = System.currentTimeMillis();
        if (now - p.lastFeedAt < 30000) return 0;
        p.lastFeedAt = now;

        boolean weak = hungerEnabled && Hunger.weak(p);
        boolean hungry = hungerEnabled && Hunger.hungry(p);
        if (weak) {
            AffectionDebug.log(p.id + " 虚弱投喂不加好感 当前" + p.affection);
            return 0;
        }
        if (pref < 0) {
            p.affection = clamp(p.affection - 1);
            AffectionDebug.log(p.id + " 不喜欢食物 -1 当前" + p.affection);
            return -1;
        }
        int want = pref > 0 ? 4 : 2;
        if (hungry) want = Math.max(1, want / 2);
        int room = FEED_DAILY_CAP - p.feedDayGain;
        if (room <= 0) {
            AffectionDebug.log(p.id + " 投喂正向被独立上限拦截 今日" + p.feedDayGain + "/" + FEED_DAILY_CAP);
            return 0;
        }
        int delta = Math.min(want, room);
        p.affection = clamp(p.affection + delta);
        p.feedDayGain += delta;
        AffectionDebug.log(p.id + " 投喂 " + delta + " 今日投喂" + p.feedDayGain + "/" + FEED_DAILY_CAP
                + " 当前" + p.affection);
        return delta;
    }

    public static void refreshFeedWindow(SettingsStore.PetSpec p) {
        if (p == null) return;
        long day = today();
        if (p.feedDayKey != day) {
            p.feedDayKey = day;
            p.feedDayGain = 0;
        }
    }

    /** 一次拖动距离超过阈值才加 3 分，10 秒冷却。 */
    public static int onDrag(SettingsStore.PetSpec p) {
        if (p == null) return 0;
        refreshWindows(p);
        long now = System.currentTimeMillis();
        if (p.angryUntil > now) return 0;
        if (now - p.lastDragAt < 10000) return 0;
        p.lastDragAt = now;
        return applyPositive(p, 3);
    }

    /** 登录/打开时按未互动天数扣分，最多累计 -30；每天只结算一次。 */
    public static int settleAbsence(SettingsStore.PetSpec p) {
        if (p == null) return 0;
        long today = today();
        if (p.lastSeenDay <= 0) {
            p.lastSeenDay = today;
            return 0;
        }
        long days = today - p.lastSeenDay;
        if (days <= 0) return 0;
        int drain = (int) Math.min(8, days);
        int delta = 0;
        if (p.affection > 0) {
            int target = Math.max(0, p.affection - drain);
            delta = target - p.affection;
            p.affection = target;
        }
        p.lastSeenDay = today;
        return delta;
    }

    /** AI 判定结果的结算；复用聊天加减分冷却，避免刷分。 */
    public static int applyAiDelta(SettingsStore.PetSpec p, int delta) {
        if (p == null || delta == 0) return 0;
        refreshWindows(p);
        long now = System.currentTimeMillis();
        if (delta > 0) {
            if (now - p.lastPraiseAt < 60000) return 0;
            p.lastPraiseAt = now;
        } else {
            if (now - p.lastInsultAt < 10000) return 0;
            p.lastInsultAt = now;
            p.lastDirectPenaltyAt = now;
        }
        if (delta > 0) return applyPositive(p, 2);
        p.affection = clamp(p.affection - 5);
        AffectionDebug.log(p.id + " AI 负向 -5 当前" + p.affection);
        return -5;
    }

    /** 用户直接辱骂/夸奖时立即结算，不依赖 AI 是否输出标记。 */
    public static int applyUserMessage(String text, SettingsStore.PetSpec p) {
        if (p == null || text == null) return 0;
        refreshWindows(p);
        String t = text.replaceAll("\\s+", "");
        String[] bad = {"笨蛋", "傻逼", "傻子", "蠢货", "废物", "垃圾", "滚开", "闭嘴", "讨厌你", "去死", "没用的东西", "欠揍", "有病"};
        long now = System.currentTimeMillis();
        for (String w : bad) {
            if (t.contains(w)) {
                if (now - p.lastInsultAt < 10000) return 0;
                p.lastInsultAt = now;
                p.affection = clamp(p.affection - 5);
                p.lastDirectPenaltyAt = now;
                AffectionDebug.log(p.id + " 聊天辱骂 -5 当前" + p.affection);
                return -5;
            }
        }
        String[] good = {"喜欢你", "可爱", "真棒", "谢谢", "辛苦了", "乖", "摸摸头"};
        for (String w : good) {
            if (t.contains(w)) {
                if (now - p.lastPraiseAt < 60000) return 0;
                p.lastPraiseAt = now;
                return applyPositive(p, 2);
            }
        }
        return 0;
    }

    /** 情绪系统开启时不结算旧标记，只把标记从回复里去掉。 */
    public static String stripMarks(String content) {
        if (content == null) return "";
        return content.replaceAll("\\[(加分|扣分)[+-]?\\d+\\]", "").trim();
    }

    /** 解析 AI 回复里的 [加分+X] / [扣分-X]，返回去掉标记后的文本。 */
    public static String applyMarks(String content, SettingsStore.PetSpec p) {
        if (content == null) return "";
        if (p == null) return content;
        Matcher m = MARK.matcher(content);
        int delta = 0;
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            try {
                int v = Integer.parseInt(m.group(2));
                delta += "扣分".equals(m.group(1)) ? -Math.abs(v) : Math.abs(v);
            } catch (Throwable ignored) {}
            m.appendReplacement(sb, "");
        }
        m.appendTail(sb);
        long now = System.currentTimeMillis();
        if (delta < 0 && now - p.lastDirectPenaltyAt < 10000) delta = 0;
        if (delta > 0) {
            if (now - p.lastAiBonusAt < 60000) delta = 0;
            else p.lastAiBonusAt = now;
        }
        if (delta > 0) applyPositive(p, delta);
        else if (delta < 0) {
            p.affection = clamp(p.affection + delta);
            AffectionDebug.log(p.id + " 回复标记扣分 " + delta + " 当前" + p.affection);
        }
        return sb.toString().trim();
    }
}
