package io.dsh.pet;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;

/** 好感度结算调试日志。 */
public final class AffectionDebug {
    private static final int MAX = 80;
    private static final ArrayDeque<String> LINES = new ArrayDeque<>();
    private static final SimpleDateFormat TIME = new SimpleDateFormat("HH:mm:ss", Locale.CHINA);

    private AffectionDebug() {}

    public static synchronized void log(String s) {
        if (s == null) return;
        LINES.addFirst(TIME.format(new Date()) + "  " + s);
        while (LINES.size() > MAX) LINES.removeLast();
    }

    public static synchronized String dump() {
        if (LINES.isEmpty()) return "暂无好感度结算日志。";
        StringBuilder sb = new StringBuilder();
        for (String s : LINES) sb.append(s).append('\n');
        return sb.toString();
    }

    public static synchronized void clear() { LINES.clear(); }
}
