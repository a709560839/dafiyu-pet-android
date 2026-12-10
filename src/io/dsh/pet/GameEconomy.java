package io.dsh.pet;

import java.util.Calendar;

/** 小游戏积分：直接作为喂食货币，有每日上限、余额上限和局数疲劳。 */
public final class GameEconomy {
    public static final int INITIAL_POINTS = 300;
    public static final int DAILY_CAP = 450;
    public static final int BALANCE_CAP = 800;

    private GameEconomy() {}

    public static void ensure(SettingsStore.PetSpec p) {
        if (p == null) return;
        if (p.gamePoints < 0) p.gamePoints = INITIAL_POINTS;
        long day = dayKey();
        if (p.gameDayKey != day) {
            p.gameDayKey = day;
            p.gameDayGain = 0;
            p.gameGamesToday = 0;
        }
    }

    public static int points(SettingsStore.PetSpec p) {
        ensure(p);
        return p == null ? 0 : p.gamePoints;
    }

    public static int hungerMultiplier(SettingsStore.PetSpec p) {
        return hungerMultiplier(p, true);
    }

    public static int hungerMultiplier(SettingsStore.PetSpec p, boolean hungerEnabled) {
        if (!hungerEnabled) return 100;
        Hunger.ensure(p);
        if (Hunger.weak(p)) return 0;
        if (p.hunger > 85) return 70; // percent
        if (p.hunger <= Hunger.HUNGRY_AT) return 50;
        return 100;
    }

    public static int fatiguePercent(SettingsStore.PetSpec p) {
        ensure(p);
        if (p == null) return 100;
        if (p.gameGamesToday <= 0) return 100;
        if (p.gameGamesToday == 1) return 70;
        if (p.gameGamesToday == 2) return 50;
        return 30;
    }

    /** 结束一局：按饱腹倍率、局数疲劳、每日上限和余额上限结算，返回实际获得积分。 */
    public static int finish(SettingsStore.PetSpec p, int rawScore) {
        return finish(p, rawScore, true);
    }

    public static int finish(SettingsStore.PetSpec p, int rawScore, boolean hungerEnabled) {
        ensure(p);
        if (p == null || rawScore <= 0) return 0;
        int hp = hungerMultiplier(p, hungerEnabled);
        int fatigue = fatiguePercent(p);
        p.gameGamesToday++;
        if (hp <= 0) return 0;
        int earned = (int) Math.floor(rawScore * (hp / 100.0) * (fatigue / 100.0));
        int dailyRoom = Math.max(0, DAILY_CAP - p.gameDayGain);
        earned = Math.min(earned, dailyRoom);
        int balRoom = Math.max(0, BALANCE_CAP - p.gamePoints);
        earned = Math.min(earned, balRoom);
        if (earned > 0) {
            p.gamePoints += earned;
            p.gameDayGain += earned;
        }
        return Math.max(0, earned);
    }

    private static long dayKey() {
        Calendar c = Calendar.getInstance();
        return c.get(Calendar.YEAR) * 10000L + (c.get(Calendar.MONTH) + 1) * 100L
                + c.get(Calendar.DAY_OF_MONTH);
    }
}
