package com.quicksense.reader;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

public class DocReaderActivity extends Activity {

    private static final int REQ_OPEN = 1;
    private static final long MAX_COPY = 300L * 1024 * 1024;
    private TextView statusText;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        AppSettings.applyTheme(this);
        super.onCreate(savedInstanceState);
        PDFBoxResourceLoader.init(getApplicationContext());
        setContentView(R.layout.activity_docreader);
        Ui.attachBar(this);
        statusText = findViewById(R.id.statusText);
        Button openButton = findViewById(R.id.openButton);
        openButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("*/*");
                intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[] {
                        "application/pdf",
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                        "text/plain",
                        "application/epub+zip",
                        "application/octet-stream"});
                startActivityForResult(intent, REQ_OPEN);
            }
        });
        findViewById(R.id.libraryButton).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { startActivity(new Intent(DocReaderActivity.this, LibraryActivity.class)); }
        });
        // A file opened from a file manager or another app ("Open with" / "Share").
        if (savedInstanceState == null) handleIncoming(getIntent());
    }

    /** Called when the app is already running and another file is opened with it. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncoming(intent);
    }

    /** file:// is only accepted for shared storage, never for this app's own private folders. */
    private boolean fileUriAllowed(Uri uri) {
        try {
            String p = new File(uri.getPath()).getCanonicalPath();
            String own = getApplicationInfo().dataDir;
            if (p.startsWith(own) || p.contains("/Android/data/" + getPackageName())) return false;
            return p.startsWith("/storage/") || p.startsWith("/sdcard/") || p.startsWith("/mnt/");
        } catch (Exception e) {
            return false;
        }
    }

    private void handleIncoming(Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        Uri uri = null;
        String mime = intent.getType();
        if (Intent.ACTION_VIEW.equals(action)) {
            uri = intent.getData();
            if (uri != null && "file".equals(uri.getScheme()) && !fileUriAllowed(uri)) {
                statusText.setText("That file could not be opened from here. Use Open document instead.");
                return;
            }
        } else if (Intent.ACTION_SEND.equals(action)) {
            uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (uri == null) {
                CharSequence text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
                if (text != null && text.length() > 0) {
                    openSharedText(text.toString());
                    return;
                }
            }
        }
        if (uri != null) {
            // Do not process the same intent again if the activity is recreated.
            intent.setAction(Intent.ACTION_MAIN);
            openUri(uri, mime);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_OPEN || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        openUri(data.getData(), null);
    }

    /** Opened copies live in the app's own files folder, not the cache, so the phone cannot clear a book while it is being read.
     *  Only copies older than a week are removed, and the newest five are always kept. */
    private File booksDir() {
        File d = new File(getFilesDir(), "open_books");
        d.mkdirs();
        return d;
    }

    private void cleanOldCopies() {
        File[] old = booksDir().listFiles();
        if (old == null) return;
        java.util.Arrays.sort(old, new java.util.Comparator<File>() {
            @Override public int compare(File x, File y) { return Long.compare(y.lastModified(), x.lastModified()); }
        });
        long week = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000;
        for (int i = 5; i < old.length; i++) if (old[i].lastModified() < week) old[i].delete();
        // Copies left in the cache by older versions.
        File[] c = getCacheDir().listFiles();
        if (c != null) for (File f : c) if (f.getName().startsWith("current-book")) f.delete();
    }

    private void openSharedText(final String text) {
        statusText.setText("Opening shared text ...");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    cleanOldCopies();
                    File out = new File(booksDir(), "book-" + System.currentTimeMillis() + ".txt");
                    FileOutputStream fos = new FileOutputStream(out);
                    fos.write(text.getBytes("UTF-8"));
                    fos.close();
                    startReader(out, "Shared text.txt", "txt");
                } catch (final Exception e) {
                    showStatus("Could not open the shared text.");
                }
            }
        }).start();
    }

    private void openUri(final Uri uri, final String intentMime) {
        final String name = displayName(uri);
        String mime = getContentResolver().getType(uri);
        if (mime == null) mime = intentMime;
        final String type = DocTypes.detect(name, mime);
        if (type == null) {
            statusText.setText("This file type is not supported. Please choose a PDF, Word (.docx), text (.txt) or EPUB file.");
            return;
        }
        statusText.setText("Opening " + name + " ...");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    cleanOldCopies();
                    File out = new File(booksDir(), "book-" + System.currentTimeMillis() + "." + type);
                    InputStream in = getContentResolver().openInputStream(uri);
                    if (in == null) throw new Exception("no stream");
                    FileOutputStream fos = new FileOutputStream(out);
                    byte[] buf = new byte[65536];
                    int n;
                    long copied = 0;
                    while ((n = in.read(buf)) > 0) {
                        copied += n;
                        if (copied > MAX_COPY) { fos.close(); in.close(); out.delete(); showStatus("This file is too large to open. The limit is 300 MB."); return; }
                        fos.write(buf, 0, n);
                    }
                    fos.close();
                    in.close();
                    startReader(out, betterName(name, out, type), type);
                } catch (final Exception e) {
                    showStatus("Could not open that file. Please try another document.");
                }
            }
        }).start();
    }

    private void startReader(final File file, final String name, final String type) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                Intent intent = new Intent(DocReaderActivity.this, ReaderActivity.class);
                intent.putExtra(ReaderActivity.EXTRA_PATH, file.getAbsolutePath());
                intent.putExtra(ReaderActivity.EXTRA_NAME, name);
                intent.putExtra(ReaderActivity.EXTRA_TYPE, type);
                startActivity(intent);
                statusText.setText("");
            }
        });
    }

    private void showStatus(final String message) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() { statusText.setText(message); }
        });
    }

    private String displayName(Uri uri) {
        String name = null;
        if ("file".equals(uri.getScheme()) && uri.getPath() != null) {
            name = new File(uri.getPath()).getName();
        } else {
            Cursor c = null;
            try {
                c = getContentResolver().query(uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null);
                if (c != null && c.moveToFirst()) {
                    int i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (i >= 0 && c.getString(i) != null) name = c.getString(i);
                }
            } catch (Exception ignored) {
            } finally {
                if (c != null) c.close();
            }
        }
        if (name == null || name.trim().isEmpty()) {
            String seg = uri.getLastPathSegment();
            name = seg == null ? "document" : seg;
        }
        name = DocMeta.decode(name);
        return name == null || name.isEmpty() ? "document" : name;
    }

    /** The real file name, or when that is only an id (some apps), the document's own title. */
    private String betterName(String name, File copy, String type) {
        String base = DocMeta.stripExt(name, type);
        if (!DocMeta.junk(base)) return name;
        String t = DocMeta.metaTitle(copy, type);
        return t != null ? t + "." + type : name;
    }
}
