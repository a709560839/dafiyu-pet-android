package io.dsh.pet;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.InputStream;

/** 表情包大图预览。完整聊天和自定义表情包设置共用。 */
public final class MemeViewer {
    private MemeViewer() {}

    public static void show(Context ctx, String name) {
        if (ctx == null || name == null || name.trim().isEmpty()) return;
        final Dialog dialog = new Dialog(ctx);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.vbox(ctx);
        box.setBackground(Ui.round(Ui.BG2, 20, Ui.LINE, 1));
        box.setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 12), Ui.dp(ctx, 12), Ui.dp(ctx, 12));

        LinearLayout head = Ui.hbox(ctx);
        head.addView(Ui.text(ctx, "🖼 " + name, 14, Ui.TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = Ui.text(ctx, "✕", 20, Ui.SUB, false);
        close.setGravity(Gravity.CENTER);
        close.setPadding(Ui.dp(ctx, 10), 0, Ui.dp(ctx, 4), 0);
        close.setOnClickListener(v -> dialog.dismiss());
        head.addView(close);
        box.addView(head);

        ImageView iv = new ImageView(ctx);
        iv.setAdjustViewBounds(true);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (Ui.screenH(ctx) * 0.62f));
        ilp.topMargin = Ui.dp(ctx, 8);
        box.addView(iv, ilp);
        box.addView(Ui.button(ctx, "关闭", v -> dialog.dismiss()));

        dialog.setContentView(box);
        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            win.setLayout((int) (Ui.screenW(ctx) * 0.92f), ViewGroup.LayoutParams.WRAP_CONTENT);
            win.setGravity(Gravity.CENTER);
        }
        dialog.show();

        new Thread(() -> {
            android.graphics.drawable.Drawable d = MemeImage.load(ctx, name, (int) (Ui.screenW(ctx) * 1.5f));
            box.post(() -> {
                if (d != null) iv.setImageDrawable(d);
                else {
                    iv.setVisibility(android.view.View.GONE);
                    box.addView(Ui.text(ctx, "图片加载失败", 12, Ui.BAD, false));
                }
            });
        }, "meme-preview").start();
    }
}
