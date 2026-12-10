package io.dsh.pet;

/** 应用类别提示：只根据包名/应用名推断用途，不读取屏幕内容。 */
public final class AppProfile {
    private AppProfile() {}

    public static String category(String pkg, String label) {
        String p = pkg == null ? "" : pkg.toLowerCase();
        String n = label == null ? "" : label.toLowerCase();
        if (contains(p, n, "tencent.mm", "wechat", "微信")) return "社交聊天";
        if (contains(p, n, "mobileqq", "qq")) return "社交聊天";
        if (contains(p, n, "weibo", "zhihu", "tieba", "douban")) return "社区资讯";
        if (contains(p, n, "bilibili", "bili", "哔哩")) return "视频/二次元";
        if (contains(p, n, "douyin", "aweme", "kuaishou", "抖音", "快手")) return "短视频";
        if (contains(p, n, "youku", "iqiyi", "tencent.qqlive", "mgtv")) return "长视频";
        if (contains(p, n, "music", "cloudmusic", "kugou", "spotify")) return "音乐";
        if (contains(p, n, "game", "sgame", "mihoyo", "tencent.tmgp", "王者", "原神")) return "游戏";
        if (contains(p, n, "taobao", "tmall", "jd", "pdd", "amazon", "购物")) return "购物";
        if (contains(p, n, "meituan", "eleme", "waimai", "外卖")) return "外卖/本地生活";
        if (contains(p, n, "chrome", "browser", "quark", "ucmobile", "firefox", "浏览器")) return "浏览器";
        if (contains(p, n, "wps", "office", "notion", "docs", "文档")) return "办公/文档";
        if (contains(p, n, "camera", "gallery", "相册", "相机")) return "相机/相册";
        if (contains(p, n, "map", "baidumap", "amap", "地图")) return "地图/出行";
        if (contains(p, n, "mail", "gmail", "邮件")) return "邮件";
        if (contains(p, n, "news", "toutiao", "新闻", "资讯")) return "新闻资讯";
        if (contains(p, n, "pay", "alipay", "wallet", "银行", "支付")) return "支付/金融";
        if (contains(p, n, "learn", "study", "class", "学习", "课程")) return "学习";
        return "其他应用";
    }

    public static String hint(String pkg, String label) {
        String c = category(pkg, label);
        switch (c) {
            case "社交聊天": return "类别：社交聊天。可能在回消息或聊天，不要假装知道具体聊天内容。";
            case "视频/二次元": return "类别：视频/二次元。可能在刷视频、看番或看直播，不要假装知道具体视频。";
            case "短视频": return "类别：短视频。可能在刷视频，不要假装知道具体内容。";
            case "长视频": return "类别：长视频。可能在追剧或看电影，不要假装知道片名。";
            case "音乐": return "类别：音乐。可能在听歌，不要假装知道歌名。";
            case "游戏": return "类别：游戏。可能在打游戏，不要假装知道对局结果。";
            case "购物": return "类别：购物。可能在逛商品，不要假装知道购物车内容。";
            case "外卖/本地生活": return "类别：外卖/本地生活。可能在点餐或找店。";
            case "浏览器": return "类别：浏览器。可能在查资料或看网页，不要假装知道网页内容。";
            case "办公/文档": return "类别：办公/文档。可能在工作或写东西。";
            case "相机/相册": return "类别：相机/相册。可能在拍照或翻照片。";
            case "地图/出行": return "类别：地图/出行。可能在找路或规划出行。";
            case "邮件": return "类别：邮件。可能在处理邮件。";
            case "新闻资讯": return "类别：新闻资讯。可能在刷新闻，不要假装知道具体新闻。";
            case "支付/金融": return "类别：支付/金融。可能在付款或看账单。";
            case "学习": return "类别：学习。可能在学习或上课。";
            default: return "类别：其他应用。只能根据应用名轻轻猜测，不要假装看到界面。";
        }
    }

    private static boolean contains(String pkg, String label, String... keys) {
        for (String k : keys) {
            if (pkg.contains(k) || label.contains(k)) return true;
        }
        return false;
    }
}
