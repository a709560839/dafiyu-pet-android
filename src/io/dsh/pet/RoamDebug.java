package io.dsh.pet;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;

/** 漫游调试日志（内存环形缓冲，只在调试页显示）。 */
public final class RoamDebug {
    private static final int MAX = 80;
    private static final ArrayDeque<String> LINES = new ArrayDeque<>();
    private static final SimpleDateFormat TIME = new SimpleDateFormat("HH:mm:ss.SSS", Locale.US);
    public static volatile boolean enabled = false;

    private RoamDebug() {}

    public static synchronized void log(String msg) {
        if (!enabled || msg == null) return;
        LINES.addFirst(TIME.format(new Date()) + "  " + msg);
        while (LINES.size() > MAX) LINES.removeLast();
    }

    public static synchronized String dump() {
        if (LINES.isEmpty()) return "还没有漫游日志。打开开关后点「立即触发一次漫游」。";
        StringBuilder sb = new StringBuilder();
        for (String s : LINES) sb.append(s).append('\n');
        return sb.toString().trim();
    }

    public static synchronized void clear() { LINES.clear(); }
}
