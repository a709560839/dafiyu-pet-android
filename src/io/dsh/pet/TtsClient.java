package io.dsh.pet;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.media.MediaPlayer;
import android.speech.tts.TextToSpeech;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.Locale;

/** MiMo-V2.5-TTS：用 chat/completions + audio 参数生成 WAV 并播放。 */
public final class TtsClient {
    public interface Callback { void onResult(boolean ok, String msg); }
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static MediaPlayer player;
    private static TextToSpeech systemTts;
    private static AudioTrack audioTrack;

    private TtsClient() {}

    public static void speak(final Context ctx, final String text, final Callback cb) {
        speak(ctx, null, text, cb, false);
    }

    public static void speak(final Context ctx, final String petId, final String text, final Callback cb) {
        speak(ctx, petId, text, cb, false);
    }

    public static void speak(final Context ctx, final String petId, final String text, final Callback cb,
                             final boolean sing) {
        speak(ctx, petId, text, cb, sing, true);
    }

    public static void speak(final Context ctx, final String petId, final String text, final Callback cb,
                             final boolean sing, final boolean allowEmotion) {
        final Context app = ctx.getApplicationContext();
        final SettingsStore s = SettingsStore.get(app);
        if (!s.ttsEnabled) { post(cb, false, "语音生成未开启"); return; }
        if (text == null || text.trim().isEmpty()) { post(cb, false, "没有可朗读的文本"); return; }
        if ("system".equals(s.ttsEngine)) {
            TokenStats.voice(app, TokenStats.TTS_SYSTEM, text.length());
            TtsDebug.log("系统 TTS 请求 text=" + TtsDebug.shortText(text));
            speakSystem(app, text, cb);
            return;
        }
        final String key = s.ttsKey == null ? "" : s.ttsKey.trim();
        if (key.isEmpty()) { post(cb, false, "还没有填 MiMo API Key"); return; }
        stop();
        final long started = System.currentTimeMillis();
        TokenStats.voice(app, TokenStats.TTS_MIMO, text.length());
        boolean designLog = "mimo-v2.5-tts-voicedesign".equals(s.ttsModel);
        TtsDebug.log("MiMo 请求 model=" + s.ttsModel
                + (designLog ? " voice=文本设计" : " voice=" + s.ttsVoice)
                + " singing=" + (designLog ? "不支持" : String.valueOf(sing))
                + " text=" + TtsDebug.shortText(text));
        new Thread(() -> {
            String err = null;
            File wav = null;
            try {
                JSONObject body = new JSONObject();
                body.put("model", s.ttsModel == null || s.ttsModel.trim().isEmpty() ? "mimo-v2.5-tts" : s.ttsModel.trim());
                JSONArray messages = new JSONArray();
                SettingsStore.PetSpec pet = petId == null ? s.primary() : s.getPet(petId);
                String style = s.ttsStyle == null ? "" : s.ttsStyle.trim();
                boolean design = "mimo-v2.5-tts-voicedesign".equals(s.ttsModel);
                boolean singing = sing && s.ttsSinging && !design;
                if (singing) {
                    style = "用自然、有旋律的唱歌方式演唱，中文咬字清楚，不要念标签";
                } else if (pet != null) {
                    StringBuilder sb = new StringBuilder();
                    sb.append(Personality.tts(pet.personality, pet.customPersonality));
                    if (s.ttsAffectEnabled && s.affectionSystem) {
                        String tier = Affection.ttsInstruction(pet.affection);
                        if (!s.emotionEnabled && pet.angryUntil > System.currentTimeMillis()) {
                            tier = "同时用不耐烦、冷淡的语气";
                        }
                        sb.append("；当前好感：").append(tier);
                    }
                    if (s.ttsAffectEnabled && s.emotionEnabled && allowEmotion) {
                        sb.append("；即时情绪：").append(Emotion.tts(pet));
                        if (s.emotionP1Enabled) sb.append("；今日心境：").append(Emotion.moodName(pet));
                    }
                    if (!style.isEmpty()) sb.append("；额外要求：").append(style);
                    style = sb.toString();
                }
                if (design) {
                    String voice = s.ttsVoiceDesign == null ? "" : s.ttsVoiceDesign.trim();
                    if (voice.isEmpty()) voice = SettingsStore.DEFAULT_TTS_VOICE_DESIGN;
                    style = voice + (style.isEmpty() ? "" : "；表演要求：" + style);
                }
                if (!style.isEmpty()) {
                    JSONObject u = new JSONObject();
                    u.put("role", "user");
                    u.put("content", style);
                    messages.put(u);
                }
                JSONObject a = new JSONObject();
                a.put("role", "assistant");
                a.put("content", (singing ? "(唱歌)" : "") + text.trim());
                messages.put(a);
                body.put("messages", messages);
                JSONObject audio = new JSONObject();
                audio.put("format", "pcm16");
                if (!design) {
                    audio.put("voice", s.ttsVoice == null || s.ttsVoice.isEmpty() ? "冰糖" : s.ttsVoice);
                }
                body.put("audio", audio);
                body.put("stream", true);

                String base = s.ttsBase == null || s.ttsBase.trim().isEmpty()
                        ? "https://api.xiaomimimo.com/v1" : s.ttsBase.trim();
                if (base.endsWith("/")) base = base.substring(0, base.length() - 1);
                String endpoint = base.endsWith("/chat/completions") ? base : base + "/chat/completions";
                HttpURLConnection c = (HttpURLConnection) new URL(endpoint).openConnection();
                c.setRequestMethod("POST");
                c.setConnectTimeout(15000);
                c.setReadTimeout(60000);
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                c.setRequestProperty("api-key", key);
                c.setRequestProperty("Authorization", "Bearer " + key);
                byte[] data = body.toString().getBytes(StandardCharsets.UTF_8);
                c.setFixedLengthStreamingMode(data.length);
                try (OutputStream os = c.getOutputStream()) { os.write(data); }
                int code = c.getResponseCode();
                if (code < 200 || code >= 300) {
                    err = "MiMo TTS HTTP " + code + "：" + shortErr(read(c.getErrorStream()));
                } else {
                    boolean first = true;
                    boolean got = false;
                    BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8));
                    String line;
                    while ((line = br.readLine()) != null) {
                        if (!line.startsWith("data:")) continue;
                        String payload = line.substring(5).trim();
                        if (payload.isEmpty() || "[DONE]".equals(payload)) continue;
                        try {
                            JSONObject o = new JSONObject(payload);
                            JSONObject usage = o.optJSONObject("usage");
                            if (usage != null) {
                                TokenStats.addVoiceTokens(app, TokenStats.TTS_MIMO,
                                        usage.optInt("prompt_tokens", 0),
                                        usage.optInt("completion_tokens", 0),
                                        usage.optInt("total_tokens", 0));
                            }
                            JSONArray choices = o.optJSONArray("choices");
                            JSONObject ch = choices == null || choices.length() == 0 ? null : choices.optJSONObject(0);
                            JSONObject delta = ch == null ? null : ch.optJSONObject("delta");
                            JSONObject aobj = delta == null ? null : delta.optJSONObject("audio");
                            String b64 = aobj == null ? "" : aobj.optString("data", "");
                            if (b64.isEmpty()) continue;
                            byte[] pcm = Base64.decode(b64, Base64.DEFAULT);
                            if (pcm.length == 0) continue;
                            got = true;
                            if (audioTrack == null) {
                                int min = AudioTrack.getMinBufferSize(24000,
                                        AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
                                audioTrack = new AudioTrack.Builder()
                                        .setAudioAttributes(new AudioAttributes.Builder()
                                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                                .build())
                                        .setAudioFormat(new AudioFormat.Builder()
                                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                                .setSampleRate(24000)
                                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                                .build())
                                        .setBufferSizeInBytes(Math.max(min, 8192))
                                        .setTransferMode(AudioTrack.MODE_STREAM)
                                        .build();
                                audioTrack.play();
                            }
                            audioTrack.write(pcm, 0, pcm.length);
                            if (first) {
                                first = false;
                                TtsDebug.log("首段音频 " + (System.currentTimeMillis() - started) + "ms");
                                MAIN.post(() -> { if (cb != null) cb.onResult(true, "正在播放（MiMo 流式）"); });
                            }
                        } catch (Throwable ignored) {}
                    }
                    br.close();
                    if (!got) err = "MiMo 没有返回音频";
                }
                c.disconnect();
            } catch (Throwable t) {
                err = "语音生成失败：" + (t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage());
            }
            if (err != null) TtsDebug.log("失败 " + (System.currentTimeMillis() - started) + "ms " + err);
            final String fe = err;
            if (fe != null && cb != null) MAIN.post(() -> cb.onResult(false, fe));
        }, "mimo-tts").start();
    }

    private static void speakSystem(final Context app, final String text, final Callback cb) {
        MAIN.post(() -> {
            try {
                stop();
                systemTts = new TextToSpeech(app, status -> {
                    if (status != TextToSpeech.SUCCESS) {
                        if (cb != null) cb.onResult(false, "系统 TTS 初始化失败，请检查系统语音引擎");
                        return;
                    }
                    int lang = systemTts.setLanguage(Locale.CHINA);
                    if (lang == TextToSpeech.LANG_MISSING_DATA || lang == TextToSpeech.LANG_NOT_SUPPORTED) {
                        if (cb != null) cb.onResult(false, "系统 TTS 缺少中文语音数据");
                        return;
                    }
                    systemTts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "dsh-tts");
                    TtsDebug.log("系统 TTS 开始播放");
                    if (cb != null) cb.onResult(true, "正在播放（系统 TTS）");
                });
            } catch (Throwable t) {
                if (cb != null) cb.onResult(false, "系统 TTS 不可用：" + t.getMessage());
            }
        });
    }

    private static void play(Context app, File wav, Callback cb) {
        try {
            stop();
            MediaPlayer mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build());
            mp.setDataSource(wav.getAbsolutePath());
            mp.setOnPreparedListener(m -> {
                player = mp;
                m.start();
                if (cb != null) cb.onResult(true, "正在播放");
            });
            mp.setOnCompletionListener(m -> { try { m.release(); } catch (Throwable ignored) {} if (player == m) player = null; });
            mp.setOnErrorListener((m, what, extra) -> {
                try { m.release(); } catch (Throwable ignored) {}
                if (player == m) player = null;
                if (cb != null) cb.onResult(false, "音频播放失败");
                return true;
            });
            mp.prepareAsync();
        } catch (Throwable t) {
            if (cb != null) cb.onResult(false, "播放失败：" + t.getMessage());
        }
    }

    public static void stop() {
        try { if (player != null) { player.stop(); player.release(); } } catch (Throwable ignored) {}
        player = null;
        try { if (systemTts != null) { systemTts.stop(); systemTts.shutdown(); } } catch (Throwable ignored) {}
        systemTts = null;
        try { if (audioTrack != null) { audioTrack.stop(); audioTrack.release(); } } catch (Throwable ignored) {}
        audioTrack = null;
    }

    private static void post(Callback cb, boolean ok, String msg) {
        if (cb != null) MAIN.post(() -> cb.onResult(ok, msg));
    }

    private static String read(InputStream in) {
        if (in == null) return "";
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            return out.toString("UTF-8");
        } catch (Throwable t) {
            return "";
        } finally {
            try { in.close(); } catch (Throwable ignored) {}
        }
    }

    private static String shortErr(String raw) {
        if (raw == null) return "";
        String t = raw.trim();
        return t.length() > 300 ? t.substring(0, 300) + "…" : t;
    }
}
