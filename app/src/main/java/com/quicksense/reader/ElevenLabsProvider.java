package com.quicksense.reader;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/** ElevenLabs, with the user's own key. Online: the text leaves the phone. */
final class ElevenLabsProvider extends TtaProvider {
    private static final String VOICES = "https://api.elevenlabs.io/v1/voices";
    private static final String TTS = "https://api.elevenlabs.io/v1/text-to-speech/";
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override String id() { return TtaStore.PROVIDER_ELEVEN; }
    @Override String name() { return "ElevenLabs"; }
    @Override boolean online() { return true; }
    @Override boolean needsKey() { return true; }
    @Override int maxChunkChars() { return 2500; }

    @Override void prepare(final Context c, final Ready ready) {
        final boolean ok = TtaKeys.has(c, TtaKeys.ELEVEN_KEY);
        ui.post(new Runnable() {
            @Override public void run() {
                ready.onReady(ok, ok ? null : "No ElevenLabs key yet. Add it in More options, then Account and key.");
            }
        });
    }

    @Override boolean ready() { return true; }

    /**
     * The account's own voices, filtered to the ones a free plan may actually use. ElevenLabs keeps
     * Voice Library voices on the same list, and a free plan is refused those by the API, so they are
     * never offered and never picked as the default. Nothing is remembered by id: the list and the
     * default always come from what the API just returned, because ElevenLabs is replacing its
     * pre-made voices with Infinity voices at the end of 2026.
     */
    @Override List<TtaVoice> voices(Context c) {
        List<TtaVoice> out = new ArrayList<TtaVoice>();
        String key = TtaKeys.get(c, TtaKeys.ELEVEN_KEY);
        if (key.isEmpty()) return out;
        HttpURLConnection cn = null;
        try {
            cn = (HttpURLConnection) new URL(VOICES).openConnection();
            cn.setConnectTimeout(15000);
            cn.setReadTimeout(20000);
            cn.setRequestProperty("xi-api-key", key);
            if (cn.getResponseCode() / 100 != 2) return out;
            JSONObject o = new JSONObject(readAll(cn.getInputStream()));
            JSONArray a = o.optJSONArray("voices");
            if (a == null) return out;
            List<TtaVoice> premade = new ArrayList<TtaVoice>();
            List<TtaVoice> other = new ArrayList<TtaVoice>();
            for (int i = 0; i < a.length(); i++) {
                JSONObject v = a.optJSONObject(i);
                if (v == null) continue;
                String vid = v.optString("voice_id", "");
                String nm = v.optString("name", vid);
                String cat = v.optString("category", "").toLowerCase(java.util.Locale.US);
                if (vid.isEmpty() || !usable(cat)) continue;
                String lang = "";
                JSONObject labels = v.optJSONObject("labels");
                if (labels != null) lang = labels.optString("language", "");
                TtaVoice tv = new TtaVoice(vid, nm + noteFor(cat), false, lang);
                if ("premade".equals(cat) || "high_quality".equals(cat)) premade.add(tv);
                else other.add(tv);
            }
            out.addAll(premade);
            out.addAll(other);
            CACHE.clear();
            CACHE.addAll(out);
        } catch (Throwable ignored) {
        } finally {
            if (cn != null) try { cn.disconnect(); } catch (Throwable ignored) { }
        }
        return out;
    }

    /** What the API last listed, so a default can be chosen from it without asking again. */
    private static final java.util.List<TtaVoice> CACHE = new ArrayList<TtaVoice>();

    /** The first voice in the language of his text, or the first usable one. Never a hard-coded id. */
    private static String defaultFor(String text) {
        String want = TtaLang.of(text);
        for (TtaVoice v : CACHE) if (TtaLang.matches(v.lang, want)) return v.id;
        return CACHE.isEmpty() ? "" : CACHE.get(0).id;
    }

    /** Only what a free plan can use: pre-made, Infinity, and his own clones or generated voices. */
    private static boolean usable(String category) {
        return "premade".equals(category) || "high_quality".equals(category)
                || "cloned".equals(category) || "generated".equals(category);
    }

    private static String noteFor(String category) {
        if ("cloned".equals(category)) return ", your clone";
        if ("generated".equals(category)) return ", made by you";
        if ("high_quality".equals(category)) return ", Infinity";
        return ", pre-made";
    }

    @Override String previewNote() { return "The first preview of a voice uses a few characters of your ElevenLabs allowance. It is then kept on your phone, so playing it again costs nothing."; }

    @Override String emptyVoiceMessage() {
        return "This ElevenLabs account has no voice a free plan can use. Free plans cannot use Voice Library voices. Add a pre-made voice on the ElevenLabs website, or choose another service.";
    }

    @Override void synthesize(final Context c, final String voiceId, final float rate, final float pitch, final String text, final File out, final Done done) {
        new Thread(new Runnable() {
            @Override public void run() {
                String error = null;
                String key = TtaKeys.get(c, TtaKeys.ELEVEN_KEY);
                if (key.isEmpty()) error = "No ElevenLabs key yet. Add it in More options, then Account and key.";
                HttpURLConnection cn = null;
                try {
                    if (error == null) {
                        String vid = voiceId == null || voiceId.isEmpty() ? defaultFor(text) : voiceId;
                        if (vid.isEmpty()) {
                            error = "Choose a voice first. Press Choose voice and pick one of the pre-made voices.";
                            vid = null;
                        }
                    }
                    if (error == null) {
                        String vid = voiceId == null || voiceId.isEmpty() ? defaultFor(text) : voiceId;
                        cn = (HttpURLConnection) new URL(TTS + vid + "?output_format=mp3_44100_128").openConnection();
                        cn.setRequestMethod("POST");
                        cn.setConnectTimeout(15000);
                        cn.setReadTimeout(120000);
                        cn.setDoOutput(true);
                        cn.setRequestProperty("xi-api-key", key);
                        cn.setRequestProperty("Content-Type", "application/json");
                        cn.setRequestProperty("Accept", "audio/mpeg");
                        JSONObject body = new JSONObject()
                                .put("text", text)
                                .put("model_id", "eleven_multilingual_v2");
                        OutputStream os = cn.getOutputStream();
                        os.write(body.toString().getBytes("UTF-8"));
                        os.close();
                        int code = cn.getResponseCode();
                        if (code / 100 != 2) {
                            error = errorText(cn, code);
                            // A voice this plan cannot use is forgotten, so the next run uses a usable one.
                            if (code == 402) TtaStore.setVoice(c, TtaStore.PROVIDER_ELEVEN, "");
                        } else {
                            InputStream in = cn.getInputStream();
                            FileOutputStream fo = new FileOutputStream(out);
                            byte[] buf = new byte[65536];
                            int n;
                            while ((n = in.read(buf)) > 0) fo.write(buf, 0, n);
                            in.close();
                            fo.close();
                            if (out.length() < 1000) error = "ElevenLabs sent no audio. It may be an allowance problem.";
                        }
                    }
                } catch (Throwable e) {
                    error = "Could not reach ElevenLabs. Check your internet.";
                } finally {
                    if (cn != null) try { cn.disconnect(); } catch (Throwable ignored) { }
                }
                final String err = error;
                ui.post(new Runnable() {
                    @Override public void run() { done.onDone(err == null ? out : null, err); }
                });
            }
        }).start();
    }

    private static String errorText(HttpURLConnection cn, int code) {
        String body = readAllSafe(cn);
        // Their rule, said in words he can act on instead of their wording.
        if (code == 402 || body.contains("paid_plan_required")) {
            return "This voice needs a paid ElevenLabs plan. Choose one of the pre-made voices instead.";
        }
        try {
            JSONObject o = new JSONObject(body);
            Object d = o.opt("detail");
            if (d instanceof JSONObject) {
                String m = ((JSONObject) d).optString("message", "");
                if (!m.isEmpty()) return "ElevenLabs said: " + m;
            } else if (d instanceof String) {
                String m = (String) d;
                if (!m.isEmpty()) return "ElevenLabs said: " + m;
            }
            String m = o.optString("message", "");
            if (!m.isEmpty()) return "ElevenLabs said: " + m;
        } catch (Throwable ignored) { }
        if (code == 401) return "ElevenLabs did not accept the key. Check it in More options.";
        if (code == 429) return "ElevenLabs is busy or your allowance is used up. Try again later.";
        return "ElevenLabs did not answer, error " + code + ".";
    }

    private static String readAllSafe(HttpURLConnection cn) {
        try { return readAll(cn.getErrorStream()); } catch (Throwable e) { return ""; }
    }

    private static String readAll(InputStream is) {
        if (is == null) return "";
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) { bo.write(buf, 0, n); if (bo.size() > 200000) break; }
            return bo.toString("UTF-8");
        } catch (Throwable e) {
            return "";
        } finally {
            try { is.close(); } catch (Throwable ignored) { }
        }
    }

    @Override void stop() { }

    @Override void shutdown() { }
}
