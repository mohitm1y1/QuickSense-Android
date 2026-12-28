package com.quicksense.reader;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.UUID;

/** The AI relay: one install id per phone, made once and sent on every call. No key in the app. */
final class Relay {
    private Relay() {}

    static String base() {
        String b = AiConfig.BASE_URL;
        while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        return b;
    }

    static boolean ready() { return !AiConfig.BASE_URL.isEmpty(); }

    static String installId(Context c) {
        SharedPreferences sp = c.getSharedPreferences("ask_prefs", Context.MODE_PRIVATE);
        String id = sp.getString("install_id", "");
        if (id == null || id.length() < 8) {
            id = UUID.randomUUID().toString();
            sp.edit().putString("install_id", id).apply();
        }
        return id;
    }
}
