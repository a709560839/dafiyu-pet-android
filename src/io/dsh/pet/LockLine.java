package io.dsh.pet;

/** 锁屏黑屏时说的一句。 */
public final class LockLine {
    private LockLine() {}

    public static String pick(SettingsStore.PetSpec p) {
        int a = p == null ? 0 : p.affection;
        String personality = p == null ? "温柔" : Personality.normalize(p.personality);
        if (a >= 80) return "主人，屏幕黑了，我还在等你。";
        if (a <= -40) return "屏幕黑了。正好，我也不想理你。";
        switch (personality) {
            case "傲娇": return "才不是担心你熬夜呢……屏幕黑了就快睡。";
            case "活泼": return "黑屏啦！主人快休息，明天再陪你玩！";
            case "慵懒": return "唔……黑了正好，一起睡吧……";
            case "毒舌": return "屏幕都黑了，还不睡？等着长黑眼圈吗。";
            case "黏人": return "主人别走……黑屏了也让我陪着你。";
            default: return "屏幕黑了，早点休息，我在这里。";
        }
    }
}
