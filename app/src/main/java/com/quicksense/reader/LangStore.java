package com.quicksense.reader;

import android.content.Context;
import android.content.SharedPreferences;

/** The languages used when AI text is translated: where it comes from, and where it goes. */
final class LangStore {
    static final String[][] LANGS = {
            {"en", "English"}, {"hi", "Hindi"}, {"ja", "Japanese"}, {"bn", "Bengali"}, {"gu", "Gujarati"}, {"kn", "Kannada"},
            {"mr", "Marathi"}, {"ta", "Tamil"}, {"te", "Telugu"}, {"ur", "Urdu"}, {"es", "Spanish"}, {"fr", "French"},
            {"de", "German"}, {"pt", "Portuguese"}, {"it", "Italian"}, {"ru", "Russian"}, {"ar", "Arabic"},
            {"zh", "Chinese"}, {"ko", "Korean"}, {"id", "Indonesian"}, {"tr", "Turkish"}};

    private LangStore() {}

    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("lang", Context.MODE_PRIVATE); }

    /** "auto" means let the AI work out the language itself. */
    static String source(Context c) { return sp(c).getString("source", "auto"); }

    static void setSource(Context c, String code) { sp(c).edit().putString("source", code == null || code.isEmpty() ? "auto" : code).apply(); }

    static String target(Context c) { return sp(c).getString("target", "en"); }

    static void setTarget(Context c, String code) { sp(c).edit().putString("target", code == null || code.isEmpty() ? "en" : code).apply(); }

    /** The second target language, so one press can swap the target and go the other way. */
    static String other(Context c) { return sp(c).getString("other", "en"); }

    static void setOther(Context c, String code) { sp(c).edit().putString("other", code == null || code.isEmpty() ? "en" : code).apply(); }

    /** Swaps the target with the secondary language. The source is left alone. */
    static void swapTarget(Context c) {
        String t = target(c);
        String o = other(c);
        setTarget(c, o);
        setOther(c, t);
    }

    static String name(String code) {
        if (code == null || "auto".equals(code)) return "Auto-detect";
        for (String[] l : LANGS) if (l[0].equals(code)) return l[1];
        return code;
    }

    static String[] names(boolean withAuto) {
        String[] out = new String[LANGS.length + (withAuto ? 1 : 0)];
        int at = 0;
        if (withAuto) out[at++] = "Auto-detect";
        for (String[] l : LANGS) out[at++] = l[1];
        return out;
    }

    static String codeAt(int which, boolean withAuto) {
        if (withAuto) {
            if (which == 0) return "auto";
            return LANGS[which - 1][0];
        }
        return LANGS[which][0];
    }

    static int indexOf(String code, boolean withAuto) {
        int off = withAuto ? 1 : 0;
        for (int i = 0; i < LANGS.length; i++) if (LANGS[i][0].equals(code)) return i + off;
        return 0;
    }
}
