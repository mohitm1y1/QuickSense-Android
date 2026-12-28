package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDPage;
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline;
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem;
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm;
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDCheckBox;
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDChoice;
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDField;
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDNonTerminalField;
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDPushButton;
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDRadioButton;
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDSignatureField;
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField;
import com.tom_roush.pdfbox.rendering.PDFRenderer;
import com.tom_roush.pdfbox.text.PDFTextStripper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Doc Helper tasks: check a file, headings list with jump, fill a PDF form. One file at a time, all on the phone. */
public class DocHelperTaskActivity extends Activity {
    private static final int REQ_PICK = 81;
    private String mode;
    private TextView status;
    private LinearLayout results, actions, readyBox;
    private ReadyUi ready;
    private File file;
    private String name, type;
    private boolean busy;

    private static final class Heading { String text; int page = -1; }
    private final List<Heading> headings = new ArrayList<Heading>();

    private static final class Field {
        String id, label, kind, value = "";
        List<String> options = new ArrayList<String>();
    }
    private final List<Field> fields = new ArrayList<Field>();
    private final Map<String, String> answers = new HashMap<String, String>();

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        mode = getIntent().getStringExtra("mode");
        if (mode == null) mode = "check";
        String title = mode.equals("check") ? "Check a file" : mode.equals("headings") ? "Headings list" : "Fill a form";
        String intro = mode.equals("check")
                ? "Choose a PDF, Word, EPUB or text file. You hear if it has real text or only pictures, its title, how many headings it has, and for a PDF whether it has form fields to fill."
                : mode.equals("headings")
                ? "Choose a Word, EPUB or PDF file. You get the list of its headings. Press a heading to open the document at it. PDFs only have headings when they carry bookmarks."
                : "Choose a PDF that has form fields. You hear each field, type your answer, and then save a filled copy. A flat PDF with no real fields, such as a scan, cannot be filled here.";
        LinearLayout body = Ui.page(this, title, intro);
        Button choose = Ui.bigButton(this, "Choose file", "Choose a file from your phone", 0xFF1E88E5);
        body.addView(choose);
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        results = new LinearLayout(this); results.setOrientation(LinearLayout.VERTICAL);
        actions = new LinearLayout(this); actions.setOrientation(LinearLayout.VERTICAL);
        readyBox = new LinearLayout(this); readyBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(results); body.addView(actions); body.addView(readyBox);
        ready = new ReadyUi(this, readyBox, status);
        choose.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { pick(); } });
        String path = getIntent().getStringExtra("path");
        if (path != null && new File(path).exists()) {
            file = new File(path);
            name = getIntent().getStringExtra("name");
            type = getIntent().getStringExtra("type");
            run();
        }
    }

    private void pick() {
        if (busy) return;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, mode.equals("form") ? new String[] {"application/pdf"}
                : new String[] {"application/pdf", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "application/epub+zip", "text/plain"});
        try { startActivityForResult(i, REQ_PICK); } catch (Exception e) { status.setText("The phone's file chooser could not be opened."); }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (ready.handle(req, res, data)) return;
        if (req != REQ_PICK || res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri u = data.getData();
        busy = true;
        status.setText("Opening the file.");
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    String n = OpenUtil.displayName(DocHelperTaskActivity.this, u);
                    String m = getContentResolver().getType(u);
                    String t = DocTypes.detect(n, m);
                    if (t == null) { post("This file type is not supported. Choose a PDF, Word, EPUB or text file."); busy = false; return; }
                    if (mode.equals("form") && !t.equals("pdf")) { post("Fill a form works on PDF files only."); busy = false; return; }
                    File dir = new File(getCacheDir(), "dh");
                    dir.mkdirs();
                    File[] old = dir.listFiles();
                    if (old != null) for (File f : old) f.delete();
                    File in = new File(dir, "in." + t);
                    InputStream is = getContentResolver().openInputStream(u);
                    if (is == null) throw new Exception("no stream");
                    OpenUtil.copy(is, in, OpenUtil.MAX_COPY);
                    file = in; type = t; name = DocMeta.realName(n, in, t);
                    busy = false;
                    runOnUiThread(new Runnable() { @Override public void run() { run(); } });
                } catch (Exception e) {
                    busy = false;
                    post("Could not open that file. Please try another one.");
                }
            }
        }).start();
    }

    private void post(final String s) {
        runOnUiThread(new Runnable() { @Override public void run() { status.setText(s); } });
    }

    private void line(String t) {
        TextView v = Ui.text(this, t, 19, true);
        v.setPadding(0, 8, 0, 8);
        results.addView(v);
    }

    private Button action(String label, String desc, int color, View.OnClickListener l) {
        Button x = Ui.bigButton(this, label, desc, color);
        x.setOnClickListener(l);
        actions.addView(x);
        return x;
    }

    private void run() {
        results.removeAllViews();
        actions.removeAllViews();
        readyBox.removeAllViews();
        headings.clear();
        fields.clear();
        answers.clear();
        busy = true;
        status.setText("Checking. Please wait.");
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    if (mode.equals("check")) doCheck();
                    else if (mode.equals("headings")) { collectHeadings(); runOnUiThread(new Runnable() { @Override public void run() { showHeadings(); } }); }
                    else { collectFields(); runOnUiThread(new Runnable() { @Override public void run() { showFields(); } }); }
                } catch (OutOfMemoryError e) {
                    post("This file is too big for this phone to check.");
                } catch (Throwable e) {
                    post("Could not read this file. It may be damaged or protected by a password.");
                }
                busy = false;
            }
        }).start();
    }

    // ---------------- check

    private void doCheck() throws Exception {
        final List<String> lines = new ArrayList<String>();
        lines.add("File: " + name + ".");
        lines.add("Type: " + (type.equals("pdf") ? "PDF" : type.equals("docx") ? "Word document" : type.equals("epub") ? "EPUB book" : "Text file") + ", size " + OpenUtil.size(file.length()) + ".");
        String title = DocMeta.metaTitle(file, type);
        lines.add(title != null ? "Title: " + title + "." : "Title: none is set inside the file.");
        boolean pictures = false;
        boolean hasFields = false;
        if (type.equals("pdf")) {
            PDDocument d = PDDocument.load(file);
            try {
                int pages = d.getNumberOfPages();
                int test = Math.min(5, pages);
                int withText = 0;
                PDFTextStripper st = new PDFTextStripper();
                for (int p = 1; p <= test; p++) {
                    st.setStartPage(p);
                    st.setEndPage(p);
                    String t = st.getText(d);
                    if (t != null && t.replaceAll("\\s+", "").length() >= 25) withText++;
                }
                lines.add("Pages: " + pages + ".");
                if (test == 0) lines.add("This PDF has no pages.");
                else if (withText == 0) { pictures = true; lines.add("Text: only pictures. The first " + test + " pages have no real text, so this looks like a scan. It cannot be searched or read aloud until it is turned into text."); }
                else if (withText < test) lines.add("Text: real text on " + withText + " of the first " + test + " pages. Some pages may be pictures.");
                else lines.add("Text: real text. The first " + test + " pages all have it.");
                PDAcroForm af = d.getDocumentCatalog().getAcroForm();
                int nf = 0;
                if (af != null) for (PDField f : af.getFieldTree()) if (!(f instanceof PDNonTerminalField) && !(f instanceof PDSignatureField) && !(f instanceof PDPushButton)) nf++;
                hasFields = nf > 0;
                lines.add(nf > 0 ? "Form fields: " + nf + ". You can fill them with Fill a form." : "Form fields: none. This PDF cannot be filled as a form.");
            } finally { d.close(); }
        } else {
            lines.add("Text: real text.");
        }
        collectHeadings();
        lines.add(headings.isEmpty() ? "Headings: none found." + (type.equals("pdf") ? " This PDF has no bookmarks." : type.equals("txt") ? "" : " The file uses no heading styles.") : "Headings: " + headings.size() + ".");
        final boolean fPictures = pictures, fFields = hasFields;
        runOnUiThread(new Runnable() { @Override public void run() {
            for (String l : lines) line(l);
            status.setText("Check finished.");
            if (fPictures) action("Make text copy", "Make a text copy of this scanned PDF with text recognition", 0xFF2E7D32, new View.OnClickListener() { @Override public void onClick(View v) { startOcr(); } });
            if (!headings.isEmpty()) action("Headings list", "Open the headings list", 0xFF3949AB, new View.OnClickListener() { @Override public void onClick(View v) { launch("headings"); } });
            if (fFields) action("Fill a form", "Fill the form fields of this PDF", 0xFF8E24AA, new View.OnClickListener() { @Override public void onClick(View v) { launch("form"); } });
        } });
    }

    private void launch(String m) {
        startActivity(new Intent(this, DocHelperTaskActivity.class).putExtra("mode", m).putExtra("path", file.getAbsolutePath()).putExtra("name", name).putExtra("type", type));
    }

    private void startOcr() {
        if (busy) return;
        busy = true;
        readyBox.removeAllViews();
        status.setText("Reading the pages. This can take a while. Keep this screen open.");
        new Thread(new Runnable() {
            @Override public void run() {
                OcrReader ocr = new OcrReader();
                try {
                    PDDocument d = PDDocument.load(file);
                    try {
                        int pages = d.getNumberOfPages();
                        int cap = Math.min(pages, 100);
                        File out = new File(getCacheDir(), "dh/text-copy.txt");
                        Writer w = new OutputStreamWriter(new FileOutputStream(out), "UTF-8");
                        PDFRenderer r = new PDFRenderer(d);
                        int got = 0;
                        for (int i = 0; i < cap; i++) {
                            post("Reading page " + (i + 1) + " of " + cap + ".");
                            Bitmap bm = r.renderImage(i, 1.8f);
                            String t = "";
                            try {
                                Text read = ocr.readText(bm);
                                t = read == null ? "" : read.getText();
                            } catch (Throwable e) { t = ""; }
                            bm.recycle();
                            if (t != null && !t.trim().isEmpty()) got++;
                            w.write("Page " + (i + 1) + "\n" + (t == null ? "" : t.trim()) + "\n\n");
                        }
                        w.close();
                        String msg = "Text copy ready. Text was found on " + got + " of " + cap + " pages."
                                + (pages > cap ? " Only the first 100 pages were read." : "")
                                + " Recognition can make mistakes, especially with handwriting.";
                        final String base = DocMeta.stripExt(name, "pdf") + " text";
                        final String fm = msg;
                        final File fo = out;
                        runOnUiThread(new Runnable() { @Override public void run() { status.setText(fm); ready.show(fo, "txt", base); } });
                    } finally { d.close(); }
                } catch (OutOfMemoryError e) {
                    post("The pages are too big for this phone to read.");
                } catch (Throwable e) {
                    post("Could not make the text copy.");
                }
                busy = false;
            }
        }).start();
    }

    // ---------------- headings

    private static String strip(String s) {
        return s.replaceAll("(?s)<[^>]*>", "").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#160;", " ")
                .replaceAll("\\s+", " ").trim();
    }

    private void collectHeadings() throws Exception {
        headings.clear();
        if (type.equals("pdf")) {
            PDDocument d = PDDocument.load(file);
            try {
                PDDocumentOutline o = d.getDocumentCatalog().getDocumentOutline();
                if (o != null) walk(d, o.getFirstChild(), 0);
            } finally { d.close(); }
        } else if (type.equals("docx")) {
            ZipFile z = new ZipFile(file);
            try {
                ZipEntry e = z.getEntry("word/document.xml");
                if (e != null) {
                    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                    InputStream in = z.getInputStream(e);
                    byte[] buf = new byte[8192]; int n;
                    while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                    in.close();
                    String x = bo.toString("UTF-8");
                    Matcher pm = Pattern.compile("(?s)<w:p[ >].*?</w:p>").matcher(x);
                    while (pm.find() && headings.size() < 500) {
                        String p = pm.group();
                        if (!Pattern.compile("<w:pStyle w:val=\"(?i:heading\\d*|title|subtitle)\"").matcher(p).find()) continue;
                        StringBuilder sb = new StringBuilder();
                        Matcher tm = Pattern.compile("(?s)<w:t[^>]*>(.*?)</w:t>").matcher(p);
                        while (tm.find()) sb.append(tm.group(1));
                        String t = strip(sb.toString());
                        if (!t.isEmpty()) { Heading h = new Heading(); h.text = t; headings.add(h); }
                    }
                }
            } finally { z.close(); }
        } else if (type.equals("epub")) {
            ZipFile z = new ZipFile(file);
            try {
                List<ZipEntry> es = new ArrayList<ZipEntry>();
                Enumeration<? extends ZipEntry> en = z.entries();
                while (en.hasMoreElements()) {
                    ZipEntry e = en.nextElement();
                    String nm = e.getName().toLowerCase();
                    if (nm.endsWith(".xhtml") || nm.endsWith(".html") || nm.endsWith(".htm")) es.add(e);
                }
                Collections.sort(es, new java.util.Comparator<ZipEntry>() { @Override public int compare(ZipEntry a, ZipEntry b) { return a.getName().compareTo(b.getName()); } });
                for (ZipEntry e : es) {
                    if (headings.size() >= 500) break;
                    if (e.getSize() > 8L * 1024 * 1024) continue;
                    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                    InputStream in = z.getInputStream(e);
                    byte[] buf = new byte[8192]; int n;
                    while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                    in.close();
                    Matcher hm = Pattern.compile("(?is)<h([1-6])[^>]*>(.*?)</h\\1>").matcher(bo.toString("UTF-8"));
                    while (hm.find() && headings.size() < 500) {
                        String t = strip(hm.group(2));
                        if (!t.isEmpty()) { Heading h = new Heading(); h.text = t; headings.add(h); }
                    }
                }
            } finally { z.close(); }
        }
    }

    private void walk(PDDocument d, PDOutlineItem it, int depth) {
        int guard = 0;
        while (it != null && headings.size() < 500 && guard++ < 2000) {
            Heading h = new Heading();
            h.text = it.getTitle() == null ? "" : it.getTitle().trim();
            try {
                PDPage pg = it.findDestinationPage(d);
                if (pg != null) h.page = d.getPages().indexOf(pg);
            } catch (Throwable ignored) { }
            if (!h.text.isEmpty()) headings.add(h);
            if (depth < 8) walk(d, it.getFirstChild(), depth + 1);
            it = it.getNextSibling();
        }
    }

    private void showHeadings() {
        results.removeAllViews();
        if (headings.isEmpty()) {
            status.setText(type.equals("txt") ? "A text file has no headings." : type.equals("pdf") ? "No headings found. This PDF has no bookmarks." : "No headings found. The file uses no heading styles.");
            return;
        }
        status.setText(headings.size() + " headings. Press one to open the document there.");
        for (int i = 0; i < headings.size(); i++) {
            final Heading h = headings.get(i);
            String shown = h.text.length() > 80 ? h.text.substring(0, 80) : h.text;
            String desc = shown + (h.page >= 0 ? ", page " + (h.page + 1) : "");
            Button x = Ui.bigButton(this, shown, desc, 0xFF3949AB);
            results.addView(x);
            x.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Intent r = new Intent(DocHelperTaskActivity.this, ReaderActivity.class);
                    r.putExtra(ReaderActivity.EXTRA_PATH, file.getAbsolutePath());
                    r.putExtra(ReaderActivity.EXTRA_NAME, name);
                    r.putExtra(ReaderActivity.EXTRA_TYPE, type);
                    if (h.page >= 0) r.putExtra("startPage", h.page);
                    else r.putExtra("findText", h.text);
                    startActivity(r);
                }
            });
        }
    }

    // ---------------- form

    private static String labelOf(PDField f) {
        String a = null;
        try { a = f.getAlternateFieldName(); } catch (Throwable ignored) { }
        if (a != null && !a.trim().isEmpty()) return a.trim();
        String p = f.getPartialName();
        if (p != null && !p.trim().isEmpty()) return p.trim();
        return f.getFullyQualifiedName();
    }

    private void collectFields() throws Exception {
        fields.clear();
        PDDocument d = PDDocument.load(file);
        try {
            PDAcroForm af = d.getDocumentCatalog().getAcroForm();
            if (af == null) return;
            for (PDField f : af.getFieldTree()) {
                if (f instanceof PDNonTerminalField || f instanceof PDSignatureField || f instanceof PDPushButton) continue;
                Field x = new Field();
                x.id = f.getFullyQualifiedName();
                x.label = labelOf(f);
                try { x.value = f.getValueAsString(); } catch (Throwable e) { x.value = ""; }
                if (x.value == null) x.value = "";
                if (f instanceof PDCheckBox) { x.kind = "check"; x.value = ((PDCheckBox) f).isChecked() ? "On" : "Off"; }
                else if (f instanceof PDRadioButton) { x.kind = "choice"; x.options.addAll(((PDRadioButton) f).getOnValues()); }
                else if (f instanceof PDChoice) { x.kind = "choice"; try { x.options.addAll(((PDChoice) f).getOptions()); } catch (Throwable ignored) { } }
                else if (f instanceof PDTextField) x.kind = "text";
                else continue;
                if (x.id != null) fields.add(x);
            }
        } finally { d.close(); }
    }

    private String shownValue(Field f) {
        String v = answers.containsKey(f.id) ? answers.get(f.id) : f.value;
        return v == null || v.isEmpty() ? "empty" : v;
    }

    private void showFields() {
        results.removeAllViews();
        actions.removeAllViews();
        readyBox.removeAllViews();
        if (fields.isEmpty()) {
            status.setText("This PDF has no fillable fields. It is a flat page, such as a scan or a form drawn with lines, and cannot be filled here.");
            return;
        }
        status.setText(fields.size() + " fields. Press a field to answer it. When you are done, press Save filled copy.");
        for (final Field f : fields) {
            String t = f.label + ": " + shownValue(f);
            Button x = Ui.bigButton(this, t, t + ". Press to change.", 0xFF8E24AA);
            results.addView(x);
            x.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { edit(f); } });
        }
        action("Save filled copy", "Save a filled copy of the form", 0xFF2E7D32, new View.OnClickListener() { @Override public void onClick(View v) { saveForm(); } });
    }

    private void edit(final Field f) {
        if (f.kind.equals("check")) {
            new AlertDialog.Builder(this).setTitle(f.label).setItems(new String[] {"On, ticked", "Off, not ticked"}, new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) { answers.put(f.id, w == 0 ? "On" : "Off"); showFields(); }
            }).setNegativeButton("Cancel", null).show();
        } else if (f.kind.equals("choice") && !f.options.isEmpty()) {
            final String[] o = f.options.toArray(new String[0]);
            new AlertDialog.Builder(this).setTitle(f.label).setItems(o, new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) { answers.put(f.id, o[w]); showFields(); }
            }).setNegativeButton("Cancel", null).show();
        } else {
            final EditText e = new EditText(this);
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            e.setText(answers.containsKey(f.id) ? answers.get(f.id) : f.value);
            e.setContentDescription(f.label + ", edit box");
            new AlertDialog.Builder(this).setTitle(f.label).setView(e).setPositiveButton("OK", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) { answers.put(f.id, e.getText().toString()); showFields(); status.setText("Answer saved for " + f.label + "."); }
            }).setNegativeButton("Cancel", null).show();
        }
    }

    private void saveForm() {
        if (busy) return;
        busy = true;
        status.setText("Saving the filled copy.");
        new Thread(new Runnable() {
            @Override public void run() {
                int failed = 0;
                try {
                    PDDocument d = PDDocument.load(file);
                    try {
                        PDAcroForm af = d.getDocumentCatalog().getAcroForm();
                        af.setNeedAppearances(true);
                        for (Map.Entry<String, String> en : answers.entrySet()) {
                            try {
                                PDField f = af.getField(en.getKey());
                                if (f == null) { failed++; continue; }
                                if (f instanceof PDCheckBox) { if ("On".equals(en.getValue())) ((PDCheckBox) f).check(); else ((PDCheckBox) f).unCheck(); }
                                else f.setValue(en.getValue());
                            } catch (Throwable e) { failed++; }
                        }
                        File out = new File(getCacheDir(), "dh/filled.pdf");
                        d.save(out);
                        final String msg = "Filled copy ready. " + answers.size() + (answers.size() == 1 ? " answer" : " answers") + " written."
                                + (failed > 0 ? " " + failed + " could not be written." : "")
                                + " Open it in a PDF viewer to check it. Some viewers need a moment to show typed answers.";
                        final String base = DocMeta.stripExt(name, "pdf") + " filled";
                        final File fo = out;
                        runOnUiThread(new Runnable() { @Override public void run() { status.setText(msg); ready.show(fo, "pdf", base); } });
                    } finally { d.close(); }
                } catch (Throwable e) {
                    post("Could not save the filled copy.");
                }
                busy = false;
            }
        }).start();
    }
}
