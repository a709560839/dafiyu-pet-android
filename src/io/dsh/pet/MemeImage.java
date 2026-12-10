package io.dsh.pet;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;

/** 表情包加载：GIF 在 Android 9+ 播放动画，其他格式走 Bitmap。 */
public final class MemeImage {
    private MemeImage() {}

    public static Drawable load(Context ctx, String name, int maxPx) {
        try {
            byte[] bytes = read(PetConfig.get(ctx).openMeme(ctx, name));
            if (bytes == null || bytes.length == 0) return null;
            boolean gif = isGif(bytes, name);
            if (gif && Build.VERSION.SDK_INT >= 28) {
                ImageDecoder.Source src = ImageDecoder.createSource(ByteBuffer.wrap(bytes));
                Drawable d = ImageDecoder.decodeDrawable(src, (decoder, info, source) -> {
                    int w = info.getSize().getWidth();
                    int h = info.getSize().getHeight();
                    if (maxPx > 0 && (w > maxPx || h > maxPx)) {
                        float scale = Math.min(maxPx / (float) w, maxPx / (float) h);
                        decoder.setTargetSize(Math.max(1, Math.round(w * scale)),
                                Math.max(1, Math.round(h * scale)));
                    }
                });
                if (d instanceof AnimatedImageDrawable) {
                    try { ((AnimatedImageDrawable) d).start(); } catch (Throwable ignored) {}
                }
                return d;
            }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
            int sample = 1;
            if (maxPx > 0) {
                while (o.outWidth / sample > maxPx || o.outHeight / sample > maxPx) sample *= 2;
            }
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            Bitmap bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o2);
            return bmp == null ? null : new BitmapDrawable(ctx.getResources(), bmp);
        } catch (Throwable t) {
            return null;
        }
    }

    public static byte[] firstFrameJpeg(Context ctx, String name, int maxPx) {
        try {
            byte[] bytes = read(PetConfig.get(ctx).openMeme(ctx, name));
            if (bytes == null) return null;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
            int sample = 1;
            while (o.outWidth / sample > maxPx || o.outHeight / sample > maxPx) sample *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            Bitmap bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o2);
            if (bmp == null) return null;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            bmp.compress(Bitmap.CompressFormat.JPEG, 82, out);
            return out.toByteArray();
        } catch (Throwable t) {
            return null;
        }
    }

    public static boolean isGif(byte[] b, String name) {
        if (name != null && name.toLowerCase().endsWith(".gif")) return true;
        return b != null && b.length > 3 && (b[0] & 0xFF) == 'G' && (b[1] & 0xFF) == 'I' && (b[2] & 0xFF) == 'F';
    }

    private static byte[] read(InputStream in) {
        if (in == null) return null;
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            return out.toByteArray();
        } catch (Throwable t) {
            return null;
        } finally {
            try { in.close(); } catch (Throwable ignored) {}
        }
    }
}
