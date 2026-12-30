package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.text.Html;
import android.text.InputType;
import android.util.TypedValue;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions;

import java.io.File;
import java.io.FileInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ReaderActivity extends Activity {

    public static final String EXTRA_PATH = "path";
    public static final String EXTRA_NAME = "name";
    public static final String EXTRA_TYPE = "type";

    private static final String PREFS = "reader_views";
    private static final String POS = "reader_positions";
    private CompoundButton.OnCheckedChangeListener viewListener;
    private String resumeNote;

    private TextView pageIndicator;
    private TextView pageText;
    private ImageView pageImage;
    private ScrollView pageScroll;
    private SwipeFrameLayout pageArea;
    private Switch viewSwitch;
    private Button readButton;
    private View root;
    private LinearLayout pageLines;
    private Switch volSwitch;
    private boolean volumeKeys;
    private long lastVolKey;

    private DocumentHandle doc;
    private int pageCount;
    private int currentPage = 0;
    private int token = 0;
    private String bookName = "";
    private String docKey = "";
    private boolean readerMode;
    private String curPath;
    private Button libButton;
    private boolean inLibrary;
    private final java.util.Set<Integer> ocrPages = new java.util.HashSet<Integer>();
    private final List<int[]> matches = new ArrayList<int[]>(); // {page, offset}
    /** Where the reading cursor is: which line of the page, and how far into that line. */
    private final List<String> lineTexts = new ArrayList<String>();
    private final List<Integer> headingLines = new ArrayList<Integer>();
    private int focusLine = 0;
    private int lineChar = 0;
    /** Highlighted paragraph texts on this page, so they can be marked where they are shown. */
    private final java.util.Set<String> pageHighlights = new java.util.HashSet<String>();
    private int matchIndex = -1;
    private String searchTerm = "";

    // the document being opened, and the last password tried for a locked PDF
    private File openFile;
    private String openType;
    private String openKeyExtra;
    private String lastPassword;
    private String openNote;

    // current page
    private DocumentHandle.PageContent currentContent;
    private String readerText = "";
    private String pageNote;
    private Bitmap currentBitmap;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    /** Reading aloud lives in its own class; the reader only asks it to start, stop and report. */
    private final SpeechManager speech = new SpeechManager(new SpeechHost());
    private Button prevB, nextB, pageB;
    private ListenUi listen;
    private boolean listenOn, listenPlaying;
    private View readerRoot;
    /** The sleep timer lives in its own class; the reader only asks it to start, stop and carry on. */
    private final SleepTimerManager sleep = new SleepTimerManager(new SleepHost());
    private SoundPool soundPool;
    private int flipSound;
    /** A slide's own sound, which plays instead of the page turn sound. */
    private MediaPlayer slideSound;
    /** True when the page turn sound is still owed for the page being loaded. */
    private boolean pendingFlip;
    private boolean flipLoaded;
    private OcrReader ocr;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        AppSettings.applyTheme(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_reader);
        root = findViewById(R.id.root);
        pageIndicator = findViewById(R.id.pageIndicator);
        pageText = findViewById(R.id.pageText);
        pageImage = findViewById(R.id.pageImage);
        pageScroll = findViewById(R.id.pageScroll);
        pageArea = findViewById(R.id.pageArea);
        viewSwitch = findViewById(R.id.viewSwitch);
        readButton = findViewById(R.id.readButton);
        Button prevButton = findViewById(R.id.prevButton);
        Button nextButton = findViewById(R.id.nextButton);
        prevB = prevButton; nextB = nextButton;
        pageB = findViewById(R.id.pageButton);
        pageB.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { showJumpDialog(); }
        });
        Button ocrButton = findViewById(R.id.ocrButton);

        bookName = getIntent().getStringExtra(EXTRA_NAME);
        TextView docTitle = findViewById(R.id.docTitle);
        if (bookName != null && !bookName.trim().isEmpty()) {
            docTitle.setText(bookName);
            docTitle.setAccessibilityHeading(true);
            docTitle.setVisibility(View.VISIBLE);
        }
        curPath = getIntent().getStringExtra(EXTRA_PATH);
        final String path = curPath;
        final String type = getIntent().getStringExtra(EXTRA_TYPE);
        final File file = new File(path);
        if (path != null) getSharedPreferences("last_open", MODE_PRIVATE).edit().putBoolean("open", true)
                .putString("path", path).putString("name", bookName == null ? "" : bookName)
                .putString("type", type == null ? "" : type)
                .putString("key", getIntent().getStringExtra("key") == null ? "" : getIntent().getStringExtra("key")).apply();
        docKey = "";
        // Document view the first time a book is opened; after that the last choice for this book.
        // The book key (content hash) is worked out on the worker thread, then the saved view is applied.
        viewListener = new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                readerMode = checked;
                if (!docKey.isEmpty()) getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(docKey, checked).apply();
                applyView();
                announce(checked ? "Reader view" : "Document view");
            }
        };
        viewSwitch.setOnCheckedChangeListener(viewListener);
        final String keyExtra = getIntent().getStringExtra("key");
        libButton = findViewById(R.id.libButton);
        libButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (docKey.isEmpty()) { announce("The book is still opening."); return; }
                if (inLibrary) confirmRemove();
                else {
                    android.content.Intent i = new android.content.Intent(ReaderActivity.this, AddToLibraryActivity.class);
                    i.putExtra(EXTRA_PATH, curPath);
                    i.putExtra(EXTRA_NAME, bookName);
                    i.putExtra(EXTRA_TYPE, type);
                    i.putExtra("key", docKey);
                    startActivity(i);
                }
            }
        });
        findViewById(R.id.backButton).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { finish(); }
        });
        findViewById(R.id.moreButton).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { showMoreOptions(); }
        });
        // A book opened from the library already has its key: show Remove from library at once.
        if (keyExtra != null && !keyExtra.isEmpty()) setLibraryState(true);

        ocr = new OcrReader();
        setupSound();
        setupTts();

        pageArea.setPageListener(new SwipeFrameLayout.PageListener() {
            @Override
            public void onPage(boolean next) { goToPage(currentPage + (next ? 1 : -1), true); }
        });
        pageArea.setScroller(pageScroll);
        pageArea.setAccessibilityDelegate(pageArea.pageDelegate);
        pageScroll.setAccessibilityDelegate(pageArea.pageDelegate);
        pageText.setAccessibilityDelegate(pageArea.pageDelegate);
        pageLines = findViewById(R.id.pageLines);
        volSwitch = findViewById(R.id.volSwitch);
        Switch scrollSwitch = findViewById(R.id.scrollSwitch);
        boolean sp = getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean("scroll_paging", false);
        scrollSwitch.setChecked(sp);
        pageArea.setScrollPaging(sp);
        scrollSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                pageArea.setScrollPaging(checked);
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean("scroll_paging", checked).apply();
                pageArea.invalidate();
                announce(checked ? "Screen reader scroll turns pages" : "Screen reader scroll only scrolls");
            }
        });
        volumeKeys = getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean("volume_keys", false);
        volSwitch.setChecked(volumeKeys);
        volSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                volumeKeys = checked;
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean("volume_keys", checked).apply();
                updateVolumeSession();
                updateVolumeReceiver();
                announce(checked ? "Volume keys turn pages" : "Volume keys back to normal");
            }
        });

        prevButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { goToPage(currentPage - 1, true); }
        });
        nextButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { goToPage(currentPage + 1, true); }
        });
        ocrButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { onOcrClicked(); }
        });
        readButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { openListen(); }
        });

        openFile = file;
        openType = type;
        openKeyExtra = keyExtra;
        beginOpen(new String[] {null});
    }

    /** Opens the document in the background. The password is used only when the PDF is locked. */
    private void beginOpen(final String[] passwords) {
        setTop("Opening " + bookName + " ...");
        worker.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    String k = openKeyExtra;
                    if (k == null || k.isEmpty()) k = Library.sha1(openFile);
                    final String bookKey = k;
                    final DocumentHandle opened = openWithTries(passwords);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (isDestroyed()) { opened.close(); return; }
                            doc = opened;
                            pageCount = doc.pageCount();
                            docKey = bookKey;
                            refreshLibraryState();
                            SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
                            readerMode = prefs.contains(docKey) ? prefs.getBoolean(docKey, false) : AppSettings.defaultReaderView(ReaderActivity.this);
                            viewSwitch.setOnCheckedChangeListener(null);
                            viewSwitch.setChecked(readerMode);
                            viewSwitch.setOnCheckedChangeListener(viewListener);
                            int start = getSharedPreferences(POS, MODE_PRIVATE).getInt(docKey, 0);
                            if (start < 0 || start >= pageCount) start = 0;
                            if (start > 0) resumeNote = "Resuming at page " + (start + 1) + " of " + pageCount;
                            if (openNote != null && resumeNote == null) resumeNote = openNote;
                            int sp = getIntent().getIntExtra("startPage", -1);
                            final String ft = getIntent().getStringExtra("findText");
                            if (sp >= 0 && sp < pageCount) { start = sp; resumeNote = null; }
                            goToPage(start, false);
                            if (sp < 0 && ft != null && !ft.isEmpty()) {
                                final DocumentHandle dd = opened;
                                worker.execute(new Runnable() { @Override public void run() {
                                    final String low = ft.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
                                    for (int p = 0; p < dd.pageCount(); p++) {
                                        try {
                                            String t = dd.load(p).plain;
                                            if (t != null && t.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").contains(low)) {
                                                final int fp = p;
                                                runOnUiThread(new Runnable() { @Override public void run() { if (!isDestroyed()) goToPage(fp, false); } });
                                                return;
                                            }
                                        } catch (Throwable ignored) { }
                                    }
                                } });
                            }
                        }
                    });
                } catch (final Throwable e) {
                    final boolean big = e instanceof OutOfMemoryError;
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (isPasswordError(e)) { askPassword(); return; }
                            setTop(big ? "Sorry, this document is too large for this phone to open."
                                    : "Sorry, this document could not be opened. " + openFailure(e)
                                    + (openFile == null ? "" : " File size " + openFile.length() + " bytes."));
                        }
                    });
                }
            }
        });
    }

    /** Tries each password in turn. A wrong password moves to the next one; any other failure stops at once. */
    private DocumentHandle openWithTries(String[] tries) throws Exception {
        Throwable last = null;
        for (int i = 0; i < tries.length; i++) {
            try {
                DocumentHandle h = openDocument(openFile, openType, tries[i]);
                if (i > 0 && i < TRY_NOTES.length) openNote = "Opened with the password " + TRY_NOTES[i] + ".";
                return h;
            } catch (Throwable e) {
                last = e;
                if (!isPasswordError(e)) throw e;
            }
        }
        if (last instanceof Exception) throw (Exception) last;
        throw new Exception("This PDF could not be opened.");
    }

    /** What each password attempt after the first one was, for the note shown once a book opens. */
    private static final String[] TRY_NOTES = {null, "without the spaces at the ends", "in capitals", "in small letters"};

    /** Asks for the password of a locked PDF, then tries to open it again with it. */
    private void askPassword() {
        final boolean again = lastPassword != null;
        setTop(again ? "That password did not open this PDF. Try again." : "This PDF is locked. Type its password.");
        float d = getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Math.round(20 * d), Math.round(12 * d), Math.round(20 * d), 0);
        TextView hint = Ui.text(this, passwordHint(), 18, true);
        hint.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        box.addView(hint);
        final EditText pw = new EditText(this);
        pw.setHint("Password");
        pw.setContentDescription("Password");
        pw.setSingleLine(true);
        pw.setTextSize(20);
        pw.setInputType(passwordInput(false));
        box.addView(pw);
        final android.widget.CheckBox show = new android.widget.CheckBox(this);
        show.setText("Show password while typing");
        show.setContentDescription("Show password while typing");
        show.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean on) {
                int pos = pw.getSelectionEnd();
                pw.setInputType(passwordInput(on));
                if (pos >= 0) pw.setSelection(Math.min(pos, pw.getText().length()));
            }
        });
        box.addView(show);
        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle("Password needed");
        b.setView(box);
        b.setPositiveButton("Open", null);
        b.setNegativeButton("Cancel", null);
        final AlertDialog dlg = b.create();
        dlg.show();
        dlg.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String p = pw.getText().toString();
                if (p.trim().isEmpty()) {
                    pw.setError("Type the password first.");
                    pw.announceForAccessibility("Type the password first.");
                    return;
                }
                lastPassword = p;
                dlg.dismiss();
                // Tried in this order: as typed, without spaces at the ends, in capitals, in small letters.
                beginOpen(new String[] {p, p.trim(), p.trim().toUpperCase(Locale.ROOT), p.trim().toLowerCase(Locale.ROOT)});
            }
        });
        dlg.getButton(DialogInterface.BUTTON_NEGATIVE).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dlg.dismiss();
                setTop("This PDF is locked, so it was not opened.");
                announce("This PDF is locked, so it was not opened.");
            }
        });
        pw.requestFocus();
        dlg.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
    }

    /** The password box, with the keyboard's suggestions off so it cannot change the password. */
    private static int passwordInput(boolean visible) {
        return InputType.TYPE_CLASS_TEXT
                | (visible ? InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD : InputType.TYPE_TEXT_VARIATION_PASSWORD)
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
    }

    /** The line above the password box. After a failure it says what was tried, so a stray space or a wrong case shows. */
    private String passwordHint() {
        if (lastPassword == null) return "This PDF is locked with a password. Capitals matter. Type the password, then press Open.";
        String p = lastPassword;
        StringBuilder b = new StringBuilder("That password did not open this PDF. You typed ");
        b.append(p.length()).append(p.length() == 1 ? " character" : " characters");
        if (!p.isEmpty()) b.append(", starting ").append(p.charAt(0)).append(" and ending ").append(p.charAt(p.length() - 1));
        b.append(". ");
        if (!p.equals(p.trim())) b.append("It has a space at one end. ");
        if (openFile != null) b.append("File size ").append(openFile.length()).append(" bytes. ");
        b.append("Capitals matter. Type it again.");
        return b.toString();
    }

    /** True only when the PDF library itself rejected the password. */
    private static boolean isPasswordError(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t.getClass().getSimpleName().equals("InvalidPasswordException")) return true;
            if (t.getCause() == t) break;
        }
        return false;
    }

    /** The reason an open failed, in one line, for the screen. */
    private static String openFailure(Throwable e) {
        String m = e.getMessage();
        if (m == null || m.trim().isEmpty()) m = e.getClass().getSimpleName();
        if (m.length() > 200) m = m.substring(0, 200);
        return m;
    }

    private DocumentHandle openDocument(File file, String type, String password) throws Exception {
        if ("pdf".equals(type)) return new PdfDoc(file);
        if ("pptx".equals(type)) return new PptxDoc(this, file);
        List<String> blocks;
        if ("docx".equals(type)) blocks = DocParsers.docxBlocks(file);
        else if ("epub".equals(type)) blocks = DocParsers.epubBlocks(file);
        else blocks = DocParsers.txtBlocks(readAll(file));
        if (blocks.isEmpty()) blocks.add("<p>(this document has no text)</p>");
        return new HtmlPagesDoc(blocks, "txt".equals(type));
    }

    private static byte[] readAll(File f) throws Exception {
        InputStream in = new FileInputStream(f);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[32768];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        } finally {
            in.close();
        }
    }

    // ------------------------------------------------------------ pages

    private void goToPage(final int page, boolean sound) {
        if (doc == null) return;
        if (page < 0 || page >= pageCount) {
            announce(page < 0 ? "This is the first page." : "That was the last page.");
            return;
        }
        stopSpeaking();
        stopSlideSound();
        currentPage = page;
        final int myToken = ++token;
        // The sound is played once the page is known, because a slide may carry its own.
        pendingFlip = sound;
        setTop("Loading page " + (page + 1) + " of " + pageCount + " ...");
        setPageButton();
        final DocumentHandle d = doc;
        final int width = Math.min(1400, getResources().getDisplayMetrics().widthPixels);
        worker.execute(new Runnable() {
            @Override
            public void run() {
                DocumentHandle.PageContent pc = null;
                Bitmap bmp = null;
                try {
                    pc = d.load(page);
                } catch (Exception ignored) {
                }
                if (d.isPdf()) {
                    try { bmp = d.render(page, width); } catch (Exception ignored) {}
                }
                final DocumentHandle.PageContent fpc = pc;
                final Bitmap fbmp = bmp;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (myToken != token || isDestroyed()) return;
                        if (fpc == null || fpc.needsOcr) {
                            DocumentHandle.PageContent empty = new DocumentHandle.PageContent();
                            if (docAutoOcr()) {
                                showPage(page, empty, fbmp, "Scanned page, recognizing text ...");
                                runOcr(page, myToken, false);
                            } else {
                                showPage(page, empty, fbmp, "Scanned page. Automatic OCR is off. Press the OCR button to read this page.");
                            }
                        } else {
                            showPage(page, fpc, fbmp, fpc.convertedLegacy ? "Old Hindi font converted to Unicode." : null);
                        }
                    }
                });
            }
        });
    }

    private void showPage(int page, DocumentHandle.PageContent pc, Bitmap bmp, String note) {
        Bitmap old = currentBitmap;
        currentContent = pc;
        playPageSound(pc);
        currentBitmap = bmp;
        pageNote = note;
        readerText = doc.isPdf() ? TextTools.reflow(pc.plain) : pc.plain;
        focusLine = 0;
        lineChar = 0;
        loadHighlights(page);
        applyView();
        if (old != null && old != bmp) old.recycle();
        if (!docKey.isEmpty()) {
            getSharedPreferences(POS, MODE_PRIVATE).edit().putInt(docKey, page).apply();
            // The history is what he uses to pick a book up again, so it is written as he reads.
            ReadingHistory.record(this, docKey, bookName, page, curPath);
        }
        if (resumeNote != null) {
            announce(resumeNote);
            resumeNote = null;
        } else {
            announce("Page " + (page + 1) + " of " + pageCount);
        }
        if (note == null || !note.startsWith("Scanned page, recognizing")) sleep.maybeAutoRead();
    }

    private void setTop(CharSequence t) {
        pageIndicator.setText(t);
        pageIndicator.setVisibility(t == null || t.length() == 0 ? View.GONE : View.VISIBLE);
    }

    private void setPageButton() {
        String t = "Page " + (currentPage + 1) + " of " + pageCount;
        pageB.setText(t);
        pageB.setContentDescription(t + ", jump to page");
        prevB.setEnabled(currentPage > 0);
        nextB.setEnabled(currentPage < pageCount - 1);
        refreshListen();
    }

    private void updateIndicator() {
        setTop(pageNote == null ? "" : pageNote);
        setPageButton();
    }

    /** Shows the current page as Document view or Reader view. */
    private void applyView() {
        if (currentContent == null) return;
        updateIndicator();
        boolean pdf = doc != null && doc.isPdf();
        String shownText = readerText.isEmpty() ? "(no text on this page)" : readerText;
        pageLines.removeAllViews();
        pageLines.setVisibility(View.GONE);
        // The cursor's view of the page is rebuilt with the page itself.
        lineTexts.clear();
        headingLines.clear();
        if (!readerMode) {
            // Document view: every paragraph and every line is its own item for the screen reader.
            List<String> htmlItems = currentContent.items;
            List<String> plainItems = null;
            if (htmlItems == null) plainItems = TextTools.plainLines(currentContent.plain);
            boolean showImage = pdf && currentBitmap != null;
            if (showImage) {
                android.view.ViewGroup box = (android.view.ViewGroup) pageImage.getParent();
                int want = AppSettings.pictureFirst(this) ? 0 : box.indexOfChild(pageLines);
                box.removeView(pageImage);
                box.addView(pageImage, AppSettings.pictureFirst(this) ? 0 : Math.min(box.getChildCount(), box.indexOfChild(pageLines) + 1));
                pageImage.setImageBitmap(currentBitmap);
                pageImage.setContentDescription(null);
                pageImage.setVisibility(View.VISIBLE);
            } else {
                pageImage.setVisibility(View.GONE);
            }
            pageText.setVisibility(View.GONE);
            int n = htmlItems != null ? htmlItems.size() : plainItems.size();
            if (n == 0) {
                TextView tv = newLine(false);
                tv.setText("(no text on this page)");
                pageLines.addView(tv);
            }
            for (int i = 0; i < n; i++) {
                TextView tv;
                boolean heading = false;
                if (htmlItems != null) {
                    String h = htmlItems.get(i);
                    heading = h.matches("(?s)<h[1-6]\\b.*");
                    tv = newLine(heading);
                    CharSequence cs = Html.fromHtml(h, Html.FROM_HTML_MODE_LEGACY);
                    int end = cs.length();
                    while (end > 0 && Character.isWhitespace(cs.charAt(end - 1))) end--;
                    tv.setText(cs.subSequence(0, end));
                } else {
                    tv = newLine(false);
                    tv.setText(plainItems.get(i));
                }
                String lineText = tv.getText().toString();
                if (heading) headingLines.add(pageLines.getChildCount());
                lineTexts.add(lineText);
                if (pageHighlights.contains(lineText.trim())) {
                    // A paragraph he highlighted is marked where it sits, and says so when read.
                    tv.setBackgroundColor(0xFFFFF59D);
                    tv.setContentDescription(lineText + " Highlighted.");
                }
                pageLines.addView(tv);
            }
            pageLines.setVisibility(View.VISIBLE);
        } else {
            // Reader view: one continuous flowing text, which is one line for the cursor.
            pageImage.setVisibility(View.GONE);
            lineTexts.add(readerText);
            pageText.setVisibility(View.VISIBLE);
            pageText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24 * AppSettings.textScale(this));
            pageText.setLineSpacing(0f, 1.25f);
            if (currentContent.html != null) {
                String h = currentContent.readerHtml != null ? currentContent.readerHtml : currentContent.html;
                pageText.setText(Html.fromHtml(h, Html.FROM_HTML_MODE_LEGACY));
            } else {
                pageText.setText(shownText);
            }
        }
        pageScroll.scrollTo(0, 0);
        boolean searchHit = pendingFocus && !searchTerm.isEmpty();
        focusSearchHit();
        if (!searchHit) focusPageStart();
    }

    /**
     * Puts the screen reader cursor on the first line of the page, with the page scrolled to the top.
     * Without this, the line the cursor was on is rebuilt on a page turn and the cursor falls through
     * to the buttons under the page, near Add to library.
     */
    private void focusPageStart() {
        if (readerMode || pageLines.getChildCount() == 0) return;
        final View first = pageLines.getChildAt(0);
        pageScroll.post(new Runnable() {
            @Override public void run() {
                if (isDestroyed() || currentContent == null || readerMode) return;
                pageScroll.scrollTo(0, 0);
                first.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
            }
        });
    }

    private TextView newLine(boolean heading) {
        TextView tv = new TextView(this);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20 * AppSettings.textScale(this));
        int pad = Math.round(6 * getResources().getDisplayMetrics().density);
        tv.setPadding(pad, pad, pad, pad);
        tv.setFocusable(true);
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        tv.setAccessibilityDelegate(heading ? pageArea.headingDelegate : pageArea.pageDelegate);
        return tv;
    }

    @Override
    public boolean onKeyDown(int k, android.view.KeyEvent e) {
        if (volumeKeys && (k == android.view.KeyEvent.KEYCODE_VOLUME_DOWN || k == android.view.KeyEvent.KEYCODE_VOLUME_UP)) return true;
        return super.onKeyDown(k, e);
    }

    @Override
    public boolean onKeyUp(int k, android.view.KeyEvent e) {
        if (volumeKeys && (k == android.view.KeyEvent.KEYCODE_VOLUME_DOWN || k == android.view.KeyEvent.KEYCODE_VOLUME_UP)) return true;
        return super.onKeyUp(k, e);
    }

    private android.media.session.MediaSession volumeSession;

    /** Second route for the volume keys: while the reader is in front, a media session that owns the
     *  volume keys, so the system sends them here even if the key events do not reach the window. */
    private void updateVolumeSession() {
        boolean want = volumeKeys && resumed;
        if (want && volumeSession == null) {
            try {
                volumeSession = new android.media.session.MediaSession(this, "QuickSenseReader");
                volumeSession.setPlaybackState(new android.media.session.PlaybackState.Builder()
                        .setState(android.media.session.PlaybackState.STATE_PLAYING, 0, 1f).build());
                volumeSession.setPlaybackToRemote(new android.media.VolumeProvider(
                        android.media.VolumeProvider.VOLUME_CONTROL_RELATIVE, 100, 50) {
                    @Override
                    public void onAdjustVolume(final int direction) {
                        if (direction == 0) return;
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() { pageArea.changePage(direction < 0); }
                        });
                    }
                });
                volumeSession.setActive(true);
            } catch (Exception e) {
                volumeSession = null;
            }
        } else if (!want && volumeSession != null) {
            try { volumeSession.setActive(false); volumeSession.release(); } catch (Exception ignored) {}
            volumeSession = null;
        }
    }

    private boolean resumed;
    private android.content.BroadcastReceiver volReceiver;
    private int lastVol = -1;
    private boolean restoringVol;

    /** Third route: if the system changes the music volume (the key was not given to the app), turn it
     *  into a page change and put the volume back. Cannot work when the screen reader swallows the key. */
    private void updateVolumeReceiver() {
        final android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
        boolean want = volumeKeys && resumed;
        if (want && volReceiver == null) {
            lastVol = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC);
            volReceiver = new android.content.BroadcastReceiver() {
                @Override
                public void onReceive(android.content.Context c, android.content.Intent i) {
                    if (restoringVol) { restoringVol = false; return; }
                    if (i.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1) != android.media.AudioManager.STREAM_MUSIC) return;
                    int now = i.getIntExtra("android.media.EXTRA_VOLUME_STREAM_VALUE", lastVol);
                    int was = lastVol;
                    if (now == was) return;
                    restoringVol = true;
                    try { am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, was, 0); } catch (Exception e) { restoringVol = false; }
                    pageArea.changePage(now < was);
                }
            };
            android.content.IntentFilter vf = new android.content.IntentFilter("android.media.VOLUME_CHANGED_ACTION");
            if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(volReceiver, vf, android.content.Context.RECEIVER_EXPORTED);
            else registerReceiver(volReceiver, vf);
        } else if (!want && volReceiver != null) {
            try { unregisterReceiver(volReceiver); } catch (Exception ignored) {}
            volReceiver = null;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        refreshLibraryState();
        boolean wasPlaying = listenOn && listenPlaying;
        String sigBefore = speech.signature();
        refreshTts();
        if (wasPlaying && !sigBefore.equals(speech.signature())) { speech.setResume(speech.readIndex(), currentPage); restartWhenReady(0); }
        updateVolumeSession();
        updateVolumeReceiver();
    }

    @Override
    protected void onPause() {
        resumed = false;
        updateVolumeSession();
        updateVolumeReceiver();
        super.onPause();
    }

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        int k = e.getKeyCode();
        if (volumeKeys && (k == android.view.KeyEvent.KEYCODE_VOLUME_DOWN || k == android.view.KeyEvent.KEYCODE_VOLUME_UP)) {
            if (e.getAction() == android.view.KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                pageArea.changePage(k == android.view.KeyEvent.KEYCODE_VOLUME_DOWN);
            }
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    // ------------------------------------------------------------ jump dialog

    private void showJumpDialog() {
        if (doc == null) return;
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setHint("Page number");
        input.setContentDescription("Page number, from 1 to " + pageCount);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        FrameLayout box = new FrameLayout(this);
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(input);
        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Jump to page")
                .setMessage("Enter a page number from 1 to " + pageCount + ". You are on page " + (currentPage + 1) + ".")
                .setView(box)
                .setPositiveButton("Go", null)
                .setNegativeButton("Cancel", null)
                .create();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        dialog.show();
        final Button go = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
        go.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String s = input.getText().toString().trim();
                int n = -1;
                try { n = Integer.parseInt(s); } catch (NumberFormatException ignored) {}
                if (n < 1 || n > pageCount) {
                    input.setError("Enter a number from 1 to " + pageCount);
                    announce("Please enter a page number from 1 to " + pageCount + ".");
                    return;
                }
                dialog.dismiss();
                goToPage(n - 1, true);
            }
        });
        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent event) {
                go.performClick();
                return true;
            }
        });
        input.requestFocus();
    }

    // ------------------------------------------------------------ OCR

    private void onOcrClicked() {
        if (doc == null) return;
        if (!doc.isPdf()) {
            announce("OCR is for scanned PDF pages. This document is already text.");
            return;
        }
        stopSpeaking();
        pageNote = "Recognizing text with OCR ...";
        updateIndicator();
        announce("Recognizing text on this page");
        runOcr(currentPage, token, true);
    }

    /**
     * Reads the page as a picture. Two drawings are tried in turn, and the first one that gives any
     * text wins: a scan that comes out blank, or comes out as something the reader cannot make out,
     * gets the other renderer before we tell him there is nothing there.
     */
    private void runOcr(final int page, final int myToken, final boolean manual) {
        final DocumentHandle d = doc;
        if (!(d instanceof PdfDoc)) return;
        worker.execute(new Runnable() {
            @Override
            public void run() {
                String found = null;
                boolean drewSomething = false;
                try {
                    for (int attempt = 0; attempt < 2 && found == null; attempt++) {
                        Bitmap bmp = attempt == 0
                                ? ((PdfDoc) d).renderAny(page, 2200, true)
                                : ((PdfDoc) d).renderOther(page, 2200, true);
                        if (bmp == null) continue;
                        drewSomething = true;
                        String t = "";
                        try {
                            Text read = ocr.readText(bmp);
                            t = read == null ? "" : read.getText().trim();
                        } catch (Throwable ignored) {
                            t = "";
                        } finally {
                            bmp.recycle();
                        }
                        if (!t.isEmpty()) found = t;
                    }
                } catch (Exception e) {
                    found = null;
                }
                final String text = found;
                final String note;
                if (found != null) {
                    note = "Text recognized with OCR.";
                } else if (drewSomething) {
                    note = "The page was drawn, but no text was recognized on it.";
                } else {
                    note = "This page could not be drawn, so there was no picture to read. "
                            + "It may use a picture format this phone cannot decode.";
                }
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        ocrDone(page, myToken, manual, text, note);
                    }
                });
            }
        });
    }

    private void ocrDone(int page, int myToken, boolean manual, String text, String note) {
        if (myToken != token || page != currentPage || isDestroyed()) return;
        if (text != null) {
            if (!text.isEmpty()) ocrPages.add(page);
            currentContent.plain = text;
            currentContent.needsOcr = false;
            readerText = TextTools.reflow(text);
        }
        pageNote = note;
        applyView();
        announce(note);
        sleep.maybeAutoRead();
    }

    // ------------------------------------------------------------ reading aloud

    /** The reader's side of reading aloud: what to read, and what to do when the voice reports back. */
    private final class SpeechHost implements SpeechManager.Host {
        @Override public void announce(String message) { ReaderActivity.this.announce(message); }
        @Override public String pageText() { return readerText; }
        @Override public int pageIndex() { return currentPage; }
        @Override public void onPageSpoken() {
            // The page has been read to the end: carry on when reading was asked for.
            if (sleep.autoOn()) sleep.advance();
        }
        @Override public void onSpeechFailed(int chunk) {
            // A failure is not the end of the page. Keep the place and say how to continue.
            listenPlaying = false;
            sleep.clearContinueAfterPage();
            refreshListen();
            announce("Reading failed on page " + (currentPage + 1) + ". Press Play to try again from this paragraph.");
        }
        @Override public void onSpeakingChanged() { refreshListen(); }
    }

    private void setupTts() { speech.setup(this); }

    private void refreshTts() { speech.refreshIfChanged(this); }

    /** Starts or stops reading the page. False means it could not start, and the reason was said. */
    private boolean toggleReading() { return speech.toggle(this); }

    private void stopSpeaking() {
        speech.stop();
        sleep.setReadingWanted(false);
    }

    /** The engine could not speak this paragraph. Nothing advances; the place is kept and he can retry. */
    /** The paragraph number inside an utterance id, or -1 when it cannot be read. */
    /** Rebuilds the speech engine when engine, voice, speed or pitch changed (for example in Change voice). */
    // ------------------------------------------------------------ library button

    private void setLibraryState(boolean in) {
        inLibrary = in;
        String label = in ? "Remove from library" : "Add to library";
        libButton.setText(label);
        libButton.setContentDescription(label);
    }

    private void refreshLibraryState() {
        if (docKey.isEmpty() || libButton == null) return;
        final String k = docKey;
        new Thread(new Runnable() {
            @Override
            public void run() {
                final boolean in = Library.findByKey(ReaderActivity.this, k) != null;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() { if (!isDestroyed()) setLibraryState(in); }
                });
            }
        }).start();
    }

    private void confirmRemove() {
        new AlertDialog.Builder(this)
                .setTitle("Remove from library")
                .setMessage("Remove " + com.quicksense.reader.DocMeta.stripExt(bookName, getIntent().getStringExtra(EXTRA_TYPE))
                        + " from your library? You can keep reading it now.")
                .setPositiveButton("Remove", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) { removeFromLibrary(); }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void removeFromLibrary() {
        final String k = docKey;
        final String type = getIntent().getStringExtra(EXTRA_TYPE);
        new Thread(new Runnable() {
            @Override
            public void run() {
                String msg;
                try {
                    Library.Book b = Library.findByKey(ReaderActivity.this, k);
                    if (b != null) {
                        // The open copy may be the library file itself. Keep a working copy so reading goes on.
                        File lib = b.file(ReaderActivity.this);
                        if (lib.getAbsolutePath().equals(new File(curPath).getAbsolutePath())) {
                            File keep = new File(getCacheDir(), "book-" + System.currentTimeMillis() + "." + type);
                            java.io.FileInputStream in = new java.io.FileInputStream(lib);
                            java.io.FileOutputStream out = new java.io.FileOutputStream(keep);
                            byte[] buf = new byte[65536];
                            int n;
                            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                            out.close();
                            in.close();
                            curPath = keep.getAbsolutePath();
                        }
                        // The same reversible removal the Library screen uses: the book goes to the
                        // bin, so a wrong press is not the end of it.
                        File moved = Library.detach(ReaderActivity.this, b);
                        String payload = new org.json.JSONObject().put("id", b.id).put("title", b.title)
                                .put("ext", b.ext).put("key", b.key).put("added", b.added)
                                .put("opened", b.opened).toString();
                        String binId = RecycleStore.put(ReaderActivity.this, RecycleStore.BOOK, b.title, b.ext, payload, moved);
                        if (binId == null) {
                            // Nothing was recorded in the bin, so the book goes straight back.
                            Library.putBack(ReaderActivity.this, b.id, b.title, b.ext, b.key, b.added, b.opened, moved);
                            msg = "The book could not be moved to the recycle bin, so it is still in your library.";
                        } else {
                            msg = "Moved to the recycle bin. You can put it back from there.";
                        }
                    } else {
                        msg = "This book is not in your library.";
                    }
                } catch (Exception e) {
                    msg = "Sorry, the book could not be removed.";
                }
                final String m = msg;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isDestroyed()) return;
                        refreshLibraryState();
                        announce(m);
                    }
                });
            }
        }).start();
    }

    // ------------------------------------------------------------ more options

    // ------------------------------------------------------------ reading navigation

    /** The paragraphs he highlighted in this book, on this page, so they show where they sit. */
    private void loadHighlights(int page) {
        pageHighlights.clear();
        try {
            StudyStore.Data d = StudyStore.read(this);
            for (StudyStore.Item it : d.items) {
                if (!StudyStore.TYPE_HIGHLIGHT.equals(it.type)) continue;
                if (it.page != page) continue;
                if (!docKey.equals(it.bookKey) && !bookName.equals(it.book)) continue;
                if (it.text != null && !it.text.trim().isEmpty()) pageHighlights.add(it.text.trim());
            }
        } catch (Throwable ignored) { }
    }

    private String currentLine() {
        if (lineTexts.isEmpty()) return "";
        int i = Math.max(0, Math.min(focusLine, lineTexts.size() - 1));
        return lineTexts.get(i) == null ? "" : lineTexts.get(i);
    }

    /** The sentence the cursor is on, which is what is said after a move. */
    private String sentenceHere() {
        String line = currentLine();
        if (line.isEmpty()) return "";
        String s = TextCursor.sentenceAt(line, lineChar);
        return s.isEmpty() ? line.trim() : s;
    }

    private void moveTo(int line, int at) {
        if (lineTexts.isEmpty()) { announce("There is no text on this page."); return; }
        focusLine = Math.max(0, Math.min(line, lineTexts.size() - 1));
        lineChar = Math.max(0, Math.min(at, currentLine().length()));
        focusCurrentLine();
        announce(sentenceHere());
    }

    /** Puts the screen reader cursor on the line the reading cursor is on. */
    private void focusCurrentLine() {
        if (readerMode || pageLines.getChildCount() == 0) return;
        final View v = pageLines.getChildAt(Math.min(focusLine, pageLines.getChildCount() - 1));
        pageScroll.post(new Runnable() {
            @Override public void run() {
                if (isDestroyed()) return;
                v.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
            }
        });
    }

    private void nextSentence() {
        int at = TextCursor.nextSentence(currentLine(), lineChar);
        if (at >= 0) { moveTo(focusLine, at); return; }
        if (focusLine + 1 < lineTexts.size()) { moveTo(focusLine + 1, 0); return; }
        announce("That is the end of the page. " + pageWords());
    }

    private void prevSentence() {
        int at = TextCursor.prevSentence(currentLine(), lineChar);
        if (at >= 0) { moveTo(focusLine, at); return; }
        if (focusLine > 0) { moveTo(focusLine - 1, 0); return; }
        announce("That is the start of the page. " + pageWords());
    }

    private void nextParagraph() {
        if (focusLine + 1 < lineTexts.size()) { moveTo(focusLine + 1, 0); return; }
        announce("That is the last paragraph on this page. " + pageWords());
    }

    private void prevParagraph() {
        if (focusLine > 0) { moveTo(focusLine - 1, 0); return; }
        announce("That is the first paragraph on this page.");
    }

    private void stepHeading(int dir) {
        if (headingLines.isEmpty()) { announce("This page has no headings."); return; }
        int found = -1;
        if (dir > 0) {
            for (int i = 0; i < headingLines.size(); i++) if (headingLines.get(i) > focusLine) { found = headingLines.get(i); break; }
        } else {
            for (int i = headingLines.size() - 1; i >= 0; i--) if (headingLines.get(i) < focusLine) { found = headingLines.get(i); break; }
        }
        if (found < 0) {
            announce(dir > 0 ? "There is no heading further on this page." : "There is no heading before this on this page.");
            return;
        }
        moveTo(found, 0);
    }

    private void spellWord() {
        String word = TextCursor.wordAt(currentLine(), lineChar);
        if (word.isEmpty()) { announce("There is no word here. Move to a word first."); return; }
        speech.spell(word);
        announce("Spelling " + word + ".");
    }

    private String pageWords() {
        return "Page " + (currentPage + 1) + " of " + pageCount + ", " + TextCursor.percent(currentPage, pageCount) + " percent.";
    }

    private void whereAmI() {
        int lines = Math.max(1, lineTexts.size());
        announce(pageWords() + " Paragraph " + (Math.min(focusLine, lines - 1) + 1) + " of " + lines + ". " + sentenceHere());
    }

    private void showNavigate() {
        final List<String> items = new ArrayList<String>();
        final List<Runnable> acts = new ArrayList<Runnable>();
        add(items, acts, "Where am I", new Runnable() { public void run() { whereAmI(); } });
        add(items, acts, "Next sentence", new Runnable() { public void run() { nextSentence(); } });
        add(items, acts, "Previous sentence", new Runnable() { public void run() { prevSentence(); } });
        add(items, acts, "Next paragraph", new Runnable() { public void run() { nextParagraph(); } });
        add(items, acts, "Previous paragraph", new Runnable() { public void run() { prevParagraph(); } });
        add(items, acts, "Next heading", new Runnable() { public void run() { stepHeading(1); } });
        add(items, acts, "Previous heading", new Runnable() { public void run() { stepHeading(-1); } });
        add(items, acts, "Spell this word", new Runnable() { public void run() { spellWord(); } });
        new AlertDialog.Builder(this).setTitle("Navigate inside the page")
                .setItems(items.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) { acts.get(which).run(); }
                })
                .setNegativeButton("Cancel", null).show();
    }

    // ---- study mode

    private void showStudyMenu() {
        final List<String> items = new ArrayList<String>();
        final List<Runnable> acts = new ArrayList<Runnable>();
        add(items, acts, "Highlight this paragraph", new Runnable() { public void run() { saveStudy(StudyStore.TYPE_HIGHLIGHT); } });
        add(items, acts, "Save this paragraph as a note", new Runnable() { public void run() { saveStudy(StudyStore.TYPE_NOTE); } });
        add(items, acts, "Make a question from this paragraph", new Runnable() { public void run() { askQuestion(); } });
        add(items, acts, "Open study mode", new Runnable() { public void run() { startActivity(new android.content.Intent(ReaderActivity.this, StudyActivity.class)); } });
        new AlertDialog.Builder(this).setTitle("Save to study")
                .setItems(items.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) { acts.get(which).run(); }
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void saveStudy(String type) {
        final String text = currentLine().trim();
        if (text.isEmpty()) { announce("There is no paragraph here to save."); return; }
        StudyStore.Data d = StudyStore.read(this);
        for (StudyStore.Item x : d.items) {
            if (type.equals(x.type) && x.page == currentPage && bookName.equals(x.book)
                    && text.equals(x.text == null ? "" : x.text.trim())) {
                announce("This paragraph is already saved.");
                return;
            }
        }
        StudyStore.Item it = new StudyStore.Item();
        it.id = StudyStore.newId();
        it.type = type;
        it.book = bookName;
        it.bookKey = docKey;
        it.path = curPath;
        it.page = currentPage;
        it.offset = focusLine;
        it.text = text;
        it.at = System.currentTimeMillis();
        d.items.add(0, it);
        boolean ok = StudyStore.save(this, d);
        if (ok) {
            loadHighlights(currentPage);
            if (!readerMode) applyView();
        }
        announce(ok ? (StudyStore.TYPE_HIGHLIGHT.equals(type) ? "Highlighted. It is in study mode." : "Saved as a note in study mode.")
                : "It could not be saved.");
    }

    private void askQuestion() {
        final String text = currentLine().trim();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final EditText q = new EditText(this);
        q.setHint("Question");
        q.setContentDescription("Question");
        q.setTextSize(20);
        final EditText a = new EditText(this);
        a.setHint("Answer");
        a.setContentDescription("Answer");
        a.setTextSize(20);
        a.setMinLines(3);
        box.addView(q);
        box.addView(a);
        new AlertDialog.Builder(this).setTitle("Make a question").setView(box)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dlg, int w) {
                        String question = q.getText().toString().trim();
                        String answer = a.getText().toString().trim();
                        if (question.isEmpty()) { announce("Type the question first."); return; }
                        StudyStore.Data d = StudyStore.read(ReaderActivity.this);
                        StudyStore.Item it = new StudyStore.Item();
                        it.id = StudyStore.newId();
                        it.type = StudyStore.TYPE_QA;
                        it.book = bookName;
                        it.bookKey = docKey;
                        it.path = curPath;
                        it.page = currentPage;
                        it.offset = focusLine;
                        it.text = text;
                        it.question = question;
                        it.answer = answer;
                        it.at = System.currentTimeMillis();
                        d.items.add(0, it);
                        boolean ok = StudyStore.save(ReaderActivity.this, d);
                        announce(ok ? "Question saved in study mode." : "It could not be saved.");
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void showMoreOptions() {
        final boolean marked = bookmarks().contains(currentPage);
        final List<String> items = new ArrayList<String>();
        final List<Runnable> acts = new ArrayList<Runnable>();
        if (doc != null && doc.isPdf()) {
            add(items, acts, "Auto OCR for this document: " + (docAutoOcr() ? "on" : "off") + ". Press to switch", new Runnable() { public void run() { toggleDocOcr(); } });
        }
        add(items, acts, "Search document", new Runnable() { public void run() { showSearchDialog(); } });
        if (!matches.isEmpty()) {
            add(items, acts, "Next match", new Runnable() { public void run() { stepMatch(1); } });
            add(items, acts, "Previous match", new Runnable() { public void run() { stepMatch(-1); } });
        }
        add(items, acts, "Ask about this page", new Runnable() { public void run() { askAbout(false); } });
        add(items, acts, "Copy this page", new Runnable() { public void run() { copyPage(); } });
        add(items, acts, "Share document", new Runnable() { public void run() { shareDocument(); } });
        add(items, acts, "Document information", new Runnable() { public void run() { showInfo(); } });
        add(items, acts, marked ? "Remove bookmark from this page" : "Bookmark this page", new Runnable() { public void run() { toggleBookmark(); } });
        add(items, acts, "Go to a bookmark", new Runnable() { public void run() { showBookmarks(); } });
        add(items, acts, "Where am I", new Runnable() { public void run() { whereAmI(); } });
        add(items, acts, "Navigate inside the page", new Runnable() { public void run() { showNavigate(); } });
        add(items, acts, "Save to study", new Runnable() { public void run() { showStudyMenu(); } });
        new AlertDialog.Builder(this)
                .setTitle("More options")
                .setItems(items.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) { acts.get(which).run(); }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void add(List<String> items, List<Runnable> acts, String label, Runnable r) { items.add(label); acts.add(r); }

    // ---- per document automatic OCR
    private boolean docAutoOcr() {
        SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
        String k = docKey + ":autoocr";
        return !docKey.isEmpty() && p.contains(k) ? p.getBoolean(k, true) : AppSettings.autoOcr(this);
    }

    private void toggleDocOcr() {
        if (docKey.isEmpty()) { announce("The book is still opening."); return; }
        boolean now = !docAutoOcr();
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(docKey + ":autoocr", now).apply();
        announce(now ? "Automatic OCR is on for this document" : "Automatic OCR is off for this document. Use the OCR button on scanned pages.");
    }

    // ---- copy and share
    private void copyPage() {
        String t = readerText == null ? "" : readerText.trim();
        if (t.isEmpty()) { announce("There is no text on this page to copy."); return; }
        android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        cm.setPrimaryClip(android.content.ClipData.newPlainText("QuickSense page " + (currentPage + 1), t));
        announce("Page " + (currentPage + 1) + " copied");
    }

    private void shareDocument() {
        final String type = getIntent().getStringExtra(EXTRA_TYPE);
        final String src = curPath;
        final String title = bookName;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    File dir = new File(getCacheDir(), "share");
                    File[] old = dir.listFiles();
                    if (old != null) for (File f : old) f.delete();
                    dir.mkdirs();
                    File out = new File(dir, Library.cleanTitle(DocMeta.stripExt(title, type)) + "." + type);
                    java.io.InputStream in = new FileInputStream(src);
                    java.io.FileOutputStream fo = new java.io.FileOutputStream(out);
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) > 0) fo.write(buf, 0, n);
                    fo.close();
                    in.close();
                    final android.net.Uri uri = androidx.core.content.FileProvider.getUriForFile(ReaderActivity.this, "com.quicksense.reader.fileprovider", out);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            android.content.Intent send = new android.content.Intent(android.content.Intent.ACTION_SEND);
                            send.setType("pdf".equals(type) ? "application/pdf" : "docx".equals(type)
                                    ? "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                                    : "epub".equals(type) ? "application/epub+zip" : "text/plain");
                            send.putExtra(android.content.Intent.EXTRA_STREAM, uri);
                            send.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            startActivity(android.content.Intent.createChooser(send, "Share " + title));
                        }
                    });
                } catch (Exception e) {
                    runOnUiThread(new Runnable() { public void run() { announce("Sorry, the document could not be shared."); } });
                }
            }
        }).start();
    }

    // ---- document information
    private static String size(long b) {
        if (b < 1024) return b + " bytes";
        if (b < 1024 * 1024) return String.format(Locale.US, "%.1f KB", b / 1024.0);
        return String.format(Locale.US, "%.2f MB", b / 1048576.0);
    }

    private void showInfo() {
        if (doc == null) { announce("The book is still opening."); return; }
        final String type = getIntent().getStringExtra(EXTRA_TYPE);
        final File f = new File(curPath);
        final String name = bookName;
        final String key = docKey;
        final int pages = pageCount;
        final boolean pdf = doc.isPdf();
        final int ocrCount = ocrPages.size();
        final boolean auto = docAutoOcr();
        worker.execute(new Runnable() {
            @Override
            public void run() {
                String[] dates = DocMeta.dates(f, type); // {created, modified}
                Library.Book b = Library.findByKey(ReaderActivity.this, key);
                String opened = b == null ? "Not in your library" : b.opened > 0
                        ? java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(new java.util.Date(b.opened))
                        : "Not opened from the library yet";
                String fmt = "pdf".equals(type) ? "PDF" : "docx".equals(type) ? "Word document (.docx)" : "epub".equals(type) ? "EPUB" : "Plain text (.txt)";
                String ocrStatus = !pdf ? "Not needed, this document is text"
                        : "Automatic OCR is " + (auto ? "on" : "off") + ". Pages read with OCR in this session: " + ocrCount;
                final String info = "Name: " + DocMeta.stripExt(name, type)
                        + "\nFile size: " + size(f.length())
                        + "\nPage count: " + pages
                        + "\nCreated: " + dates[0]
                        + "\nLast modified: " + dates[1]
                        + "\nLast opened: " + opened
                        + "\nFormat: " + fmt
                        + "\nOCR status: " + ocrStatus;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isDestroyed()) return;
                        TextView tv = new TextView(ReaderActivity.this);
                        tv.setText(info);
                        tv.setTextSize(18);
                        tv.setFocusable(true);
                        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
                        tv.setPadding(pad, pad, pad, pad);
                        ScrollView sv = new ScrollView(ReaderActivity.this);
                        sv.addView(tv);
                        new AlertDialog.Builder(ReaderActivity.this).setTitle("Document information").setView(sv)
                                .setPositiveButton("OK", null).setNegativeButton("Cancel", null).show();
                    }
                });
            }
        });
    }

    // ---- search
    private void showSearchDialog() {
        if (doc == null) { announce("The book is still opening."); return; }
        final EditText input = new EditText(this);
        input.setHint("Word or start of a sentence");
        input.setContentDescription("Search document. Type a word or the start of a sentence");
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        input.setText(searchTerm);
        FrameLayout box = new FrameLayout(this);
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(input);
        final AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Search document").setView(box)
                .setPositiveButton("Search", null).setNegativeButton("Cancel", null).create();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        dialog.show();
        final View.OnClickListener go = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String t = input.getText().toString().trim();
                if (t.isEmpty()) { input.setError("Type something to find"); return; }
                dialog.dismiss();
                runSearch(t);
            }
        };
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(go);
        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int a, android.view.KeyEvent e) { go.onClick(v); return true; }
        });
        input.requestFocus();
    }

    private void runSearch(final String term) {
        final DocumentHandle d = doc;
        final boolean pdf = d.isPdf();
        announce("Searching " + pageCount + " pages");
        searchTerm = term;
        worker.execute(new Runnable() {
            @Override
            public void run() {
                final List<int[]> found = new ArrayList<int[]>();
                final String low = term.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
                for (int p = 0; p < pageCount && found.size() < 500; p++) {
                    try {
                        String t = d.load(p).plain;
                        if (t == null) continue;
                        String norm = t.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
                        int from = 0, idx;
                        while ((idx = norm.indexOf(low, from)) >= 0 && found.size() < 500) {
                            found.add(new int[] {p, idx});
                            from = idx + Math.max(1, low.length());
                        }
                    } catch (Throwable ignored) {
                    }
                }
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isDestroyed()) return;
                        matches.clear();
                        matches.addAll(found);
                        if (matches.isEmpty()) {
                            matchIndex = -1;
                            announce("No match for " + term + (pdf ? ". Scanned pages that have no OCR text yet are not searched." : "."));
                            return;
                        }
                        // Start from the first match on or after the current page.
                        matchIndex = 0;
                        for (int i = 0; i < matches.size(); i++) if (matches.get(i)[0] >= currentPage) { matchIndex = i; break; }
                        showMatch();
                    }
                });
            }
        });
    }

    private void askAbout(final boolean full) {
        final DocumentHandle d = doc;
        if (d == null) return;
        final int pg = currentPage;
        final int total = pageCount;
        if (full) announce("Collecting the document text");
        worker.execute(new Runnable() {
            @Override public void run() {
                final int CAP = 1200000;
                StringBuilder sb = new StringBuilder();
                boolean cut = false;
                int used = 0;
                if (!full) {
                    try { String t = d.load(pg).plain; if (t != null) sb.append(t); } catch (Throwable ignored) { }
                    if (sb.length() > 12000) { sb.setLength(12000); cut = true; }
                    used = 1;
                } else {
                    for (int p = 0; p < total; p++) {
                        String t = "";
                        try { t = d.load(p).plain; } catch (Throwable ignored) { }
                        if (t == null) t = "";
                        String chunk = "[Page " + (p + 1) + "]\n" + t + "\n";
                        if (sb.length() + chunk.length() > CAP) { cut = true; break; }
                        sb.append(chunk);
                        used = p + 1;
                    }
                }
                final String text = sb.toString();
                final boolean fcut = cut;
                final int fused = used;
                String pth = null;
                if (full) {
                    try {
                        java.io.File f = new java.io.File(getCacheDir(), "ask_doc.txt");
                        java.io.FileOutputStream fo = new java.io.FileOutputStream(f);
                        fo.write(text.getBytes("UTF-8"));
                        fo.close();
                        pth = f.getAbsolutePath();
                    } catch (Throwable ignored) { }
                }
                final String fpath = pth;
                runOnUiThread(new Runnable() { @Override public void run() {
                    if (isDestroyed()) return;
                    android.content.Intent in = new android.content.Intent(ReaderActivity.this, AskActivity.class).putExtra("name", bookName)
                            .putExtra("full", full).putExtra("cut", fcut).putExtra("pages", fused).putExtra("total", total);
                    if (fpath != null) in.putExtra("path", fpath); else in.putExtra("text", text);
                    startActivity(in);
                } });
            }
        });
    }

    private void stepMatch(int dir) {
        if (matches.isEmpty()) return;
        matchIndex = (matchIndex + dir + matches.size()) % matches.size();
        showMatch();
    }

    private boolean pendingFocus;

    private void showMatch() {
        int[] m = matches.get(matchIndex);
        pendingFocus = true;
        resumeNote = "Match " + (matchIndex + 1) + " of " + matches.size() + " on page " + (m[0] + 1);
        if (m[0] == currentPage && currentContent != null) { focusSearchHit(); }
        else goToPage(m[0], true);
    }

    /** After a page is shown for a search hit: scroll to the first line with the term and put screen reader focus on it. */
    private void focusSearchHit() {
        if (!pendingFocus || searchTerm.isEmpty()) return;
        pendingFocus = false;
        final String low = searchTerm.toLowerCase(Locale.ROOT);
        if (resumeNote != null && resumeNote.startsWith("Match")) { announce(resumeNote); resumeNote = null; }
        pageScroll.post(new Runnable() {
            @Override
            public void run() {
                if (!readerMode) {
                    // Which hit on this page is it? Count earlier hits on the same page.
                    int skip = 0;
                    if (matchIndex >= 0 && matchIndex < matches.size()) {
                        int pg = matches.get(matchIndex)[0];
                        for (int i = 0; i < matchIndex; i++) if (matches.get(i)[0] == pg) skip++;
                    }
                    for (int i = 0; i < pageLines.getChildCount(); i++) {
                        View c = pageLines.getChildAt(i);
                        if (!(c instanceof TextView)) continue;
                        String t = ((TextView) c).getText().toString().toLowerCase(Locale.ROOT);
                        int at = -1, from = 0, cnt = 0;
                        while ((at = t.indexOf(low, from)) >= 0) { cnt++; from = at + 1; }
                        if (cnt == 0) continue;
                        if (skip >= cnt) { skip -= cnt; continue; }
                        pageScroll.scrollTo(0, Math.max(0, pageLines.getTop() + c.getTop() - 40));
                        c.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
                        return;
                    }
                } else if (pageText.getLayout() != null) {
                    String t = pageText.getText().toString().toLowerCase(Locale.ROOT);
                    int at = t.indexOf(low);
                    if (at >= 0) {
                        int line = pageText.getLayout().getLineForOffset(at);
                        pageScroll.scrollTo(0, Math.max(0, pageText.getTop() + pageText.getLayout().getLineTop(line) - 40));
                    }
                }
            }
        });
    }

    private void showSpeedDialog() {
        // Quick presets first, then every step from 0.5x to 3x.
        final List<Float> values = new ArrayList<Float>();
        List<String> labels = new ArrayList<String>();
        float[] quick = {1.0f, 1.5f, 2.0f};
        for (float q : quick) { values.add(q); labels.add("Quick: " + AppSettings.percent(q)); }
        for (float v = AppSettings.RATE_MIN; v <= AppSettings.RATE_MAX + 0.001f; v += AppSettings.RATE_STEP) {
            values.add(v);
            labels.add(AppSettings.percent(v));
        }
        float cur = AppSettings.rate(this);
        int checked = -1;
        for (int i = 3; i < values.size(); i++) if (Math.abs(values.get(i) - cur) < 0.01f) checked = i;
        new AlertDialog.Builder(this)
                .setTitle("Speed, now " + AppSettings.percent(cur))
                .setSingleChoiceItems(labels.toArray(new String[0]), checked, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        d.dismiss();
                        AppSettings.setRate(ReaderActivity.this, values.get(which));
                        announce("Speed " + AppSettings.percent(AppSettings.rate(ReaderActivity.this)));
                        boolean was = speech.isSpeaking();
                        refreshTts();
                        if (was) announce("Speed changed. Press Read aloud to continue.");
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private java.util.TreeSet<Integer> bookmarks() {
        java.util.TreeSet<Integer> set = new java.util.TreeSet<Integer>();
        if (docKey.isEmpty()) return set;
        String s = getSharedPreferences("reader_bookmarks", MODE_PRIVATE).getString(docKey, "");
        for (String p : s.split(",")) {
            try { if (!p.isEmpty()) set.add(Integer.parseInt(p)); } catch (NumberFormatException ignored) {}
        }
        return set;
    }

    private void saveBookmarks(java.util.TreeSet<Integer> set) {
        StringBuilder sb = new StringBuilder();
        for (int p : set) { if (sb.length() > 0) sb.append(','); sb.append(p); }
        getSharedPreferences("reader_bookmarks", MODE_PRIVATE).edit().putString(docKey, sb.toString()).apply();
    }

    private void toggleBookmark() {
        if (docKey.isEmpty() || doc == null) { announce("The book is still opening."); return; }
        java.util.TreeSet<Integer> set = bookmarks();
        if (set.contains(currentPage)) {
            set.remove(currentPage);
            announce("Bookmark removed from page " + (currentPage + 1));
        } else {
            set.add(currentPage);
            announce("Page " + (currentPage + 1) + " bookmarked");
        }
        saveBookmarks(set);
    }

    private void showBookmarks() {
        final java.util.TreeSet<Integer> set = bookmarks();
        if (set.isEmpty()) { announce("There are no bookmarks in this book yet."); return; }
        final List<Integer> pages = new ArrayList<Integer>(set);
        String[] labels = new String[pages.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = "Page " + (pages.get(i) + 1);
        new AlertDialog.Builder(this)
                .setTitle("Bookmarks")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) { goToPage(pages.get(which), true); }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ------------------------------------------------------------ sound

    private void setupSound() {
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
        soundPool = new SoundPool.Builder().setMaxStreams(2).setAudioAttributes(attrs).build();
        soundPool.setOnLoadCompleteListener(new SoundPool.OnLoadCompleteListener() {
            @Override
            public void onLoadComplete(SoundPool pool, int sampleId, int status) {
                flipLoaded = status == 0;
            }
        });
        java.io.File custom = AppSettings.customSound(this);
        int choice = AppSettings.pageSoundChoice(this);
        int rid = choice < 7 ? getResources().getIdentifier("page" + choice, "raw", getPackageName()) : 0;
        if (rid != 0) flipSound = soundPool.load(this, rid, 1);
        else if (custom.exists() && custom.length() > 0) flipSound = soundPool.load(custom.getAbsolutePath(), 1);
        else flipSound = soundPool.load(this, R.raw.page_flip, 1);
    }

    /**
     * The page's own sound if it has one, otherwise the page turn sound. A slide's sound replaces the
     * click, so the two never play over each other.
     */
    private void playPageSound(DocumentHandle.PageContent pc) {
        boolean flip = pendingFlip;
        pendingFlip = false;
        if (pc != null && pc.slideSound && pc.slideSoundFile != null && pc.slideSoundFile.exists()) {
            try {
                stopSlideSound();
                slideSound = new MediaPlayer();
                slideSound.setDataSource(pc.slideSoundFile.getAbsolutePath());
                slideSound.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                    @Override public void onCompletion(MediaPlayer m) { stopSlideSound(); }
                });
                slideSound.prepare();
                slideSound.start();
                return;
            } catch (Throwable e) {
                stopSlideSound();
            }
        }
        if (flip) playFlip();
    }

    private void stopSlideSound() {
        if (slideSound == null) return;
        try { slideSound.stop(); } catch (Throwable ignored) { }
        try { slideSound.release(); } catch (Throwable ignored) { }
        slideSound = null;
    }

    private void playFlip() {
        if (soundPool != null && flipLoaded && AppSettings.pageSound(this)) soundPool.play(flipSound, 1f, 1f, 1, 0, 1f);
    }

    // ------------------------------------------------------------ sleep timer

    private String sleepLeftText() {
        long left = sleep.millisLeft();
        long sec = (left + 999) / 1000;
        long m = sec / 60;
        long r = sec % 60;
        StringBuilder b = new StringBuilder();
        if (m > 0) b.append(m).append(m == 1 ? " minute" : " minutes");
        if (m > 0 && r > 0) b.append(" ");
        if (r > 0 || m == 0) b.append(r).append(r == 1 ? " second" : " seconds");
        return b.toString();
    }

    private static String minutesText(int m) { return m + (m == 1 ? " minute" : " minutes"); }

    private void showSleepSetup() {
        final int[] mins = {1};
        float d = getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(16 * d);
        box.setPadding(pad, pad, pad, pad);
        TextView intro = new TextView(this);
        intro.setText("Reading aloud keeps going and pages turn by themselves until the time ends. Then reading stops. Choose 1 to 30 minutes, then press OK.");
        intro.setTextSize(16);
        intro.setFocusable(true);
        box.addView(intro);
        final TextView time = new TextView(this);
        time.setTextSize(32);
        time.setGravity(android.view.Gravity.CENTER);
        time.setFocusable(true);
        time.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        time.setText(minutesText(1));
        box.addView(time);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button dec = new Button(this);
        dec.setText("Decrease time");
        dec.setAllCaps(false);
        Button inc = new Button(this);
        inc.setText("Increase time");
        inc.setAllCaps(false);
        row.addView(dec, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(inc, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(row);
        dec.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mins[0] <= 1) { announce("The minimum is 1 minute."); return; }
                mins[0]--;
                time.setText(minutesText(mins[0]));
            }
        });
        inc.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mins[0] >= 30) { announce("The maximum is 30 minutes."); return; }
                mins[0]++;
                time.setText(minutesText(mins[0]));
            }
        });
        LinearLayout quick = new LinearLayout(this);
        quick.setOrientation(LinearLayout.HORIZONTAL);
        final int[] opts = {1, 5, 10, 15};
        for (int i = 0; i < opts.length; i++) {
            final int o = opts[i];
            Button qb = new Button(this);
            qb.setText(String.valueOf(o));
            qb.setContentDescription(minutesText(o));
            qb.setAllCaps(false);
            quick.addView(qb, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            qb.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { mins[0] = o; time.setText(minutesText(o)); }
            });
        }
        box.addView(quick);
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        new AlertDialog.Builder(this).setTitle("Sleep timer").setView(sv)
                .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dlg, int w) { sleep.start(mins[0]); }
                }).setNegativeButton("Cancel", null).show();
    }

    private void showSleepStatus() {
        new AlertDialog.Builder(this).setTitle("Sleep timer")
                .setMessage(sleepLeftText() + " left. Reading stops when the time ends.")
                .setPositiveButton("Change time", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dlg, int w) { showSleepSetup(); }
                })
                .setNeutralButton("Cancel timer", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dlg, int w) { sleep.cancel(); }
                })
                .setNegativeButton("Cancel", null).show();
    }

    /**
     * Cancelling the timer stops the timer and nothing else. Reading aloud carries on and the pages
     * still turn, so the announcement says exactly that, with no hidden stop at the end of the page.
     */
    /** The page has been read to the end while the sleep timer runs: turn to the next page. */
    /** After a page turn made by the sleep timer: start reading it, or skip a page with no text. */
    /** The reader's side of announcements: the Listen screen's status line, or the page itself. */
    private final class A11yHost implements AccessibilityHelper.Host {
        @Override public boolean listening() { return listenOn && listen != null; }
        @Override public void setListenStatus(String message) { if (listen != null) listen.status.setText(message); }
        @Override public View announceView() { return root; }
    }

    private final AccessibilityHelper a11y = new AccessibilityHelper(new A11yHost());

    private void announce(String message) { a11y.announce(message); }

    /** The reader's side of the sleep timer: pages, reading and the Listen screen. */
    private final class SleepHost implements SleepTimerManager.Host {
        @Override public void announce(String message) { ReaderActivity.this.announce(message); }
        @Override public boolean isSpeaking() { return speech.isSpeaking(); }
        @Override public boolean startReading() { return toggleReading(); }
        @Override public void stopReading() { stopSpeaking(); listenPlaying = false; }
        @Override public int pageIndex() { return currentPage; }
        @Override public boolean hasNextPage() { return currentPage + 1 < pageCount; }
        @Override public void nextPage() { goToPage(currentPage + 1, true); }
        @Override public boolean pageHasText() { return readerText != null && !readerText.trim().isEmpty(); }
        @Override public boolean isListening() { return listenOn && listenPlaying; }
        @Override public void onTimerChanged() { refreshListen(); }
    }

    // ------------------------------------------------------------ listen screen

    private void refreshListen() {
        if (!listenOn || listen == null) return;
        listen.setPages(currentPage, Math.max(1, pageCount));
        listen.setPlaying(listenPlaying);
        listen.setSpeedLabel(this);
    }

    private void openListen() {
        if (doc == null) { announce("The book is still opening."); return; }
        if (listenOn) return;
        readerRoot = root;
        listenOn = true;
        listenPlaying = true;
        sleep.setManualPause(false);
        sleep.setReadingWanted(true);
        listen = new ListenUi(this, "Listen reads this document aloud and turns the pages by itself. Play and Pause control it. "
                + "Previous page and Next page change page. Sleep timer, Speed and Change voices are above. Navigate Up or Back returns to the page.", new ListenUi.Host() {
            @Override public void onPlayPause() { listenPlayPause(); }
            @Override public void onPrev() { listenTurn(-1); }
            @Override public void onNext() { listenTurn(1); }
            @Override public void onUp() { closeListen(); }
            @Override public void onSleep() { if (sleep.isOn()) showSleepStatus(); else showSleepSetup(); }
            @Override public void onSpeed() {
                ListenUi.pickSpeed(ReaderActivity.this, new Runnable() {
                    @Override public void run() { listenSpeedChanged(); }
                });
            }
            @Override public void onVoices() { startActivity(new android.content.Intent(ReaderActivity.this, VoiceActivity.class)); }
        });
        setContentView(listen.view);
        refreshListen();
        if (readerText == null || readerText.trim().isEmpty()) {
            announce("This page has no text yet. Press Next page, or wait if it is being read.");
            listenPlaying = false;
            refreshListen();
        } else if (!speech.isSpeaking()) toggleReading();
    }

    private void closeListen() {
        listenOn = false;
        listenPlaying = false;
        sleep.setManualPause(false);
        stopSpeaking();
        speech.clearResume();
        setContentView(readerRoot);
        announce("Page " + (currentPage + 1) + " of " + pageCount);
    }

    private void listenPlayPause() {
        if (listenPlaying) {
            speech.setResume(speech.readIndex(), currentPage);
            listenPlaying = false;
            sleep.setManualPause(true);
            stopSpeaking();
            refreshListen();
            announce("Paused");
        } else {
            sleep.setManualPause(false);
            listenPlaying = true;
            refreshListen();
            boolean started = speech.isSpeaking() || toggleReading();
            if (started) sleep.setReadingWanted(true);
            if (!started) {
                listenPlaying = false;
                refreshListen();
                // toggleReading has already said why; nothing here claims it is playing.
                return;
            }
            announce("Playing");
        }
    }

    private void listenTurn(int d) {
        int n = currentPage + d;
        if (n < 0 || n >= pageCount) return;
        speech.clearResume();
        if (listenPlaying) sleep.continueAfterPageTurn();
        goToPage(n, true);
        refreshListen();
    }

    private void listenSpeedChanged() {
        boolean was = listenPlaying;
        if (was) { speech.setResume(speech.readIndex(), currentPage); }
        stopSpeaking();
        refreshTts();
        listen.setSpeedLabel(this);
        announce("Speed " + ListenUi.speedName(AppSettings.rate(this)));
        if (was) restartWhenReady(0);
    }

    private void restartWhenReady(final int tries) {
        sleep.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!listenOn || !listenPlaying || speech.isSpeaking()) return;
                if (speech.isReady()) toggleReading(); else if (tries < 10) restartWhenReady(tries + 1);
            }
        }, 500);
    }

    @Override
    public void onBackPressed() {
        if (listenOn) { closeListen(); return; }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (isFinishing()) getSharedPreferences("last_open", MODE_PRIVATE).edit().putBoolean("open", false).apply();
        
        sleep.stopAll();
        token++;
        speech.shutdown();
        stopSlideSound();
        if (soundPool != null) soundPool.release();
        final DocumentHandle d = doc;
        worker.execute(new Runnable() {
            @Override
            public void run() { if (d != null) d.close(); }
        });
        worker.shutdown();
        try { ocr.close(); } catch (Exception ignored) {}
    }
}
