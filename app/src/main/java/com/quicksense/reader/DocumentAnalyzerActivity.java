package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.Html;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Document Analyzer: offline counts, outline, keywords, key sentences, facts and find. */
public class DocumentAnalyzerActivity extends Activity {
    private static final int REQ_PICK = 31;
    private LinearLayout body, results, findBox;
    private TextView status;
    private EditText query;
    private LinearLayout findResults;
    private List<String> pages = new ArrayList<String>();
    private String reportText = "";
    private String docName = "";
    private volatile int token;
    private boolean busy;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        PDFBoxResourceLoader.init(getApplicationContext());
        body = Ui.page(this, "Document Analyzer", "See what is inside a document. Works without internet.");
        Button lib = Ui.bigButton(this, "Choose from library", "Choose from your library", 0xFF1E88E5);
        Button phone = Ui.bigButton(this, "Choose from phone", "Choose a file from your phone. PDF, Word, text or EPUB.", 0xFF00897B);
        body.addView(lib);
        body.addView(phone);
        status = Ui.text(this, "Choose a document to analyze.", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        body.addView(results);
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
        // A file sent here from "Choose action" (already copied into the app).
        String ip = getIntent().getStringExtra("path");
        if (ip != null && OpenUtil.ownCopy(this, ip) && getIntent().getStringExtra("type") != null) {
            String nm = getIntent().getStringExtra("name");
            analyze(new File(ip), getIntent().getStringExtra("type"), nm == null ? "document" : nm, false);
        }
    }

    private void chooseFromLibrary() {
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
                analyze(bk.file(DocumentAnalyzerActivity.this), bk.ext, bk.title, false);
            }
        }).setNegativeButton("Cancel", null).show();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_PICK || res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        final String name = displayName(uri);
        String type = DocTypes.detect(name, getContentResolver().getType(uri));
        if (type == null) {
            status.setText("This file type is not supported. Choose a PDF, Word, text or EPUB file.");
            return;
        }
        final String ftype = type;
        status.setText("Opening " + name + " ...");
        final int my = ++token;
        busy = true;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    File out = new File(getCacheDir(), "analyze-" + System.currentTimeMillis() + "." + ftype);
                    InputStream in = getContentResolver().openInputStream(uri);
                    if (in == null) throw new Exception("no stream");
                    FileOutputStream fos = new FileOutputStream(out);
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) > 0) fos.write(buf, 0, n);
                    fos.close();
                    in.close();
                    busy = false;
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() { analyze(out(out), ftype, name, true); }
                        private File out(File f) { return f; }
                    });
                } catch (Exception e) {
                    busy = false;
                    post("Could not open that file. Please try another document.");
                }
            }
        }).start();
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
        return name;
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

    private void analyze(final File file, final String type, final String name, final boolean temp) {
        final int my = ++token;
        results.removeAllViews();
        status.setText("Reading " + name + " ...");
        new Thread(new Runnable() {
            @Override
            public void run() {
                DocumentHandle doc = null;
                try {
                    if ("pdf".equals(type)) doc = new PdfDoc(file);
                    else if ("pptx".equals(type)) doc = new PptxDoc(DocumentAnalyzerActivity.this, file);
                    else {
                        List<String> blocks;
                        if ("docx".equals(type)) blocks = DocParsers.docxBlocks(file);
                        else if ("epub".equals(type)) blocks = DocParsers.epubBlocks(file);
                        else blocks = DocParsers.txtBlocks(readAll(file));
                        doc = new HtmlPagesDoc(blocks, "txt".equals(type));
                    }
                    int n = doc.pageCount();
                    final List<String> texts = new ArrayList<String>();
                    final List<String> heads = new ArrayList<String>();
                    int ocr = 0;
                    long lastPost = 0;
                    Pattern hp = Pattern.compile("<h([1-6])[^>]*>(.*?)</h\\1>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
                    for (int i = 0; i < n; i++) {
                        if (my != token) return;
                        DocumentHandle.PageContent pc = doc.load(i);
                        if (pc.needsOcr) ocr++;
                        texts.add(pc.plain == null ? "" : pc.plain);
                        if (pc.html != null) {
                            Matcher m = hp.matcher(pc.html);
                            while (m.find()) {
                                String h = Html.fromHtml(m.group(2), Html.FROM_HTML_MODE_LEGACY).toString().replace('\u00A0', ' ').replaceAll("\\s+", " ").trim();
                                if (h.isEmpty()) continue;
                                int lv = m.group(1).charAt(0) - '1';
                                StringBuilder sb = new StringBuilder();
                                for (int k = 0; k < lv && k < 3; k++) sb.append("    ");
                                heads.add(sb + h + " (page " + (i + 1) + ")");
                            }
                        }
                        long now = System.currentTimeMillis();
                        if (now - lastPost > 1500) {
                            lastPost = now;
                            post("Reading page " + (i + 1) + " of " + n);
                        }
                    }
                    final int ocrPages = ocr;
                    final int pageTotal = n;
                    final StringBuilder all = new StringBuilder();
                    for (String t : texts) all.append(t).append("\n\n");
                    final String full = all.toString();
                    final TextStats.Stats st = TextStats.compute(full);
                    final List<String> kw = TextStats.keywords(full, 15);
                    final List<String> ks = TextStats.keySentences(full, 5);
                    final List<String> facts = facts(full);
                    if (my != token) return;
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() { show(name, pageTotal, ocrPages, texts, st, heads, kw, ks, facts); }
                    });
                } catch (OutOfMemoryError e) {
                    post("This document is too large to analyze on this phone.");
                } catch (Exception e) {
                    post("Could not read that document. Please try another one.");
                } finally {
                    if (doc != null) doc.close();
                    if (temp) file.delete();
                }
            }
        }).start();
    }

    private static List<String> facts(String text) {
        List<String> out = new ArrayList<String>();
        out.addAll(group("Web link: ", text, "(?i)\\b(?:https?://|www\\.)[^\\s<>\")]+", 30));
        out.addAll(group("Email: ", text, "[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}", 30));
        out.addAll(group("Phone: ", text, "(?<![\\d])(?:\\+?91[\\s-]?)?[6-9]\\d{4}[\\s-]?\\d{5}(?![\\d])", 30));
        out.addAll(group("Amount: ", text, "(?:\u20b9|Rs\\.?|INR)\\s?\\d[\\d,]*(?:\\.\\d+)?", 30));
        out.addAll(group("Date: ", text, "\\b\\d{1,2}[/.-]\\d{1,2}[/.-]\\d{2,4}\\b|\\b\\d{1,2}(?:st|nd|rd|th)?\\s+(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*\\.?,?\\s+\\d{4}\\b|\\b(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*\\.?\\s+\\d{1,2}(?:st|nd|rd|th)?,?\\s+\\d{4}\\b", 30));
        return out;
    }

    private static List<String> group(String label, String text, String re, int max) {
        Set<String> seen = new LinkedHashSet<String>();
        Matcher m = Pattern.compile(re).matcher(text);
        while (m.find() && seen.size() < max) seen.add(m.group().trim().replaceAll("[.,;]+$", ""));
        List<String> out = new ArrayList<String>();
        for (String s : seen) out.add(label + s);
        return out;
    }

    private void heading(String t) {
        TextView v = Ui.text(this, t, 24, true);
        v.setTypeface(null, android.graphics.Typeface.BOLD);
        v.setPadding(0, Math.round(22 * getResources().getDisplayMetrics().density), 0, Math.round(6 * getResources().getDisplayMetrics().density));
        v.setAccessibilityHeading(true);
        results.addView(v);
    }

    private void line(String t, StringBuilder rep) {
        TextView v = Ui.text(this, t, 18, true);
        int p = Math.round(6 * getResources().getDisplayMetrics().density);
        v.setPadding(0, p, 0, p);
        results.addView(v);
        rep.append(t).append("\n");
    }

    private void show(String name, int pageTotal, int ocrPages, List<String> texts, TextStats.Stats st, List<String> heads,
                      List<String> kw, List<String> ks, List<String> facts) {
        docName = name;
        pages = texts;
        results.removeAllViews();
        StringBuilder rep = new StringBuilder();
        rep.append("Analysis of ").append(name).append("\n");
        TextView title = Ui.text(this, name, 22, true);
        title.setAccessibilityHeading(true);
        results.addView(title);

        heading("Overview");
        rep.append("\nOverview\n");
        if (st.words == 0) {
            line("No readable text was found in this document." + (ocrPages > 0 ? " It looks like scanned pages." : ""), rep);
        } else {
            int mins = (int) Math.ceil(st.words / 200.0);
            line("Pages: " + pageTotal, rep);
            line("Words: " + st.words, rep);
            line("Sentences: " + st.sentences, rep);
            line("Paragraphs: " + st.paragraphs, rep);
            line("Characters: " + st.chars, rep);
            line("Different words: " + st.unique, rep);
            line("Reading time: about " + (mins >= 60 ? (mins / 60) + " hours " + (mins % 60) + " minutes" : mins + " minutes") + " at 200 words a minute", rep);
            int tot = st.devanagari + st.latin;
            if (tot > 0) {
                int hi = Math.round(100f * st.devanagari / tot);
                line("Language: Hindi (Devanagari) " + hi + " percent, English (Latin) " + (100 - hi) + " percent of letters", rep);
            }
            if (ocrPages > 0) line("Scanned pages skipped: " + ocrPages + " of " + pageTotal + ". They have no text yet, so they are not counted.", rep);
        }

        heading("Outline");
        rep.append("\nOutline\n");
        if (heads.isEmpty()) line("No headings found. Only Word and EPUB files carry headings.", rep);
        else for (String h : heads) line(h, rep);

        heading("Keywords");
        rep.append("\nKeywords\n");
        if (kw.isEmpty()) line("Not enough text to find keywords.", rep);
        else for (String k : kw) line(k, rep);

        heading("Key sentences");
        rep.append("\nKey sentences\n");
        if (ks.isEmpty()) line("Not enough text to pick key sentences.", rep);
        else {
            int i = 1;
            for (String k : ks) line(i++ + ". " + k, rep);
        }

        heading("Dates, links, numbers and amounts");
        rep.append("\nDates, links, numbers and amounts\n");
        if (facts.isEmpty()) line("None found.", rep);
        else for (String f : facts) line(f, rep);
        reportText = rep.toString();

        heading("Find in document");
        query = new EditText(this);
        query.setHint("Word or phrase to find");
        query.setContentDescription("Word or phrase to find. Edit box.");
        query.setSingleLine(true);
        query.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        results.addView(query);
        Button go = Ui.bigButton(this, "Find", "Find in document", 0xFF1E88E5);
        results.addView(go);
        findResults = new LinearLayout(this);
        findResults.setOrientation(LinearLayout.VERTICAL);
        results.addView(findResults);
        go.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { doFind(); }
        });
        query.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int a, android.view.KeyEvent e) {
                if (a == EditorInfo.IME_ACTION_SEARCH) { doFind(); return true; }
                return false;
            }
        });

        heading("Report");
        Button copy = Ui.bigButton(this, "Copy report", "Copy the whole report", 0xFF546E7A);
        Button share = Ui.bigButton(this, "Share report", "Share the whole report as text", 0xFF546E7A);
        results.addView(copy);
        results.addView(share);
        copy.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Report", reportText));
                status.setText("Report copied.");
            }
        });
        share.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType("text/plain");
                i.putExtra(Intent.EXTRA_SUBJECT, "Analysis of " + docName);
                i.putExtra(Intent.EXTRA_TEXT, reportText);
                startActivity(Intent.createChooser(i, "Share report"));
            }
        });
        status.setText("Analysis ready for " + name + ". Overview is below.");
        title.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED);
        title.requestFocus();
    }

    private void doFind() {
        String q = query.getText().toString();
        findResults.removeAllViews();
        if (q.trim().isEmpty()) {
            status.setText("Type a word or phrase first.");
            return;
        }
        int[] total = new int[1];
        List<String> hits = TextStats.find(pages, q, 50, total);
        if (total[0] == 0) {
            status.setText("No matches for " + q.trim() + ".");
            TextView v = Ui.text(this, "No matches for " + q.trim() + ".", 18, true);
            findResults.addView(v);
            return;
        }
        String head = total[0] + " matches" + (total[0] > hits.size() ? ", showing the first " + hits.size() : "") + ".";
        TextView h = Ui.text(this, head, 18, true);
        h.setTypeface(null, android.graphics.Typeface.BOLD);
        findResults.addView(h);
        for (String s : hits) {
            TextView v = Ui.text(this, s, 18, true);
            int p = Math.round(6 * getResources().getDisplayMetrics().density);
            v.setPadding(0, p, 0, p);
            findResults.addView(v);
        }
        status.setText(head);
        h.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        token++;
    }
}
