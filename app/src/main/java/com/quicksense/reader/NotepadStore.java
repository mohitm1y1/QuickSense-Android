package com.quicksense.reader;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Notepad storage: categories with notes, in one private JSON file.
 *
 * Notes are the one thing here that cannot be recreated, so this class is careful in three ways.
 * A file that is there but unreadable is told apart from a file that is simply not there yet, and an
 * unreadable file is never overwritten. Every save keeps the previous good file as notepad.json.bak,
 * and a save only replaces the real file after the new copy has been parsed back.
 */
final class NotepadStore {
    private static final String TAG = "QuickSense";

    static final class Note {
        String id;
        String title;
        String body;
        long time;
    }

    static final class Category {
        String id;
        String name;
        final List<Note> notes = new ArrayList<Note>();
    }

    /** What reading the file produced, and whether the file was missing or unreadable. */
    static final class Load {
        final List<Category> cats = new ArrayList<Category>();
        boolean missing;
        boolean damaged;
        String problem;
    }

    private NotepadStore() {}

    private static File file(Context c) { return new File(c.getFilesDir(), "notepad.json"); }
    private static File backup(Context c) { return new File(c.getFilesDir(), "notepad.json.bak"); }
    private static File keptDamaged(Context c) { return new File(c.getFilesDir(), "notepad.json.bad"); }

    /** Reads the notes. A missing file is normal; an unreadable one is reported, never hidden. */
    static synchronized Load read(Context c) {
        Load out = new Load();
        File f = file(c);
        if (!f.exists()) { out.missing = true; return out; }
        String text = readFile(f);
        if (text == null) {
            out.damaged = true;
            out.problem = "Your notes could not be read from this phone.";
            return out;
        }
        try {
            parse(text, out.cats);
        } catch (Exception e) {
            out.cats.clear();
            out.damaged = true;
            out.problem = "Your notes could not be loaded because the file is damaged.";
            Log.e(TAG, "notepad.json could not be parsed: " + e.getClass().getSimpleName());
        }
        return out;
    }

    static synchronized List<Category> load(Context c) { return read(c).cats; }

    /** True when the file is there but unreadable, which is when saving must stop. */
    static synchronized boolean isDamaged(Context c) { return read(c).damaged; }

    static synchronized boolean save(Context c, List<Category> cats) {
        Load now = read(c);
        if (now.damaged) {
            // Writing now would replace the only copy of his notes with an empty list.
            Log.e(TAG, "notepad save refused: the existing file is damaged");
            return false;
        }
        File target = file(c);
        File tmp = new File(c.getFilesDir(), "notepad.json.tmp");
        try {
            byte[] bytes = toJson(cats).toString().getBytes("UTF-8");
            // Parse what was written before it is allowed near the real file.
            List<Category> check = new ArrayList<Category>();
            parse(new String(bytes, "UTF-8"), check);
            if (check.size() != cats.size()) throw new Exception("written copy did not read back");
            FileOutputStream fo = new FileOutputStream(tmp);
            try { fo.write(bytes); } finally { fo.close(); }
            // Keep the last good file, so a damaged save can always be undone by hand.
            if (target.exists()) copy(target, backup(c));
            if (tmp.renameTo(target)) return true;
            if (target.delete() && tmp.renameTo(target)) return true;
            Log.e(TAG, "notepad save could not replace the file");
            return false;
        } catch (Exception e) {
            Log.e(TAG, "notepad save failed: " + e.getClass().getSimpleName());
            tmp.delete();
            return false;
        }
    }

    /** Puts the last good copy back. Used when the file was damaged. */
    static synchronized boolean restoreBackup(Context c) {
        File bak = backup(c);
        if (!bak.exists()) return false;
        String text = readFile(bak);
        if (text == null) return false;
        try {
            List<Category> check = new ArrayList<Category>();
            parse(text, check);
        } catch (Exception e) {
            return false;
        }
        File tmp = new File(c.getFilesDir(), "notepad.json.tmp");
        try {
            copy(bak, tmp);
            if (tmp.renameTo(file(c))) return true;
            if (file(c).delete() && tmp.renameTo(file(c))) return true;
        } catch (Exception e) {
            Log.e(TAG, "notepad restore failed: " + e.getClass().getSimpleName());
        }
        return false;
    }

    /** Keeps the damaged file under another name and starts with an empty notepad. */
    static synchronized boolean keepDamagedAndStartEmpty(Context c) {
        File bad = keptDamaged(c);
        if (bad.exists()) bad.delete();
        File f = file(c);
        if (!f.exists()) return true;
        return f.renameTo(bad);
    }

    /** True when there is a last good copy to go back to. */
    static synchronized boolean hasBackup(Context c) { return backup(c).exists(); }

    private static JSONArray toJson(List<Category> cats) throws Exception {
        JSONArray a = new JSONArray();
        for (Category cat : cats) {
            JSONObject o = new JSONObject().put("id", cat.id).put("name", cat.name);
            JSONArray ns = new JSONArray();
            for (Note n : cat.notes) ns.put(new JSONObject().put("id", n.id).put("title", n.title).put("body", n.body).put("time", n.time));
            o.put("notes", ns);
            a.put(o);
        }
        return a;
    }

    private static void parse(String text, List<Category> into) throws Exception {
        JSONArray a = new JSONArray(text);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            Category cat = new Category();
            cat.id = o.getString("id");
            cat.name = o.getString("name");
            JSONArray ns = o.optJSONArray("notes");
            if (ns != null) for (int j = 0; j < ns.length(); j++) {
                JSONObject no = ns.getJSONObject(j);
                Note nt = new Note();
                nt.id = no.getString("id");
                nt.title = no.optString("title", "");
                nt.body = no.optString("body", "");
                nt.time = no.optLong("time", 0);
                cat.notes.add(nt);
            }
            into.add(cat);
        }
    }

    private static String readFile(File f) {
        try {
            InputStream in = new FileInputStream(f);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            return new String(bo.toByteArray(), "UTF-8");
        } catch (Exception e) {
            Log.e(TAG, "notepad file could not be read: " + e.getClass().getSimpleName());
            return null;
        }
    }

    private static void copy(File from, File to) throws Exception {
        InputStream in = new FileInputStream(from);
        try {
            FileOutputStream out = new FileOutputStream(to);
            try {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            } finally { out.close(); }
        } finally { in.close(); }
    }

    static String newId() { return UUID.randomUUID().toString(); }

    static Category find(List<Category> cats, String id) {
        for (Category c : cats) if (c.id.equals(id)) return c;
        return null;
    }

    static Note findNote(Category c, String id) {
        if (c == null || id == null) return null;
        for (Note n : c.notes) if (n.id.equals(id)) return n;
        return null;
    }
}
