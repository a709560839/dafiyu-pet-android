package io.dsh.pet;

/** 最近一次 DSH 联动连接状态；断联时隐藏读屏入口。 */
public final class DshConnection {
    private static volatile boolean connected;
    private static volatile long updatedAt;

    private DshConnection() {}

    public static void set(boolean up) {
        connected = up;
        updatedAt = System.currentTimeMillis();
    }

    public static boolean isConnected() { return connected; }
    public static long updatedAt() { return updatedAt; }
}
