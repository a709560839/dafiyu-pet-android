package io.dsh.pet;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 情绪系统开启时随机分配的禁忌词池。 */
public final class EmotionTabooPool {
    private static final String[] POOL = {
            // 家人 / 亲情
            "你家人", "你父母", "你妈", "你爸", "你家人死", "你父母死",
            "你亲人", "你已故", "你童年", "你家庭",
            // 职业 / 努力 / 能力
            "你职业", "你工作", "你工资", "你收入", "你学历", "你存款",
            "你努力", "你梦想", "你失败", "你考试", "你没用", "你废物",
            "你是垃圾", "你不配", "你一无是处", "你活着没用", "你没人要",
            // 外貌 / 身体 / 年龄
            "你丑", "你胖", "你外貌", "你体重", "你身高", "你年龄",
            "你素颜", "你声音", "你口音", "你身材", "你疾病", "你残疾",
            // 边界 / 尊重
            "你闭嘴", "你滚", "你脑子有病", "你心理有问题", "你开黄腔",
            "你性暗示", "你隐私", "你聊天记录", "你下跪", "你舔鞋",
            "你朋友", "你翻旧账", "你创伤",
            // 关系 / 选择
            "你分手", "你拉黑", "你冷暴力", "你喜欢的人", "你爱好",
            "你二次元", "你追星", "你单身", "你婚姻", "你生育", "你前任",
            // 歧视
            "你地域", "你性别", "你职业歧视"
    };

    private EmotionTabooPool() {}

    public static String randomThree() {
        List<String> copy = new ArrayList<>();
        Collections.addAll(copy, POOL);
        Collections.shuffle(copy);
        return copy.get(0) + "，" + copy.get(1) + "，" + copy.get(2);
    }

    /** 只给还没有禁忌词的宠物分配，避免覆盖用户手写内容。 */
    private static boolean looksLikeOldGenerated(String s) {
        if (s == null) return false;
        return s.contains("拿家人开玩笑") || s.contains("嘲笑你的职业")
                || s.contains("否定你的努力") || s.contains("拿失败羞辱你")
                || s.contains("不尊重你的隐私");
    }

    public static void ensureForAll(SettingsStore s) {
        if (s == null) return;
        boolean changed = false;
        for (SettingsStore.PetSpec p : s.pets) {
            if (p == null) continue;
            if (p.emotionTaboos == null || p.emotionTaboos.trim().isEmpty()
                    || looksLikeOldGenerated(p.emotionTaboos)) {
                p.emotionTaboos = randomThree();
                changed = true;
            }
        }
        if (changed) s.save();
    }
}
