package com.quicksense.reader;

import android.content.Context;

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
        List<Book> out = new ArrayList<Book>();
        try {
            File f = index(c);
            if (!f.exists()) return out;
            InputStream in = new FileInputStream(f);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            JSONArray a = new JSONArray(bo.toString("UTF-8"));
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
        } catch (Exception ignored) {
        }
        return out;
    }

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
        FileOutputStream out = new FileOutputStream(index(c));
        out.write(a.toString().getBytes("UTF-8"));
        out.close();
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
        InputStream in = new FileInputStream(src);
        FileOutputStream out = new FileOutputStream(dst);
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        out.close();
        in.close();
        List<Book> all = list(c);
        all.add(b);
        save(c, all);
        return b;
    }

    public static synchronized void remove(Context c, Book b) throws Exception {
        List<Book> all = list(c);
        List<Book> keep = new ArrayList<Book>();
        for (Book x : all) if (!x.id.equals(b.id)) keep.add(x);
        save(c, keep);
        b.file(c).delete();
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

    /** A title safe to use as a file name when shared: no slashes or control characters, not too long. */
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
