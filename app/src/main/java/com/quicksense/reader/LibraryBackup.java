package com.quicksense.reader;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** Library backup to one zip file, and restore from it. Restore adds books; it never removes or overwrites. */
public final class LibraryBackup {
    private LibraryBackup() {}

    /** Returns number of books written. */
    public static int backup(Context c, Uri dest) throws Exception {
        List<Library.Book> books = Library.list(c);
        OutputStream os = c.getContentResolver().openOutputStream(dest);
        if (os == null) throw new Exception("no output");
        ZipOutputStream z = new ZipOutputStream(os);
        try {
            JSONArray idx = new JSONArray();
            int n = 0;
            SharedPreferences pos = c.getSharedPreferences("reader_positions", Context.MODE_PRIVATE);
            JSONObject positions = new JSONObject();
            for (Library.Book b : books) {
                File f = b.file(c);
                if (!f.exists()) continue;
                JSONObject o = new JSONObject();
                o.put("title", b.title);
                o.put("ext", b.ext);
                o.put("key", b.key);
                o.put("added", b.added);
                o.put("file", "files/" + n + "." + b.ext);
                idx.put(o);
                if (pos.contains(b.key)) positions.put(b.key, pos.getInt(b.key, 0));
                z.putNextEntry(new ZipEntry("files/" + n + "." + b.ext));
                InputStream in = new FileInputStream(f);
                byte[] buf = new byte[65536];
                int r;
                while ((r = in.read(buf)) > 0) z.write(buf, 0, r);
                in.close();
                z.closeEntry();
                n++;
            }
            JSONObject root = new JSONObject();
            root.put("app", "QuickSense");
            root.put("books", idx);
            root.put("positions", positions);
            z.putNextEntry(new ZipEntry("index.json"));
            z.write(root.toString().getBytes("UTF-8"));
            z.closeEntry();
            return n;
        } finally {
            z.close();
        }
    }

    private static final long MAX_ENTRY = 200L * 1024 * 1024, MAX_TOTAL = 1024L * 1024 * 1024, MAX_INDEX = 4L * 1024 * 1024;
    private static final int MAX_ENTRIES = 3000;

    private static boolean okExt(String ext) { return ext.equals("pdf") || ext.equals("docx") || ext.equals("txt") || ext.equals("epub"); }

    /** Returns {added, alreadyThere}. */
    public static int[] restore(Context c, Uri src) throws Exception {
        File tmp = new File(c.getCacheDir(), "restore");
        deleteDir(tmp);
        tmp.mkdirs();
        try {
            return restoreInto(c, src, tmp);
        } finally {
            deleteDir(tmp);
        }
    }

    private static int[] restoreInto(Context c, Uri src, File tmp) throws Exception {
        String indexJson = null;
        InputStream in = c.getContentResolver().openInputStream(src);
        if (in == null) throw new Exception("no input");
        ZipInputStream z = new ZipInputStream(in);
        long total = 0;
        int entries = 0;
        try {
            ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                if (++entries > MAX_ENTRIES) throw new Exception("This backup has too many files.");
                if (e.isDirectory()) continue;
                String full = e.getName();
                // Only the last part of the name is ever used, so nothing can be written outside the folder.
                String name = full.substring(full.lastIndexOf('/') + 1);
                if (name.isEmpty() || name.equals("..") || name.indexOf('\\') >= 0 || name.indexOf('\0') >= 0) continue;
                if (full.equals("index.json")) {
                    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                    byte[] buf = new byte[65536];
                    int r;
                    while ((r = z.read(buf)) > 0) {
                        total += r;
                        if (bo.size() + r > MAX_INDEX || total > MAX_TOTAL) throw new Exception("This backup index is too large.");
                        bo.write(buf, 0, r);
                    }
                    indexJson = bo.toString("UTF-8");
                } else if (full.startsWith("files/")) {
                    int dot = name.lastIndexOf('.');
                    String ext = dot < 0 ? "" : name.substring(dot + 1).toLowerCase(java.util.Locale.ROOT);
                    if (!okExt(ext) || !name.matches("[A-Za-z0-9_.\\-]{1,100}")) continue; // checked before anything is written
                    File out = new File(tmp, name);
                    FileOutputStream fo = new FileOutputStream(out);
                    try {
                        byte[] buf = new byte[65536];
                        int r;
                        long mine = 0;
                        while ((r = z.read(buf)) > 0) {
                            mine += r;
                            total += r;
                            if (mine > MAX_ENTRY || total > MAX_TOTAL) throw new Exception("This backup is too large.");
                            fo.write(buf, 0, r);
                        }
                    } finally {
                        fo.close();
                    }
                }
            }
        } finally {
            z.close();
        }
        if (indexJson == null) throw new Exception("not a QuickSense backup");
        JSONObject root = new JSONObject(indexJson);
        JSONArray books = root.getJSONArray("books");
        if (books.length() > MAX_ENTRIES) throw new Exception("This backup lists too many books.");
        int added = 0, there = 0;
        for (int i = 0; i < books.length(); i++) {
            JSONObject o = books.getJSONObject(i);
            String key = o.optString("key", "");
            File f = new File(tmp, new File(o.getString("file")).getName());
            if (!f.exists()) continue;
            if (key.isEmpty()) key = Library.sha1(f);
            if (Library.findByKey(c, key) != null) { there++; continue; }
            String ext = o.getString("ext");
            if (!okExt(ext)) continue;
            Library.add(c, f, Library.cleanTitle(o.getString("title")), ext, key);
            added++;
            Thread.sleep(2); // book ids are time based
        }
        JSONObject positions = root.optJSONObject("positions");
        if (positions != null) {
            SharedPreferences.Editor ed = c.getSharedPreferences("reader_positions", Context.MODE_PRIVATE).edit();
            SharedPreferences cur = c.getSharedPreferences("reader_positions", Context.MODE_PRIVATE);
            java.util.Iterator<String> it = positions.keys();
            while (it.hasNext()) {
                String k = it.next();
                if (!cur.contains(k)) ed.putInt(k, positions.optInt(k, 0));
            }
            ed.apply();
        }
        return new int[] {added, there};
    }

    private static void deleteDir(File d) {
        File[] l = d.listFiles();
        if (l != null) for (File f : l) f.delete();
        d.delete();
    }
}
