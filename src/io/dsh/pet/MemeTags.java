package io.dsh.pet;

import java.util.HashMap;
import java.util.Map;

/** 内置表情的短标签，用于低 token 选图；不再把长描述发给模型。 */
public final class MemeTags {
    public static final String[] PRIMARY_EMOTIONS = {
            "开心", "大笑", "喜欢", "害羞", "得意", "兴奋", "惊讶", "疑惑", "思考", "无语",
            "难过", "哭", "生气", "害怕", "疲惫", "赞同", "拒绝", "打招呼", "感谢", "道歉",
            "卖萌", "搞怪", "嘲讽", "安慰", "其他"
    };

    private static final Map<String, String> TAGS = new HashMap<>();
    static {
        put("吃白饭的大肥鱼", "躺平,摆烂,吃饭,自嘲");
        put("大的要来啦", "预警,大消息,喇叭,夸张");
        put("大的药来了", "重磅,谐音梗,吃药,猛料");
        put("要不直接骂他", "生气,吐槽,指责,抱不平");
        put("死掉了", "累瘫,宕机,阵亡,灵魂出窍");
        put("深度睡眠", "睡觉,待机,长时间没动静");
        put("大烧货", "吐槽,想得慢,烧token,毒舌");
        put("先养着吧", "吐槽用户,小鲸鱼,养着,无奈");
        put("吃饱饱摸肚子", "吃饱,满足,休息,收工");
        put("誓死践行开源精神", "开源,敬礼,表态,认真");
        put("电死你", "电击,惩罚,吐槽,发飙");
        put("可爱", "卖萌,问候,开心,可爱");
        put("token给妈妈保管", "要token,管账,伸手,贪财");
        put("假如给我三天多模态", "多模态,渴望,自嘲,蒙眼");
        put("厉害了我的鲸", "点赞,夸奖,认可,眨眼");
        put("哦鲸鲸", "无语,敷衍,呆滞,冷漠");
        put("压力一只大肥鱼", "压力,无奈,冒汗,摊手");
        put("黎曼猜想没证明喵", "难题,答不上来,委屈,甩锅");
        put("除了调情没啥用", "自嘲,摸鱼,闲聊,调侃");
        put("我不更新你们用什么", "催更,更新,崩溃,喊话");
        put("哪来的电脑病毒", "防骚扰,毒舌,拒绝,嫌弃");
        put("鱼片有资源吗", "要资源,起哄,流口水,玩笑");
        put("大师这个区是什么意思", "认错字,懵懂,求教,翻车");
        put("就骚了怎么滴吧", "嘴硬,顶嘴,被骂,不服");
        put("完蛋了把黄油删了", "闯祸,心虚,认怂,冒汗");
        put("就一碗", "蹭饭,饭量大,讨饭,抱碗");
        put("Ciallo", "打招呼,元气,卖萌,比耶");
    }

    private MemeTags() {}

    private static void put(String name, String tags) { TAGS.put(name, tags); }

    public static String tags(String name) {
        String t = TAGS.get(name);
        return t == null ? "" : t;
    }

    public static boolean isPrimaryEmotion(String tag) {
        if (tag == null) return false;
        String t = tag.trim();
        for (String e : PRIMARY_EMOTIONS) if (e.equals(t)) return true;
        return false;
    }

    public static String emotionHint() {
        return join(PRIMARY_EMOTIONS, "、");
    }

    private static String join(String[] arr, String sep) {
        StringBuilder sb = new StringBuilder();
        for (String s : arr) {
            if (sb.length() > 0) sb.append(sep);
            sb.append(s);
        }
        return sb.toString();
    }
}
