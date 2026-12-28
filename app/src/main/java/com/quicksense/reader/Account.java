package com.quicksense.reader;

import android.content.Context;
import android.content.SharedPreferences;

/** The person using this phone: the name and details they typed, and whether the welcome screen has run. */
final class Account {
    private Account() {}

    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("account", Context.MODE_PRIVATE); }

    static String name(Context c) { return sp(c).getString("name", ""); }

    static void setName(Context c, String name) { sp(c).edit().putString("name", name == null ? "" : name.trim()).apply(); }

    /** Free text for now: he will say what belongs in these two. */
    static String gender(Context c) { return sp(c).getString("gender", ""); }

    static void setGender(Context c, String g) { sp(c).edit().putString("gender", g == null ? "" : g.trim()).apply(); }

    static String birth(Context c) { return sp(c).getString("birth", ""); }

    static void setBirth(Context c, String d) { sp(c).edit().putString("birth", d == null ? "" : d.trim()).apply(); }

    /** The welcome flow is shown once, on the first run after this update. */
    static boolean welcomed(Context c) { return sp(c).getBoolean("welcomed", false); }

    static void setWelcomed(Context c) { sp(c).edit().putBoolean("welcomed", true).apply(); }

    /** The name in one line, for reading out. */
    static String describe(Context c) {
        String n = name(c);
        return n.isEmpty() ? "No name yet" : n;
    }
}
