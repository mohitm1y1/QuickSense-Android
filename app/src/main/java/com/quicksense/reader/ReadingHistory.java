package com.quicksense.reader;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * The books he has read, most recent first, with the page he was on. Kept in its own preference
 * group, which travels in a backup with the library part.
 */
final class ReadingHistory {
    private static final String PREFS = "reading_history";
    private static final String KEY = "items";
    private static final int MAX = 25;

    static final class Entry {
        String key = "";
        String name = "";
        String path = "";
        int page;
        long at;
    }

    private ReadingHistory() {}

    private static SharedPreferences sp(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    static synchronized List<Entry> list(Context c) {
        List<Entry> out = new ArrayList<Entry>();
        try {
            JSONArray a = new JSONArray(sp(c).getString(KEY, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                Entry e = new Entry();
                e.key = o.optString("key", "");
                e.name = o.optString("name", "");
                e.path = o.optString("path", "");
                e.page = o.optInt("page", 0);
                e.at = o.optLong("at", 0);
                if (!e.key.isEmpty()) out.add(e);
            }
        } catch (Exception ignored) { }
        return out;
    }

    /** Records the book as the one he was reading last, with the page he is on now. */
    static synchronized void record(Context c, String key, String name, int page, String path) {
        if (key == null || key.isEmpty()) return;
        List<Entry> all = list(c);
        for (int i = all.size() - 1; i >= 0; i--) if (key.equals(all.get(i).key)) all.remove(i);
        Entry e = new Entry();
        e.key = key;
        e.name = name == null ? "" : name;
        e.path = path == null ? "" : path;
        e.page = Math.max(0, page);
        e.at = System.currentTimeMillis();
        all.add(0, e);
        while (all.size() > MAX) all.remove(all.size() - 1);
        save(c, all);
    }

    static synchronized void forget(Context c, String key) {
        List<Entry> all = list(c);
        for (int i = all.size() - 1; i >= 0; i--) if (key.equals(all.get(i).key)) all.remove(i);
        save(c, all);
    }

    static synchronized void clear(Context c) { sp(c).edit().remove(KEY).apply(); }

    private static void save(Context c, List<Entry> all) {
        try {
            JSONArray a = new JSONArray();
            for (Entry e : all) {
                a.put(new JSONObject().put("key", e.key).put("name", e.name).put("path", e.path)
                        .put("page", e.page).put("at", e.at));
            }
            sp(c).edit().putString(KEY, a.toString()).apply();
        } catch (Exception ignored) { }
    }
}
