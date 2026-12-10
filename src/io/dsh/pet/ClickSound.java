package io.dsh.pet;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;

/** 点击桌宠的短音效，资源来自 dsh-pet 0.4.13。 */
public final class ClickSound {
    private static SoundPool pool;
    private static int soundId = -1;

    private ClickSound() {}

    public static void play(Context ctx) {
        try {
            if (pool == null) {
                pool = new SoundPool.Builder()
                        .setMaxStreams(3)
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build())
                        .build();
                int res = ctx.getResources().getIdentifier("pet_click", "raw", ctx.getPackageName());
                if (res != 0) soundId = pool.load(ctx.getApplicationContext(), res, 1);
            }
            if (soundId > 0) pool.play(soundId, 0.55f, 0.55f, 1, 0, 1f);
        } catch (Throwable ignored) {}
    }
}
