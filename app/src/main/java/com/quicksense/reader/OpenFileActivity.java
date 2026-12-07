package com.quicksense.reader;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * Where files opened from other apps, and files chosen inside a zip, arrive. A document never opens straight in the reader:
 * this screen first shows "Choose action". A zip goes to the zip viewer. Audio offers My Player.
 */
public class OpenFileActivity extends Activity {
    private LinearLayout box;
    private TextView status;
    private File file;
    private String name = "", type = "";
    private Uri audioUri;
    private int depth;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        PDFBoxResourceLoader.init(getApplicationContext());
        LinearLayout body = Ui.page(this, "Choose action", null, true, true);
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        body.addView(box);
        if (b == null) handle(getIntent());
        else { status.setText("Open a file from another app, or choose Back."); }
    }

    @Override
    protected void onNewIntent(Intent in) {
        super.onNewIntent(in);
        setIntent(in);
        handle(in);
    }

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

    private void handle(Intent in) {
        if (in == null) return;
        box.removeAllViews();
        // A file this app already copied (from inside a zip).
        String path = in.getStringExtra("path");
        if (path != null) {
            if (!OpenUtil.ownCopy(this, path)) { status.setText("That file could not be opened."); return; }
            name = in.getStringExtra("name") == null ? "file" : in.getStringExtra("name");
            type = in.getStringExtra("type") == null ? "" : in.getStringExtra("type");
            depth = in.getIntExtra("depth", 0);
            file = new File(path);
            in.removeExtra("path");
            route();
            return;
        }
        String action = in.getAction();
        Uri uri = null;
        String mime = in.getType();
        if (Intent.ACTION_VIEW.equals(action)) {
            uri = in.getData();
            if (uri != null && "file".equals(uri.getScheme()) && !fileUriAllowed(uri)) {
                status.setText("That file could not be opened from here. Open it from QuickSense instead.");
                return;
            }
        } else if (Intent.ACTION_SEND.equals(action)) {
            uri = in.getParcelableExtra(Intent.EXTRA_STREAM);
            if (uri == null) {
                CharSequence text = in.getCharSequenceExtra(Intent.EXTRA_TEXT);
                if (text != null && text.length() > 0) { shareText(text.toString()); return; }
            }
        }
        if (uri == null) { status.setText("No file was given. Open a file from another app, or choose Back."); return; }
        in.setAction(Intent.ACTION_MAIN); // do not handle the same intent twice
        final Uri u = uri;
        name = OpenUtil.displayName(this, u);
        String m = getContentResolver().getType(u);
        if (m == null) m = mime;
        String k = OpenUtil.kind(name, m);
        if (k == null) {
            status.setText("This file type is not supported. QuickSense opens PDF, Word (.docx), text, EPUB, zip and audio files.");
            return;
        }
        type = k;
        if ("audio".equals(k)) { audioUri = u; route(); return; }
        status.setText("Opening " + name + " ...");
        final boolean zip = "zip".equals(k);
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    OpenUtil.cleanOld(OpenFileActivity.this);
                    File dir = zip ? OpenUtil.zipDir(OpenFileActivity.this) : OpenUtil.booksDir(OpenFileActivity.this);
                    File out = new File(dir, "book-" + System.currentTimeMillis() + "." + (zip ? "zip" : type));
                    InputStream is = getContentResolver().openInputStream(u);
                    if (is == null) throw new Exception("no stream");
                    OpenUtil.copy(is, out, zip ? OpenUtil.MAX_ZIP_COPY : OpenUtil.MAX_COPY);
                    file = out;
                    runOnUiThread(new Runnable() { @Override public void run() { route(); } });
                } catch (final OpenUtil.TooBig e) {
                    post(zip ? "This zip file is too large to open. The limit is 2 GB." : "This file is too large to open. The limit is 300 MB.");
                } catch (Exception e) {
                    post("Could not open that file. Please try another one.");
                }
            }
        }).start();
    }

    private void post(final String s) {
        runOnUiThread(new Runnable() { @Override public void run() { status.setText(s); } });
    }

    private void shareText(final String text) {
        name = "Shared text.txt";
        type = "txt";
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    OpenUtil.cleanOld(OpenFileActivity.this);
                    File out = new File(OpenUtil.booksDir(OpenFileActivity.this), "book-" + System.currentTimeMillis() + ".txt");
                    FileOutputStream fo = new FileOutputStream(out);
                    fo.write(text.getBytes("UTF-8"));
                    fo.close();
                    file = out;
                    runOnUiThread(new Runnable() { @Override public void run() { route(); } });
                } catch (Exception e) { post("Could not open the shared text."); }
            }
        }).start();
    }

    private void route() {
        if ("zip".equals(type)) {
            if (depth >= ZipBrowseActivity.MAX_DEPTH) { status.setText("This zip is inside too many other zips, so it was not opened."); return; }
            startActivity(new Intent(this, ZipBrowseActivity.class).putExtra("path", file.getAbsolutePath()).putExtra("name", name).putExtra("depth", depth + 1));
            finish();
            return;
        }
        if ("audio".equals(type)) { showAudio(); return; }
        showDoc();
    }

    private void showDoc() {
        status.setText(name);
        Button reader = Ui.bigButton(this, "Document Reader", "Document Reader", 0xFF1E88E5);
        Button analyzer = Ui.bigButton(this, "Document Analyzer", "Document Analyzer", 0xFFF4511E);
        Button conv = Ui.bigButton(this, "Document Converter", "Document Converter", 0xFF8E24AA);
        Button lib = Ui.bigButton(this, "Add to library", "Add to library", 0xFF2E7D32);
        box.addView(reader);
        box.addView(analyzer);
        box.addView(conv);
        box.addView(lib);
        reader.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(OpenFileActivity.this, ReaderActivity.class).putExtra(ReaderActivity.EXTRA_PATH, file.getAbsolutePath())
                        .putExtra(ReaderActivity.EXTRA_NAME, name).putExtra(ReaderActivity.EXTRA_TYPE, type));
            }
        });
        analyzer.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(OpenFileActivity.this, DocumentAnalyzerActivity.class).putExtra("path", file.getAbsolutePath())
                        .putExtra("name", name).putExtra("type", type));
            }
        });
        conv.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(OpenFileActivity.this, DocumentConverterActivity.class).putExtra("path", file.getAbsolutePath())
                        .putExtra("type", type).putExtra("title", DocMeta.stripExt(name, type)).putExtra("temp", false));
            }
        });
        lib.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(OpenFileActivity.this, AddToLibraryActivity.class).putExtra(ReaderActivity.EXTRA_PATH, file.getAbsolutePath())
                        .putExtra(ReaderActivity.EXTRA_NAME, name).putExtra(ReaderActivity.EXTRA_TYPE, type));
            }
        });
    }

    /** Audio: only the actions that really exist. Audio trim and appending to a recording are not built yet. */
    private void showAudio() {
        status.setText(name);
        Button player = Ui.bigButton(this, "My Player", "My Player", 0xFF00695C);
        box.addView(player);
        player.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(OpenFileActivity.this, PlayerActivity.class);
                Uri u = audioUri != null ? audioUri : Uri.fromFile(file);
                i.setDataAndType(u, "audio/*");
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(i);
            }
        });
    }
}
