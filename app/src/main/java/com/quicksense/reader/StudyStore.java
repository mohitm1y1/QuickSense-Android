package com.quicksense.reader;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Study mode: the paragraphs he highlighted, the notes he took from a page, the questions he wrote
 * with their answers, and the revision lists he put them in. One file, study.json, in the app's own
 * folder, written through a temporary file so a failure cannot leave half of it behind.
 *
 * Every item carries where it came from: the book's name, its page and the paragraph it was taken
 * from, so opening it again lands on the same place even in a different build.
 */
final class StudyStore {
    static final String TYPE_HIGHLIGHT = "highlight";
    static final String TYPE_NOTE = "note";
    static final String TYPE_QA = "qa";

    static final class Item {
        String id = "";
        String type = TYPE_NOTE;
        String book = "";
        String bookKey = "";
        String path = "";
        int page;
        int offset;
        String text = "";
        String question = "";
        String answer = "";
        long at;
    }

    static final class Revision {
        String id = "";
        String name = "";
        long at;
        final List<String> ids = new ArrayList<String>();
    }

    static final class Data {
        final List<Item> items = new ArrayList<Item>();
        final List<Revision> lists = new ArrayList<Revision>();
        boolean damaged;
    }

    private StudyStore() {}

    static File file(Context c) { return new File(c.getFilesDir(), "study.json"); }

    static synchronized Data read(Context c) {
        Data d = new Data();
        File f = file(c);
        if (!f.exists()) return d;
        try {
            JSONObject o = new JSONObject(readFile(f));
            JSONArray its = o.optJSONArray("items");
            if (its != null) for (int i = 0; i < its.length(); i++) {
                JSONObject j = its.optJSONObject(i);
                if (j == null) continue;
                Item it = new Item();
                it.id = j.optString("id", "");
                it.type = j.optString("type", TYPE_NOTE);
                it.book = j.optString("book", "");
                it.bookKey = j.optString("bookKey", "");
                it.path = j.optString("path", "");
                it.page = j.optInt("page", 0);
                it.offset = j.optInt("offset", 0);
                it.text = j.optString("text", "");
                it.question = j.optString("question", "");
                it.answer = j.optString("answer", "");
                it.at = j.optLong("at", 0);
                if (!it.id.isEmpty()) d.items.add(it);
            }
            JSONArray ls = o.optJSONArray("lists");
            if (ls != null) for (int i = 0; i < ls.length(); i++) {
                JSONObject j = ls.optJSONObject(i);
                if (j == null) continue;
                Revision r = new Revision();
                r.id = j.optString("id", "");
                r.name = j.optString("name", "");
                r.at = j.optLong("at", 0);
                JSONArray ids = j.optJSONArray("ids");
                if (ids != null) for (int k = 0; k < ids.length(); k++) r.ids.add(ids.optString(k, ""));
                if (!r.id.isEmpty()) d.lists.add(r);
            }
        } catch (Throwable t) {
            d.damaged = true;
        }
        return d;
    }

    /** Written to a temporary file first, then renamed over the old one. */
    static synchronized boolean save(Context c, Data d) {
        try {
            byte[] bytes = toJson(d).getBytes("UTF-8");
            JSONObject check = new JSONObject(new String(bytes, "UTF-8"));
            if (check.optJSONArray("items") == null) return false;
            File tmp = new File(c.getFilesDir(), "study.json.tmp");
            FileOutputStream out = new FileOutputStream(tmp);
            try { out.write(bytes); } finally { out.close(); }
            File target = file(c);
            if (tmp.renameTo(target)) return true;
            return target.delete() && tmp.renameTo(target);
        } catch (Throwable t) {
            return false;
        }
    }

    static String toJson(Data d) {
        try {
            JSONArray items = new JSONArray();
            for (Item it : d.items) {
                items.put(new JSONObject()
                        .put("id", it.id).put("type", it.type).put("book", it.book).put("bookKey", it.bookKey)
                        .put("path", it.path).put("page", it.page).put("offset", it.offset).put("text", it.text)
                        .put("question", it.question).put("answer", it.answer).put("at", it.at));
            }
            JSONArray lists = new JSONArray();
            for (Revision r : d.lists) {
                JSONArray ids = new JSONArray();
                for (String s : r.ids) ids.put(s);
                lists.put(new JSONObject().put("id", r.id).put("name", r.name).put("at", r.at).put("ids", ids));
            }
            return new JSONObject().put("items", items).put("lists", lists).toString();
        } catch (Throwable t) {
            return "{\"items\":[],\"lists\":[]}";
        }
    }

    static String newId() { return NotepadStore.newId(); }

    /** Removes an item, and takes it out of every revision list that held it. */
    static void remove(Data d, String id) {
        for (int i = d.items.size() - 1; i >= 0; i--) if (id.equals(d.items.get(i).id)) d.items.remove(i);
        for (Revision r : d.lists) r.ids.remove(id);
    }

    static Item find(Data d, String id) {
        for (Item it : d.items) if (it.id.equals(id)) return it;
        return null;
    }

    static Revision findList(Data d, String id) {
        for (Revision r : d.lists) if (r.id.equals(id)) return r;
        return null;
    }

    static int count(Data d, String type) {
        int n = 0;
        for (Item it : d.items) if (type.equals(it.type)) n++;
        return n;
    }

    /** The items of one revision list, in the order they were added. */
    static List<Item> inList(Data d, Revision r) {
        List<Item> out = new ArrayList<Item>();
        for (String id : r.ids) {
            Item it = find(d, id);
            if (it != null) out.add(it);
        }
        return out;
    }

    /** One line for a list of items, in the shape the screen reader hears it. */
    static String words(Item it) {
        String where = it.book == null || it.book.isEmpty() ? "" : " (" + it.book + ", page " + (it.page + 1) + ")";
        if (TYPE_QA.equals(it.type)) {
            String q = it.question == null ? "" : it.question.trim();
            String a = it.answer == null ? "" : it.answer.trim();
            return "Question: " + q + (a.isEmpty() ? "" : ". Answer: " + a) + where;
        }
        String t = it.text == null ? "" : it.text.trim();
        if (t.length() > 400) t = t.substring(0, 400) + " ...";
        return (TYPE_HIGHLIGHT.equals(it.type) ? "Highlight: " : "Note: ") + t + where;
    }

    /** Everything he saved, as one text file he can keep or send. */
    static String exportText(Context c) {
        Data d = read(c);
        StringBuilder sb = new StringBuilder();
        sb.append("QuickSense study notes\n");
        sb.append(new java.text.SimpleDateFormat("d MMM yyyy, HH:mm", java.util.Locale.US).format(new java.util.Date())).append("\n\n");
        if (d.items.isEmpty()) sb.append("No study items yet.\n");
        for (Item it : d.items) {
            sb.append(words(it)).append("\n\n");
        }
        if (!d.lists.isEmpty()) {
            sb.append("Revision lists\n");
            for (Revision r : d.lists) {
                sb.append("\n").append(r.name).append("\n");
                List<Item> its = inList(d, r);
                if (its.isEmpty()) sb.append("  (empty)\n");
                for (Item it : its) sb.append("  - ").append(words(it)).append("\n");
            }
        }
        return sb.toString();
    }

    /**
     * Merging two study files: items by id, and the newer copy wins; revision lists by id, and their
     * membership is joined. Null when the phone's own file cannot be read, so a merge can stop rather
     * than replace it.
     */
    static String merge(String local, String backup) {
        if (local == null || local.trim().isEmpty()) return backup;
        if (backup == null || backup.trim().isEmpty()) return local;
        try {
            JSONObject mine = new JSONObject(local);
            JSONObject theirs = new JSONObject(backup);
            Data out = new Data();
            fill(out, mine);
            Data from = new Data();
            fill(from, theirs);
            for (Item it : from.items) {
                Item here = find(out, it.id);
                if (here == null) out.items.add(it);
                else if (it.at > here.at) {
                    out.items.remove(here);
                    out.items.add(it);
                }
            }
            for (Revision r : from.lists) {
                Revision here = findList(out, r.id);
                if (here == null) {
                    out.lists.add(r);
                } else {
                    for (String id : r.ids) if (!here.ids.contains(id)) here.ids.add(id);
                    if (r.at > here.at) { here.name = r.name; here.at = r.at; }
                }
            }
            return toJson(out);
        } catch (Throwable t) {
            return null;
        }
    }

    private static void fill(Data d, JSONObject o) {
        JSONArray its = o.optJSONArray("items");
        if (its != null) for (int i = 0; i < its.length(); i++) {
            JSONObject j = its.optJSONObject(i);
            if (j == null) continue;
            Item it = new Item();
            it.id = j.optString("id", "");
            it.type = j.optString("type", TYPE_NOTE);
            it.book = j.optString("book", "");
            it.bookKey = j.optString("bookKey", "");
            it.path = j.optString("path", "");
            it.page = j.optInt("page", 0);
            it.offset = j.optInt("offset", 0);
            it.text = j.optString("text", "");
            it.question = j.optString("question", "");
            it.answer = j.optString("answer", "");
            it.at = j.optLong("at", 0);
            if (!it.id.isEmpty()) d.items.add(it);
        }
        JSONArray ls = o.optJSONArray("lists");
        if (ls != null) for (int i = 0; i < ls.length(); i++) {
            JSONObject j = ls.optJSONObject(i);
            if (j == null) continue;
            Revision r = new Revision();
            r.id = j.optString("id", "");
            r.name = j.optString("name", "");
            r.at = j.optLong("at", 0);
            JSONArray ids = j.optJSONArray("ids");
            if (ids != null) for (int k = 0; k < ids.length(); k++) r.ids.add(ids.optString(k, ""));
            if (!r.id.isEmpty()) d.lists.add(r);
        }
    }

    private static String readFile(File f) throws Exception {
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
