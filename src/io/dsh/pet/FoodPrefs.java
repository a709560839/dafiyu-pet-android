package io.dsh.pet;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 每只宠物隐藏的饮食偏好：喜欢/不喜欢各随机几样，用户只能通过投喂反应猜。 */
public final class FoodPrefs {
    public static final int LIKED = 1;
    public static final int NEUTRAL = 0;
    public static final int DISLIKED = -1;

    private FoodPrefs() {}

    public static int price(String food) {
        if (food == null) return 100;
        switch (food) {
            case "吃Token": return 50;
            case "吃冰淇淋融化": return 60;
            case "吃糖葫芦": return 60;
            case "大口吃零食": return 70;
            case "吃西瓜": return 80;
            case "吃早餐": return 90;
            case "吃白饭": return 100;
            case "吃长寿面": return 100;
            case "吃午餐": return 120;
            case "吃晚餐": return 120;
            case "吃大闸蟹": return 150;
            case "涮火锅": return 160;
            default: return 100;
        }
    }

    public static int satiety(String food) {
        if (food == null) return 30;
        switch (food) {
            case "吃白饭": return 45;
            case "大口吃零食": return 30;
            case "吃Token": return 20;
            case "吃早餐": return 40;
            case "吃午餐": return 50;
            case "吃晚餐": return 50;
            case "吃冰淇淋融化": return 25;
            case "吃大闸蟹": return 55;
            case "吃糖葫芦": return 25;
            case "吃长寿面": return 45;
            case "吃西瓜": return 35;
            case "涮火锅": return 60;
            default: return 30;
        }
    }

    public static void ensure(SettingsStore.PetSpec p, List<String> foods) {
        if (p == null || foods == null || foods.isEmpty()) return;
        List<String> liked = split(p.likedFoods);
        List<String> disliked = split(p.dislikedFoods);
        // 动画列表变化时保留已有偏好，只补足缺失项。
        liked.removeIf(f -> !foods.contains(f));
        disliked.removeIf(f -> !foods.contains(f));
        liked.removeAll(disliked);
        List<String> pool = new ArrayList<>(foods);
        pool.removeAll(liked);
        pool.removeAll(disliked);
        Collections.shuffle(pool);
        int wantLiked = Math.min(3, Math.max(1, foods.size() / 5));
        int wantDisliked = Math.min(3, Math.max(1, foods.size() / 5));
        while (liked.size() < wantLiked && !pool.isEmpty()) liked.add(pool.remove(0));
        while (disliked.size() < wantDisliked && !pool.isEmpty()) disliked.add(pool.remove(0));
        p.likedFoods = join(liked);
        p.dislikedFoods = join(disliked);
    }

    public static int kind(SettingsStore.PetSpec p, String food) {
        if (p == null || food == null) return NEUTRAL;
        if (split(p.dislikedFoods).contains(food)) return DISLIKED;
        if (split(p.likedFoods).contains(food)) return LIKED;
        return NEUTRAL;
    }

    private static List<String> split(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        for (String s : raw.split("[,\n]")) {
            String q = s.trim();
            if (!q.isEmpty() && !out.contains(q)) out.add(q);
        }
        return out;
    }

    private static String join(List<String> list) {
        StringBuilder sb = new StringBuilder();
        for (String s : list) {
            if (sb.length() > 0) sb.append(',');
            sb.append(s);
        }
        return sb.toString();
    }
}
