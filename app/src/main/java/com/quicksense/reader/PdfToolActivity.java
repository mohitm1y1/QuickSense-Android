package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.FileProvider;

import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.cos.COSName;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation;
import com.tom_roush.pdfbox.pdmodel.PDPage;
import com.tom_roush.pdfbox.pdmodel.PDResources;
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle;
import com.tom_roush.pdfbox.pdmodel.graphics.PDXObject;
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory;
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** One PDF tool: choose files, set options, process, review the ready file, then save it. */
public class PdfToolActivity extends Activity {
    private static final int REQ_PICK = 51;
    private static final int REQ_SAVE = 52;
    private static final long MAX_COPY = 300L * 1024 * 1024;
    private static final int MAX_LIST_PAGES = 200;

    private static final class Src {
        File f;
        String name;
    }

    private String tool;
    private final List<Src> srcs = new ArrayList<Src>();
    private int pageCount;
    private final List<Integer> order = new ArrayList<Integer>();
    private LinearLayout fileBox;
    private LinearLayout optBox;
    private LinearLayout outBox;
    private TextView status;
    private EditText password;
    private EditText pagesField;
    private volatile boolean working;
    private File made;
    private String madeExt;
    private String madeBase;
    private EditText nameField;
    private long lastAnnounce;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        PDFBoxResourceLoader.init(getApplicationContext());
        tool = getIntent().getStringExtra("tool");
        if (tool == null) tool = "combine";
        String title;
        String intro;
        if (tool.equals("combine")) {
            title = "Combine PDFs";
            intro = "Join two or more PDFs into one new PDF. Choose the files, put them in the order you want, then press Combine PDFs. Each file has Move up, Move down and Remove buttons.";
        } else if (tool.equals("separate")) {
            title = "Separate pages";
            intro = "Take chosen pages out of a PDF into a new PDF. Choose the file, type the pages you want, like 1-3,5, then press Separate pages.";
        } else if (tool.equals("rearrange")) {
            title = "Rearrange pages";
            intro = "Change the order of the pages in a PDF. Choose the file, then use the Move up and Move down buttons on each page. No dragging is needed.";
        } else if (tool.equals("rotate")) {
            title = "Rotate pages";
            intro = "Turn pages of a PDF. Choose the file, type the pages to turn like 1-3,5 or leave the box empty for all pages, then press a rotate button.";
        } else if (tool.equals("delete")) {
            title = "Delete pages";
            intro = "Make a new PDF without some pages. Choose the file, type the pages to remove like 2,4-6, then press Delete pages.";
        } else if (tool.equals("compress")) {
            title = "Compress and clean";
            intro = "Make a smaller copy of a PDF by shrinking its pictures and removing author and creation details. Compression does not always make a file smaller. Large PDFs take time.";
        } else {
            title = "Export text and details";
            intro = "Save the text of a PDF, with its document details and page layout details, as a text file. Pages that are scanned pictures have no text. Use Auto OCR in the reader for those.";
        }
        LinearLayout body = Ui.page(this, title, intro + " Your original file is not changed. The result is a new copy. If a PDF is protected, type its password first.");
        password = new EditText(this);
        password.setHint("Password, only if the PDF is protected");
        password.setContentDescription("Password, only if the PDF is protected");
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setSingleLine(true);
        body.addView(password);
        boolean multi = tool.equals("combine");
        Button phone = Ui.bigButton(this, multi ? "Choose PDFs from your phone" : "Choose from your phone", multi ? "Choose PDF files from your phone" : "Choose a PDF from your phone", 0xFF00897B);
        Button lib = Ui.bigButton(this, "Choose from your library", "Choose from your library", 0xFF1E88E5);
        body.addView(phone);
        body.addView(lib);
        fileBox = new LinearLayout(this);
        fileBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(fileBox);
        optBox = new LinearLayout(this);
        optBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(optBox);
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        outBox = new LinearLayout(this);
        outBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(outBox);
        phone.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (working) return;
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("application/pdf");
                if (tool.equals("combine")) i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                try { startActivityForResult(i, REQ_PICK); } catch (Exception e) { status.setText("The phone's file chooser could not be opened."); }
            }
        });
        lib.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { if (!working) chooseFromLibrary(); }
        });
        refresh(null);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (isFinishing()) for (Src s : srcs) if (s.f.getName().startsWith("pdfsrc-")) s.f.delete();
    }

    // ---------------------------------------------------------------- choosing files

    private void chooseFromLibrary() {
        final List<Library.Book> all = Library.list(this);
        final List<Library.Book> books = new ArrayList<Library.Book>();
        for (Library.Book bk : all) if ("pdf".equalsIgnoreCase(bk.ext)) books.add(bk);
        if (books.isEmpty()) { status.setText("Your library has no PDF files. Use Choose from your phone instead."); return; }
        String[] names = new String[books.size()];
        for (int i = 0; i < names.length; i++) names[i] = books.get(i).title;
        if (tool.equals("combine")) {
            final boolean[] checked = new boolean[names.length];
            new AlertDialog.Builder(this).setTitle("Choose PDFs").setMultiChoiceItems(names, checked, new DialogInterface.OnMultiChoiceClickListener() {
                @Override
                public void onClick(DialogInterface d, int which, boolean isChecked) { checked[which] = isChecked; }
            }).setPositiveButton("Add", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface d, int w) {
                    for (int i = 0; i < checked.length; i++) if (checked[i]) addLibrary(books.get(i));
                    afterPick();
                }
            }).setNegativeButton("Cancel", null).show();
        } else {
            new AlertDialog.Builder(this).setTitle("Choose a PDF").setItems(names, new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface d, int which) {
                    srcs.clear();
                    addLibrary(books.get(which));
                    afterPick();
                }
            }).setNegativeButton("Cancel", null).show();
        }
    }

    private void addLibrary(Library.Book bk) {
        Src s = new Src();
        s.f = bk.file(this);
        s.name = DocMeta.stripExt(bk.title, bk.ext) + ".pdf";
        srcs.add(s);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_SAVE) { saved(res, data); return; }
        if (req != REQ_PICK || res != RESULT_OK || data == null) return;
        final List<Uri> uris = new ArrayList<Uri>();
        if (data.getClipData() != null) {
            for (int i = 0; i < data.getClipData().getItemCount(); i++) uris.add(data.getClipData().getItemAt(i).getUri());
        } else if (data.getData() != null) uris.add(data.getData());
        if (uris.isEmpty()) return;
        working = true;
        status.setText("Opening " + (uris.size() == 1 ? "the file" : uris.size() + " files") + " ...");
        final boolean single = !tool.equals("combine");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<Src> got = new ArrayList<Src>();
                String err = null;
                try {
                    for (Uri u : uris) {
                        String name = displayName(u);
                        File out = new File(getCacheDir(), "pdfsrc-" + System.nanoTime() + ".pdf");
                        InputStream in = getContentResolver().openInputStream(u);
                        if (in == null) throw new Exception("no stream");
                        FileOutputStream fos = new FileOutputStream(out);
                        byte[] buf = new byte[65536];
                        int n;
                        long total = 0;
                        boolean big = false;
                        while ((n = in.read(buf)) > 0) {
                            total += n;
                            if (total > MAX_COPY) { big = true; break; }
                            fos.write(buf, 0, n);
                        }
                        fos.close();
                        in.close();
                        if (big) { out.delete(); err = name + " is too large. The limit is 300 MB."; continue; }
                        Src s = new Src();
                        s.f = out;
                        s.name = name;
                        got.add(s);
                    }
                } catch (Exception e) {
                    err = "Could not open that file. Please try another PDF.";
                }
                final String fe = err;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        working = false;
                        if (single && !got.isEmpty()) {
                            for (Src s : srcs) if (s.f.getName().startsWith("pdfsrc-")) s.f.delete();
                            srcs.clear();
                        }
                        srcs.addAll(got);
                        status.setText(fe == null ? "" : fe);
                        afterPick();
                    }
                });
            }
        }).start();
    }

    private String displayName(Uri u) {
        String n = null;
        Cursor c = null;
        try {
            c = getContentResolver().query(u, null, null, null, null);
            if (c != null && c.moveToFirst()) {
                int i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (i >= 0) n = c.getString(i);
            }
        } catch (Exception e) {
            // fall through
        } finally {
            if (c != null) c.close();
        }
        if (n == null || n.isEmpty()) n = "document.pdf";
        return n;
    }

    private void afterPick() {
        made = null;
        outBox.removeAllViews();
        order.clear();
        pageCount = 0;
        if (tool.equals("rearrange") && !srcs.isEmpty()) {
            final File f = srcs.get(0).f;
            final String pw = password.getText().toString();
            working = true;
            status.setText("Reading the pages ...");
            new Thread(new Runnable() {
                @Override
                public void run() {
                    int n = 0;
                    String err = null;
                    try {
                        PDDocument d = PDDocument.load(f, pw);
                        n = d.getNumberOfPages();
                        d.close();
                    } catch (Throwable e) {
                        err = problem(e);
                    }
                    final int fn = n;
                    final String fe = err;
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            working = false;
                            if (fe != null) { srcs.clear(); status.setText(fe); }
                            else {
                                pageCount = fn;
                                for (int i = 0; i < fn; i++) order.add(i);
                                status.setText(fn + (fn == 1 ? " page." : " pages."));
                            }
                            refresh(null);
                        }
                    });
                }
            }).start();
            return;
        }
        refresh(null);
    }

    // ---------------------------------------------------------------- screen

    private void refresh(final View focusMe) {
        fileBox.removeAllViews();
        optBox.removeAllViews();
        float d = getResources().getDisplayMetrics().density;
        if (srcs.isEmpty()) {
            fileBox.addView(Ui.text(this, tool.equals("combine") ? "No files chosen yet." : "No file chosen yet.", 18, true));
            return;
        }
        if (tool.equals("combine")) {
            TextView h = Ui.text(this, "Files to combine, in this order", 20, true);
            h.setTypeface(null, android.graphics.Typeface.BOLD);
            h.setAccessibilityHeading(true);
            fileBox.addView(h);
            for (int i = 0; i < srcs.size(); i++) {
                final int idx = i;
                final Src s = srcs.get(i);
                LinearLayout item = new LinearLayout(this);
                item.setOrientation(LinearLayout.VERTICAL);
                item.setPadding(0, Math.round(8 * d), 0, Math.round(8 * d));
                final TextView tv = Ui.text(this, (i + 1) + " of " + srcs.size() + ": " + s.name, 18, true);
                item.addView(tv);
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.addView(small("Up", "Move " + s.name + " up", idx > 0, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) { moveFile(idx, -1); }
                }));
                row.addView(small("Down", "Move " + s.name + " down", idx < srcs.size() - 1, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) { moveFile(idx, 1); }
                }));
                row.addView(small("Remove", "Remove " + s.name, true, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        srcs.remove(idx);
                        if (s.f.getName().startsWith("pdfsrc-")) s.f.delete();
                        status.setText("Removed " + s.name + ". " + srcs.size() + " files left.");
                        refresh(null);
                    }
                }));
                item.addView(row);
                if (focusMe == null) { /* nothing */ }
                fileBox.addView(item);
                tv.setTag(Integer.valueOf(i));
            }
            Button go = Ui.bigButton(this, "Combine PDFs", "Combine PDFs", 0xFF2E7D32);
            optBox.addView(go);
            go.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { start(); }
            });
            focusMoved();
            return;
        }
        fileBox.addView(Ui.text(this, "Chosen: " + srcs.get(0).name, 18, true));
        if (tool.equals("separate")) {
            optBox.addView(Ui.text(this, "Pages to take out", 18, true));
            pagesField = new EditText(this);
            pagesField.setHint("For example 1-3,5,8-");
            pagesField.setContentDescription("Pages to take out. For example 1-3,5,8-");
            pagesField.setInputType(InputType.TYPE_CLASS_TEXT);
            pagesField.setSingleLine(true);
            optBox.addView(pagesField);
            Button go = Ui.bigButton(this, "Separate pages", "Separate pages", 0xFF2E7D32);
            optBox.addView(go);
            go.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { start(); }
            });
        } else if (tool.equals("rearrange")) {
            if (pageCount == 0) return;
            if (pageCount > MAX_LIST_PAGES) {
                optBox.addView(Ui.text(this, "This PDF has " + pageCount + " pages. Type the new page order, for example 3,1,2,4-" + pageCount + ". Pages you leave out are removed.", 18, true));
                pagesField = new EditText(this);
                pagesField.setContentDescription("New page order");
                pagesField.setInputType(InputType.TYPE_CLASS_TEXT);
                pagesField.setText("1-" + pageCount);
                optBox.addView(pagesField);
            } else {
                TextView h = Ui.text(this, "Pages, in the new order", 20, true);
                h.setTypeface(null, android.graphics.Typeface.BOLD);
                h.setAccessibilityHeading(true);
                optBox.addView(h);
                for (int i = 0; i < order.size(); i++) {
                    final int pos = i;
                    final int orig = order.get(i);
                    LinearLayout item = new LinearLayout(this);
                    item.setOrientation(LinearLayout.VERTICAL);
                    item.setPadding(0, Math.round(6 * d), 0, Math.round(6 * d));
                    TextView tv = Ui.text(this, "Position " + (i + 1) + ": page " + (orig + 1), 18, true);
                    item.addView(tv);
                    LinearLayout row = new LinearLayout(this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.addView(small("Up", "Move page " + (orig + 1) + " up", pos > 0, new View.OnClickListener() {
                        @Override
                        public void onClick(View v) { movePage(pos, -1); }
                    }));
                    row.addView(small("Down", "Move page " + (orig + 1) + " down", pos < order.size() - 1, new View.OnClickListener() {
                        @Override
                        public void onClick(View v) { movePage(pos, 1); }
                    }));
                    item.addView(row);
                    optBox.addView(item);
                    tv.setTag(Integer.valueOf(i));
                }
            }
            Button go = Ui.bigButton(this, "Rearrange pages", "Rearrange pages", 0xFF2E7D32);
            optBox.addView(go);
            go.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { start(); }
            });
            focusMoved();
        } else if (tool.equals("rotate")) {
            optBox.addView(Ui.text(this, "Pages to turn, empty for all", 18, true));
            pagesField = new EditText(this);
            pagesField.setHint("For example 1-3,5, or empty for all");
            pagesField.setContentDescription("Pages to turn. Empty means all pages. For example 1-3,5");
            pagesField.setInputType(InputType.TYPE_CLASS_TEXT);
            pagesField.setSingleLine(true);
            optBox.addView(pagesField);
            final int[] degs = {90, 180, 270};
            String[] names = {"Rotate right", "Rotate upside down", "Rotate left"};
            for (int di = 0; di < 3; di++) {
                final int dg = degs[di];
                Button rb = Ui.bigButton(this, names[di], names[di], 0xFF2E7D32);
                optBox.addView(rb);
                rb.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) { compressLevel = dg; start(); }
                });
            }
            focusMoved();
        } else if (tool.equals("delete")) {
            optBox.addView(Ui.text(this, "Pages to remove", 18, true));
            pagesField = new EditText(this);
            pagesField.setHint("For example 2,4-6");
            pagesField.setContentDescription("Pages to remove. For example 2,4-6");
            pagesField.setInputType(InputType.TYPE_CLASS_TEXT);
            pagesField.setSingleLine(true);
            optBox.addView(pagesField);
            Button dgo = Ui.bigButton(this, "Delete pages", "Delete pages", 0xFFC62828);
            optBox.addView(dgo);
            dgo.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { start(); }
            });
            focusMoved();
        } else if (tool.equals("compress")) {
            Button a = Ui.bigButton(this, "Compress, balanced", "Compress, balanced. Good picture quality", 0xFF2E7D32);
            Button s = Ui.bigButton(this, "Compress, smallest", "Compress, smallest. Lower picture quality", 0xFFF4511E);
            optBox.addView(a);
            optBox.addView(s);
            a.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { compressLevel = 0; start(); }
            });
            s.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { compressLevel = 1; start(); }
            });
        } else {
            Button go = Ui.bigButton(this, "Export text and details", "Export text and details", 0xFF2E7D32);
            optBox.addView(go);
            go.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { start(); }
            });
        }
    }

    private int compressLevel;
    private int movedTag = -1;
    private boolean movedIsFile;

    private void focusMoved() {
        if (movedTag < 0) return;
        final int tag = movedTag;
        final boolean file = movedIsFile;
        movedTag = -1;
        final LinearLayout box = file ? fileBox : optBox;
        box.post(new Runnable() {
            @Override
            public void run() {
                for (int i = 0; i < box.getChildCount(); i++) {
                    View item = box.getChildAt(i);
                    if (item instanceof LinearLayout && ((LinearLayout) item).getChildCount() > 0) {
                        View tv = ((LinearLayout) item).getChildAt(0);
                        if (tv.getTag() instanceof Integer && ((Integer) tv.getTag()).intValue() == tag) {
                            tv.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
                            return;
                        }
                    }
                }
            }
        });
    }

    private Button small(String label, String desc, boolean enabled, View.OnClickListener l) {
        float d = getResources().getDisplayMetrics().density;
        Button b = Ui.bigButton(this, label, desc, enabled ? 0xFF455A64 : 0xFF9E9E9E);
        b.setTextSize(16);
        b.setMinHeight(Math.round(52 * d));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(0, 0, Math.round(6 * d), 0);
        b.setLayoutParams(lp);
        b.setEnabled(enabled);
        b.setOnClickListener(l);
        return b;
    }

    private void moveFile(int idx, int delta) {
        int to = idx + delta;
        if (to < 0 || to >= srcs.size()) return;
        Src s = srcs.remove(idx);
        srcs.add(to, s);
        movedTag = to;
        movedIsFile = true;
        status.setText(s.name + " moved to position " + (to + 1) + " of " + srcs.size() + ".");
        refresh(null);
    }

    private void movePage(int pos, int delta) {
        int to = pos + delta;
        if (to < 0 || to >= order.size()) return;
        Integer p = order.remove(pos);
        order.add(to, p);
        movedTag = to;
        movedIsFile = false;
        status.setText("Page " + (p + 1) + " moved to position " + (to + 1) + ".");
        refresh(null);
    }

    // ---------------------------------------------------------------- processing

    private static List<Integer> parsePages(String spec, int n) {
        List<Integer> out = new ArrayList<Integer>();
        String[] parts = spec.replace(" ", "").split(",");
        for (String p : parts) {
            if (p.isEmpty()) continue;
            int a;
            int b;
            int dash = p.indexOf('-');
            try {
                if (dash < 0) { a = Integer.parseInt(p); b = a; }
                else {
                    String l = p.substring(0, dash);
                    String r = p.substring(dash + 1);
                    a = l.isEmpty() ? 1 : Integer.parseInt(l);
                    b = r.isEmpty() ? n : Integer.parseInt(r);
                }
            } catch (NumberFormatException e) {
                return null;
            }
            if (a < 1 || b < 1 || a > n || b > n) return null;
            if (a <= b) for (int i = a; i <= b; i++) out.add(i - 1);
            else for (int i = a; i >= b; i--) out.add(i - 1);
        }
        return out.isEmpty() ? null : out;
    }

    private String problem(Throwable e) {
        String m = String.valueOf(e.getMessage()).toLowerCase();
        if (e instanceof OutOfMemoryError) return "This phone ran out of memory. Try a smaller PDF.";
        if (e.getClass().getSimpleName().contains("InvalidPassword") || m.contains("password"))
            return "This PDF is protected. Type its password in the Password box, then choose the file again.";
        return "This PDF could not be opened. It may be damaged.";
    }

    private void announce(String m) {
        long now = System.currentTimeMillis();
        if (now - lastAnnounce < 4000) return;
        lastAnnounce = now;
        post(m);
    }

    private void post(final String m) {
        runOnUiThread(new Runnable() { public void run() { status.setText(m); } });
    }

    private void start() {
        if (working) { status.setText("Please wait, still working."); return; }
        if (srcs.isEmpty()) { status.setText("Choose a file first."); return; }
        final String pw = password.getText().toString();
        final List<Src> files = new ArrayList<Src>(srcs);
        String spec = pagesField == null ? "" : pagesField.getText().toString();
        final String pagesSpec = spec;
        final List<Integer> ord = new ArrayList<Integer>(order);
        final String t = tool;
        final int level = compressLevel;
        if (t.equals("combine") && files.size() < 2) { status.setText("Choose at least two PDFs to combine."); return; }
        if (t.equals("delete") && pagesSpec.trim().isEmpty()) { status.setText("Type the pages to remove first, like 2,4-6."); return; }
        if (t.equals("separate") && pagesSpec.trim().isEmpty()) { status.setText("Type the pages you want first, like 1-3,5."); return; }
        outBox.removeAllViews();
        made = null;
        working = true;
        lastAnnounce = 0;
        status.setText("Working. Please wait ...");
        new Thread(new Runnable() {
            @Override
            public void run() {
                String err = null;
                String note = "";
                File out = null;
                String ext = "pdf";
                String base = "PDF";
                try {
                    File dir = new File(getCacheDir(), "pdftools");
                    File[] old = dir.listFiles();
                    if (old != null) for (File f : old) f.delete();
                    dir.mkdirs();
                    String b0 = DocMeta.stripExt(files.get(0).name, "pdf");
                    if (t.equals("combine")) {
                        base = "Combined";
                        out = new File(dir, "work.pdf");
                        doCombine(files, pw, out);
                    } else if (t.equals("separate")) {
                        base = b0 + " pages";
                        out = new File(dir, "work.pdf");
                        err = doPages(files.get(0).f, pw, null, pagesSpec, out);
                    } else if (t.equals("rotate")) {
                        base = b0 + " rotated";
                        out = new File(dir, "work.pdf");
                        err = doRotate(files.get(0).f, pw, pagesSpec, level, out);
                    } else if (t.equals("delete")) {
                        base = b0 + " edited";
                        out = new File(dir, "work.pdf");
                        err = doDelete(files.get(0).f, pw, pagesSpec, out);
                    } else if (t.equals("rearrange")) {
                        base = b0 + " rearranged";
                        out = new File(dir, "work.pdf");
                        err = doPages(files.get(0).f, pw, ord.size() > 0 ? ord : null, pagesSpec, out);
                    } else if (t.equals("compress")) {
                        base = b0 + " compressed";
                        out = new File(dir, "work.pdf");
                        note = doCompress(files.get(0).f, pw, level, out);
                    } else {
                        base = b0 + " details";
                        ext = "txt";
                        out = new File(dir, "work.txt");
                        doExport(files.get(0), pw, out);
                    }
                } catch (Throwable e) {
                    err = problem(e);
                }
                final String fe = err;
                final File fo = out;
                final String fext = ext;
                final String fbase = base;
                final String fnote = note;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        working = false;
                        if (fe != null || fo == null || !fo.exists()) {
                            status.setText(fe != null ? fe : "Nothing was created.");
                            return;
                        }
                        ready(fo, fext, fbase, fnote);
                    }
                });
            }
        }).start();
    }

    private void doCombine(List<Src> files, String pw, File out) throws Exception {
        List<PDDocument> open = new ArrayList<PDDocument>();
        PDDocument dest = new PDDocument();
        try {
            int total = 0;
            for (Src s : files) {
                PDDocument d = PDDocument.load(s.f, pw);
                open.add(d);
                total += d.getNumberOfPages();
            }
            int done = 0;
            for (PDDocument d : open) {
                for (int i = 0; i < d.getNumberOfPages(); i++) {
                    dest.importPage(d.getPage(i));
                    done++;
                    announce("Combining. Page " + done + " of " + total + ".");
                }
            }
            post("Saving the combined file ...");
            dest.save(out);
        } finally {
            dest.close();
            for (PDDocument d : open) try { d.close(); } catch (Exception e) { /* ignore */ }
        }
    }

    /** Copies chosen pages, in the order given, to a new PDF. Returns an error message or null. */
    private String doPages(File src, String pw, List<Integer> fixed, String spec, File out) throws Exception {
        PDDocument d = PDDocument.load(src, pw);
        PDDocument dest = new PDDocument();
        try {
            int n = d.getNumberOfPages();
            List<Integer> pages = fixed;
            if (pages == null || (spec != null && !spec.trim().isEmpty() && pageCount > MAX_LIST_PAGES) || (pages == null)) {
                pages = parsePages(spec, n);
                if (pages == null) return "The pages are not valid. This PDF has " + n + " pages. Use numbers and ranges like 1-3,5.";
            }
            int k = 0;
            for (int p : pages) {
                dest.importPage(d.getPage(p));
                k++;
                announce("Page " + k + " of " + pages.size() + ".");
            }
            dest.save(out);
            return null;
        } finally {
            dest.close();
            d.close();
        }
    }

    private String doRotate(File src, String pw, String spec, int deg, File out) throws Exception {
        PDDocument d = PDDocument.load(src, pw);
        try {
            int n = d.getNumberOfPages();
            List<Integer> pages = new ArrayList<Integer>();
            if (spec == null || spec.trim().isEmpty()) {
                for (int i = 0; i < n; i++) pages.add(i);
            } else {
                pages = parsePages(spec, n);
                if (pages == null) return "The pages are not valid. This PDF has " + n + " pages. Use numbers and ranges like 1-3,5.";
            }
            for (int p : pages) {
                PDPage pg = d.getPage(p);
                pg.setRotation((pg.getRotation() + deg) % 360);
            }
            d.save(out);
            return null;
        } finally {
            d.close();
        }
    }

    private String doDelete(File src, String pw, String spec, File out) throws Exception {
        PDDocument d = PDDocument.load(src, pw);
        try {
            int n = d.getNumberOfPages();
            List<Integer> rm = parsePages(spec, n);
            if (rm == null) return "The pages are not valid. This PDF has " + n + " pages. Use numbers and ranges like 2,4-6.";
            if (rm.size() >= n) return "That would remove every page. Keep at least one page.";
            java.util.TreeSet<Integer> set = new java.util.TreeSet<Integer>(rm);
            for (int p : set.descendingSet()) d.removePage(p);
            d.save(out);
            return null;
        } finally {
            d.close();
        }
    }

    private String doCompress(File src, String pw, int level, File out) throws Exception {
        final int maxDim = level == 0 ? 1800 : 1200;
        final float q = level == 0 ? 0.7f : 0.5f;
        PDDocument d = PDDocument.load(src, pw);
        try {
            d.setAllSecurityToBeRemoved(true);
            Map<Object, PDImageXObject> replaced = new IdentityHashMap<Object, PDImageXObject>();
            int n = d.getNumberOfPages();
            int shrunk = 0;
            for (int i = 0; i < n; i++) {
                announce("Compressing. Page " + (i + 1) + " of " + n + ".");
                PDResources res = d.getPage(i).getResources();
                if (res == null) continue;
                for (COSName name : res.getXObjectNames()) {
                    try {
                        PDXObject x = res.getXObject(name);
                        if (!(x instanceof PDImageXObject)) continue;
                        PDImageXObject img = (PDImageXObject) x;
                        Object key = img.getCOSObject();
                        if (replaced.containsKey(key)) {
                            PDImageXObject r = replaced.get(key);
                            if (r != null) res.put(name, r);
                            continue;
                        }
                        replaced.put(key, null);
                        if (img.isStencil() || img.getSoftMask() != null || img.getWidth() * (long) img.getHeight() < 40000) continue;
                        long before = img.getCOSObject().getLength();
                        Bitmap bmp = img.getImage();
                        if (bmp == null) continue;
                        int w = bmp.getWidth();
                        int h = bmp.getHeight();
                        if (Math.max(w, h) > maxDim) {
                            float s = maxDim / (float) Math.max(w, h);
                            Bitmap sc = Bitmap.createScaledBitmap(bmp, Math.max(1, Math.round(w * s)), Math.max(1, Math.round(h * s)), true);
                            bmp.recycle();
                            bmp = sc;
                        }
                        PDImageXObject ni = JPEGFactory.createFromImage(d, bmp, q);
                        bmp.recycle();
                        long after = ni.getCOSObject().getLength();
                        if (after > 0 && after < before * 0.9) {
                            res.put(name, ni);
                            replaced.put(key, ni);
                            shrunk++;
                        }
                    } catch (Throwable e) {
                        // leave this picture as it is
                    }
                }
            }
            PDDocumentInformation old = d.getDocumentInformation();
            PDDocumentInformation clean = new PDDocumentInformation();
            if (old != null && old.getTitle() != null) clean.setTitle(old.getTitle());
            d.setDocumentInformation(clean);
            try { d.getDocumentCatalog().setMetadata(null); } catch (Throwable e) { /* ignore */ }
            post("Saving the compressed file ...");
            d.save(out);
            long a = src.length();
            long b = out.length();
            String sizes = "Before " + human(a) + ", after " + human(b) + ". ";
            if (b >= a) return sizes + "The copy did not get smaller. This PDF has little that can be shrunk. Your original is unchanged.";
            return sizes + shrunk + (shrunk == 1 ? " picture was shrunk. " : " pictures were shrunk. ");
        } finally {
            d.close();
        }
    }

    private static String human(long b) {
        if (b < 1024) return b + " bytes";
        if (b < 1024 * 1024) return Math.round(b / 1024.0) + " KB";
        return String.format(java.util.Locale.US, "%.1f MB", b / 1048576.0);
    }

    private void doExport(Src s, String pw, File out) throws Exception {
        PDDocument d = PDDocument.load(s.f, pw);
        Writer w = new OutputStreamWriter(new FileOutputStream(out), "UTF-8");
        try {
            PDDocumentInformation in = d.getDocumentInformation();
            int n = d.getNumberOfPages();
            w.write("DOCUMENT DETAILS\n");
            w.write("File name: " + s.name + "\n");
            w.write("File size: " + human(s.f.length()) + "\n");
            w.write("Pages: " + n + "\n");
            w.write("PDF version: " + d.getVersion() + "\n");
            if (in != null) {
                if (in.getTitle() != null) w.write("Title: " + in.getTitle() + "\n");
                if (in.getAuthor() != null) w.write("Author: " + in.getAuthor() + "\n");
                if (in.getSubject() != null) w.write("Subject: " + in.getSubject() + "\n");
                if (in.getKeywords() != null) w.write("Keywords: " + in.getKeywords() + "\n");
                if (in.getCreator() != null) w.write("Created with: " + in.getCreator() + "\n");
                if (in.getProducer() != null) w.write("Producer: " + in.getProducer() + "\n");
                try { if (in.getCreationDate() != null) w.write("Created: " + in.getCreationDate().getTime() + "\n"); } catch (Throwable e) { /* ignore */ }
                try { if (in.getModificationDate() != null) w.write("Modified: " + in.getModificationDate().getTime() + "\n"); } catch (Throwable e) { /* ignore */ }
            }
            w.write("\nPAGE LAYOUT\n");
            StringBuilder texts = new StringBuilder();
            for (int i = 0; i < n; i++) {
                announce("Reading page " + (i + 1) + " of " + n + ".");
                PDPage p = d.getPage(i);
                PDRectangle r = p.getMediaBox();
                int ann = 0;
                try { ann = p.getAnnotations().size(); } catch (Throwable e) { /* ignore */ }
                String txt = "";
                try { txt = PdfPageExtractor.extract(d, i).text; } catch (Throwable e) { /* ignore */ }
                txt = txt == null ? "" : txt.trim();
                w.write("Page " + (i + 1) + ": " + Math.round(r.getWidth() / 72f * 25.4f) + " by " + Math.round(r.getHeight() / 72f * 25.4f)
                        + " millimetres, rotation " + p.getRotation() + ", " + ann + " links or notes, " + txt.length() + " characters of text.\n");
                texts.append("\n--- Page ").append(i + 1).append(" of ").append(n).append(" ---\n");
                texts.append(txt.isEmpty() ? "[No text on this page. It may be a scanned picture.]" : txt).append("\n");
            }
            w.write("\nTEXT\n");
            w.write(texts.toString());
        } finally {
            w.close();
            d.close();
        }
    }

    // ---------------------------------------------------------------- ready, save, share

    private void ready(File out, String ext, String base, String note) {
        made = out;
        madeExt = ext;
        madeBase = base.replaceAll("[\\\\/:*?\"<>|]", "_");
        outBox.removeAllViews();
        status.setText("Your file is ready. " + note + "Size " + human(out.length()) + ". Check the name, then press Save to a folder.");
        TextView lab = Ui.text(this, "File name", 18, true);
        outBox.addView(lab);
        nameField = new EditText(this);
        nameField.setText(madeBase);
        nameField.setContentDescription("File name, without the ." + ext);
        nameField.setInputType(InputType.TYPE_CLASS_TEXT);
        nameField.setSingleLine(true);
        outBox.addView(nameField);
        addButton("Save to a folder", "Save to a folder. Choose where the file is saved", 0xFF1E88E5, new View.OnClickListener() {
            @Override
            public void onClick(View v) { pickSaveLocation(); }
        });
        if (ext.equals("pdf")) addButton("Add to library", "Add the new file to your library", 0xFF00897B, new View.OnClickListener() {
            @Override
            public void onClick(View v) { addToLibrary(); }
        });
        addButton("Read it now", "Read the new file in the reader", 0xFF8E24AA, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(PdfToolActivity.this, ReaderActivity.class);
                i.putExtra(ReaderActivity.EXTRA_PATH, made.getAbsolutePath());
                i.putExtra(ReaderActivity.EXTRA_NAME, fileName());
                i.putExtra(ReaderActivity.EXTRA_TYPE, madeExt);
                startActivity(i);
            }
        });
        addButton("Share", "Share the new file", 0xFF546E7A, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    Uri u = FileProvider.getUriForFile(PdfToolActivity.this, "com.quicksense.reader.fileprovider", made);
                    Intent i = new Intent(Intent.ACTION_SEND);
                    i.setType(mime());
                    i.putExtra(Intent.EXTRA_STREAM, u);
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(i, "Share " + fileName()));
                } catch (Exception e) {
                    status.setText("Could not share the file.");
                }
            }
        });
    }

    private String mime() { return "pdf".equals(madeExt) ? "application/pdf" : "text/plain"; }

    private String fileName() {
        String n = nameField == null ? madeBase : nameField.getText().toString().trim().replaceAll("[\\\\/:*?\"<>|]", "_");
        if (n.isEmpty()) n = madeBase;
        return n + "." + madeExt;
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
        i.setType(mime());
        i.putExtra(Intent.EXTRA_TITLE, fileName());
        try { startActivityForResult(i, REQ_SAVE); } catch (Exception e) { status.setText("The phone's save screen could not be opened."); }
    }

    private void saved(int res, Intent data) {
        if (res != RESULT_OK || data == null || data.getData() == null || made == null) {
            status.setText("Not saved yet. The file is still ready. Press Save to a folder when you want to save it.");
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
            status.setText("Saved. The file is in " + where(u) + ".");
        } catch (Exception e) {
            status.setText("The file could not be saved there. Try another folder. It is still ready.");
        }
    }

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
            File copy = new File(getCacheDir(), fileName());
            java.io.FileOutputStream o = new java.io.FileOutputStream(copy);
            InputStream in = new FileInputStream(made);
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            in.close();
            o.close();
            String key = Library.sha1(copy);
            if (Library.findByKey(this, key) != null) { status.setText("Already in your library."); copy.delete(); return; }
            String title = fileName().substring(0, fileName().length() - 4);
            Library.add(this, copy, title, "pdf", key);
            copy.delete();
            status.setText(title + " was added to your library.");
        } catch (Exception e) {
            status.setText("Could not add it to the library.");
        }
    }
}
