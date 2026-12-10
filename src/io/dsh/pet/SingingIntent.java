package io.dsh.pet;

/** 本地唱歌意图识别：不请求模型、不耗 token，先排除否定，再识别明确请求。 */
public final class SingingIntent {
    private SingingIntent() {}

    private static final String[] NEGATIVE = {
            "不要唱", "别唱", "不想听你唱", "不想听", "唱得难听", "唱歌难听",
            "唱什么唱", "闭嘴", "不会唱", "会不会唱", "不喜欢你唱", "别唱歌"
    };

    private static final String[] REQUEST = {
            "唱首歌", "唱一首", "唱一个", "唱首", "来首歌", "来一首", "来一段",
            "给我唱", "唱两句", "唱一段", "唱一下", "唱支", "唱曲",
            "想听你唱", "听你唱", "你唱", "唱吧", "唱呗"
    };

    public static boolean isRequest(String text) {
        if (text == null) return false;
        String t = text.replaceAll("\\s+", "");
        if (!t.contains("唱")) return false;
        for (String n : NEGATIVE) if (t.contains(n)) return false;
        for (String r : REQUEST) if (t.contains(r)) return true;
        // 只有“唱歌”两字时，看是否是请求句尾，而不是“你喜欢唱歌吗”这种讨论
        if (t.contains("唱歌")) {
            if (t.endsWith("吧") || t.endsWith("呗") || t.endsWith("嘛")
                    || t.contains("好吗") || t.contains("好不好") || t.contains("可以吗")) {
                return true;
            }
        }
        return false;
    }
}
