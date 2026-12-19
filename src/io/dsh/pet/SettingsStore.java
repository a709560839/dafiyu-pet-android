package io.dsh.pet;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** 全部本地设置与桌宠实例列表（SharedPreferences，单例）。 */
public final class SettingsStore {
    private static SettingsStore inst;

    private final Context ctx;
    private final SharedPreferences sp;

    public boolean enabled = true;
    public int sizeDp = 132;
    public int alpha = 255;
    public boolean passthrough = false;
    public boolean randomActions = true;
    public boolean whisperEnabled = true;
    public int whisperSec = 300;
    public boolean balanceAuto = true;
    public int balanceSec = 1800;
    public boolean foregroundSense = false;
    public boolean foregroundVaried = true;
    public boolean foregroundAi = false;
    public boolean foregroundBlockSystem = true;
    public String foregroundBlockList = "";
    public boolean notifications = true;
    public boolean clickSoundEnabled = true;
    public boolean affectionSystem = false;
    public boolean freeBannerDismissed = false;
    public boolean reducedMotion = false;
    public boolean roamDebug = false;
    public boolean ttsEnabled = false;
    public boolean ttsAutoChat = false;
    public boolean ttsAutoWhisper = false;
    public String ttsBase = "https://api.xiaomimimo.com/v1";
    public String ttsKey = "";
    public String ttsModel = "mimo-v2.5-tts";
    public String ttsVoice = "冰糖";
    public static final String DEFAULT_TTS_STYLE = "10-12岁少女，语气元气活泼，还有点小傲娇。";
    public static final String DEFAULT_TTS_VOICE_DESIGN = "动漫女声，音色清亮，略带笑意，语速稍快";
    public String ttsStyle = DEFAULT_TTS_STYLE;
    public String ttsVoiceDesign = DEFAULT_TTS_VOICE_DESIGN;
    public boolean ttsAffectEnabled = true;
    public String ttsEngine = "mimo"; // mimo | system
    public boolean ttsSinging = false;
    public boolean affectionAiJudge = false;
    public boolean emotionEnabled = false;
    public boolean emotionP1Enabled = false;
    public String emotionJudgeMode = "local"; // local | ai
    public boolean emotionAffectWhisper = true;
    public boolean hideEmotionUi = false;
    public float costHitPerM = 0f;
    public float costMissPerM = 0f;
    public float costOutputPerM = 0f;
    public float costPeakHit = 0f;
    public float costPeakMiss = 0f;
    public float costPeakOut = 0f;
    public float costOffHit = 0f;
    public float costOffMiss = 0f;
    public float costOffOut = 0f;
    public String pricePeakStart = "08:30";
    public String pricePeakEnd = "00:30";
    public String priceTimeZone = "Asia/Shanghai";
    public String priceSyncUrl = "";
    public long priceUpdatedAt = 0;
    public String affectionJudgeMode = "local"; // local | ai
    public boolean roamGuarantee = true;
    public boolean walkMirrorFix = true;
    public boolean lowPerfMode = false;
    public boolean lockLine = false;
    public long lastLockLineAt = 0;
    public boolean showOnAod = false;
    public boolean dragStashEnabled = false;
    public boolean nekoEnabled = false;
    public boolean showPetInChat = false;
    public boolean chatSplitEnabled = true;
    public int chatSplitDelayMs = 650;
    public boolean chatTypingEnabled = true;
    public boolean chatImageCooldown = true;
    public boolean chatImageSeparate = true;
    public boolean soulMemoryEnabled = false;
    public boolean hungerEnabled = false;

    // 内置增强（原 LSPosed 模块能力，直接编译进 App）
    public boolean doubleTapChat = true;
    public boolean longPressChat = false;
    public boolean hideOnCall = true;
    public boolean disableAutoMove = false;

    public float gravity = 1400f;
    public float restitution = 0.78f;
    public float friction = 2.5f;
    public float throwPower = 1f;
    public boolean ceilingBounce = true;
    public boolean collision = false;

    public String apiBase = "https://api.deepseek.com/v1";
    public String apiKey = "";
    public String model = "deepseek-chat";
    public boolean deepThink = false;
    public int thinkLevel = 1; // 0 短 / 1 中 / 2 长
    public boolean contextCompress = true;
    public boolean webSearchEnabled = false;
    public boolean dailyBriefEnabled = false;
    public String webSearchKey = "";
    public String webSearchBase = "https://api.tavily.com/search";
    public int touchIntervalMs = 100;
    public String persona = "";
    public int memoryRounds = 5;
    public boolean chatImage = true;
    public int chatImageLimit = 10;
    public boolean whisperImage = true;

    public String balanceUrl = "https://api.deepseek.com/user/balance";
    public String balanceKey = "";
    public String fullBalance = "20";

    public boolean dshSync = false;
    public boolean dshChatEnabled = false;
    public String dshChatUrl = "http://127.0.0.1:3921";
    public String dshChatScope = "local";
    public String dshChatMode = "full"; // full | command
    public boolean dshAutoConnect = true;
    public String screenCommentSource = "auto"; // auto | local | dsh
    public boolean screenCommentEnabled = false;
    public String screenCommentPrompt = "";
    public boolean screenCommentAskText = false;
    public static final String DEFAULT_SCREEN_COMMENT_PROMPT =
            "帮我看看这张屏幕截图，用桌宠身份自然吐槽或关心一句，1-2 句话。"
                    + "不要逐条描述屏幕，不要编造截图里看不到的内容。";
    public int screenCommentIntervalMin = 15;
    public long lastScreenCommentAt = 0;
    public String dshMode = "precise"; // precise only
    public String dshScope = "local"; // local | lan
    public String dshUrl = "";
    public boolean dshBadge = true;
    public boolean dshHoldTerminal = false;
    public boolean dshActionLink = true;
    public String dshActionThink = "";
    public String dshActionBusy = "";
    public String dshActionTidy = "";
    public String dshActionWait = "";
    public String dshActionOk = "";
    public String dshActionError = "";

    public int affection = 0;
    public int interactions = 0;
    public int chats = 0;
    public int gameBest = 0;
    public int riceBest = 0;
    public String lastSaid = "";
    public boolean onboarded = false;

    public static final class DshSource {
        public String url = "";
        public String note = "";
        public long lastSeen = 0;
        public DshSource() {}
        public DshSource(String url, String note) {
            this.url = url == null ? "" : url;
            this.note = note == null ? "" : note;
            this.lastSeen = System.currentTimeMillis();
        }
    }

    public final List<DshSource> dshSources = new ArrayList<>();
    public final List<PetSpec> pets = new ArrayList<>();
    public String selectedPet = "main";

    public static final class PetSpec {
        public String id;
        public String name;
        public boolean balance;
        public boolean whisper;
        public String corner;
        public int marginX;
        public int marginY;
        public float x = -1;
        public float y = -1;
        public long companionMs = 0;
        public int sizeDp = 0;
        public boolean usePersona = false;
        public String persona = "";
        public String personality = "温柔";
        public String customPersonality = "";
        public boolean active = true;
        public boolean dshStatus = true;
        public int affection = 0;
        public int emoJoy = 0;
        public int emoAnger = 0;
        public int emoSad = 0;
        public int emoSurprise = 0;
        public int emoDisgust = 0;
        public int emoUnease = 0;
        public long emoAt = 0;
        public float emotionSens = 1.0f;
        public String emotionTaboos = "";
        public int mood = 0;
        public long moodDay = 0;
        public int emoResidual = -1;
        public int emoResidualValue = 0;
        public int interactions = 0;
        public int chats = 0;
        public int gameBest = 0;
        public int riceBest = 0;
        public long lastFeedAt = 0;
        public long lastTouchAt = 0;
        public long lastDragAt = 0;
        public long lastGreetingDay = 0;
        public long lastSeenDay = 0;
        public long angryUntil = 0;
        public int feedBadCount = 0;
        public int clickBurst = 0;
        public long clickBurstAt = 0;
        public long lastDirectPenaltyAt = 0;
        public long lastPraiseAt = 0;
        public long lastInsultAt = 0;
        public long lastAiBonusAt = 0;
        public long affectionDayKey = 0;
        public int affectionDayGain = 0;
        public long affectionHourKey = 0;
        public int affectionHourGain = 0;
        public String likedFoods = "";
        public String dislikedFoods = "";
        public long feedDayKey = 0;
        public int feedDayGain = 0;
        public int hunger = -1;
        public int gamePoints = -1;
        public long gameDayKey = 0;
        public int gameDayGain = 0;
        public int gameGamesToday = 0;
        public long hungerAt = 0;
        public long hungerZeroAt = 0;

        public PetSpec() {}

        public PetSpec(String id, String name, boolean balance, boolean whisper,
                       String corner, int marginX, int marginY) {
            this.id = id;
            this.name = name;
            this.balance = balance;
            this.whisper = whisper;
            this.corner = corner;
            this.marginX = marginX;
            this.marginY = marginY;
        }

        JSONObject toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("id", id);
                o.put("name", name);
                o.put("balance", balance);
                o.put("whisper", whisper);
                o.put("corner", corner);
                o.put("marginX", marginX);
                o.put("marginY", marginY);
                o.put("x", (double) x);
                o.put("y", (double) y);
                o.put("companionMs", companionMs);
                o.put("sizeDp", sizeDp);
                o.put("usePersona", usePersona);
                o.put("persona", persona);
            o.put("personality", personality);
            o.put("customPersonality", customPersonality);
                o.put("active", active);
                o.put("dshStatus", dshStatus);
                o.put("affection", affection);
            o.put("emoJoy", emoJoy);
            o.put("emoAnger", emoAnger);
            o.put("emoSad", emoSad);
            o.put("emoSurprise", emoSurprise);
            o.put("emoDisgust", emoDisgust);
            o.put("emoUnease", emoUnease);
            o.put("emoAt", emoAt);
            o.put("emotionSens", emotionSens);
            o.put("emotionTaboos", emotionTaboos);
            o.put("mood", mood);
            o.put("moodDay", moodDay);
            o.put("emoResidual", emoResidual);
            o.put("emoResidualValue", emoResidualValue);
                o.put("interactions", interactions);
                o.put("chats", chats);
                o.put("gameBest", gameBest);
                o.put("riceBest", riceBest);
                o.put("lastFeedAt", lastFeedAt);
                o.put("lastTouchAt", lastTouchAt);
                o.put("lastDragAt", lastDragAt);
                o.put("lastGreetingDay", lastGreetingDay);
                o.put("lastSeenDay", lastSeenDay);
                o.put("angryUntil", angryUntil);
                o.put("feedBadCount", feedBadCount);
                o.put("clickBurst", clickBurst);
                o.put("clickBurstAt", clickBurstAt);
                o.put("lastDirectPenaltyAt", lastDirectPenaltyAt);
                o.put("lastPraiseAt", lastPraiseAt);
                o.put("lastInsultAt", lastInsultAt);
                o.put("lastAiBonusAt", lastAiBonusAt);
                o.put("affectionDayKey", affectionDayKey);
                o.put("affectionDayGain", affectionDayGain);
                o.put("affectionHourKey", affectionHourKey);
                o.put("affectionHourGain", affectionHourGain);
                o.put("likedFoods", likedFoods);
                o.put("dislikedFoods", dislikedFoods);
                o.put("feedDayKey", feedDayKey);
                o.put("feedDayGain", feedDayGain);
                o.put("hunger", hunger);
                o.put("gamePoints", gamePoints);
                o.put("gameDayKey", gameDayKey);
                o.put("gameDayGain", gameDayGain);
                o.put("gameGamesToday", gameGamesToday);
                o.put("hungerAt", hungerAt);
                o.put("hungerZeroAt", hungerZeroAt);
            } catch (Throwable ignored) {}
            return o;
        }

        static PetSpec fromJson(JSONObject o) {
            PetSpec p = new PetSpec();
            p.id = o.optString("id", "main");
            p.name = o.optString("name", "蓝毛小女仆");
            p.balance = o.optBoolean("balance", true);
            p.whisper = o.optBoolean("whisper", true);
            p.corner = o.optString("corner", "top-right");
            p.marginX = o.optInt("marginX", 16);
            p.marginY = o.optInt("marginY", 150);
            p.x = (float) o.optDouble("x", -1);
            p.y = (float) o.optDouble("y", -1);
            p.companionMs = o.optLong("companionMs", 0);
            p.sizeDp = o.optInt("sizeDp", 0);
            p.usePersona = o.optBoolean("usePersona", false);
            p.persona = o.optString("persona", "");
            p.personality = Personality.normalize(o.optString("personality", "温柔"));
            p.customPersonality = o.optString("customPersonality", "");
            p.active = o.optBoolean("active", true);
            p.dshStatus = o.optBoolean("dshStatus", true);
            p.affection = o.optInt("affection", 0);
            p.emoJoy = o.optInt("emoJoy", 0);
            p.emoAnger = o.optInt("emoAnger", 0);
            p.emoSad = o.optInt("emoSad", 0);
            p.emoSurprise = o.optInt("emoSurprise", 0);
            p.emoDisgust = o.optInt("emoDisgust", 0);
            p.emoUnease = o.optInt("emoUnease", 0);
            p.emoAt = o.optLong("emoAt", 0);
            p.emotionSens = (float) o.optDouble("emotionSens", 1.0);
            p.emotionTaboos = o.optString("emotionTaboos", "");
            p.mood = o.optInt("mood", 0);
            p.moodDay = o.optLong("moodDay", 0);
            p.emoResidual = o.optInt("emoResidual", -1);
            p.emoResidualValue = o.optInt("emoResidualValue", 0);
            p.interactions = o.optInt("interactions", 0);
            p.chats = o.optInt("chats", 0);
            p.gameBest = o.optInt("gameBest", 0);
            p.riceBest = o.optInt("riceBest", 0);
            p.lastFeedAt = o.optLong("lastFeedAt", 0);
            p.lastTouchAt = o.optLong("lastTouchAt", 0);
            p.lastDragAt = o.optLong("lastDragAt", 0);
            p.lastGreetingDay = o.optLong("lastGreetingDay", 0);
            p.lastSeenDay = o.optLong("lastSeenDay", 0);
            p.angryUntil = o.optLong("angryUntil", 0);
            p.feedBadCount = o.optInt("feedBadCount", 0);
            p.clickBurst = o.optInt("clickBurst", 0);
            p.clickBurstAt = o.optLong("clickBurstAt", 0);
            p.lastDirectPenaltyAt = o.optLong("lastDirectPenaltyAt", 0);
            p.lastPraiseAt = o.optLong("lastPraiseAt", 0);
            p.lastInsultAt = o.optLong("lastInsultAt", 0);
            p.lastAiBonusAt = o.optLong("lastAiBonusAt", 0);
            p.affectionDayKey = o.optLong("affectionDayKey", 0);
            p.affectionDayGain = o.optInt("affectionDayGain", 0);
            p.affectionHourKey = o.optLong("affectionHourKey", 0);
            p.affectionHourGain = o.optInt("affectionHourGain", 0);
            p.likedFoods = o.optString("likedFoods", "");
            p.dislikedFoods = o.optString("dislikedFoods", "");
            p.feedDayKey = o.optLong("feedDayKey", 0);
            p.feedDayGain = o.optInt("feedDayGain", 0);
            p.hunger = o.optInt("hunger", -1);
            p.gamePoints = o.optInt("gamePoints", -1);
            p.gameDayKey = o.optLong("gameDayKey", 0);
            p.gameDayGain = o.optInt("gameDayGain", 0);
            p.gameGamesToday = o.optInt("gameGamesToday", 0);
            p.hungerAt = o.optLong("hungerAt", 0);
            p.hungerZeroAt = o.optLong("hungerZeroAt", 0);
            p.affection = Math.max(-100, Math.min(100, p.affection));
            if ("蓝毛小鲸鱼娘".equals(p.name)) p.name = "蓝毛小女仆";
            else if (p.name != null && p.name.startsWith("小鲸鱼娘 ")) p.name = "小女仆 " + p.name.substring(4);
            return p;
        }
    }

    private SettingsStore(Context c) {
        ctx = c.getApplicationContext();
        sp = ctx.getSharedPreferences("dsh_pet_settings", Context.MODE_PRIVATE);
        load();
    }

    public static synchronized SettingsStore get(Context c) {
        if (inst == null) inst = new SettingsStore(c);
        return inst;
    }

    public static synchronized SettingsStore get() {
        return inst;
    }

    private void load() {
        boolean freshInstall = sp.getAll().isEmpty();
        enabled = sp.getBoolean("enabled", true);
        sizeDp = sp.getInt("sizeDp", 132);
        alpha = sp.getInt("alpha", 255);
        passthrough = sp.getBoolean("passthrough", false);
        randomActions = sp.getBoolean("randomActions", true);
        whisperEnabled = sp.getBoolean("whisperEnabled", true);
        whisperSec = sp.getInt("whisperSec", 300);
        balanceAuto = sp.getBoolean("balanceAuto", true);
        balanceSec = sp.getInt("balanceSec", 1800);
        foregroundSense = sp.getBoolean("foregroundSense", false);
        foregroundVaried = sp.getBoolean("foregroundVaried", true);
        foregroundAi = sp.getBoolean("foregroundAi", false);
        foregroundBlockSystem = sp.getBoolean("foregroundBlockSystem", true);
        foregroundBlockList = sp.getString("foregroundBlockList", "");
        notifications = sp.getBoolean("notifications", true);
        clickSoundEnabled = sp.getBoolean("clickSoundEnabled", true);
        affectionSystem = sp.getBoolean("affectionSystem", false);
        freeBannerDismissed = sp.getBoolean("freeBannerDismissed", false);
        reducedMotion = sp.getBoolean("reducedMotion", false);
        roamDebug = sp.getBoolean("roamDebug", false);
        ttsEnabled = sp.getBoolean("ttsEnabled", false);
        ttsAutoChat = sp.getBoolean("ttsAutoChat", false);
        ttsAutoWhisper = sp.getBoolean("ttsAutoWhisper", false);
        ttsBase = sp.getString("ttsBase", "https://api.xiaomimimo.com/v1");
        ttsKey = sp.getString("ttsKey", "");
        ttsModel = sp.getString("ttsModel", "mimo-v2.5-tts");
        if ("mimo-v2.5-tts-voicedesign".equals(ttsModel)) ttsSinging = false;
        ttsVoice = sp.getString("ttsVoice", "冰糖");
        ttsStyle = sp.getString("ttsStyle", "自然、温柔、带点俏皮，像小女仆在主人耳边说话");
        ttsVoiceDesign = sp.getString("ttsVoiceDesign", "年轻温柔的女声，音色清亮，略带笑意，语速自然");
        ttsAffectEnabled = sp.getBoolean("ttsAffectEnabled", true);
        if (ttsStyle != null) ttsStyle = ttsStyle.replace("鲸鱼娘", "小女仆");
        ttsEngine = sp.getString("ttsEngine", "mimo");
        ttsSinging = sp.getBoolean("ttsSinging", false);
        affectionAiJudge = sp.getBoolean("affectionAiJudge", false);
        emotionEnabled = sp.getBoolean("emotionEnabled", false);
        emotionP1Enabled = sp.getBoolean("emotionP1Enabled", false);
        if (freshInstall) {
            affectionSystem = false;
            emotionEnabled = false;
            emotionP1Enabled = false;
            foregroundAi = false;
        }
        emotionJudgeMode = sp.getString("emotionJudgeMode", "local");
        emotionAffectWhisper = sp.getBoolean("emotionAffectWhisper", true);
        hideEmotionUi = sp.getBoolean("hideEmotionUi", false);
        costHitPerM = sp.getFloat("costHitPerM", 0f);
        costMissPerM = sp.getFloat("costMissPerM", 0f);
        costOutputPerM = sp.getFloat("costOutputPerM", 0f);
        costPeakHit = sp.getFloat("costPeakHit", 0f);
        costPeakMiss = sp.getFloat("costPeakMiss", 0f);
        costPeakOut = sp.getFloat("costPeakOut", 0f);
        costOffHit = sp.getFloat("costOffHit", 0f);
        costOffMiss = sp.getFloat("costOffMiss", 0f);
        costOffOut = sp.getFloat("costOffOut", 0f);
        pricePeakStart = sp.getString("pricePeakStart", "08:30");
        pricePeakEnd = sp.getString("pricePeakEnd", "00:30");
        priceTimeZone = sp.getString("priceTimeZone", "Asia/Shanghai");
        priceSyncUrl = sp.getString("priceSyncUrl", "");
        priceUpdatedAt = sp.getLong("priceUpdatedAt", 0);
        affectionJudgeMode = sp.getString("affectionJudgeMode", affectionAiJudge ? "ai" : "local");
        roamGuarantee = sp.getBoolean("roamGuarantee", true);
        walkMirrorFix = sp.getBoolean("walkMirrorFix", true);
        lowPerfMode = sp.getBoolean("lowPerfMode", false);
        lockLine = sp.getBoolean("lockLine", false);
        lastLockLineAt = sp.getLong("lastLockLineAt", 0);
        showOnAod = sp.getBoolean("showOnAod", false);
        dragStashEnabled = sp.getBoolean("dragStashEnabled", false);
        nekoEnabled = sp.getBoolean("nekoEnabled", false);
        showPetInChat = sp.getBoolean("showPetInChat", false);
        chatSplitEnabled = sp.getBoolean("chatSplitEnabled", true);
        chatSplitDelayMs = sp.getInt("chatSplitDelayMs", 650);
        chatTypingEnabled = sp.getBoolean("chatTypingEnabled", true);
        chatImageCooldown = sp.getBoolean("chatImageCooldown", true);
        chatImageSeparate = sp.getBoolean("chatImageSeparate", true);
        soulMemoryEnabled = sp.getBoolean("soulMemoryEnabled", false);
        hungerEnabled = sp.getBoolean("hungerEnabled", false);
        doubleTapChat = sp.getBoolean("doubleTapChat", true);
        longPressChat = sp.getBoolean("longPressChat", false);
        hideOnCall = sp.getBoolean("hideOnCall", true);
        disableAutoMove = sp.getBoolean("disableAutoMove", false);

        gravity = sp.getFloat("gravity", 1400f);
        restitution = sp.getFloat("restitution", 0.78f);
        friction = sp.getFloat("friction", 2.5f);
        throwPower = sp.getFloat("throwPower", 1f);
        ceilingBounce = sp.getBoolean("ceilingBounce", true);
        collision = sp.getBoolean("collision", false);

        apiBase = sp.getString("apiBase", "https://api.deepseek.com/v1");
        apiKey = sp.getString("apiKey", "");
        model = sp.getString("model", "deepseek-chat");
        deepThink = sp.getBoolean("deepThink", false);
        thinkLevel = sp.getInt("thinkLevel", 1);
        contextCompress = sp.getBoolean("contextCompress", true);
        webSearchEnabled = sp.getBoolean("webSearchEnabled", false);
        dailyBriefEnabled = sp.getBoolean("dailyBriefEnabled", false);
        webSearchKey = sp.getString("webSearchKey", "");
        webSearchBase = sp.getString("webSearchBase", "https://api.tavily.com/search");
        touchIntervalMs = sp.getInt("touchIntervalMs", 100);
        persona = sp.getString("persona", PetConfig.get(ctx).persona);
        memoryRounds = sp.getInt("memoryRounds", 5);
        chatImage = sp.getBoolean("chatImage", true);
        chatImageLimit = sp.getInt("chatImageLimit", 10);
        whisperImage = sp.getBoolean("whisperImage", true);

        balanceUrl = sp.getString("balanceUrl", "https://api.deepseek.com/user/balance");
        balanceKey = sp.getString("balanceKey", "");
        fullBalance = sp.getString("fullBalance", "20");

        dshSync = sp.getBoolean("dshSync", true);
        dshChatEnabled = sp.getBoolean("dshChatEnabled", false);
        dshChatUrl = sp.getString("dshChatUrl", "http://127.0.0.1:3921");
        dshChatScope = sp.getString("dshChatScope", "local");
        dshChatMode = sp.getString("dshChatMode", "full");
        dshAutoConnect = sp.getBoolean("dshAutoConnect", true);
        screenCommentSource = sp.getString("screenCommentSource", "auto");
        screenCommentEnabled = sp.getBoolean("screenCommentEnabled", false);
        screenCommentPrompt = sp.getString("screenCommentPrompt", "");
        screenCommentAskText = sp.getBoolean("screenCommentAskText", false);
        screenCommentIntervalMin = sp.getInt("screenCommentIntervalMin", 15);
        lastScreenCommentAt = sp.getLong("lastScreenCommentAt", 0);
        dshMode = sp.getString("dshMode", "precise");
        if (!"precise".equals(dshMode)) dshMode = "precise";
        dshScope = sp.getString("dshScope", "local");
        dshUrl = sp.getString("dshUrl", "http://127.0.0.1:3921/pet-state");
        dshBadge = sp.getBoolean("dshBadge", true);
        dshHoldTerminal = sp.getBoolean("dshHoldTerminal", false);
        dshActionLink = sp.getBoolean("dshActionLink", true);
        dshActionThink = sp.getString("dshActionThink", "");
        dshActionBusy = sp.getString("dshActionBusy", "");
        dshActionTidy = sp.getString("dshActionTidy", "");
        dshActionWait = sp.getString("dshActionWait", "");
        dshActionOk = sp.getString("dshActionOk", "");
        dshActionError = sp.getString("dshActionError", "");

        affection = sp.getInt("affection", 0);
        interactions = sp.getInt("interactions", 0);
        chats = sp.getInt("chats", 0);
        gameBest = sp.getInt("gameBest", 0);
        riceBest = sp.getInt("riceBest", 0);
        lastSaid = sp.getString("lastSaid", "");
        onboarded = sp.getBoolean("onboarded", false);
        selectedPet = sp.getString("selectedPet", "main");

        pets.clear();
        String raw = sp.getString("pets", "");
        if (raw != null && raw.length() > 2) {
            try {
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    pets.add(PetSpec.fromJson(arr.getJSONObject(i)));
                }
            } catch (Throwable ignored) {}
        }
        if (pets.isEmpty()) {
            pets.add(new PetSpec("main", "蓝毛小女仆", true, true, "top-right", 16, 150));
            selectedPet = "main";
        }
        if (getPet(selectedPet) == null) selectedPet = pets.get(0).id;
    }

    public synchronized void save() {
        SharedPreferences.Editor e = sp.edit();
        e.putBoolean("enabled", enabled);
        e.putInt("sizeDp", sizeDp);
        e.putInt("alpha", alpha);
        e.putBoolean("passthrough", passthrough);
        e.putBoolean("randomActions", randomActions);
        e.putBoolean("whisperEnabled", whisperEnabled);
        e.putInt("whisperSec", whisperSec);
        e.putBoolean("balanceAuto", balanceAuto);
        e.putInt("balanceSec", balanceSec);
        e.putBoolean("foregroundSense", foregroundSense);
        e.putBoolean("foregroundVaried", foregroundVaried);
        e.putBoolean("foregroundAi", foregroundAi);
        e.putBoolean("foregroundBlockSystem", foregroundBlockSystem);
        e.putString("foregroundBlockList", foregroundBlockList);
        e.putBoolean("notifications", notifications);
        e.putBoolean("clickSoundEnabled", clickSoundEnabled);
        e.putBoolean("affectionSystem", affectionSystem);
        e.putBoolean("freeBannerDismissed", freeBannerDismissed);
        e.putBoolean("reducedMotion", reducedMotion);
        e.putBoolean("roamDebug", roamDebug);
        e.putBoolean("ttsEnabled", ttsEnabled);
        e.putBoolean("ttsAutoChat", ttsAutoChat);
        e.putBoolean("ttsAutoWhisper", ttsAutoWhisper);
        e.putString("ttsBase", ttsBase);
        e.putString("ttsKey", ttsKey);
        e.putString("ttsModel", ttsModel);
        e.putString("ttsVoice", ttsVoice);
        e.putString("ttsStyle", ttsStyle);
        e.putString("ttsVoiceDesign", ttsVoiceDesign);
        e.putBoolean("ttsAffectEnabled", ttsAffectEnabled);
        e.putString("ttsEngine", ttsEngine);
        e.putBoolean("ttsSinging", ttsSinging);
        e.putBoolean("affectionAiJudge", affectionAiJudge);
        e.putBoolean("emotionEnabled", emotionEnabled);
        e.putBoolean("emotionP1Enabled", emotionP1Enabled);
        e.putString("emotionJudgeMode", emotionJudgeMode);
        e.putBoolean("emotionAffectWhisper", emotionAffectWhisper);
        e.putBoolean("hideEmotionUi", hideEmotionUi);
        e.putFloat("costHitPerM", costHitPerM);
        e.putFloat("costMissPerM", costMissPerM);
        e.putFloat("costOutputPerM", costOutputPerM);
        e.putFloat("costPeakHit", costPeakHit);
        e.putFloat("costPeakMiss", costPeakMiss);
        e.putFloat("costPeakOut", costPeakOut);
        e.putFloat("costOffHit", costOffHit);
        e.putFloat("costOffMiss", costOffMiss);
        e.putFloat("costOffOut", costOffOut);
        e.putString("pricePeakStart", pricePeakStart);
        e.putString("pricePeakEnd", pricePeakEnd);
        e.putString("priceTimeZone", priceTimeZone);
        e.putString("priceSyncUrl", priceSyncUrl);
        e.putLong("priceUpdatedAt", priceUpdatedAt);
        e.putString("affectionJudgeMode", affectionJudgeMode);
        e.putBoolean("roamGuarantee", roamGuarantee);
        e.putBoolean("walkMirrorFix", walkMirrorFix);
        e.putBoolean("lowPerfMode", lowPerfMode);
        e.putBoolean("lockLine", lockLine);
        e.putLong("lastLockLineAt", lastLockLineAt);
        e.putBoolean("showOnAod", showOnAod);
        e.putBoolean("dragStashEnabled", dragStashEnabled);
        e.putBoolean("nekoEnabled", nekoEnabled);
        e.putBoolean("showPetInChat", showPetInChat);
        e.putBoolean("chatSplitEnabled", chatSplitEnabled);
        e.putInt("chatSplitDelayMs", chatSplitDelayMs);
        e.putBoolean("chatTypingEnabled", chatTypingEnabled);
        e.putBoolean("chatImageCooldown", chatImageCooldown);
        e.putBoolean("chatImageSeparate", chatImageSeparate);
        e.putBoolean("soulMemoryEnabled", soulMemoryEnabled);
        e.putBoolean("hungerEnabled", hungerEnabled);
        e.putBoolean("doubleTapChat", doubleTapChat);
        e.putBoolean("longPressChat", longPressChat);
        e.putBoolean("hideOnCall", hideOnCall);
        e.putBoolean("disableAutoMove", disableAutoMove);

        e.putFloat("gravity", gravity);
        e.putFloat("restitution", restitution);
        e.putFloat("friction", friction);
        e.putFloat("throwPower", throwPower);
        e.putBoolean("ceilingBounce", ceilingBounce);
        e.putBoolean("collision", collision);

        e.putString("apiBase", apiBase);
        e.putString("apiKey", apiKey);
        e.putString("model", model);
        e.putBoolean("deepThink", deepThink);
        e.putInt("thinkLevel", thinkLevel);
        e.putBoolean("contextCompress", contextCompress);
        e.putBoolean("webSearchEnabled", webSearchEnabled);
        e.putBoolean("dailyBriefEnabled", dailyBriefEnabled);
        e.putString("webSearchKey", webSearchKey);
        e.putString("webSearchBase", webSearchBase);
        e.putInt("touchIntervalMs", touchIntervalMs);
        e.putString("persona", persona);
        e.putInt("memoryRounds", memoryRounds);
        e.putBoolean("chatImage", chatImage);
        e.putInt("chatImageLimit", chatImageLimit);
        e.putBoolean("whisperImage", whisperImage);

        e.putString("balanceUrl", balanceUrl);
        e.putString("balanceKey", balanceKey);
        e.putString("fullBalance", fullBalance);

        e.putBoolean("dshSync", dshSync);
        e.putBoolean("dshChatEnabled", dshChatEnabled);
        e.putString("dshChatUrl", dshChatUrl);
        e.putString("dshChatScope", dshChatScope);
        e.putString("dshChatMode", dshChatMode);
        e.putBoolean("dshAutoConnect", dshAutoConnect);
        e.putString("screenCommentSource", screenCommentSource);
        e.putBoolean("screenCommentEnabled", screenCommentEnabled);
        e.putString("screenCommentPrompt", screenCommentPrompt);
        e.putBoolean("screenCommentAskText", screenCommentAskText);
        e.putInt("screenCommentIntervalMin", screenCommentIntervalMin);
        e.putLong("lastScreenCommentAt", lastScreenCommentAt);
        e.putString("dshMode", dshMode);
        e.putString("dshScope", dshScope);
        e.putString("dshUrl", dshUrl);
        JSONArray srcs = new JSONArray();
        for (DshSource src : dshSources) {
            JSONObject o = new JSONObject();
            try {
                o.put("url", src.url);
                o.put("note", src.note);
                o.put("lastSeen", src.lastSeen);
            } catch (Throwable ignored) {}
            srcs.put(o);
        }
        e.putString("dshSources", srcs.toString());
        e.putBoolean("dshBadge", dshBadge);
        e.putBoolean("dshHoldTerminal", dshHoldTerminal);
        e.putBoolean("dshActionLink", dshActionLink);
        e.putString("dshActionThink", dshActionThink);
        e.putString("dshActionBusy", dshActionBusy);
        e.putString("dshActionTidy", dshActionTidy);
        e.putString("dshActionWait", dshActionWait);
        e.putString("dshActionOk", dshActionOk);
        e.putString("dshActionError", dshActionError);

        e.putInt("affection", affection);
        e.putInt("interactions", interactions);
        e.putInt("chats", chats);
        e.putInt("gameBest", gameBest);
        e.putInt("riceBest", riceBest);
        e.putString("lastSaid", lastSaid);
        e.putBoolean("onboarded", onboarded);
        e.putString("selectedPet", selectedPet);

        JSONArray arr = new JSONArray();
        for (PetSpec p : pets) arr.put(p.toJson());
        e.putString("pets", arr.toString());
        e.apply();
    }

    public void resetAll() {
        sp.edit().clear().apply();
        inst = null;
        inst = new SettingsStore(ctx);
    }

    public boolean foregroundBlocked(String pkg) {
        if (pkg == null || pkg.isEmpty()) return true;
        if (pkg.equals("io.dsh.pet.ai")) return true;
        if (pkg.startsWith("com.android.systemui") || pkg.equals("android")
                || pkg.contains("inputmethod")) return true;
        String list = foregroundBlockList == null ? "" : foregroundBlockList;
        for (String line : list.split("[,\n;]+")) {
            String p = line.trim();
            if (!p.isEmpty() && (pkg.equals(p) || pkg.startsWith(p + "."))) return true;
        }
        return false;
    }

    public DshSource findDshSource(String url) {
        String u = url == null ? "" : url.trim();
        for (DshSource s : dshSources) if (s.url.equals(u)) return s;
        return null;
    }

    public void rememberDshSource(String url, String note) {
        String u = url == null ? "" : url.trim();
        if (u.isEmpty()) return;
        DshSource src = findDshSource(u);
        if (src == null) {
            src = new DshSource(u, note == null ? "" : note);
            dshSources.add(src);
        } else {
            src.lastSeen = System.currentTimeMillis();
            if (note != null && !note.trim().isEmpty()) src.note = note.trim();
        }
    }

    public void removeDshSource(String url) {
        String u = url == null ? "" : url.trim();
        dshSources.removeIf(s -> s.url.equals(u));
    }

    public PetSpec getPet(String id) {
        for (PetSpec p : pets) if (p.id.equals(id)) return p;
        return null;
    }

    public PetSpec primary() {
        PetSpec p = getPet(selectedPet);
        return p != null ? p : pets.get(0);
    }

    public synchronized PetSpec addPet() {
        if (pets.size() >= 3) return null;
        int n = 2;
        while (getPet("pet" + n) != null) n++;
        String id = "pet" + n;
        String[] corners = {"top-left", "bottom-right", "bottom-left"};
        PetSpec p = new PetSpec(id, "小女仆 " + n, true, true,
                corners[(n - 2) % corners.length], 16, 160);
        pets.add(p);
        save();
        return p;
    }

    public synchronized boolean removePet(String id) {
        if (pets.size() <= 1) return false;
        PetSpec p = getPet(id);
        if (p == null) return false;
        pets.remove(p);
        if (selectedPet.equals(id)) selectedPet = pets.get(0).id;
        save();
        return true;
    }

    public synchronized void setPos(String id, float x, float y) {
        PetSpec p = getPet(id);
        if (p != null) {
            p.x = x;
            p.y = y;
            save();
        }
    }

    public synchronized void bumpInteraction() {
        interactions++;
        save();
    }

    public synchronized void bumpChat() {
        chats++;
        save();
    }

    /** 状态 → 动作名；空串 = 默认工作状态动画，__none__ = 不播。 */
    public String dshActionFor(String pose) {
        String p = pose == null ? "" : pose;
        switch (p) {
            case "think": case "thinking": return dshActionThink == null ? "" : dshActionThink;
            case "busy": case "working": case "work": return dshActionBusy == null ? "" : dshActionBusy;
            case "tidy": case "result": return dshActionTidy == null ? "" : dshActionTidy;
            case "wait": case "waiting": return dshActionWait == null ? "" : dshActionWait;
            case "ok": case "success": return dshActionOk == null ? "" : dshActionOk;
            case "error": return dshActionError == null ? "" : dshActionError;
            default: return "";
        }
    }

    public void setDshActionFor(String pose, String action) {
        String p = pose == null ? "" : pose;
        switch (p) {
            case "think": case "thinking": dshActionThink = action; break;
            case "busy": case "working": case "work": dshActionBusy = action; break;
            case "tidy": case "result": dshActionTidy = action; break;
            case "wait": case "waiting": dshActionWait = action; break;
            case "ok": case "success": dshActionOk = action; break;
            case "error": dshActionError = action; break;
            default: break;
        }
        save();
    }

    public String effectiveBalanceKey() {
        return (balanceKey == null || balanceKey.trim().isEmpty()) ? apiKey : balanceKey.trim();
    }

    public String effectivePersona() {
        return (persona == null || persona.trim().isEmpty()) ? PetConfig.get(ctx).persona : persona;
    }
}
