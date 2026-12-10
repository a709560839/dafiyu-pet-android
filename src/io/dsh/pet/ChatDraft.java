package io.dsh.pet;

import android.content.Context;
import android.content.SharedPreferences;

/** 每个宠物一份未发送草稿，退出/返回后恢复。 */
public final class ChatDraft {
    private static final String PREF = "chat_drafts";
    private ChatDraft() {}

    private static String key(String petId) {
        return "draft_" + (petId == null ? "main" : petId);
    }

    public static void save(Context ctx, String petId, String text) {
        if (ctx == null) return;
        SharedPreferences p = ctx.getSharedPreferences(PREF, 0);
        if (text == null || text.trim().isEmpty()) p.edit().remove(key(petId)).apply();
        else p.edit().putString(key(petId), text).apply();
    }

    public static String load(Context ctx, String petId) {
        if (ctx == null) return "";
        return ctx.getSharedPreferences(PREF, 0).getString(key(petId), "");
    }

    public static void clear(Context ctx, String petId) {
        if (ctx == null) return;
        ctx.getSharedPreferences(PREF, 0).edit().remove(key(petId)).apply();
    }
}
