package io.dsh.pet;

import android.content.Context;

/** 只给 Ui 的圆角工具取 density 用；真正的业务代码都显式传 Context。 */
public final class AppCtx {
    private static Context app;

    private AppCtx() {}

    static void init(Context c) {
        app = c.getApplicationContext();
    }

    public static Context get() {
        return app;
    }
}
