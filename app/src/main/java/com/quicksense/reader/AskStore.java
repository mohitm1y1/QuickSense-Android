package com.quicksense.reader;

import android.content.Context;
import android.content.SharedPreferences;

/** Settings for "Ask about this document": off until turned on, and the model names. */
final class AskStore {
    static final String DEFAULT_MODELS = "glm-5.4, claude-fable-5.2, kimi-k3.1-pro";
    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("ask_prefs", Context.MODE_PRIVATE); }
    /**
     * Always on. There is no switch: a user goes into the feature, not into Settings, so the feature
     * is simply there. Kept as a method so the screens still ask one place.
     */
    static boolean enabled(Context c) { return true; }
    static void setEnabled(Context c, boolean v) { sp(c).edit().putBoolean("on", v).apply(); }
    static final String[] ALL = {"gpt-6.2-astra", "claude-fable-5.2", "claude-opus-5.5", "gpt-6.2-sol", "gemini-4-carbon", "deepseek-v4.1-flash-1017", "qwen4-max", "glm-5.4", "kimi-k3.1-pro", "minimax-m4"};
    /** The default model. gpt-6.2-astra is refused for a new phone, so it is not the default. */
    static final String DEFAULT_MODEL = "glm-5.4";

    static String model(Context c) {
        String m = sp(c).getString("model", DEFAULT_MODEL);
        if ("gpt-6.2-astra".equals(m)) {
            // That model does not answer a new phone, so a stored choice of it is moved off once.
            sp(c).edit().putString("model", DEFAULT_MODEL).apply();
            return DEFAULT_MODEL;
        }
        return m;
    }
    static void setModel(Context c, String m) { sp(c).edit().putString("model", m).apply(); }
    static String models(Context c) { return sp(c).getString("models", DEFAULT_MODELS); }
    static void setModels(Context c, String m) { sp(c).edit().putString("models", m == null || m.trim().isEmpty() ? DEFAULT_MODELS : m.trim()).apply(); }
    static String[] modelList(Context c) {
        String[] p = models(c).split("[,\\n]");
        java.util.ArrayList<String> o = new java.util.ArrayList<String>();
        for (String x : p) { x = x.trim(); if (!x.isEmpty()) o.add(x); }
        return o.toArray(new String[0]);
    }
}
