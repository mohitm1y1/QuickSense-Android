package com.quicksense.reader;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * The merge rules, kept apart from everything Android so they can be tested on their own.
 *
 * Every function takes the phone's own JSON and the backup's JSON and returns what should be stored.
 * The one rule they all keep: nothing the phone already holds is ever dropped. A null answer means
 * "the phone's copy could not be read, so leave it exactly as it is".
 */
final class BackupMerge {
    private BackupMerge() {}

    /** The fields that identify one entry in a list, as a key. */
    private static String key(JSONObject o, String[] fields) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < fields.length; i++) {
            if (i > 0) sb.append('\u0000');
            sb.append(o.optString(fields[i], ""));
        }
        return sb.toString();
    }

    private static boolean blank(String s) { return s == null || s.trim().isEmpty(); }

    /**
     * Adds the backup's entries that the phone does not already have, by the named fields.
     * Used for reminders, saved links and the timetable. Null when the phone's list cannot be read.
     */
    static String mergeList(String local, String backup, String csvFields) {
        if (blank(local)) return backup;
        if (blank(backup)) return local;
        JSONArray mine, theirs;
        try {
            mine = new JSONArray(local);
            theirs = new JSONArray(backup);
        } catch (Throwable t) {
            return null;
        }
        String[] fields = csvFields.split(",");
        Set<String> have = new HashSet<String>();
        JSONArray out = new JSONArray();
        for (int i = 0; i < mine.length(); i++) {
            JSONObject o = mine.optJSONObject(i);
            if (o == null) continue;
            have.add(key(o, fields));
            out.put(o);
        }
        for (int i = 0; i < theirs.length(); i++) {
            JSONObject o = theirs.optJSONObject(i);
            if (o == null) continue;
            if (!have.add(key(o, fields))) continue;
            out.put(o);
        }
        return out.toString();
    }

    /**
     * Checklists: lists are matched by name, and inside a list the items are matched by their text.
     * A list only in the backup is added whole.
     */
    static String mergeChecklists(String local, String backup) {
        if (blank(local)) return backup;
        if (blank(backup)) return local;
        JSONArray mine, theirs;
        try {
            mine = new JSONArray(local);
            theirs = new JSONArray(backup);
        } catch (Throwable t) {
            return null;
        }
        Map<String, JSONObject> byName = new HashMap<String, JSONObject>();
        JSONArray out = new JSONArray();
        for (int i = 0; i < mine.length(); i++) {
            JSONObject o = mine.optJSONObject(i);
            if (o == null) continue;
            byName.put(o.optString("n", ""), o);
            out.put(o);
        }
        for (int i = 0; i < theirs.length(); i++) {
            JSONObject list = theirs.optJSONObject(i);
            if (list == null) continue;
            JSONObject here = byName.get(list.optString("n", ""));
            if (here == null) {
                out.put(list);
                continue;
            }
            JSONArray mineItems = here.optJSONArray("i");
            if (mineItems == null) {
                mineItems = new JSONArray();
                try { here.put("i", mineItems); } catch (Throwable ignored) { continue; }
            }
            Set<String> have = new HashSet<String>();
            for (int j = 0; j < mineItems.length(); j++) {
                JSONObject it = mineItems.optJSONObject(j);
                if (it != null) have.add(it.optString("t", ""));
            }
            JSONArray theirItems = list.optJSONArray("i");
            if (theirItems == null) continue;
            for (int j = 0; j < theirItems.length(); j++) {
                JSONObject it = theirItems.optJSONObject(j);
                if (it == null) continue;
                if (!have.add(it.optString("t", ""))) continue;
                mineItems.put(it);
            }
        }
        return out.toString();
    }

    /**
     * Notes: categories are matched by id, notes by id. Where both sides hold the same note, the one
     * written later wins, so an old backup can never replace a newer edit. A note with no time on it
     * loses to one that has a time, and keeps the phone's copy otherwise.
     */
    static String mergeNotes(String local, String backup) {
        if (blank(local)) return backup;
        if (blank(backup)) return local;
        JSONArray mine, theirs;
        try {
            mine = new JSONArray(local);
            theirs = new JSONArray(backup);
        } catch (Throwable t) {
            return null;
        }
        Map<String, JSONObject> myCats = new HashMap<String, JSONObject>();
        JSONArray out = new JSONArray();
        for (int i = 0; i < mine.length(); i++) {
            JSONObject cat = mine.optJSONObject(i);
            if (cat == null) continue;
            myCats.put(cat.optString("id", ""), cat);
            out.put(cat);
        }
        for (int i = 0; i < theirs.length(); i++) {
            JSONObject cat = theirs.optJSONObject(i);
            if (cat == null) continue;
            JSONObject here = myCats.get(cat.optString("id", ""));
            if (here == null) {
                out.put(cat);
                continue;
            }
            JSONArray myNotes = here.optJSONArray("notes");
            if (myNotes == null) {
                myNotes = new JSONArray();
                try { here.put("notes", myNotes); } catch (Throwable ignored) { continue; }
            }
            Map<String, Integer> at = new HashMap<String, Integer>();
            for (int j = 0; j < myNotes.length(); j++) {
                JSONObject n = myNotes.optJSONObject(j);
                if (n != null) at.put(n.optString("id", ""), j);
            }
            JSONArray theirNotes = cat.optJSONArray("notes");
            if (theirNotes == null) continue;
            for (int j = 0; j < theirNotes.length(); j++) {
                JSONObject n = theirNotes.optJSONObject(j);
                if (n == null) continue;
                Integer where = at.get(n.optString("id", ""));
                if (where == null) {
                    myNotes.put(n);
                    continue;
                }
                JSONObject old = myNotes.optJSONObject(where);
                long oldTime = old == null ? 0 : old.optLong("time", 0);
                long newTime = n.optLong("time", 0);
                if (newTime > oldTime) {
                    try { myNotes.put(where, n); } catch (Throwable ignored) { }
                }
            }
        }
        return out.toString();
    }
}
