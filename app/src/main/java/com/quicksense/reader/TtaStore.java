package com.quicksense.reader;

import android.content.Context;
import android.content.SharedPreferences;

/** Settings for Text to Audio: which service speaks, how fast, and what file it writes. */
final class TtaStore {
    /** The one place the default output format is set. Changing this line changes the default. */
    static final String DEFAULT_FORMAT = "m4a";

    static final String PROVIDER_PHONE = "phone";
    static final String PROVIDER_ELEVEN = "eleven";
    static final String PROVIDER_AZURE = "azure";
    static final String PROVIDER_CUSTOM = "custom";
    static final String PROVIDER_SARVAM = "sarvam";
    static final String PROVIDER_GNANI = "gnani";

    private TtaStore() {}

    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("tta", Context.MODE_PRIVATE); }

    static String provider(Context c) { return sp(c).getString("provider", PROVIDER_PHONE); }

    static void setProvider(Context c, String p) { sp(c).edit().putString("provider", p == null ? PROVIDER_PHONE : p).apply(); }

    static String format(Context c) { return sp(c).getString("format", DEFAULT_FORMAT); }

    static void setFormat(Context c, String f) { sp(c).edit().putString("format", f == null ? DEFAULT_FORMAT : f).apply(); }

    static float rate(Context c) { return sp(c).getFloat("rate", 1.0f); }

    static void setRate(Context c, float r) { sp(c).edit().putFloat("rate", Math.max(0.5f, Math.min(2.0f, r))).apply(); }

    static float pitch(Context c) { return sp(c).getFloat("pitch", 1.0f); }

    static void setPitch(Context c, float p) { sp(c).edit().putFloat("pitch", Math.max(0.5f, Math.min(2.0f, p))).apply(); }

    static String fileName(Context c) { return sp(c).getString("file_name", ""); }

    static void setFileName(Context c, String n) { sp(c).edit().putString("file_name", n == null ? "" : n).apply(); }

    /** The speech engine chosen for the offline voice, by package name. Empty means the phone default. */
    static String engine(Context c) { return sp(c).getString("engine", ""); }

    static void setEngine(Context c, String pkg) { sp(c).edit().putString("engine", pkg == null ? "" : pkg).apply(); }

    /** The voice chosen inside one engine, so switching engine does not lose the other one's voice. */
    static String engineVoice(Context c, String pkg) {
        return sp(c).getString("engine_voice:" + (pkg == null ? "" : pkg), "");
    }

    static void setEngineVoice(Context c, String pkg, String name) {
        sp(c).edit().putString("engine_voice:" + (pkg == null ? "" : pkg), name == null ? "" : name).apply();
    }

    /** The chosen voice for one provider, so each service remembers its own. */
    static String voice(Context c, String providerId) { return sp(c).getString("voice:" + providerId, ""); }

    static void setVoice(Context c, String providerId, String voiceId) {
        sp(c).edit().putString("voice:" + providerId, voiceId == null ? "" : voiceId).apply();
    }

    static String formatName(String f) {
        if ("wav".equals(f)) return "WAV, full quality, large file";
        if ("mp3".equals(f)) return "MP3, works everywhere, slower to make";
        return "M4A, small file";
    }

    static String providerName(Context c, String p) {
        if (PROVIDER_ELEVEN.equals(p)) return "ElevenLabs, online";
        if (PROVIDER_AZURE.equals(p)) return "Microsoft Azure, online";
        if (PROVIDER_CUSTOM.equals(p)) return "Custom endpoint, online";
        if (PROVIDER_SARVAM.equals(p)) return "Sarvam AI, online";
        if (PROVIDER_GNANI.equals(p)) return "Gnani, online";
        return "Phone voice, offline";
    }

    static boolean isOnline(String p) { return PROVIDER_ELEVEN.equals(p) || PROVIDER_AZURE.equals(p) || PROVIDER_CUSTOM.equals(p)
            || PROVIDER_SARVAM.equals(p) || PROVIDER_GNANI.equals(p); }
}
