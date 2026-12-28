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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A speech service reached through the AI relay, so no key is needed on the phone and every install
 * speaks the way it already talks to the relay for AI. The relay keeps the vendor's key; the app only
 * says which service, what text, which voice and which language.
 *
 * One route for all of them: POST relay base plus /tts, JSON in, audio out. The relay answers with a
 * WAV file. When it refuses, it answers with JSON holding an error string, and that string is shown
 * exactly as it came, because it is written for the person to read.
 */
abstract class RelayTtsProvider extends TtaProvider {
    /** The one place the relay routes live. */
    static final String TTS_PATH = "/tts";
    static final String VOICES_PATH = "/tts/voices";

    /** Language codes, sent as they are; the relay maps them to whatever the vendor wants. */
    static final String LANG_HINDI = "hi-IN";
    static final String LANG_ENGLISH = "en-IN";

    /** One request's worth of text, kept small so a long document is made in safe pieces. */
    static final int CHUNK = 1000;

    /** Said once, plainly, in the voice chooser: the relay's free daily allowance. */
    static final String DAILY_NOTE = "Free: about 3,000 characters a day, roughly 2 to 3 pages.";

    /** The default voice each service reports, kept so a request can name one without asking first. */
    private static final Map<String, String> DEFAULTS = new HashMap<String, String>();

    private final Handler ui = new Handler(Looper.getMainLooper());

    /** What the relay calls this service: "sarvam" or "gnani". */
    abstract String relayProvider();

    /** The voice the relay uses when none is picked. Used only when its voice list cannot be read. */
    abstract String builtInDefault();

    @Override boolean online() { return true; }

    @Override boolean needsKey() { return false; }

    @Override int maxChunkChars() { return CHUNK; }

    @Override String note() { return DAILY_NOTE; }

    @Override String previewNote() { return "The first preview of a voice uses a few characters of your free daily allowance. It is then kept on your phone, so playing it again costs nothing."; }

    private boolean reachable() { return Relay.ready(); }

    @Override void prepare(final Context c, final Ready ready) {
        final boolean ok = reachable();
        ui.post(new Runnable() {
            @Override public void run() {
                ready.onReady(ok, ok ? null : "No relay is set up in this build, so " + name() + " cannot be used. The phone voice still works.");
            }
        });
    }

    @Override boolean ready() { return reachable(); }

    /**
     * The voices the relay lists for this service, with its own default marked. Read off the main
     * thread. When the relay cannot be reached, the one voice it would use anyway is shown, so the
     * screen still has something honest to say.
     */
    @Override List<TtaVoice> voices(Context c) {
        List<TtaVoice> out = new ArrayList<TtaVoice>();
        String def = builtInDefault();
        HttpURLConnection cn = null;
        try {
            cn = (HttpURLConnection) new URL(Relay.base() + VOICES_PATH + "?provider=" + relayProvider()).openConnection();
            cn.setRequestMethod("GET");
            cn.setConnectTimeout(15000);
            cn.setReadTimeout(30000);
            cn.setRequestProperty("X-QS-Install", Relay.installId(c));
            if (cn.getResponseCode() / 100 == 2) {
                JSONObject o = new JSONObject(readAll(cn.getInputStream()));
                JSONObject all = o.optJSONObject("providers");
                JSONObject mine = all == null ? null : all.optJSONObject(relayProvider());
                if (mine != null) {
                    String d = mine.optString("default", "");
                    if (d != null && !d.isEmpty()) def = d;
                    JSONArray vs = mine.optJSONArray("voices");
                    if (vs != null) {
                        for (int i = 0; i < vs.length(); i++) {
                            String v = vs.optString(i, "");
                            if (v == null || v.isEmpty()) continue;
                            out.add(new TtaVoice(v, v.equals(def) ? v + ", the default" : v, false));
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (cn != null) try { cn.disconnect(); } catch (Throwable ignored) { }
        }
        DEFAULTS.put(relayProvider(), def);
        if (out.isEmpty()) out.add(new TtaVoice(def, def + ", the default", false));
        return out;
    }

    /** The voice to use when he has not picked one: whatever the relay says its default is. */
    String defaultVoice() {
        String d = DEFAULTS.get(relayProvider());
        return d == null || d.isEmpty() ? builtInDefault() : d;
    }

    /** Hindi when the text is in Devanagari, English otherwise. One rule, kept in TtaLang. */
    static String languageFor(String text) { return TtaLang.codeFor(text); }

    /**
     * The language name this service wants. Sarvam takes a region with it ("hi-IN"), so sending plain
     * "hi" is refused; every other relay service takes the plain code.
     */
    String relayLanguage(String lang) { return lang; }

    @Override void synthesize(final Context c, final String voiceId, final float rate, final float pitch,
                              final String text, final File out, final Done done) {
        new Thread(new Runnable() {
            @Override public void run() {
                String error = null;
                HttpURLConnection cn = null;
                try {
                    // A picked voice wins; otherwise the service's own default, never an empty one.
                    String voice = voiceId != null && voiceId.length() > 0 ? voiceId : defaultVoice();
                    if (!reachable()) {
                        error = "No relay is set up in this build, so " + name() + " cannot be used.";
                    } else {
                        cn = (HttpURLConnection) new URL(Relay.base() + TTS_PATH).openConnection();
                        cn.setRequestMethod("POST");
                        cn.setConnectTimeout(15000);
                        cn.setReadTimeout(180000);
                        cn.setDoOutput(true);
                        cn.setRequestProperty("Content-Type", "application/json");
                        cn.setRequestProperty("Accept", "audio/*, application/json");
                        cn.setRequestProperty("X-QS-Install", Relay.installId(c));
                        JSONObject body = new JSONObject()
                                .put("provider", relayProvider())
                                .put("text", text)
                                .put("voice", voice)
                                .put("language", relayLanguage(languageFor(text)));
                        OutputStream os = cn.getOutputStream();
                        os.write(body.toString().getBytes("UTF-8"));
                        os.close();
                        int code = cn.getResponseCode();
                        if (code / 100 != 2) {
                            error = relayError(cn, code);
                        } else {
                            InputStream in = cn.getInputStream();
                            FileOutputStream fo = new FileOutputStream(out);
                            byte[] buf = new byte[65536];
                            int n;
                            while ((n = in.read(buf)) > 0) fo.write(buf, 0, n);
                            in.close();
                            fo.close();
                            if (out.length() < 500) {
                                // A tiny body is almost certainly a JSON complaint, not sound.
                                String said = relayErrorFromFile(out);
                                error = said != null ? said : "The relay sent no sound back.";
                            }
                        }
                    }
                } catch (Throwable e) {
                    error = "Could not reach the relay. Check your internet and try again.";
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

    /** The relay's own words, exactly as it sent them, or a plain sentence when it sent none. */
    private static String relayError(HttpURLConnection cn, int code) {
        String said = errorString(readAll(cn.getErrorStream()));
        if (said != null) return said;
        if (code == 429) return "The relay is busy with this service right now. Wait a little and try again.";
        if (code == 401 || code == 403) return "The relay refused this request, error " + code + ".";
        return "The relay did not answer, error " + code + ".";
    }

    private static String relayErrorFromFile(File f) {
        try {
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) { bo.write(buf, 0, n); if (bo.size() > 200000) break; }
            in.close();
            String said = errorString(bo.toString("UTF-8"));
            if (said != null) f.delete();
            return said;
        } catch (Throwable e) {
            return null;
        }
    }

    /** Pulls the error out of the relay's JSON, whichever shape it used, and keeps it word for word. */
    static String errorString(String raw) {
        if (raw == null) return null;
        String t = raw.trim();
        if (t.isEmpty() || t.charAt(0) != '{') return null;
        try {
            JSONObject o = new JSONObject(t);
            Object e = o.opt("error");
            String said = null;
            if (e instanceof JSONObject) {
                said = ((JSONObject) e).optString("message", "");
                if (said == null || said.isEmpty()) said = ((JSONObject) e).optString("error", "");
            } else if (e != null && e != JSONObject.NULL) {
                said = String.valueOf(e);
            }
            if (said == null || said.trim().isEmpty()) said = o.optString("message", "");
            if (said == null || said.trim().isEmpty()) return null;
            said = said.trim();
            if (said.length() > 600) said = said.substring(0, 600);
            return said;
        } catch (Throwable e) {
            return null;
        }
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
