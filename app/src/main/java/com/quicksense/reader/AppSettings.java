package com.quicksense.reader;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.speech.tts.TextToSpeech;

import java.util.ArrayList;
import java.util.List;

/** Theme, speech engine and speech speed, shared by every screen. */
public final class AppSettings {
    private AppSettings() {}

    private static final String PREFS = "qs_settings";
    public static final int THEME_SYSTEM = 0, THEME_LIGHT = 1, THEME_DARK = 2;
    public static final float RATE_MIN = 0.5f, RATE_MAX = 6.0f, RATE_STEP = 0.25f, RATE_FINE = 0.05f;

    private static SharedPreferences sp(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    public static String percent(float f) { return Math.round(f * 100) + "%"; }

    public static int theme(Context c) { return sp(c).getInt("theme", THEME_SYSTEM); }
    public static void setTheme(Context c, int t) { sp(c).edit().putInt("theme", t).apply(); }

    public static String engine(Context c) { return sp(c).getString("engine", ""); }
    public static void setEngine(Context c, String pkg) { sp(c).edit().putString("engine", pkg == null ? "" : pkg).apply(); }

    /** The chosen voice name for the chosen engine, or "" for automatic (by language). */
    public static String voice(Context c) { return sp(c).getString("voice:" + engine(c), ""); }
    public static void setVoice(Context c, String name) { sp(c).edit().putString("voice:" + engine(c), name == null ? "" : name).apply(); }

    /** One line that changes whenever a speech setting changes. */
    public static String ttsSignature(Context c) { return engine(c) + "|" + voice(c) + "|" + rate(c) + "|" + pitch(c); }

    public static float rate(Context c) { return sp(c).getFloat("rate", 1.0f); }
    public static void setRate(Context c, float r) {
        r = Math.max(RATE_MIN, Math.min(RATE_MAX, Math.round(r / RATE_FINE) * RATE_FINE));
        sp(c).edit().putFloat("rate", r).apply();
    }

    public static float pitch(Context c) { return sp(c).getFloat("pitch", 1.0f); }
    public static void setPitch(Context c, float r) {
        r = Math.max(0.5f, Math.min(2.0f, Math.round(r / RATE_FINE) * RATE_FINE));
        sp(c).edit().putFloat("pitch", r).apply();
    }

    public static float textScale(Context c) { return sp(c).getFloat("text_scale", 1.0f); }
    public static void setTextScale(Context c, float r) {
        r = Math.max(0.8f, Math.min(2.4f, Math.round(r * 10f) / 10f));
        sp(c).edit().putFloat("text_scale", r).apply();
    }

    /** true = Reader view (flowing page text) for documents opened the first time. */
    public static boolean defaultReaderView(Context c) { return sp(c).getBoolean("default_reader_view", false); }
    public static void setDefaultReaderView(Context c, boolean v) { sp(c).edit().putBoolean("default_reader_view", v).apply(); }

    public static boolean pictureFirst(Context c) { return sp(c).getBoolean("picture_first", false); }
    public static void setPictureFirst(Context c, boolean v) { sp(c).edit().putBoolean("picture_first", v).apply(); }

    public static boolean startWithLastBook(Context c) { return sp(c).getBoolean("start_last", false); }
    public static void setStartWithLastBook(Context c, boolean v) { sp(c).edit().putBoolean("start_last", v).apply(); }

    public static boolean pageSound(Context c) { return sp(c).getBoolean("page_sound", true); }
    public static void setPageSound(Context c, boolean v) { sp(c).edit().putBoolean("page_sound", v).apply(); }

    /** 1 to 6 are the bundled sounds, 7 is the original page sound (or the user's own sound). */
    public static int pageSoundChoice(Context c) { return sp(c).getInt("page_sound_choice", 7); }
    public static void setPageSoundChoice(Context c, int v) { sp(c).edit().putInt("page_sound_choice", v).apply(); }

    public static boolean autoOcr(Context c) { return sp(c).getBoolean("auto_ocr", true); }
    public static void setAutoOcr(Context c, boolean v) { sp(c).edit().putBoolean("auto_ocr", v).apply(); }

    /** downloads, documents or custom */
    public static String saveMode(Context c) { return sp(c).getString("save_mode", "downloads"); }
    public static String saveTree(Context c) { return sp(c).getString("save_tree", ""); }
    public static void setSave(Context c, String mode, String tree) { sp(c).edit().putString("save_mode", mode).putString("save_tree", tree == null ? "" : tree).apply(); }

    public static java.io.File customSound(Context c) { return new java.io.File(c.getFilesDir(), "custom_flip.snd"); }

    /** Call before super.onCreate in every screen. */
    public static void applyTheme(Activity a) {
        int t = theme(a);
        boolean dark;
        if (t == THEME_DARK) dark = true;
        else if (t == THEME_LIGHT) dark = false;
        else dark = (a.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        a.setTheme(dark ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
    }

    public static final class Engine {
        public String pkg, label;
    }

    public static List<Engine> installedEngines(Context c) {
        List<Engine> out = new ArrayList<Engine>();
        try {
            List<ResolveInfo> l = c.getPackageManager().queryIntentServices(new Intent("android.intent.action.TTS_SERVICE"), 0);
            for (ResolveInfo ri : l) {
                Engine e = new Engine();
                e.pkg = ri.serviceInfo.packageName;
                e.label = String.valueOf(ri.loadLabel(c.getPackageManager()));
                out.add(e);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    /** A TextToSpeech using the chosen engine (or the phone default when none is chosen or it is gone) and speed. */
    /** Keep a playing file going when the screen turns off. On unless he turns it off. */
    public static boolean keepPlaying(Context c) { return sp(c).getBoolean("keep_playing", true); }

    public static void setKeepPlaying(Context c, boolean on) { sp(c).edit().putBoolean("keep_playing", on).apply(); }

    /**
     * What he chose to open one kind of file with, from the "what would you like to do" list. Empty
     * means he wants to be asked.
     */
    public static String remembered(Context c, String kind) {
        return sp(c).getString("open_with:" + kind, "");
    }

    public static void setRemembered(Context c, String kind, String target) {
        sp(c).edit().putString("open_with:" + kind, target == null ? "" : target).apply();
    }

    public static void forgetRemembered(Context c, String kind) {
        sp(c).edit().remove("open_with:" + kind).apply();
    }

    /** The kinds he has made a choice for, in words a person would say. */
    public static java.util.List<String> rememberedKinds(Context c) {
        java.util.List<String> out = new java.util.ArrayList<String>();
        for (String k : new String[] {"audio", "document", "image"}) if (!remembered(c, k).isEmpty()) out.add(k);
        return out;
    }

    public static String kindName(String kind) {
        if ("audio".equals(kind)) return "audio files";
        if ("image".equals(kind)) return "pictures";
        return "documents";
    }

    /** The words for a remembered choice, so he can see what is remembered before clearing it. */
    public static String targetName(String target) {
        if ("player".equals(target)) return "My Player";
        if ("editor".equals(target)) return "Audio Editor";
        if ("reader".equals(target)) return "Document Reader";
        if ("analyzer".equals(target)) return "Document Analyzer";
        if ("converter".equals(target)) return "Document Converter";
        if ("library".equals(target)) return "Add to library";
        if ("describer".equals(target)) return "AI Image Describer";
        if ("textreader".equals(target)) return "Text Reader";
        if ("scanner".equals(target)) return "Scanner";
        if ("qr".equals(target)) return "QR Codes";
        return target;
    }

    /**
     * Every setting back to its default, including the file choices remembered for opening files.
     * The profile, the translation languages and the reader's own place in a book are not settings here
     * and are left alone.
     */
    public static void resetPreferences(Context c) { sp(c).edit().clear().apply(); }

    public static TextToSpeech newTts(final Context c, final TextToSpeech.OnInitListener l) {
        String pkg = engine(c);
        boolean ok = false;
        if (!pkg.isEmpty()) for (Engine e : installedEngines(c)) if (e.pkg.equals(pkg)) ok = true;
        final TextToSpeech[] h = new TextToSpeech[1];
        TextToSpeech.OnInitListener wrap = new TextToSpeech.OnInitListener() {
            @Override
            public void onInit(int status) {
                if (status == TextToSpeech.SUCCESS && h[0] != null) {
                    h[0].setSpeechRate(rate(c));
                    h[0].setPitch(pitch(c));
                    applyVoice(c, h[0]);
                }
                l.onInit(status);
            }
        };
        h[0] = ok ? new TextToSpeech(c, wrap, pkg) : new TextToSpeech(c, wrap);
        return h[0];
    }

    /** Sets the saved voice on this engine, if it still exists. Returns true when a voice was set. */
    public static boolean applyVoice(Context c, TextToSpeech t) {
        String name = voice(c);
        if (name.isEmpty()) return false;
        try {
            java.util.Set<android.speech.tts.Voice> vs = t.getVoices();
            if (vs == null) return false;
            for (android.speech.tts.Voice v : vs) {
                if (v.getName().equals(name)) return t.setVoice(v) == TextToSpeech.SUCCESS;
            }
        } catch (Exception ignored) {
        }
        return false;
    }
}
