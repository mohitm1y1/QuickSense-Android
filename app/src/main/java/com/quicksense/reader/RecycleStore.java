package com.quicksense.reader;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * The recycle bin. Deleting something now moves it here instead of destroying it, and it can be put
 * back until the retention period runs out.
 *
 * The bin keeps its own file (recycle.json) and its own folder (filesDir/recycle), which is nowhere
 * near the folders the library and cache sweeps clean, so a sweep can never empty it. Nothing in the
 * bin travels in a backup, and a restore leaves it alone: it is this phone's own last line of defence.
 */
final class RecycleStore {
    static final String NOTE = "note";
    static final String BOOK = "book";
    static final String LINK = "link";
    static final String CHECKLIST = "checklist";
    static final String RECORDING = "recording";

    /** Kept for ever unless he chooses a number of days. */
    static final int DEFAULT_DAYS = 30;

    static final class Item {
        String id = "";
        String type = "";
        String title = "";
        String detail = "";
        String payload = "";
        long at;
        /** The file or folder that was moved here, if this kind has one. */
        String moved = "";
    }

    private RecycleStore() {}

    static File file(Context c) { return new File(c.getFilesDir(), "recycle.json"); }

    static File dir(Context c) {
        File d = new File(c.getFilesDir(), "recycle");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("recycle", Context.MODE_PRIVATE); }

    static int days(Context c) { return sp(c).getInt("days", DEFAULT_DAYS); }

    static void setDays(Context c, int days) { sp(c).edit().putInt("days", Math.max(0, days)).apply(); }

    static synchronized List<Item> list(Context c) {
        List<Item> out = new ArrayList<Item>();
        File f = file(c);
        if (!f.exists()) return out;
        try {
            JSONArray a = new JSONArray(read(f));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                Item it = new Item();
                it.id = o.optString("id", "");
                it.type = o.optString("type", "");
                it.title = o.optString("title", "");
                it.detail = o.optString("detail", "");
                it.payload = o.optString("payload", "");
                it.at = o.optLong("at", 0);
                it.moved = o.optString("moved", "");
                if (!it.id.isEmpty()) out.add(it);
            }
        } catch (Throwable ignored) { }
        return out;
    }

    private static boolean save(Context c, List<Item> all) {
        try {
            JSONArray a = new JSONArray();
            for (Item it : all) {
                a.put(new JSONObject().put("id", it.id).put("type", it.type).put("title", it.title)
                        .put("detail", it.detail).put("payload", it.payload).put("at", it.at).put("moved", it.moved));
            }
            File tmp = new File(c.getFilesDir(), "recycle.json.tmp");
            FileOutputStream out = new FileOutputStream(tmp);
            try { out.write(a.toString().getBytes("UTF-8")); } finally { out.close(); }
            File target = file(c);
            return tmp.renameTo(target) || (target.delete() && tmp.renameTo(target));
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Puts something in the bin. A file or folder is moved in, so nothing is copied twice and the
     * original place is free. Returns the new id, or null when the bin could not be written.
     */
    static synchronized String put(Context c, String type, String title, String detail, String payload, File moved) {
        List<Item> all = list(c);
        Item it = new Item();
        it.id = "r" + System.currentTimeMillis() + "-" + (all.size() + 1);
        it.type = type;
        it.title = title == null ? "" : title;
        it.detail = detail == null ? "" : detail;
        it.payload = payload == null ? "" : payload;
        it.at = System.currentTimeMillis();
        if (moved != null && moved.exists()) {
            File dest = new File(dir(c), it.id + (moved.isDirectory() ? "" : "-" + moved.getName()));
            if (moved.renameTo(dest)) {
                it.moved = dest.getName();
            } else {
                it.moved = "";
            }
        }
        all.add(0, it);
        if (!save(c, all)) return null;
        sweep(c);
        return it.id;
    }

    /** Puts one item back where it came from. False when it cannot be done, with the reason shown. */
    static synchronized boolean restore(Context c, String id) {
        List<Item> all = list(c);
        Item it = null;
        for (Item x : all) if (x.id.equals(id)) it = x;
        if (it == null) return false;
        boolean done;
        try {
            if (NOTE.equals(it.type)) done = restoreNote(c, it);
            else if (BOOK.equals(it.type)) done = restoreBook(c, it);
            else if (LINK.equals(it.type)) done = restoreLink(c, it);
            else if (CHECKLIST.equals(it.type)) done = restoreChecklist(c, it);
            else if (RECORDING.equals(it.type)) done = restoreRecording(c, it);
            else done = false;
        } catch (Throwable t) {
            done = false;
        }
        if (!done) return false;
        all.remove(it);
        deleteMoved(c, it);
        return save(c, all);
    }

    /** Deletes one item for good. */
    static synchronized boolean purge(Context c, String id) {
        List<Item> all = list(c);
        Item it = null;
        for (Item x : all) if (x.id.equals(id)) it = x;
        if (it == null) return false;
        all.remove(it);
        deleteMoved(c, it);
        return save(c, all);
    }

    static synchronized int empty(Context c) {
        List<Item> all = list(c);
        int n = all.size();
        for (Item it : all) deleteMoved(c, it);
        all.clear();
        save(c, all);
        return n;
    }

    /** Removes items older than the retention period. A period of zero keeps everything for ever. */
    static synchronized int sweep(Context c) {
        int days = days(c);
        if (days <= 0) return 0;
        long cut = System.currentTimeMillis() - days * 24L * 3600 * 1000;
        List<Item> all = list(c);
        int removed = 0;
        for (int i = all.size() - 1; i >= 0; i--) {
            if (all.get(i).at < cut) {
                deleteMoved(c, all.get(i));
                all.remove(i);
                removed++;
            }
        }
        if (removed > 0) save(c, all);
        return removed;
    }

    static long size(Context c) {
        long total = 0;
        File d = dir(c);
        File[] l = d.listFiles();
        if (l != null) for (File f : l) total += sizeOf(f);
        File j = file(c);
        if (j.exists()) total += j.length();
        return total;
    }

    private static long sizeOf(File f) {
        if (f == null || !f.exists()) return 0;
        if (f.isFile()) return f.length();
        long n = 0;
        File[] l = f.listFiles();
        if (l != null) for (File x : l) n += sizeOf(x);
        return n;
    }

    private static void deleteMoved(Context c, Item it) {
        if (it.moved == null || it.moved.isEmpty()) return;
        File f = new File(dir(c), it.moved);
        deleteTree(f);
    }

    private static void deleteTree(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] l = f.listFiles();
            if (l != null) for (File x : l) deleteTree(x);
        }
        f.delete();
    }

    private static boolean restoreNote(Context c, Item it) throws Exception {
        JSONObject p = new JSONObject(it.payload);
        String catId = p.optString("catId", "");
        String catName = p.optString("catName", "Notes");
        JSONObject note = p.optJSONObject("note");
        if (note == null) return false;
        List<NotepadStore.Category> cats = NotepadStore.load(c);
        NotepadStore.Category cat = NotepadStore.find(cats, catId);
        if (cat == null) {
            cat = new NotepadStore.Category();
            cat.id = catId.isEmpty() ? NotepadStore.newId() : catId;
            cat.name = catName;
            cats.add(0, cat);
        }
        if (NotepadStore.findNote(cat, note.optString("id", "")) != null) return false;
        NotepadStore.Note n = new NotepadStore.Note();
        n.id = note.optString("id", NotepadStore.newId());
        n.title = note.optString("title", "");
        n.body = note.optString("body", "");
        n.time = note.optLong("time", System.currentTimeMillis());
        cat.notes.add(0, n);
        return NotepadStore.save(c, cats);
    }

    private static boolean restoreBook(Context c, Item it) throws Exception {
        JSONObject p = new JSONObject(it.payload);
        if (it.moved.isEmpty()) return false;
        File from = new File(dir(c), it.moved);
        if (!from.exists()) return false;
        return Library.putBack(c, p.optString("id", ""), p.optString("title", it.title),
                p.optString("ext", "pdf"), p.optString("key", ""), p.optLong("added", 0), p.optLong("opened", 0), from);
    }

    private static boolean restoreLink(Context c, Item it) throws Exception {
        JSONObject p = new JSONObject(it.payload);
        SharedPreferences prefs = c.getSharedPreferences("links", Context.MODE_PRIVATE);
        JSONArray a;
        try { a = new JSONArray(prefs.getString("items", "[]")); } catch (Throwable t) { return false; }
        String u = p.optString("u", "");
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && u.equals(o.optString("u", ""))) return false;
        }
        a.put(new JSONObject().put("t", p.optString("t", "")).put("u", u));
        prefs.edit().putString("items", a.toString()).apply();
        return true;
    }

    private static boolean restoreChecklist(Context c, Item it) throws Exception {
        JSONObject p = new JSONObject(it.payload);
        SharedPreferences prefs = c.getSharedPreferences("checklists", Context.MODE_PRIVATE);
        JSONArray a;
        try { a = new JSONArray(prefs.getString("lists", "[]")); } catch (Throwable t) { return false; }
        String n = p.optString("n", "");
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && n.equals(o.optString("n", ""))) return false;
        }
        a.put(p);
        prefs.edit().putString("lists", a.toString()).apply();
        return true;
    }

    private static boolean restoreRecording(Context c, Item it) throws Exception {
        if (it.moved.isEmpty()) return false;
        File from = new File(dir(c), it.moved);
        if (!from.exists()) return false;
        JSONObject p = new JSONObject(it.payload);
        String id = p.optString("id", from.getName());
        File dest = new File(Draft.root(c), id);
        if (dest.exists()) return false;
        return from.renameTo(dest);
    }

    /** What a person hears for one item: its kind and where it came from. */
    static String words(Item it) {
        String kind;
        if (NOTE.equals(it.type)) kind = "Note";
        else if (BOOK.equals(it.type)) kind = "Book";
        else if (LINK.equals(it.type)) kind = "Saved link";
        else if (CHECKLIST.equals(it.type)) kind = "Checklist";
        else if (RECORDING.equals(it.type)) kind = "Recording";
        else kind = "Item";
        String when = "";
        try {
            when = ", deleted " + new java.text.SimpleDateFormat("d MMM", java.util.Locale.US).format(new java.util.Date(it.at));
        } catch (Throwable ignored) { }
        return kind + ": " + it.title + when;
    }

    private static String read(File f) throws Exception {
        FileInputStream in = new FileInputStream(f);
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        try {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        } finally { in.close(); }
        return bo.toString("UTF-8");
    }
}
