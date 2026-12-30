package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

public class LibraryActivity extends Activity {
    private LinearLayout list;
    private TextView status;
    /** The recovery offer is made once per visit to this screen, not on every refresh. */
    private boolean askedRecovery;
    private Button sortButton;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        float d = getResources().getDisplayMetrics().density;
        int pad = Math.round(16 * d);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        TextView head = new TextView(this);
        head.setText("Your library");
        head.setTextSize(26);
        head.setFocusable(true);
        root.addView(head);
        sortButton = new Button(this);
        sortButton.setMinHeight(Math.round(56 * d));
        sortButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { showSortDialog(); }
        });
        root.addView(sortButton);
        search = new android.widget.EditText(this);
        search.setHint("Search books");
        search.setContentDescription("Search books, edit box");
        search.setSingleLine(true);
        search.setTextSize(20);
        search.setMinHeight(Math.round(56 * d));
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b2, int d2) {}
            @Override public void onTextChanged(CharSequence c, int a, int b2, int d2) {}
            @Override public void afterTextChanged(android.text.Editable e) { refresh(); }
        });
        root.addView(search);
        status = new TextView(this);
        status.setTextSize(18);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        root.addView(status);
        ScrollView sv = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.setContentDescription("Your books");
        list.setContentDescription("Your books");
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);
        Ui.attachBar(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
        offerRecovery();
    }

    /**
     * A book on the phone that the index does not list is offered back, never deleted. This is what
     * makes a recovered index safe: falling back to library.json.bak can lose entries, and the files
     * themselves are still there to be recovered.
     */
    private void offerRecovery() {
        if (askedRecovery) return;
        final List<java.io.File> unknown = Library.unknownFiles(this);
        if (unknown.isEmpty()) return;
        askedRecovery = true;
        final int n = unknown.size();
        String msg = n + (n == 1 ? " document was" : " documents were") + " found outside your library index. Recover " + (n == 1 ? "it" : "them") + "?";
        new AlertDialog.Builder(this).setTitle("Documents found")
                .setMessage(msg)
                .setPositiveButton("Recover", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dlg, int w) {
                        int added = Library.recover(LibraryActivity.this, unknown);
                        String said = added == 0
                                ? "Nothing new was added. Those files are already in your library."
                                : added + (added == 1 ? " document was recovered." : " documents were recovered.");
                        status.setText(said);
                        status.announceForAccessibility(said);
                        refresh();
                    }
                })
                .setNegativeButton("Not now", null)
                .show();
    }

    private int sortMode() { return getSharedPreferences("library_prefs", MODE_PRIVATE).getInt("sort", 0); }

    private void showSortDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Sort books")
                .setSingleChoiceItems(Library.SORT_NAMES, sortMode(), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dlg, int which) {
                        getSharedPreferences("library_prefs", MODE_PRIVATE).edit().putInt("sort", which).apply();
                        dlg.dismiss();
                        refresh();
                        status.setText("Sorted by " + Library.SORT_NAMES[which]);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private android.widget.EditText search;

    private void refresh() {
        list.removeAllViews();
        final List<Library.Book> books = Library.list(this);
        Library.sort(books, sortMode());
        final int total = books.size();
        String q = search == null ? "" : search.getText().toString().trim().toLowerCase();
        if (!q.isEmpty()) {
            for (int i = books.size() - 1; i >= 0; i--) if (!books.get(i).title.toLowerCase().contains(q)) books.remove(i);
        }
        sortButton.setText("Sort: " + Library.SORT_NAMES[sortMode()]);
        sortButton.setContentDescription("Sort books. Now sorted by " + Library.SORT_NAMES[sortMode()]);
        if (total == 0) {
            status.setText("Your library is empty. Open a book and use Add to library.");
            return;
        }
        if (books.isEmpty()) {
            status.setText("No book matches that search.");
            return;
        }
        status.setText(!q.isEmpty() ? books.size() + " of " + total + " books" : (books.size() == 1 ? "1 book" : books.size() + " books"));
        float d = getResources().getDisplayMetrics().density;
        int pad = Math.round(8 * d);
        for (final Library.Book bk : books) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, pad, 0, pad * 2);
            TextView t = new TextView(this);
            t.setText(bk.title + " (." + bk.ext + ")");
            t.setTextSize(22);
            t.setFocusable(true);
            row.addView(t);
            LinearLayout btns = new LinearLayout(this);
            btns.setOrientation(LinearLayout.HORIZONTAL);
            Button open = new Button(this);
            open.setText("Open");
            open.setContentDescription("Open " + bk.title);
            open.setMinHeight(Math.round(56 * d));
            Button more = new Button(this);
            more.setText("More actions");
            more.setContentDescription("More actions for " + bk.title);
            more.setMinHeight(Math.round(56 * d));
            btns.addView(open, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            btns.addView(more, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            row.addView(btns);
            list.addView(row);
            open.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Library.touch(LibraryActivity.this, bk);
                    Intent i = new Intent(LibraryActivity.this, ReaderActivity.class);
                    i.putExtra(ReaderActivity.EXTRA_PATH, bk.file(LibraryActivity.this).getAbsolutePath());
                    i.putExtra(ReaderActivity.EXTRA_NAME, bk.title + "." + bk.ext);
                    i.putExtra(ReaderActivity.EXTRA_TYPE, bk.ext);
                    i.putExtra("key", bk.key);
                    i.putExtra("from_library", true);
                    startActivity(i);
                }
            });
            more.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { showMore(bk); }
            });
        }
    }

    private void showMore(final Library.Book bk) {
        final String[] items = {"Share", "Rename", "Remove"};
        new AlertDialog.Builder(this)
                .setTitle(bk.title)
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dlg, int which) {
                        if (which == 0) share(bk);
                        else if (which == 1) rename(bk);
                        else confirmRemove(bk);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static String mimeFor(String ext) {
        if ("pdf".equals(ext)) return "application/pdf";
        if ("epub".equals(ext)) return "application/epub+zip";
        if ("docx".equals(ext)) return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        return "text/plain";
    }

    private void share(Library.Book bk) {
        try {
            java.io.File dir = new java.io.File(getCacheDir(), "share");
            java.io.File[] old = dir.listFiles();
            if (old != null) for (java.io.File f : old) f.delete();
            dir.mkdirs();
            String safe = Library.cleanTitle(bk.title);
            if (safe.isEmpty()) safe = "book";
            java.io.File out = new java.io.File(dir, safe + "." + bk.ext);
            java.io.InputStream in = new java.io.FileInputStream(bk.file(this));
            java.io.FileOutputStream fo = new java.io.FileOutputStream(out);
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) fo.write(buf, 0, n);
            fo.close();
            in.close();
            android.net.Uri uri = androidx.core.content.FileProvider.getUriForFile(this, "com.quicksense.reader.fileprovider", out);
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType(mimeFor(bk.ext));
            send.putExtra(Intent.EXTRA_STREAM, uri);
            send.putExtra(Intent.EXTRA_SUBJECT, bk.title);
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(send, "Share " + bk.title));
        } catch (Exception e) {
            status.setText("Sorry, this book could not be shared.");
        }
    }

    private void rename(final Library.Book bk) {
        final android.widget.EditText input = new android.widget.EditText(this);
        input.setText(bk.title);
        input.setSelectAllOnFocus(true);
        input.setSingleLine(true);
        input.setContentDescription("New title for " + bk.title);
        android.widget.FrameLayout box = new android.widget.FrameLayout(this);
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(input);
        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("Rename")
                .setMessage("The file type ." + bk.ext + " stays the same.")
                .setView(box)
                .setPositiveButton("Rename", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        String t = input.getText().toString().trim();
                        if (t.isEmpty()) { status.setText("The title can not be empty."); return; }
                        try { Library.rename(LibraryActivity.this, bk, t); } catch (Exception ignored) {}
                        refresh();
                        status.setText("Renamed to " + t);
                    }
                })
                .setNegativeButton("Cancel", null)
                .create();
        dlg.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        dlg.show();
        input.requestFocus();
    }

    private void confirmRemove(final Library.Book bk) {
        new AlertDialog.Builder(this)
                .setTitle("Remove from library?")
                .setMessage(bk.title + " will move to the recycle bin, where you can put it back. Your original file is not touched.")
                .setPositiveButton("Remove", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dlg, int w) {
                        String binId = null;
                        java.io.File f = null;
                        try {
                            // The bin keeps the book file, so nothing is lost by a wrong press.
                            f = Library.detach(LibraryActivity.this, bk);
                            String payload = new org.json.JSONObject().put("id", bk.id).put("title", bk.title)
                                    .put("ext", bk.ext).put("key", bk.key).put("added", bk.added)
                                    .put("opened", bk.opened).toString();
                            binId = RecycleStore.put(LibraryActivity.this, RecycleStore.BOOK, bk.title, bk.ext, payload, f);
                            if (binId == null) {
                                // Nothing was recorded, so the book goes straight back into the library.
                                Library.putBack(LibraryActivity.this, bk.id, bk.title, bk.ext, bk.key,
                                        bk.added, bk.opened, f);
                            }
                        } catch (Exception e) {
                            binId = null;
                        }
                        refresh();
                        status.setText(binId == null
                                ? bk.title + " could not be moved to the recycle bin, so it is still in your library."
                                : bk.title + " moved to the recycle bin.");
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
}
