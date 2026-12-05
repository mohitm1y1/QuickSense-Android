package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.DialogInterface;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.Html;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.FileProvider;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Document Converter: TXT, EPUB, DOCX and PDF into each other. */
public class DocumentConverterActivity extends Activity {
    private static final int REQ_PICK = 41;
    private LinearLayout body, formats, outBox;
    private TextView status, srcLabel;
    private File srcFile;
    private String srcType, srcTitle;
    private boolean srcTemp;
    private volatile int token;
    private volatile boolean working;
    private File resultFile;
    private String resultMime;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        PDFBoxResourceLoader.init(getApplicationContext());
        body = Ui.page(this, "Document Converter", "Convert between PDF, Word, text and EPUB. Works without internet.");
        Button lib = Ui.bigButton(this, "Choose from library", "Choose from your library", 0xFF1E88E5);
        Button phone = Ui.bigButton(this, "Choose from phone", "Choose a file from your phone. PDF, Word, text or EPUB.", 0xFF00897B);
        body.addView(lib);
        body.addView(phone);
        srcLabel = Ui.text(this, "", 18, true);
        body.addView(srcLabel);
        formats = new LinearLayout(this);
        formats.setOrientation(LinearLayout.VERTICAL);
        body.addView(formats);
        status = Ui.text(this, "Choose a document to convert.", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        outBox = new LinearLayout(this);
        outBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(outBox);
        lib.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { chooseFromLibrary(); }
        });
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
    }

    private void chooseFromLibrary() {
        if (working) { status.setText("Please wait, a conversion is running."); return; }
        final List<Library.Book> books = Library.list(this);
        if (books.isEmpty()) {
            status.setText("Your library is empty. Use Choose from phone instead.");
            return;
        }
        String[] names = new String[books.size()];
        for (int i = 0; i < names.length; i++) names[i] = books.get(i).title;
        new AlertDialog.Builder(this).setTitle("Choose a document").setItems(names, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface d, int which) {
                Library.Book bk = books.get(which);
                setSource(bk.file(DocumentConverterActivity.this), bk.ext, DocMeta.stripExt(bk.title, bk.ext), false);
            }
        }).setNegativeButton("Cancel", null).show();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_PICK || res != RESULT_OK || data == null || data.getData() == null) return;
        if (working) { status.setText("Please wait, a conversion is running."); return; }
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
                    while ((n = in.read(buf)) > 0) fos.write(buf, 0, n);
                    fos.close();
                    in.close();
                    working = false;
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() { setSource(out, type, DocMeta.stripExt(name, type), true); }
                    });
                } catch (Exception e) {
                    working = false;
                    post("Could not open that file. Please try another document.");
                }
            }
        }).start();
    }

    private void setSource(File f, String type, String title, boolean temp) {
        if (srcFile != null && srcTemp && !srcFile.equals(f)) srcFile.delete();
        srcFile = f;
        srcType = type;
        srcTitle = title == null || title.trim().isEmpty() ? "document" : title;
        srcTemp = temp;
        outBox.removeAllViews();
        formats.removeAllViews();
        srcLabel.setText("Document: " + srcTitle + " (" + type.toUpperCase() + ")");
        final String[] all = {"txt", "epub", "docx", "pdf"};
        final String[] label = {"Text (TXT)", "EPUB book", "Word (DOCX)", "PDF"};
        for (int i = 0; i < all.length; i++) {
            if (all[i].equals(type)) continue;
            final String target = all[i];
            Button btn = Ui.bigButton(this, "Convert to " + label[i], "Convert to " + label[i], 0xFFF4511E);
            formats.addView(btn);
            btn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { convert(target); }
            });
        }
        status.setText("Chosen " + srcTitle + ". Pick the format to convert to.");
        srcLabel.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED);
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

    private void post(final String msg) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() { status.setText(msg); }
        });
    }

    private static byte[] readAll(File f) throws Exception {
        InputStream in = new FileInputStream(f);
        try {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[32768];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        } finally {
            in.close();
        }
    }

    // ------------------------------------------------------------ extraction
    private static final Pattern HEAD = Pattern.compile("^\\s*<h([1-6])\\b", Pattern.CASE_INSENSITIVE);

    private List<DocConverter.Block> extract(File file, String type) throws Exception {
        List<DocConverter.Block> out = new ArrayList<DocConverter.Block>();
        if (!"pdf".equals(type)) {
            List<String> blocks;
            if ("docx".equals(type)) blocks = DocParsers.docxBlocks(file);
            else if ("epub".equals(type)) blocks = DocParsers.epubBlocks(file);
            else blocks = DocParsers.txtBlocks(readAll(file));
            for (String h : blocks) {
                if (h.trim().startsWith("<!--")) continue;
                String t = Html.fromHtml(h, Html.FROM_HTML_MODE_LEGACY).toString().replace('\u00A0', ' ').replaceAll("[ \\t]+", " ").trim();
                if (t.isEmpty()) continue;
                Matcher m = HEAD.matcher(h);
                int lv = m.find() ? Math.min(3, m.group(1).charAt(0) - '0') : 0;
                out.add(new DocConverter.Block(lv, t));
            }
            return out;
        }
        PdfDoc doc = new PdfDoc(file);
        TextRecognizer ocr = null;
        int ocrDone = 0, ocrFail = 0;
        try {
            int n = doc.pageCount();
            for (int i = 0; i < n; i++) {
                if (token < 0) break;
                DocumentHandle.PageContent pc = doc.load(i);
                String text = pc.plain == null ? "" : pc.plain;
                if (pc.needsOcr || text.trim().isEmpty()) {
                    post("Page " + (i + 1) + " of " + n + " is scanned. Recognizing text ...");
                    try {
                        if (ocr == null) ocr = TextRecognition.getClient(new DevanagariTextRecognizerOptions.Builder().build());
                        Bitmap bmp = doc.renderForOcr(i);
                        try {
                            Text t = Tasks.await(ocr.process(InputImage.fromBitmap(bmp, 0)));
                            text = t.getText();
                            ocrDone++;
                        } finally {
                            bmp.recycle();
                        }
                    } catch (Throwable e) {
                        ocrFail++;
                    }
                } else if (i % 5 == 0) {
                    post("Reading page " + (i + 1) + " of " + n);
                }
                addPdfText(out, text);
            }
        } finally {
            doc.close();
            if (ocr != null) try { ocr.close(); } catch (Exception ignored) {}
        }
        ocrNote = (ocrDone > 0 ? ocrDone + " scanned page" + (ocrDone > 1 ? "s were" : " was") + " read with OCR, so check for mistakes. " : "")
                + (ocrFail > 0 ? ocrFail + " page" + (ocrFail > 1 ? "s" : "") + " could not be read. " : "");
        return out;
    }

    private volatile String ocrNote = "";

    private static void addPdfText(List<DocConverter.Block> out, String text) {
        StringBuilder cur = new StringBuilder();
        String[] lines = text.replace("\r", "").split("\n");
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty()) {
                flush(out, cur);
                continue;
            }
            if (cur.length() > 0) cur.append(' ');
            cur.append(line);
            char last = line.charAt(line.length() - 1);
            if (last == '.' || last == '!' || last == '?' || last == ':' || last == '\u0964') flush(out, cur);
        }
        flush(out, cur);
    }

    private static void flush(List<DocConverter.Block> out, StringBuilder cur) {
        String t = cur.toString().replaceAll("\\s+", " ").trim();
        cur.setLength(0);
        if (!t.isEmpty()) out.add(new DocConverter.Block(0, t));
    }

    // ------------------------------------------------------------ conversion
    private void convert(final String target) {
        if (working) { status.setText("Please wait, a conversion is running."); return; }
        if (srcFile == null) return;
        working = true;
        outBox.removeAllViews();
        final File file = srcFile;
        final String type = srcType, title = srcTitle;
        status.setText("Converting " + title + " to " + target.toUpperCase() + " ...");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    ocrNote = "";
                    List<DocConverter.Block> blocks = extract(file, type);
                    if (blocks.isEmpty()) {
                        post("No text was found in this document, so there is nothing to convert.");
                        return;
                    }
                    File dir = new File(getCacheDir(), "share");
                    if (!dir.exists()) dir.mkdirs();
                    File[] old = dir.listFiles();
                    if (old != null) for (File o : old) o.delete();
                    String safe = title.replaceAll("[\\\\/:*?\"<>|\\n\\r]", "_").trim();
                    if (safe.isEmpty()) safe = "document";
                    final File out = new File(dir, safe + "." + target);
                    String note = "";
                    post("Writing " + target.toUpperCase() + " ...");
                    if ("txt".equals(target)) DocConverter.writeTxt(blocks, out);
                    else if ("epub".equals(target)) DocConverter.writeEpub(blocks, title, out);
                    else if ("docx".equals(target)) DocConverter.writeDocx(blocks, out);
                    else note = DocConverter.writePdf(blocks, out);
                    String saved = saveToDownloads(out, mimeFor(target));
                    final String msg = "Done. " + out.getName() + " " + saved + " " + ocrNote + note;
                    final String tg = target;
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() { done(out, tg, msg); }
                    });
                } catch (OutOfMemoryError e) {
                    post("This document is too large to convert on this phone.");
                } catch (Exception e) {
                    post("The conversion failed. Please try another document.");
                } finally {
                    working = false;
                }
            }
        }).start();
    }

    private static String mimeFor(String ext) {
        if ("pdf".equals(ext)) return "application/pdf";
        if ("epub".equals(ext)) return "application/epub+zip";
        if ("docx".equals(ext)) return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        return "text/plain";
    }

    private String saveToDownloads(File f, String mime) {
        String mode = AppSettings.saveMode(this);
        try {
            if ("custom".equals(mode) && !AppSettings.saveTree(this).isEmpty()) {
                Uri tree = Uri.parse(AppSettings.saveTree(this));
                Uri parent = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, android.provider.DocumentsContract.getTreeDocumentId(tree));
                Uri u = android.provider.DocumentsContract.createDocument(getContentResolver(), parent, mime, f.getName());
                if (u != null && copyTo(f, u)) return "is saved in the folder you chose in Settings.";
            } else if (Build.VERSION.SDK_INT >= 29) {
                boolean docs = "documents".equals(mode);
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.MediaColumns.DISPLAY_NAME, f.getName());
                cv.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                cv.put(MediaStore.MediaColumns.RELATIVE_PATH, (docs ? "Documents" : "Download") + "/QuickSense");
                Uri u = getContentResolver().insert(docs ? MediaStore.Files.getContentUri("external") : MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (u != null && copyTo(f, u)) return "is saved in the " + (docs ? "Documents" : "Downloads") + " folder, in the QuickSense folder.";
            }
        } catch (Exception ignored) {
        }
        return "was made, but could not be saved to the chosen folder. Use Share to save it.";
    }

    private boolean copyTo(File f, Uri u) throws Exception {
        OutputStream os = getContentResolver().openOutputStream(u);
        if (os == null) return false;
        InputStream in = new FileInputStream(f);
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
        in.close();
        os.close();
        return true;
    }

    private void done(final File out, final String target, String msg) {
        resultFile = out;
        resultMime = mimeFor(target);
        outBox.removeAllViews();
        status.setText(msg);
        Button read = Ui.bigButton(this, "Read it now", "Read the converted document in the reader", 0xFF1E88E5);
        Button share = Ui.bigButton(this, "Share", "Share the converted file", 0xFF546E7A);
        Button add = Ui.bigButton(this, "Add to library", "Add the converted file to your library", 0xFF00897B);
        outBox.addView(read);
        outBox.addView(share);
        outBox.addView(add);
        read.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(DocumentConverterActivity.this, ReaderActivity.class);
                i.putExtra(ReaderActivity.EXTRA_PATH, out.getAbsolutePath());
                i.putExtra(ReaderActivity.EXTRA_NAME, out.getName());
                i.putExtra(ReaderActivity.EXTRA_TYPE, target);
                startActivity(i);
            }
        });
        share.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    Uri u = FileProvider.getUriForFile(DocumentConverterActivity.this, "com.quicksense.reader.fileprovider", out);
                    Intent i = new Intent(Intent.ACTION_SEND);
                    i.setType(resultMime);
                    i.putExtra(Intent.EXTRA_STREAM, u);
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(i, "Share " + out.getName()));
                } catch (Exception e) {
                    status.setText("Could not share the file.");
                }
            }
        });
        add.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    String key = Library.sha1(out);
                    if (Library.findByKey(DocumentConverterActivity.this, key) != null) {
                        status.setText("Already in your library.");
                        return;
                    }
                    Library.add(DocumentConverterActivity.this, out, DocMeta.stripExt(out.getName(), target), target, key);
                    status.setText("Added to your library.");
                } catch (Exception e) {
                    status.setText("Could not add to the library.");
                }
            }
        });
        status.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        token = -1;
        if (srcFile != null && srcTemp) srcFile.delete();
    }
}
