package io.dsh.pet;

/** 饥饿度：0~100，每小时自然消耗 3 点；用于喂食节奏和状态门控。 */
public final class Hunger {
    public static final int MAX = 100;
    public static final int INITIAL = 70;
    public static final int HUNGRY_AT = 35;
    public static final long WEAK_AFTER_MS = 10L * 60 * 60 * 1000;

    private Hunger() {}

    public static void ensure(SettingsStore.PetSpec p) {
        if (p == null) return;
        long now = System.currentTimeMillis();
        if (p.hunger < 0) {
            p.hunger = INITIAL;
            p.hungerAt = now;
            p.hungerZeroAt = 0;
            return;
        }
        if (p.hungerAt <= 0) p.hungerAt = now;
        long elapsed = Math.max(0, now - p.hungerAt);
        if (elapsed >= 60L * 60 * 1000) {
            int loss = (int) (elapsed / (60L * 60 * 1000)) * 3;
            p.hunger = Math.max(0, p.hunger - loss);
            p.hungerAt = now;
        }
        if (p.hunger <= 0) {
            if (p.hungerZeroAt <= 0) p.hungerZeroAt = now;
        } else {
            p.hungerZeroAt = 0;
        }
    }

    public static boolean hungry(SettingsStore.PetSpec p) {
        ensure(p);
        return p != null && p.hunger <= HUNGRY_AT;
    }

    public static boolean weak(SettingsStore.PetSpec p) {
        ensure(p);
        return p != null && p.hunger <= 0 && p.hungerZeroAt > 0
                && System.currentTimeMillis() - p.hungerZeroAt >= WEAK_AFTER_MS;
    }

    public static int feed(SettingsStore.PetSpec p, int satiety) {
        if (p == null) return 0;
        ensure(p);
        int before = p.hunger;
        p.hunger = Math.min(MAX, p.hunger + Math.max(0, satiety));
        if (p.hunger > 0) p.hungerZeroAt = 0;
        return p.hunger - before;
    }

    public static String label(SettingsStore.PetSpec p) {
        ensure(p);
        if (p == null) return "";
        if (weak(p)) return "虚弱";
        if (hungry(p)) return "饥饿";
        return "正常";
    }

    public static String summary(SettingsStore.PetSpec p) {
        ensure(p);
        if (p == null) return "";
        return "饱腹 " + p.hunger + "/" + MAX + " · " + label(p);
    }
}
