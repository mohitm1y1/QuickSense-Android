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
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/** Books saved in app-private storage. The record list is library.json in the app files folder. */
public final class Library {
    private static final String TAG = "QuickSense";

    private Library() {}

    public static final class Book {
        public String id, title, ext, key;
        public long added, opened;
        public File file(Context c) { return new File(dir(c), id + "." + ext); }
    }

    private static File dir(Context c) {
        File d = new File(c.getFilesDir(), "library");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private static File index(Context c) { return new File(c.getFilesDir(), "library.json"); }

    public static synchronized List<Book> list(Context c) {
        File f = index(c);
        if (!f.exists()) return new ArrayList<Book>();
        List<Book> out = readIndex(f);
        if (out != null) return out;
        // The index could not be read. The last good copy is the whole point of keeping one.
        Log.e(TAG, "library.json could not be read, trying the last good copy");
        File bak = backupIndex(c);
        if (bak.exists()) {
            List<Book> fromBak = readIndex(bak);
            if (fromBak != null) {
                try {
                    copyFile(bak, f);
                    Log.e(TAG, "library index restored from library.json.bak");
                } catch (Exception e) {
                    Log.e(TAG, "library index could not be restored: " + e.getClass().getSimpleName());
                }
                return fromBak;
            }
        }
        return new ArrayList<Book>();
    }

    /** Null when the file cannot be read or parsed, so the caller can fall back. */
    private static List<Book> readIndex(File f) {
        try {
            InputStream in = new FileInputStream(f);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            try {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            } finally { in.close(); }
            JSONArray a = new JSONArray(bo.toString("UTF-8"));
            List<Book> out = new ArrayList<Book>();
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Book b = new Book();
                b.id = o.getString("id");
                b.title = o.getString("title");
                b.ext = o.getString("ext");
                b.key = o.optString("key", "");
                b.added = o.optLong("added", 0);
                b.opened = o.optLong("opened", 0);
                out.add(b);
            }
            return out;
        } catch (Exception e) {
            Log.e(TAG, "library index read failed: " + e.getClass().getSimpleName());
            return null;
        }
    }

    /**
     * Writes the index through a temporary file and only then replaces the real one, so a failure in
     * the middle can never leave half an index behind. The previous good copy is kept beside it.
     */
    private static void save(Context c, List<Book> books) throws Exception {
        JSONArray a = new JSONArray();
        for (Book b : books) {
            JSONObject o = new JSONObject();
            o.put("id", b.id);
            o.put("title", b.title);
            o.put("ext", b.ext);
            o.put("key", b.key);
            o.put("added", b.added);
            o.put("opened", b.opened);
            a.put(o);
        }
        byte[] bytes = a.toString().getBytes("UTF-8");
        // Read the new copy back before it is allowed near the real file.
        if (new JSONArray(new String(bytes, "UTF-8")).length() != books.size()) {
            throw new Exception("the library index did not read back");
        }
        File target = index(c);
        File tmp = new File(c.getFilesDir(), "library.json.tmp");
        FileOutputStream out = new FileOutputStream(tmp);
        try { out.write(bytes); } finally { out.close(); }
        if (target.exists()) {
            try { copyFile(target, backupIndex(c)); } catch (Exception e) { Log.e(TAG, "library backup failed: " + e.getClass().getSimpleName()); }
        }
        if (tmp.renameTo(target)) return;
        if (target.delete() && tmp.renameTo(target)) return;
        tmp.delete();
        throw new Exception("the library index could not be replaced");
    }

    private static File backupIndex(Context c) { return new File(c.getFilesDir(), "library.json.bak"); }

    private static void copyFile(File from, File to) throws Exception {
        InputStream in = new FileInputStream(from);
        try {
            FileOutputStream out = new FileOutputStream(to);
            try {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            } finally { out.close(); }
        } finally { in.close(); }
    }

    public static synchronized Book findByKey(Context c, String key) {
        for (Book b : list(c)) if (b.key.equals(key)) return b;
        return null;
    }

    /** Copies the file into the library and saves its record. */
    public static synchronized Book add(Context c, File src, String title, String ext, String key) throws Exception {
        Book b = new Book();
        b.id = "b" + System.currentTimeMillis();
        b.title = title;
        b.ext = ext;
        b.key = key;
        b.added = System.currentTimeMillis();
        File dst = b.file(c);
        File part = new File(dir(c), b.id + ".part");
        long copied = 0;
        try {
            InputStream in = new FileInputStream(src);
            try {
                FileOutputStream out = new FileOutputStream(part);
                try {
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) > 0) { out.write(buf, 0, n); copied += n; }
                } finally { out.close(); }
            } finally { in.close(); }
            if (copied <= 0 || !part.renameTo(dst)) throw new Exception("the book could not be copied into the library");
            List<Book> all = list(c);
            all.add(b);
            save(c, all);
            return b;
        } catch (Exception e) {
            // Nothing half-copied is left on the phone to confuse him or fill the storage.
            part.delete();
            dst.delete();
            Log.e(TAG, "library import failed: " + e.getClass().getSimpleName());
            throw e;
        }
    }

    public static synchronized void remove(Context c, Book b) throws Exception {
        List<Book> all = list(c);
        List<Book> keep = new ArrayList<Book>();
        for (Book x : all) if (!x.id.equals(b.id)) keep.add(x);
        save(c, keep);
        b.file(c).delete();
    }

    /**
     * Takes a book out of the list without deleting its file, and hands the file back, so the recycle
     * bin can keep it. Nothing is lost until the bin lets it go.
     */
    public static synchronized File detach(Context c, Book b) throws Exception {
        List<Book> all = list(c);
        List<Book> keep = new ArrayList<Book>();
        for (Book x : all) if (!x.id.equals(b.id)) keep.add(x);
        save(c, keep);
        return b.file(c);
    }

    /** Puts a book file back from the recycle bin and lists it again, under its own id. */
    public static synchronized boolean putBack(Context c, String id, String title, String ext, String key,
                                               long added, long opened, File from) throws Exception {
        if (id == null || id.isEmpty() || ext == null || ext.isEmpty() || from == null || !from.exists()) return false;
        List<Book> books = list(c);
        for (Book b : books) if (b.id.equals(id)) return false;   // the id is taken: never overwrite it
        File dest = new File(dir(c), id + "." + ext);
        if (dest.exists()) return false;                          // a file is already there: keep it
        copyFile(from, dest);
        if (!dest.exists()) return false;
        Book b = new Book();
        b.id = id;
        b.title = title == null || title.isEmpty() ? "Book" : title;
        b.ext = ext;
        b.key = key == null ? "" : key;
        b.added = added;
        b.opened = opened;
        books.add(0, b);
        save(c, books);
        return true;
    }

    /** Stable key for a book: SHA-1 of the file content, so the same book matches wherever it was opened from. */
    public static String sha1(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-1");
        InputStream in = new FileInputStream(f);
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        in.close();
        StringBuilder sb = new StringBuilder();
        for (byte x : md.digest()) sb.append(String.format("%02x", x));
        return sb.toString();
    }

    /** Removes temporary copies: shared files, restore leftovers, converter/analyzer inputs and old opened-file copies. */
    public static void cleanCache(Context c) {
        try {
            File cache = c.getCacheDir();
            File[] l = cache.listFiles();
            if (l == null) return;
            long old = System.currentTimeMillis() - 60L * 60 * 1000;
            for (File f : l) {
                String n = f.getName();
                if (n.equals("share") || n.equals("restore")) {
                    File[] in = f.listFiles();
                    if (in != null) for (File x : in) x.delete();
                    f.delete();
                } else if ((n.startsWith("convsrc-") || n.startsWith("analyze-") || n.startsWith("book-") || n.startsWith("current-book")) && f.lastModified() < old) {
                    f.delete();
                }
            }
        } catch (Exception ignored) {
        }
    }

    /**
     * Deletes only what is certainly rubbish: half-copied imports and a stale temporary index. A
     * finished book is never deleted here, even when the index does not list it, because a recovered
     * index can legitimately be missing books that are still on the phone.
     */
    public static synchronized int cleanup(Context c) {
        int removed = 0;
        try {
            File[] files = dir(c).listFiles();
            if (files != null) for (File f : files) {
                if (!f.getName().endsWith(".part")) continue;
                if (f.delete()) removed++;
            }
            File tmp = new File(c.getFilesDir(), "library.json.tmp");
            if (tmp.exists() && tmp.delete()) removed++;
        } catch (Exception e) {
            Log.e(TAG, "library cleanup failed: " + e.getClass().getSimpleName());
        }
        return removed;
    }

    /** Book files on the phone that the index does not list. They are offered back, never deleted. */
    public static synchronized List<File> unknownFiles(Context c) {
        List<File> out = new ArrayList<File>();
        try {
            java.util.Set<String> known = new java.util.HashSet<String>();
            for (Book b : list(c)) known.add(b.id + "." + b.ext);
            File[] files = dir(c).listFiles();
            if (files == null) return out;
            for (File f : files) {
                String n = f.getName();
                if (n.endsWith(".part") || known.contains(n)) continue;
                if (f.length() <= 0) continue;
                out.add(f);
            }
        } catch (Exception e) {
            Log.e(TAG, "library scan failed: " + e.getClass().getSimpleName());
        }
        return out;
    }

    /** Puts files that were found on the phone back into the index, so they show up again. */
    public static synchronized int recover(Context c, List<File> files) {
        int added = 0;
        try {
            List<Book> all = list(c);
            for (File f : files) {
                String n = f.getName();
                int dot = n.lastIndexOf('.');
                if (dot <= 0) continue;
                Book b = new Book();
                b.id = n.substring(0, dot);
                b.ext = n.substring(dot + 1);
                b.title = b.id;
                b.key = "";
                b.added = f.lastModified();
                b.opened = 0;
                boolean already = false;
                for (Book x : all) if (x.id.equals(b.id) && x.ext.equals(b.ext)) already = true;
                if (already) continue;
                all.add(b);
                added++;
            }
            if (added > 0) save(c, all);
        } catch (Exception e) {
            Log.e(TAG, "library recovery failed: " + e.getClass().getSimpleName());
        }
        return added;
    }

    /** A title safe to use as a file name when shared    /** A title safe to use as a file name when shared: no slashes or control characters, not too long. */
    public static String cleanTitle(String t) {
        if (t == null) return "Book";
        t = t.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", " ").replaceAll("\\s+", " ").trim();
        while (t.startsWith(".")) t = t.substring(1).trim();
        if (t.length() > 150) t = t.substring(0, 150).trim();
        return t.isEmpty() ? "Book" : t;
    }

    public static synchronized void rename(Context c, Book b, String title) throws Exception {
        title = cleanTitle(title);
        List<Book> all = list(c);
        for (Book x : all) if (x.id.equals(b.id)) x.title = title;
        save(c, all);
        b.title = title;
    }

    public static synchronized void touch(Context c, Book b) {
        try {
            List<Book> all = list(c);
            for (Book x : all) if (x.id.equals(b.id)) x.opened = System.currentTimeMillis();
            save(c, all);
        } catch (Exception ignored) {
        }
    }

    public static final String[] SORT_NAMES = {"Title A to Z", "Recently opened", "Date added, newest first"};

    public static void sort(List<Book> books, int mode) {
        final int m = mode;
        java.util.Collections.sort(books, new java.util.Comparator<Book>() {
            @Override
            public int compare(Book a, Book b) {
                if (m == 1) {
                    long ka = Math.max(a.opened, 0), kb = Math.max(b.opened, 0);
                    if (ka != kb) return ka < kb ? 1 : -1;
                } else if (m == 2) {
                    if (a.added != b.added) return a.added < b.added ? 1 : -1;
                }
                return a.title.compareToIgnoreCase(b.title);
            }
        });
    }
}
