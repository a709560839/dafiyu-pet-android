package io.dsh.pet;

/** 即时情绪层：好感度是长期关系，Emotion 是这一句话造成的即时反应。 */
public final class Emotion {
    public static final int JOY = 0, ANGER = 1, SAD = 2, SURPRISE = 3, DISGUST = 4, UNEASE = 5;
    private static final String[] NAMES = {"joy", "anger", "sad", "surprise", "disgust", "unease"};

    public static final class Stimulus {
        public String type = "neutral";
        public int emotion = -1;
        public int intensity = 0;
        public boolean taboo = false;
        public boolean customTaboo = false;
        public String anchor = "";
        public boolean repair = false;
    }

    private Emotion() {}

    public static String name(int e) {
        return e >= 0 && e < NAMES.length ? NAMES[e] : "none";
    }

    public static int value(SettingsStore.PetSpec p, int e) {
        if (p == null) return 0;
        switch (e) {
            case JOY: return p.emoJoy;
            case ANGER: return p.emoAnger;
            case SAD: return p.emoSad;
            case SURPRISE: return p.emoSurprise;
            case DISGUST: return p.emoDisgust;
            case UNEASE: return p.emoUnease;
            default: return 0;
        }
    }

    private static void set(SettingsStore.PetSpec p, int e, int v) {
        v = Math.max(0, Math.min(100, v));
        switch (e) {
            case JOY: p.emoJoy = v; break;
            case ANGER: p.emoAnger = v; break;
            case SAD: p.emoSad = v; break;
            case SURPRISE: p.emoSurprise = v; break;
            case DISGUST: p.emoDisgust = v; break;
            case UNEASE: p.emoUnease = v; break;
        }
    }

    /** 主导情绪；没有明显情绪时返回 -1。 */
    public static int dominant(SettingsStore.PetSpec p) {
        int best = -1, max = 0;
        for (int i = 0; i < NAMES.length; i++) {
            int v = value(p, i);
            if (v > max) { max = v; best = i; }
        }
        return max < 5 ? -1 : best;
    }

    public static String bandName(int v) {
        if (v < 20) return "平静";
        if (v < 40) return "轻微";
        if (v < 65) return "明显";
        if (v < 85) return "强烈";
        return "爆发";
    }

    public static int band(SettingsStore.PetSpec p) {
        int e = dominant(p);
        return e < 0 ? 0 : value(p, e);
    }

    /** 按分钟自然回落，避免玩家离线半小时后回来还是满怒气。 */
    public static void decay(SettingsStore.PetSpec p) {
        if (p == null) return;
        long now = System.currentTimeMillis();
        if (p.emoAt <= 0) { p.emoAt = now; return; }
        long minutes = (now - p.emoAt) / 60000L;
        if (minutes <= 0) return;
        double joy = Math.pow(0.97, Math.min(180, minutes));
        double neg = Math.pow(0.995, Math.min(180, minutes));
        double mid = Math.pow(0.985, Math.min(180, minutes));
        set(p, JOY, (int) Math.round(p.emoJoy * joy));
        set(p, ANGER, (int) Math.round(p.emoAnger * neg));
        set(p, SAD, (int) Math.round(p.emoSad * neg));
        set(p, DISGUST, (int) Math.round(p.emoDisgust * neg));
        set(p, SURPRISE, (int) Math.round(p.emoSurprise * mid));
        set(p, UNEASE, (int) Math.round(p.emoUnease * mid));
        p.emoAt = now;
    }

    /** 本地规则打标；明显的情绪不消耗 token。 */
    public static Stimulus classify(String text) {
        return classify(text, null, false);
    }

    public static Stimulus classify(String text, SettingsStore.PetSpec pet, boolean p1) {
        Stimulus s = new Stimulus();
        if (text == null) return s;
        String t = text.replaceAll("\\s+", "");
        String[] taboo = {"去死", "死全家", "你妈死了", "杀了你"};
        for (String w : taboo) {
            if (t.contains(w)) {
                s.type = "taboo"; s.emotion = ANGER; s.intensity = 5; s.taboo = true;
                return s;
            }
        }
        if (p1 && pet != null && pet.emotionTaboos != null) {
            String anchor = TabooGuard.candidate(t, pet);
            if (anchor != null) {
                s.type = "taboo"; s.emotion = ANGER; s.intensity = 4; s.taboo = true;
                s.customTaboo = true; s.anchor = anchor;
                return s;
            }
        }
        String[] sorry = {"对不起", "抱歉", "我错了", "别生气", "原谅我", "是我不好", "不该这样"};
        for (String w : sorry) {
            if (t.contains(w)) { s.type = "repair"; s.repair = true; return s; }
        }
        String[] strong = {"傻逼", "废物", "垃圾", "滚开", "滚蛋", "闭嘴", "欠揍", "有病", "没用的东西", "去你的"};
        for (String w : strong) {
            if (t.contains(w)) {
                s.type = "insult"; s.emotion = ANGER; s.intensity = 4;
                return s;
            }
        }
        String[] mild = {"笨蛋", "傻子", "蠢货", "讨厌你", "烦人", "不想理你"};
        for (String w : mild) {
            if (t.contains(w)) {
                s.type = "insult"; s.emotion = t.contains("讨厌") || t.contains("不想理") ? SAD : ANGER;
                s.intensity = 3;
                return s;
            }
        }
        String[] praise = {"喜欢你", "可爱", "真棒", "谢谢", "辛苦了", "乖", "摸摸头", "好厉害", "做得不错"};
        for (String w : praise) {
            if (t.contains(w)) {
                s.type = "praise"; s.emotion = JOY;
                s.intensity = t.contains("最喜欢") || t.contains("好厉害") ? 3 : 2;
                return s;
            }
        }
        String[] flirt = {"亲亲", "抱抱", "老婆", "嫁给我", "想抱你"};
        for (String w : flirt) {
            if (t.contains(w)) {
                s.type = "flirt"; s.emotion = UNEASE; s.intensity = 2;
                return s;
            }
        }
        String[] sad = {"难过", "委屈", "不开心", "想哭", "累了"};
        for (String w : sad) {
            if (t.contains(w)) {
                s.type = "share"; s.emotion = SAD; s.intensity = 1;
                return s;
            }
        }
        return s;
    }

    /** 结算刺激、安抚、好感反哺和时间衰减。 */
    public static void apply(SettingsStore.PetSpec p, Stimulus stim, SettingsStore s) {
        if (p == null || stim == null) return;
        if (s.emotionP1Enabled) updateMood(p);
        int prevDom = dominant(p);
        int prevVal = prevDom < 0 ? 0 : value(p, prevDom);
        decay(p);
        long now = System.currentTimeMillis();
        if (stim.repair) {
            int dom = dominant(p);
            if (dom == ANGER || dom == SAD || dom == DISGUST || dom == UNEASE) {
                set(p, dom, (int) Math.round(value(p, dom) * 0.5));
                if (s.affectionSystem) Affection.applyPositive(p, p.affection >= 41 ? 2 : 1);
            }
            turnDecay(p);
            updateResidual(p, prevDom, prevVal);
            p.emoAt = now;
            return;
        }
        if (stim.emotion < 0 || stim.intensity <= 0) {
            // 中性对话也走一轮自然回落
            turnDecay(p);
            updateResidual(p, prevDom, prevVal);
            p.emoAt = now;
            return;
        }
        int att = p.affection;
        double raw = stim.intensity * 20.0;
        double delta;
        if (stim.taboo) {
            delta = Math.min(100, raw * 2);
        } else if (stim.emotion == JOY) {
            delta = raw * (0.7 + att / 200.0);
        } else {
            double sens = sensitivity(p.personality) * (p.emotionSens > 0 ? p.emotionSens : 1.0);
            double absorb = 0.15 + (att / 100.0) * 0.27;
            if (s.emotionP1Enabled) {
                // 心境差：更敏感、更难吸收；心境好：更宽容
                sens *= 1.0 - p.mood / 200.0;
                absorb += p.mood / 400.0;
                absorb = Math.max(0.05, Math.min(0.6, absorb));
            }
            delta = raw * sens * (1.0 - absorb);
        }
        set(p, stim.emotion, value(p, stim.emotion) + (int) Math.round(delta));
        if (stim.taboo) {
            if (s.affectionSystem) p.affection = Affection.clamp(p.affection - 8);
        } else if (stim.emotion == JOY) {
            if (s.affectionSystem && p.emoJoy >= 65) Affection.applyPositive(p, 1);
        } else if (stim.intensity >= 4) {
            if (s.affectionSystem) p.affection = Affection.clamp(p.affection - 2);
        }
        if (!stim.taboo) turnDecay(p);
        updateResidual(p, prevDom, prevVal);
        p.emoAt = now;
    }

    /** 余绪只做语气底色，不叠加强度；低于 20 自动消失。 */
    private static void updateResidual(SettingsStore.PetSpec p, int prevDom, int prevVal) {
        if (prevDom >= 0 && prevVal >= 40) {
            p.emoResidual = prevDom;
            p.emoResidualValue = prevVal;
        } else if (p.emoResidual >= 0) {
            p.emoResidualValue = (int) Math.round(p.emoResidualValue * 0.80);
            if (p.emoResidualValue < 20) {
                p.emoResidual = -1;
                p.emoResidualValue = 0;
            }
        }
    }

    /** 回复只能单向修复：降低负面或加一点愉悦，绝不新增愤怒/悲伤/厌恶。 */
    public static void applyFromReply(SettingsStore.PetSpec p, String raw) {
        if (p == null || raw == null) return;
        String t = stripQuotes(raw).replaceAll("\\[图[^\\]]*\\]", "").trim();
        if (t.isEmpty()) return;
        decay(p);
        int dom = dominant(p);
        String[] sorry = {"对不起", "抱歉", "我错了", "别难过", "别生气", "抱抱", "安慰", "我在", "原谅"};
        String[] good = {"开心", "喜欢", "好呀", "嘿嘿", "笑", "谢谢", "陪你"};
        String[] bad = {"笨蛋", "垃圾", "滚", "讨厌", "难过", "生气", "闭嘴"};
        boolean apology = containsAny(t, sorry);
        boolean positive = containsAny(t, good);
        boolean negative = containsAny(t, bad);
        if (apology && dom >= 0 && (dom == ANGER || dom == SAD || dom == DISGUST || dom == UNEASE)) {
            set(p, dom, (int) Math.round(value(p, dom) * 0.72));
        } else if (positive && !negative) {
            set(p, JOY, value(p, JOY) + 3);
        }
        p.emoAt = System.currentTimeMillis();
    }

    private static String stripQuotes(String s) {
        return s.replaceAll("“[^”]*”|\"[^\"]*\"|「[^」]*」|『[^』]*』", " ");
    }

    private static boolean containsAny(String t, String[] words) {
        for (String w : words) if (t.contains(w)) return true;
        return false;
    }

    /** 每轮回落：让情绪是曲线而不是一直挂着。 */
    private static void turnDecay(SettingsStore.PetSpec p) {
        set(p, JOY, (int) Math.round(p.emoJoy * 0.80));
        set(p, ANGER, (int) Math.round(p.emoAnger * 0.85));
        set(p, SAD, (int) Math.round(p.emoSad * 0.85));
        set(p, DISGUST, (int) Math.round(p.emoDisgust * 0.85));
        set(p, SURPRISE, (int) Math.round(p.emoSurprise * 0.80));
        set(p, UNEASE, (int) Math.round(p.emoUnease * 0.80));
    }

    private static double sensitivity(String personality) {
        switch (Personality.normalize(personality)) {
            case "傲娇": return 1.2;
            case "活泼": return 1.1;
            case "慵懒": return 0.8;
            case "毒舌": return 0.9;
            case "黏人": return 1.25;
            default: return 1.0;
        }
    }

    public static void updateMood(SettingsStore.PetSpec p) {
        if (p == null) return;
        long day = System.currentTimeMillis() / 86400000L;
        if (p.moodDay == day) return;
        p.moodDay = day;
        int h = (p.id == null ? 0 : p.id.hashCode()) ^ (int) (day * 2654435761L);
        p.mood = Math.floorMod(h, 31) - 15; // -15..15
    }

    public static String moodName(SettingsStore.PetSpec p) {
        int m = p == null ? 0 : p.mood;
        if (m <= -10) return "疲惫";
        if (m <= -3) return "低落";
        if (m <= 3) return "平和";
        if (m <= 10) return "轻快";
        return "兴奋";
    }

    public static String emoji(int e, int v) {
        if (e < 0 || v < 20) return "😌";
        switch (e) {
            case JOY: return "😊";
            case ANGER: return "😠";
            case SAD: return "🥺";
            case SURPRISE: return "😳";
            case DISGUST: return "😒";
            case UNEASE: return "😖";
            default: return "😌";
        }
    }

    public static String visual(SettingsStore.PetSpec p) {
        int dom = dominant(p);
        if (dom < 0) return "😌 平静";
        return emoji(dom, value(p, dom)) + " " + bandName(value(p, dom));
    }

    public static String prompt(SettingsStore.PetSpec p) {
        int dom = dominant(p);
        if (dom < 0) {
            if (p != null && p.emoResidual >= 0 && p.emoResidualValue >= 20) {
                return "【即时情绪余绪】当前没有新的明显情绪，但仍带着「"
                        + name(p.emoResidual) + "」的余绪，语气可以保留一点底色，不要重新爆发。";
            }
            return "【即时情绪】当前没有明显情绪，保持自然。";
        }
        int v = value(p, dom);
        StringBuilder sb = new StringBuilder();
        sb.append("【即时情绪】").append(name(dom)).append(" ").append(v).append("/100（")
                .append(bandName(v)).append("）。\n");
        if (dom == ANGER) sb.append("表现：不要无条件顺从；按强度冷淡、顶回、表达不适或终止话题。\n");
        else if (dom == SAD) sb.append("表现：语气低落、委屈，需要被安抚；不要立刻装作没事。\n");
        else if (dom == JOY) sb.append("表现：更轻快、更愿意接话；不要过度亢奋。\n");
        else if (dom == UNEASE) sb.append("表现：害羞、局促，句子短一点，不要主动迎合。\n");
        else if (dom == DISGUST) sb.append("表现：明确拉开距离，拒绝越界话题。\n");
        else if (dom == SURPRISE) sb.append("表现：先表现出意外，再自然接话。\n");
        if (p.emoResidual >= 0 && p.emoResidualValue >= 20 && p.emoResidual != dom) {
            sb.append("\n余绪：仍带着「").append(name(p.emoResidual)).append("」的底色。");
        }
        sb.append("好感度只调节表达方式，不能抹掉当前情绪；本轮不要让情绪瞬间归零。");
        if (p.mood != 0) sb.append("\n今日心境：").append(moodName(p)).append("（只影响起点，不替代当前情绪）。");
        return sb.toString();
    }

    public static String tts(SettingsStore.PetSpec p) {
        int dom = dominant(p);
        if (dom < 0) return "自然、平稳";
        switch (dom) {
            case ANGER: return "带明显不满和压着的火气，语速稍快，句尾硬";
            case SAD: return "委屈、低落、声音轻，带一点鼻音";
            case JOY: return "轻快、明亮、带笑意";
            case UNEASE: return "害羞、局促、尾音轻";
            case DISGUST: return "冷淡、拉开距离、带排斥感";
            case SURPRISE: return "意外、上扬、停顿一下";
            default: return "自然、平稳";
        }
    }

    public static String summary(SettingsStore.PetSpec p) {
        if (p == null) return "无情绪数据";
        int dom = dominant(p);
        return "愉悦 " + p.emoJoy + " · 生气 " + p.emoAnger + " · 难过 " + p.emoSad
                + " · 惊讶 " + p.emoSurprise + " · 厌恶 " + p.emoDisgust
                + " · 局促 " + p.emoUnease
                + (dom >= 0 ? "\n主导：" + emoji(dom, value(p, dom)) + " " + bandName(value(p, dom)) : "\n主导：平静")
                + " · 今日心境：" + moodName(p);
    }
}
