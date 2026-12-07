package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.FileProvider;

import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/** Document Creator: Title, Enter text, Choose format, Create document. Up to 100,000 characters. */
public class CreatorActivity extends Activity {
    private static final int MAX_CHARS = 100000;
    private static final int REQ_SAVE = 61;
    private static final String[] EXT = {"epub", "pdf", "txt", "docx"};
    private static final String[] NAME = {"EPUB", "PDF", "TXT", "DOCX"};
    private EditText title, text;
    private TextView countText, formatText, status;
    private int format = -1;
    private Button create;
    private LinearLayout outBox;
    private File made;
    private String madeExt, madeTitle;
    private volatile boolean working;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        PDFBoxResourceLoader.init(getApplicationContext());
        LinearLayout body = Ui.page(this, "Document Creator", "Write a document of up to 100,000 characters and save it.");

        TextView th = label("Title");
        body.addView(th);
        title = new EditText(this);
        title.setHint("Document title");
        title.setContentDescription("Document title, edit box");
        title.setMinHeight(Math.round(48 * getResources().getDisplayMetrics().density));
        title.setTextSize(20);
        title.setSingleLine(true);
        title.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        body.addView(title);

        body.addView(label("Document text"));
        text = new EditText(this);
        text.setHint("Document text");
        text.setContentDescription("Document text, edit box. Up to 100,000 characters.");
        text.setTextSize(20);
        text.setMinLines(8);
        text.setGravity(android.view.Gravity.TOP);
        text.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        text.setFilters(new InputFilter[] {new InputFilter.LengthFilter(MAX_CHARS)});
        body.addView(text);
        countText = Ui.text(this, "", 16, true);
        body.addView(countText);
        text.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int c, int d) {}
            @Override public void onTextChanged(CharSequence s, int a, int c, int d) {}
            @Override
            public void afterTextChanged(Editable e) { showCount(); }
        });
        showCount();

        body.addView(label("Choose format"));
        formatText = Ui.text(this, "Format: not chosen yet", 18, true);
        body.addView(formatText);
        Button fb = Ui.bigButton(this, "Choose format", "Choose format. EPUB, PDF, TXT or DOCX", 0xFF1E88E5);
        body.addView(fb);
        fb.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { chooseFormat(); }
        });

        create = Ui.bigButton(this, "Create document", "Create document", 0xFF2E7D32);
        body.addView(create);
        create.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { create(); }
        });

        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        outBox = new LinearLayout(this);
        outBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(outBox);
    }

    private TextView label(String t) {
        TextView v = Ui.text(this, t, 22, true);
        v.setTypeface(null, android.graphics.Typeface.BOLD);
        v.setPadding(0, Math.round(16 * getResources().getDisplayMetrics().density), 0, 0);
        return v;
    }

    private void showCount() {
        int n = text.getText().length();
        countText.setText(n + " of " + MAX_CHARS + " characters");
    }

    private void chooseFormat() {
        new AlertDialog.Builder(this).setTitle("Choose format").setSingleChoiceItems(NAME, format, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface d, int which) {
                d.dismiss();
                format = which;
                formatText.setText("Format: " + NAME[which]);
                status.setText("Format " + NAME[which] + " chosen.");
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private static String mimeFor(String ext) {
        if ("pdf".equals(ext)) return "application/pdf";
        if ("epub".equals(ext)) return "application/epub+zip";
        if ("docx".equals(ext)) return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        return "text/plain";
    }

    private void create() {
        if (working) { status.setText("Please wait, the document is being created."); return; }
        final String t = Library.cleanTitle(title.getText().toString().trim().isEmpty() ? "" : title.getText().toString());
        final String raw = text.getText().toString();
        if (title.getText().toString().trim().isEmpty()) { status.setText("Please type a title first."); title.requestFocus(); return; }
        if (raw.trim().isEmpty()) { status.setText("Please enter some text first."); text.requestFocus(); return; }
        if (format < 0) { status.setText("Please choose a format first."); return; }
        final String ext = EXT[format];
        working = true;
        outBox.removeAllViews();
        status.setText("Creating " + NAME[format] + " ...");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    List<DocConverter.Block> blocks = new ArrayList<DocConverter.Block>();
                    blocks.add(new DocConverter.Block(1, title.getText().toString().trim()));
                    for (String para : raw.replace("\r", "").split("\n+")) {
                        String p = para.trim();
                        if (!p.isEmpty()) blocks.add(new DocConverter.Block(0, p));
                    }
                    File dir = new File(getCacheDir(), "share");
                    File[] old = dir.listFiles();
                    if (old != null) for (File f : old) f.delete();
                    dir.mkdirs();
                    final File out = new File(dir, t + "." + ext);
                    if ("txt".equals(ext)) DocConverter.writeTxt(blocks, out);
                    else if ("epub".equals(ext)) DocConverter.writeEpub(blocks, t, out);
                    else if ("docx".equals(ext)) DocConverter.writeDocx(blocks, out);
                    else DocConverter.writePdf(blocks, out);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() { made(out, ext, t); }
                    });
                } catch (OutOfMemoryError e) {
                    post("This phone ran out of memory creating the document. Try a shorter text.");
                } catch (Exception e) {
                    post("The document could not be created.");
                } finally {
                    working = false;
                }
            }
        }).start();
    }

    private void post(final String m) {
        runOnUiThread(new Runnable() { public void run() { status.setText(m); } });
    }

    private void made(File out, String ext, String t) {
        made = out;
        madeExt = ext;
        madeTitle = t;
        outBox.removeAllViews();
        status.setText(out.getName() + " was created. Choose where to save it.");
        addButton("Save to a folder", "Save to a folder. Choose where the document is saved", 0xFF1E88E5, new View.OnClickListener() {
            @Override
            public void onClick(View v) { pickSaveLocation(); }
        });
        addButton("Add to library", "Add the new document to your library", 0xFF00897B, new View.OnClickListener() {
            @Override
            public void onClick(View v) { addToLibrary(); }
        });
        addButton("Read it now", "Read the new document in the reader", 0xFF8E24AA, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(CreatorActivity.this, ReaderActivity.class);
                i.putExtra(ReaderActivity.EXTRA_PATH, made.getAbsolutePath());
                i.putExtra(ReaderActivity.EXTRA_NAME, made.getName());
                i.putExtra(ReaderActivity.EXTRA_TYPE, madeExt);
                startActivity(i);
            }
        });
        addButton("Share", "Share the new document", 0xFF546E7A, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    Uri u = FileProvider.getUriForFile(CreatorActivity.this, "com.quicksense.reader.fileprovider", made);
                    Intent i = new Intent(Intent.ACTION_SEND);
                    i.setType(mimeFor(madeExt));
                    i.putExtra(Intent.EXTRA_STREAM, u);
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(i, "Share " + made.getName()));
                } catch (Exception e) {
                    status.setText("Could not share the document.");
                }
            }
        });
        // The system save screen opens at once, so the user picks the folder.
        pickSaveLocation();
    }

    private void addButton(String label, String desc, int color, View.OnClickListener l) {
        Button x = Ui.bigButton(this, label, desc, color);
        x.setOnClickListener(l);
        outBox.addView(x);
    }

    private void pickSaveLocation() {
        if (made == null) return;
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(mimeFor(madeExt));
        i.putExtra(Intent.EXTRA_TITLE, made.getName());
        try {
            startActivityForResult(i, REQ_SAVE);
        } catch (Exception e) {
            status.setText("The phone's save screen could not be opened.");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_SAVE) return;
        if (res != RESULT_OK || data == null || data.getData() == null) {
            status.setText("Not saved yet. The document is ready. Press Save to a folder when you want to save it.");
            return;
        }
        Uri u = data.getData();
        try {
            OutputStream os = getContentResolver().openOutputStream(u);
            if (os == null) throw new Exception("no output");
            InputStream in = new FileInputStream(made);
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            in.close();
            os.close();
            status.setText("Saved. " + made.getName() + " is in " + where(u) + ".");
        } catch (Exception e) {
            status.setText("The document could not be saved there. Try another folder.");
        }
    }

    /** A readable place for the saved file, taken from the chosen document address. */
    private static String where(Uri u) {
        String seg = u.getLastPathSegment();
        if (seg == null) return "the folder you chose";
        seg = Uri.decode(seg);
        int c = seg.indexOf(':');
        String path = c >= 0 ? seg.substring(c + 1) : seg;
        String root = c >= 0 ? seg.substring(0, c) : "";
        int slash = path.lastIndexOf('/');
        String folder = slash >= 0 ? path.substring(0, slash) : "";
        if (root.equals("primary")) root = "phone storage";
        if (folder.isEmpty()) return (root.isEmpty() ? "the folder you chose" : "the main folder of " + root);
        return "the folder " + folder + (root.isEmpty() ? "" : ", in " + root);
    }

    private void addToLibrary() {
        if (made == null) return;
        try {
            String key = Library.sha1(made);
            if (Library.findByKey(this, key) != null) { status.setText("Already in your library."); return; }
            Library.add(this, made, madeTitle, madeExt, key);
            status.setText(madeTitle + " was added to your library.");
        } catch (Exception e) {
            status.setText("Could not add it to the library.");
        }
    }
}
