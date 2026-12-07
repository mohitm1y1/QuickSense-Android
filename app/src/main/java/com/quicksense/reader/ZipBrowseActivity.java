package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.List;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Zip viewer: shows the folders and files of a zip, one folder at a time, with Back going up a folder.
 * Only the list of names is read. A file is unpacked only when tapped, one at a time.
 * Safety: names are never used as file paths (every unpacked file gets our own name), names with ".." or a drive are hidden,
 * and the unpacked size is counted for real and limited.
 */
public class ZipBrowseActivity extends Activity {
    static final int MAX_DEPTH = 3;           // zips inside zips
    private static final int MAX_ENTRIES = 100000;
    private static final long MAX_ENTRY = OpenUtil.MAX_COPY;
    private static final long MAX_ADD_TOTAL = 1024L * 1024 * 1024;

    private static final class E {
        String[] segs;
        boolean dir;
        long size, csize;
        ZipEntry ze;
    }

    private ZipFile zf;
    private final List<E> entries = new ArrayList<E>();
    private final ArrayList<String> cwd = new ArrayList<String>();
    private int skipped;
    private boolean truncated;
    private String zipName = "zip";
    private int depth;
    private LinearLayout box;
    private TextView status;
    private volatile boolean busy, gone;
    private final Collator collator = Collator.getInstance();

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        final String path = getIntent().getStringExtra("path");
        String n = getIntent().getStringExtra("name");
        if (n != null) zipName = n;
        depth = getIntent().getIntExtra("depth", 1);
        LinearLayout body = Ui.page(this, "Zip file", null, true, true);
        status = Ui.text(this, "Opening " + zipName + " ...", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        body.addView(box);
        if (b != null && b.getStringArrayList("cwd") != null) cwd.addAll(b.getStringArrayList("cwd"));
        if (!OpenUtil.ownCopy(this, path)) { status.setText("That zip could not be opened."); return; }
        new Thread(new Runnable() {
            @Override
            public void run() {
                final String err = load(new File(path));
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (gone) return;
                        if (err != null) status.setText(err); else render();
                    }
                });
            }
        }).start();
    }

    /** Reads only the list of names. Returns an error message, or null. */
    private String load(File f) {
        try {
            try { zf = new ZipFile(f, StandardCharsets.UTF_8); }
            catch (Exception e) { zf = new ZipFile(f, Charset.forName("Cp437")); } // old zips with other name encodings
            Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry ze = en.nextElement();
                if (entries.size() >= MAX_ENTRIES) { truncated = true; break; }
                String nm = ze.getName().replace('\\', '/');
                boolean dir = nm.endsWith("/");
                String[] raw = nm.split("/");
                List<String> segs = new ArrayList<String>();
                boolean bad = false;
                for (String s : raw) {
                    if (s.isEmpty() || s.equals(".")) continue;
                    if (s.equals("..") || s.indexOf(':') >= 0 || s.indexOf('\0') >= 0) { bad = true; break; }
                    segs.add(s);
                }
                if (bad) { skipped++; continue; }
                if (segs.isEmpty() || segs.get(0).equals("__MACOSX")) continue;
                if (!dir && segs.get(segs.size() - 1).equals(".DS_Store")) continue;
                E e = new E();
                e.segs = segs.toArray(new String[0]);
                e.dir = dir;
                e.size = ze.getSize();
                e.csize = ze.getCompressedSize();
                e.ze = ze;
                entries.add(e);
            }
            return null;
        } catch (Exception e) {
            return "This zip file could not be read. It may be damaged, or protected with a password.";
        }
    }

    private boolean inCwd(E e) {
        if (e.segs.length <= cwd.size()) return false;
        for (int i = 0; i < cwd.size(); i++) if (!e.segs[i].equals(cwd.get(i))) return false;
        return true;
    }

    private static String join(List<String> l) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < l.size(); i++) { if (i > 0) sb.append(" / "); sb.append(l.get(i)); }
        return sb.toString();
    }

    private void render() {
        box.removeAllViews();
        final String where = cwd.isEmpty() ? zipName : zipName + ", folder " + join(cwd);
        TreeSet<String> folders = new TreeSet<String>(collator);
        final List<E> files = new ArrayList<E>();
        final List<E> books = new ArrayList<E>();
        for (E e : entries) {
            if (!inCwd(e)) continue;
            if (!e.dir && isBook(e)) books.add(e);
            if (e.segs.length == cwd.size() + 1 && !e.dir) files.add(e);
            else folders.add(e.segs[cwd.size()]);
        }
        Collections.sort(files, new Comparator<E>() {
            @Override public int compare(E x, E y) { return collator.compare(x.segs[x.segs.length - 1], y.segs[y.segs.length - 1]); }
        });
        TextView h = Ui.text(this, where, 22, true);
        h.setTypeface(null, android.graphics.Typeface.BOLD);
        h.setAccessibilityHeading(true);
        box.addView(h);
        if (!books.isEmpty()) {
            Button add = Ui.bigButton(this, "Add books to library", "Add " + books.size() + (books.size() == 1 ? " book" : " books") + " from this folder and its folders to library", 0xFF2E7D32);
            box.addView(add);
            add.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { confirmAdd(books); } });
        }
        for (final String f : folders) {
            Button bt = Ui.bigButton(this, f, f + ", folder", 0xFF6D4C41);
            box.addView(bt);
            bt.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { if (!busy) { cwd.add(f); render(); } }
            });
        }
        for (final E e : files) {
            String nm = e.segs[e.segs.length - 1];
            String sz = OpenUtil.size(e.size);
            Button bt = Ui.bigButton(this, nm + (sz.isEmpty() ? "" : ", " + sz), nm + (sz.isEmpty() ? "" : ", " + sz), 0xFF1E88E5);
            bt.setTextSize(18);
            box.addView(bt);
            bt.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { openEntry(e); } });
        }
        if (folders.isEmpty() && files.isEmpty()) box.addView(Ui.text(this, "This folder is empty.", 18, true));
        if (cwd.isEmpty() && skipped > 0) box.addView(Ui.text(this, skipped + (skipped == 1 ? " unsafe item was skipped." : " unsafe items were skipped."), 16, true));
        if (cwd.isEmpty() && truncated) box.addView(Ui.text(this, "This zip has more than " + MAX_ENTRIES + " items. Only the first " + MAX_ENTRIES + " are shown.", 16, true));
        status.setText(where + ". " + folders.size() + (folders.size() == 1 ? " folder, " : " folders, ") + files.size() + (files.size() == 1 ? " file." : " files."));
    }

    private static boolean isBook(E e) {
        String t = DocTypes.detect(e.segs[e.segs.length - 1], null);
        return t != null;
    }

    @Override
    public void onBackPressed() {
        if (!cwd.isEmpty() && !busy) { cwd.remove(cwd.size() - 1); render(); return; }
        super.onBackPressed();
    }

    @Override
    protected void onSaveInstanceState(Bundle o) {
        super.onSaveInstanceState(o);
        o.putStringArrayList("cwd", cwd);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        gone = true;
        try { if (zf != null) zf.close(); } catch (Exception ignored) {}
    }

    /** Unpacks one entry to a file with our own name, counting the real bytes. Never uses the entry name as a path. */
    private void extract(E e, File out, long max) throws Exception {
        if (e.size > max) throw new OpenUtil.TooBig("big");
        if (e.csize > 0 && e.size > 50L * 1024 * 1024 && e.size / e.csize > 500) throw new OpenUtil.TooBig("ratio");
        InputStream in = zf.getInputStream(e.ze);
        if (in == null) throw new Exception("no data");
        OpenUtil.copy(in, out, max);
    }

    private void openEntry(final E e) {
        if (busy) return;
        final String nm = e.segs[e.segs.length - 1];
        final String kind = OpenUtil.kind(nm, null);
        if (kind == null) { status.setText(nm + " is not a file type QuickSense can open. It opens PDF, Word, text, EPUB, zip and audio files."); return; }
        if ("zip".equals(kind) && depth >= MAX_DEPTH) { status.setText("This zip is inside too many other zips, so it was not opened."); return; }
        busy = true;
        status.setText("Opening " + nm + " ...");
        new Thread(new Runnable() {
            @Override
            public void run() {
                String err = null;
                File out = null;
                try {
                    OpenUtil.cleanOld(ZipBrowseActivity.this);
                    File dir = "zip".equals(kind) ? OpenUtil.zipDir(ZipBrowseActivity.this) : OpenUtil.booksDir(ZipBrowseActivity.this);
                    out = new File(dir, "zip-" + System.currentTimeMillis() + "." + ("audio".equals(kind) ? OpenUtil.ext(nm) : kind));
                    extract(e, out, "zip".equals(kind) ? OpenUtil.MAX_ZIP_COPY : MAX_ENTRY);
                } catch (OpenUtil.TooBig t) {
                    err = nm + " is too large or looks like a zip bomb, so it was not opened.";
                } catch (Exception x) {
                    err = "Could not open " + nm + ". The zip may be damaged.";
                }
                final String fe = err;
                final File fo = out;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        busy = false;
                        if (gone) return;
                        if (fe != null) { status.setText(fe); return; }
                        status.setText(nm);
                        startActivity(new Intent(ZipBrowseActivity.this, OpenFileActivity.class).putExtra("path", fo.getAbsolutePath())
                                .putExtra("name", nm).putExtra("type", kind).putExtra("depth", depth));
                    }
                });
            }
        }).start();
    }

    private void confirmAdd(final List<E> books) {
        new AlertDialog.Builder(this).setTitle("Add books to library")
                .setMessage("Add " + books.size() + (books.size() == 1 ? " book" : " books") + " from this folder and the folders inside it? Books already in your library are skipped.")
                .setPositiveButton("Add", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { addAll(books); }
                }).setNegativeButton("Cancel", null).show();
    }

    private void addAll(final List<E> books) {
        if (busy) return;
        busy = true;
        status.setText("Adding " + books.size() + " books ...");
        new Thread(new Runnable() {
            @Override
            public void run() {
                int added = 0, had = 0, failed = 0;
                long total = 0;
                boolean stopped = false;
                for (int i = 0; i < books.size() && !gone; i++) {
                    E e = books.get(i);
                    String nm = e.segs[e.segs.length - 1];
                    String type = DocTypes.detect(nm, null);
                    File tmp = new File(getCacheDir(), "zipadd-" + System.currentTimeMillis() + "." + type);
                    try {
                        if (total + Math.max(0, e.size) > MAX_ADD_TOTAL) { stopped = true; break; }
                        extract(e, tmp, MAX_ENTRY);
                        total += tmp.length();
                        String key = Library.sha1(tmp);
                        if (Library.findByKey(ZipBrowseActivity.this, key) != null) had++;
                        else {
                            Library.add(ZipBrowseActivity.this, tmp, Library.cleanTitle(DocMeta.stripExt(nm, type)), type, key);
                            added++;
                        }
                    } catch (Exception x) {
                        failed++;
                    } finally {
                        tmp.delete();
                    }
                    final String p = "Added " + added + " of " + books.size() + ".";
                    if ((i + 1) % 5 == 0) runOnUiThread(new Runnable() { @Override public void run() { if (!gone) status.setText(p); } });
                }
                String m = "Done. " + added + (added == 1 ? " book was added." : " books were added.");
                if (had > 0) m += " " + had + " already in your library.";
                if (failed > 0) m += " " + failed + " could not be added.";
                if (stopped) m += " Stopped early because the books are over 1 GB in total.";
                final String fm = m;
                runOnUiThread(new Runnable() { @Override public void run() { busy = false; if (!gone) status.setText(fm); } });
            }
        }).start();
    }
}
