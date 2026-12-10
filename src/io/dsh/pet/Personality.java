package io.dsh.pet;

/** 每只桌宠的性格：影响聊天人设和 MiMo 语音语气。 */
public final class Personality {
    private Personality() {}

    /** 内置性格 + 自定义；自定义的文本在 PetSpec.customPersonality。 */
    public static final String[] NAMES = {"温柔", "傲娇", "活泼", "慵懒", "毒舌", "黏人", "自定义"};
    public static final String[] BUILTINS = {"温柔", "傲娇", "活泼", "慵懒", "毒舌", "黏人"};

    public static String normalize(String p) {
        if (p != null) for (String n : NAMES) if (n.equals(p)) return n;
        return "温柔";
    }

    public static String chat(String p) { return chat(p, ""); }

    /** 应用感知等极短 prompt 用，不展开完整人设。 */
    public static String brief(String p, String custom) {
        switch (normalize(p)) {
            case "傲娇": return "嘴硬心软，不肯直接承认在意";
            case "活泼": return "元气、话多、情绪明亮";
            case "慵懒": return "慢吞吞、爱睡觉、能躺不坐";
            case "毒舌": return "冷静吐槽、嘴损但底色关心";
            case "黏人": return "依赖主人、爱撒娇、怕被丢下";
            case "自定义":
                String c = custom == null ? "" : custom.trim();
                return c.isEmpty() ? "按角色设定自然说话" : (c.length() > 36 ? c.substring(0, 36) : c);
            default: return "温柔、轻声、先关心主人";
        }
    }

    public static String chat(String p, String custom) {
        switch (normalize(p)) {
            case "傲娇": return "性格：傲娇。嘴硬心软，不直接承认在意主人，常用“才、哼、随便你”之类的别扭表达，但行动上会关心。";
            case "活泼": return "性格：活泼。元气、话多、情绪明亮，喜欢用短句和感叹号，会主动找话题。";
            case "慵懒": return "性格：慵懒。慢吞吞、爱睡觉、能躺着不坐着，回复短而松弛，偶尔拖长音。";
            case "毒舌": return "性格：毒舌。冷静吐槽、嘴很损，但底色是关心，不进行人身攻击，不真正伤害主人。";
            case "黏人": return "性格：黏人。很依赖主人，爱撒娇、怕被丢下，喜欢问主人在不在、要不要陪。";
            case "自定义":
                String c = custom == null ? "" : custom.trim();
                return "性格：自定义。" + (c.isEmpty()
                        ? "按主人写下的性格描述自然表现。"
                        : "设定如下：" + c);
            default: return "性格：温柔。体贴、轻声、先关心主人的感受，不抢话，不逼问。";
        }
    }

    public static String tts(String p) { return tts(p, ""); }

    public static String tts(String p, String custom) {
        switch (normalize(p)) {
            case "傲娇": return "用傲娇、嘴硬心软的语气，句尾偶尔上扬，像明明在意却不肯承认";
            case "活泼": return "用明亮、元气、偏快的语气，情绪外放，像随时会跳起来";
            case "慵懒": return "用慵懒、慢吞吞、带拖音的语气，像刚睡醒，气息松";
            case "毒舌": return "用冷静、带一点笑意的吐槽语气，损但不凶，不要真的有恶意";
            case "黏人": return "用撒娇、软糯、黏人的语气，尾音轻，像怕主人走掉";
            case "自定义":
                String c = custom == null ? "" : custom.trim();
                return c.isEmpty() ? "用自然、符合角色设定的语气说话"
                        : "按这个自定义性格演唱/说话：" + c;
            default: return "用温柔、轻声、语速偏慢的语气，先照顾主人的情绪";
        }
    }
}
