package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.List;

/** Document Converter, first screen: choose the document from the phone or from the library. */
public class ConverterStartActivity extends Activity {
    private static final int REQ_PICK = 41;
    private static final long MAX_COPY = 300L * 1024 * 1024;
    private TextView status;
    private volatile boolean working;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, "Document Converter", "Convert between PDF, Word, text and EPUB. Works without internet.");
        Button phone = Ui.bigButton(this, "Choose from your phone", "Choose from your phone. A PDF, Word, text or EPUB file.", 0xFF00897B);
        Button lib = Ui.bigButton(this, "Choose from your library", "Choose from your library", 0xFF1E88E5);
        body.addView(phone);
        body.addView(lib);
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        phone.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                i.putExtra(Intent.EXTRA_MIME_TYPES, new String[] {"application/pdf", "text/plain", "application/epub+zip",
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "application/octet-stream"});
                startActivityForResult(i, REQ_PICK);
            }
        });
        lib.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { chooseFromLibrary(); }
        });
    }

    private void chooseFromLibrary() {
        final List<Library.Book> books = Library.list(this);
        if (books.isEmpty()) {
            status.setText("Your library is empty. Use Choose from your phone instead.");
            return;
        }
        String[] names = new String[books.size()];
        for (int i = 0; i < names.length; i++) names[i] = books.get(i).title;
        new AlertDialog.Builder(this).setTitle("Choose a document").setItems(names, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface d, int which) {
                Library.Book bk = books.get(which);
                next(bk.file(ConverterStartActivity.this), bk.ext, DocMeta.stripExt(bk.title, bk.ext), false);
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private void next(File f, String type, String title, boolean temp) {
        Intent i = new Intent(this, DocumentConverterActivity.class);
        i.putExtra("path", f.getAbsolutePath());
        i.putExtra("type", type);
        i.putExtra("title", title);
        i.putExtra("temp", temp);
        startActivity(i);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_PICK || res != RESULT_OK || data == null || data.getData() == null) return;
        if (working) { status.setText("Please wait, the file is being opened."); return; }
        final Uri uri = data.getData();
        final String name = displayName(uri);
        final String type = DocTypes.detect(name, getContentResolver().getType(uri));
        if (type == null) {
            status.setText("This file type is not supported. Choose a PDF, Word, text or EPUB file.");
            return;
        }
        status.setText("Opening " + name + " ...");
        working = true;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final File out = new File(getCacheDir(), "convsrc-" + System.currentTimeMillis() + "." + type);
                    InputStream in = getContentResolver().openInputStream(uri);
                    if (in == null) throw new Exception("no stream");
                    FileOutputStream fos = new FileOutputStream(out);
                    byte[] buf = new byte[65536];
                    int n;
                    long total = 0;
                    boolean tooBig = false;
                    while ((n = in.read(buf)) > 0) {
                        total += n;
                        if (total > MAX_COPY) { tooBig = true; break; }
                        fos.write(buf, 0, n);
                    }
                    fos.close();
                    in.close();
                    if (tooBig) {
                        out.delete();
                        working = false;
                        post("This file is too large. The limit is 300 MB.");
                        return;
                    }
                    working = false;
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() { status.setText(""); next(out, type, DocMeta.stripExt(name, type), true); }
                    });
                } catch (Exception e) {
                    working = false;
                    post("Could not open that file. Please try another document.");
                }
            }
        }).start();
    }

    private void post(final String msg) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() { status.setText(msg); }
        });
    }

    private String displayName(Uri uri) {
        String name = null;
        if ("file".equals(uri.getScheme()) && uri.getPath() != null) name = new File(uri.getPath()).getName();
        else {
            Cursor c = null;
            try {
                c = getContentResolver().query(uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null);
                if (c != null && c.moveToFirst()) {
                    int i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (i >= 0) name = c.getString(i);
                }
            } catch (Exception ignored) {
            } finally {
                if (c != null) c.close();
            }
        }
        if (name == null || name.trim().isEmpty()) name = "document";
        return DocMeta.decode(name);
    }
}
