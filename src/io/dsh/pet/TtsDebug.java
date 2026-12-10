package io.dsh.pet;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;

/** 语音链路调试日志：只记文本摘要，不记 API Key。 */
public final class TtsDebug {
    private static final int MAX = 80;
    private static final ArrayDeque<String> LINES = new ArrayDeque<>();
    private static final SimpleDateFormat TIME = new SimpleDateFormat("HH:mm:ss", Locale.CHINA);

    private TtsDebug() {}

    public static synchronized void log(String s) {
        if (s == null) return;
        String line = TIME.format(new Date()) + "  " + s;
        LINES.addFirst(line);
        while (LINES.size() > MAX) LINES.removeLast();
    }

    public static synchronized String dump() {
        if (LINES.isEmpty()) return "暂无语音链路日志。";
        StringBuilder sb = new StringBuilder();
        for (String s : LINES) sb.append(s).append('\n');
        return sb.toString();
    }

    public static synchronized void clear() { LINES.clear(); }

    public static String shortText(String text) {
        if (text == null) return "";
        String t = text.replaceAll("\\s+", " ").trim();
        return t.length() > 36 ? t.substring(0, 36) + "…" : t;
    }
}
