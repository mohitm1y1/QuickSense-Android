package com.quicksense.reader;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Notepad storage: categories with notes, in one private JSON file. */
final class NotepadStore {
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

    private NotepadStore() {}

    private static File file(Context c) { return new File(c.getFilesDir(), "notepad.json"); }

    static synchronized List<Category> load(Context c) {
        List<Category> out = new ArrayList<Category>();
        File f = file(c);
        if (!f.exists()) return out;
        try {
            FileInputStream in = new FileInputStream(f);
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            JSONArray a = new JSONArray(new String(bo.toByteArray(), "UTF-8"));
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
                out.add(cat);
            }
        } catch (Exception e) {
            // unreadable file: start empty
        }
        return out;
    }

    static synchronized boolean save(Context c, List<Category> cats) {
        try {
            JSONArray a = new JSONArray();
            for (Category cat : cats) {
                JSONObject o = new JSONObject().put("id", cat.id).put("name", cat.name);
                JSONArray ns = new JSONArray();
                for (Note n : cat.notes) ns.put(new JSONObject().put("id", n.id).put("title", n.title).put("body", n.body).put("time", n.time));
                o.put("notes", ns);
                a.put(o);
            }
            File tmp = new File(c.getFilesDir(), "notepad.json.tmp");
            FileOutputStream fo = new FileOutputStream(tmp);
            fo.write(a.toString().getBytes("UTF-8"));
            fo.close();
            return tmp.renameTo(file(c)) || (file(c).delete() && tmp.renameTo(file(c)));
        } catch (Exception e) {
            return false;
        }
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
