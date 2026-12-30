package com.quicksense.reader;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Home screen. */
public class MainActivity extends Activity {
    private static boolean startChecked;
    private static boolean reopened;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        // Shown once, on the first run after this update. Skipping it leaves everything working offline.
        if (b == null && !Account.welcomed(this)) {
            startActivity(new android.content.Intent(this, WelcomeActivity.class));
            finish();
            return;
        }
        if (b == null && (getIntent().getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0 || b == null) {
            android.content.SharedPreferences lo = getSharedPreferences("last_open", MODE_PRIVATE);
            String lp = lo.getString("path", "");
            if (lo.getBoolean("open", false) && !lp.isEmpty() && new java.io.File(lp).exists() && !reopened) {
                reopened = true;
                Intent ri = new Intent(this, ReaderActivity.class);
                ri.putExtra(ReaderActivity.EXTRA_PATH, lp);
                ri.putExtra(ReaderActivity.EXTRA_NAME, lo.getString("name", ""));
                ri.putExtra(ReaderActivity.EXTRA_TYPE, lo.getString("type", ""));
                ri.putExtra("key", lo.getString("key", ""));
                startActivity(ri);
            }
        }
        if (b == null && (getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            // Debug builds only: say loudly in the log if a feature has no screen, so this cannot come back quietly.
            String problem = featureTableProblem();
            if (problem != null) android.util.Log.e("QuickSense", "Feature list: " + problem);
        }
        buildHome();
        if (b == null) autoUpdateCheck();
        if (b == null) Telemetry.askIfNeeded(this);
        if (b == null) new Thread(new Runnable() { @Override public void run() {
            Library.cleanCache(MainActivity.this);
            // Half-copied books and files the index does not know about are cleared on each start.
            Library.cleanup(MainActivity.this);
        } }).start();
        if (b == null && !startChecked) {
            startChecked = true;
            if (AppSettings.startWithLastBook(this)) {
                Library.Book last = null;
                for (Library.Book bk : Library.list(this)) if (bk.opened > 0 && (last == null || bk.opened > last.opened)) last = bk;
                if (last != null && last.file(this).exists()) {
                    Intent i = new Intent(this, ReaderActivity.class);
                    i.putExtra(ReaderActivity.EXTRA_PATH, last.file(this).getAbsolutePath());
                    i.putExtra(ReaderActivity.EXTRA_NAME, last.title + "." + last.ext);
                    i.putExtra(ReaderActivity.EXTRA_TYPE, last.ext);
                    i.putExtra("key", last.key);
                    i.putExtra("from_library", true);
                    startActivity(i);
                }
            }
        }
    }

    /**
     * Every feature once: its name, its colour and the screen it opens. One table instead of
     * three lists side by side, so a screen can never be left out of one list and shift the rest.
     */
    private static final Object[][] FEATURES = {
        {"Document Reader", 0xFF1E88E5, DocReaderActivity.class},
        {"Text Reader", 0xFFEF6C00, TextReaderActivity.class},
        {"Text Tools", 0xFF283593, TextToolsActivity.class},
        {"Document Analyzer", 0xFFF4511E, DocumentAnalyzerActivity.class},
        {"Document Converter", 0xFF8E24AA, ConverterStartActivity.class},
        {"Document Creator", 0xFF6D4C41, CreatorActivity.class},
        {"PDF Tools", 0xFFC62828, PdfToolsActivity.class},
        {"Link Saver", 0xFF3949AB, LinkSaverActivity.class},
        {"Notepad", 0xFF00838F, NotepadActivity.class},
        {"Password Saver", 0xFF5D4037, PasswordSaverActivity.class},
        {"Study Hub", 0xFF2E7D32, KnowledgeHubActivity.class},
        {"Text Translator", 0xFF00695C, TranslatorActivity.class},
        {"Selfie", 0xFFD81B60, SelfieActivity.class},
        {"Unit Converter", 0xFF558B2F, UnitConverterActivity.class},
        {"Scanner", 0xFF0277BD, ScannerActivity.class},
        {"Color Identifier", 0xFFAD1457, ColorActivity.class},
        {"QR Codes", 0xFF37474F, QrActivity.class},
        {"Voice Recorder", 0xFFD84315, RecorderActivity.class},
        {"My Player", 0xFF00695C, MyPlayerActivity.class},
        {"Reminders", 0xFF4527A0, RemindersActivity.class},
        {"Clock", 0xFF1565C0, ClockActivity.class},
        {"Calculator", 0xFF37474F, CalculatorActivity.class},
        {"Date Calculator", 0xFF00796B, DateCalculatorActivity.class},
        {"Status", 0xFF0277BD, StatusActivity.class},
        {"Checklists", 0xFF2E7D32, ChecklistActivity.class},
        {"Timetable", 0xFF6A1B9A, TimetableActivity.class},
        {"Bill Helper", 0xFFEF6C00, BillHelperActivity.class},
        {"Braille", 0xFF3E2723, BrailleActivity.class},
        {"Image and PDF Resizer", 0xFF455A64, ResizerActivity.class},
        {"Doc Helper", 0xFF3949AB, DocHelperActivity.class},
        {"Audio Editor", 0xFF00695C, AudioEditorActivity.class},
        {"AI Image Describer", 0xFF6A1B9A, ImageDescriberActivity.class},
        {"Text to Audio", 0xFF00838F, TtaActivity.class},
        {"Reading History", 0xFF6A1B9A, ReadingHistoryActivity.class},
        {"Study Mode", 0xFF2E7D32, StudyActivity.class},
        {"Recycle Bin", 0xFF455A64, RecycleActivity.class},
        {"Storage", 0xFF00695C, StorageActivity.class},
        {"Diagnostic Report", 0xFF37474F, DiagnosticsActivity.class},
    };

    private android.view.View drawer, main;
    private Button openDrawerBtn, updateBtn;

    private void autoUpdateCheck() {
        final android.content.SharedPreferences up = getSharedPreferences("update", MODE_PRIVATE);
        if (!UpdateActivity.enabled(this)) return;
        String known = up.getString("latest", "");
        if (!known.isEmpty() && UpdateActivity.newer(known, UpdateActivity.installedVersion(this))) {
            showUpdate(known);
            UpdateNotifier.announce(this, known);
        }
        if (System.currentTimeMillis() - up.getLong("last", 0) < 24L * 3600 * 1000) return;
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final UpdateActivity.Info i = UpdateActivity.check(MainActivity.this);
                    up.edit().putLong("last", System.currentTimeMillis()).putString("latest", i.newer ? i.version : "").apply();
                    if (i.newer) runOnUiThread(new Runnable() { @Override public void run() { showUpdate(i.version); UpdateNotifier.announce(MainActivity.this, i.version); } });
                } catch (Exception ignored) {}
            }
        }).start();
    }

    private void showUpdate(String v) {
        if (updateBtn == null) return;
        updateBtn.setText("Update available, " + v);
        updateBtn.setContentDescription("Update available, version " + v + ". Press to open updates.");
        updateBtn.setVisibility(View.VISIBLE);
    }

    static final String[] CATS = {"DocSpace", "LensLab", "WordFlow", "SoundBox", "LifeHub"};
    static final int[] CAT_COLORS = {0xFF1E88E5, 0xFF00897B, 0xFF283593, 0xFFD84315, 0xFF2E7D32};
    static final String[][] CAT_ITEMS = {
        {"Document Reader", "Document Analyzer", "Document Converter", "Document Creator", "PDF Tools", "Image and PDF Resizer", "Doc Helper", "Text to Audio", "Reading History"},
        {"AI Image Describer", "Text Reader", "Selfie", "Scanner", "Color Identifier", "QR Codes"},
        {"Text Tools", "Text Translator", "Notepad", "Study Mode"},
        {"Voice Recorder", "My Player", "Audio Editor"},
        {"Study Hub", "Reminders", "Clock", "Calculator", "Date Calculator", "Status", "Checklists", "Timetable", "Bill Helper", "Braille", "Link Saver", "Password Saver", "Unit Converter", "Recycle Bin", "Storage", "Diagnostic Report"}};

    static Class<?> targetFor(String name) {
        for (Object[] f : FEATURES) if (name.equals(f[0])) return (Class<?>) f[2];
        return null;
    }

    static int colorFor(String name) {
        for (Object[] f : FEATURES) if (name.equals(f[0])) return (Integer) f[1];
        return 0xFF455A64;
    }

    /**
     * The check that would have caught the missing describer screen: every name in a category has a
     * screen, nothing is listed twice, and nothing has a screen with no way in. Null when all is well.
     */
    static String featureTableProblem() {
        java.util.Set<String> listed = new java.util.HashSet<String>();
        for (String[] cat : CAT_ITEMS) for (String n : cat) {
            if (targetFor(n) == null) return "No screen for " + n;
            if (!listed.add(n)) return "Listed twice: " + n;
        }
        for (Object[] f : FEATURES) if (!listed.contains((String) f[0])) return "No way in to " + f[0];
        return null;
    }

    private void addFeatures(LinearLayout box, final boolean closeFirst) {
        for (int i = 0; i < CATS.length; i++) {
            Button bt = Ui.bigButton(this, CATS[i], CATS[i], CAT_COLORS[i]);
            box.addView(bt);
            final Intent in = new Intent(this, CategoryActivity.class);
            in.putExtra("cat", i);
            bt.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View x) {
                    if (closeFirst) closeDrawer();
                    startActivity(in);
                }
            });
        }
    }

    private void plainAction(LinearLayout box, String name, int color, View.OnClickListener l) {
        Button bt = Ui.bigButton(this, name, name, color);
        bt.setOnClickListener(l);
        box.addView(bt);
    }

    private void buildHome() {
        float d = getResources().getDisplayMetrics().density;
        int pad = Math.round(16 * d);
        final android.widget.FrameLayout root = new android.widget.FrameLayout(this);
        android.util.TypedValue tv = new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.colorBackground, tv, true);
        final int bg = tv.data;
        // ---- main column
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        main = col;
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setPadding(pad, Math.round(24 * d), pad, 0);
        openDrawerBtn = Ui.bigButton(this, "Open navigation drawer", "Open navigation drawer", 0xFF455A64);
        openDrawerBtn.setTextSize(16);
        Button more = Ui.bigButton(this, "More options", "More options", 0xFF546E7A);
        more.setTextSize(16);
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        l1.setMargins(0, 0, Math.round(6 * d), 0);
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        l2.setMargins(Math.round(6 * d), 0, 0, 0);
        openDrawerBtn.setLayoutParams(l1);
        more.setLayoutParams(l2);
        top.addView(openDrawerBtn);
        top.addView(more);
        col.addView(top);
        updateBtn = Ui.bigButton(this, "Update available", "Update available. Press to open updates.", 0xFF2E7D32);
        updateBtn.setVisibility(View.GONE);
        LinearLayout.LayoutParams ul = (LinearLayout.LayoutParams) updateBtn.getLayoutParams();
        ul.setMargins(pad, Math.round(8 * d), pad, 0);
        updateBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { startActivity(new Intent(MainActivity.this, UpdateActivity.class)); } });
        col.addView(updateBtn);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(pad, pad, pad, pad);
        TextView title = new TextView(this);
        title.setText("QuickSense");
        title.setTextSize(40);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setTextColor(0xFF4527A0);
        title.setAccessibilityHeading(true);
        title.setFocusable(true);
        body.addView(title);
        addFeatures(body, false);
        sv.addView(body);
        col.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(col);
        // ---- drawer
        android.widget.FrameLayout over = new android.widget.FrameLayout(this);
        drawer = over;
        over.setVisibility(View.GONE);
        View scrim = new View(this);
        scrim.setBackgroundColor(0x99000000);
        scrim.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        scrim.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { closeDrawer(); } });
        over.addView(scrim, new android.widget.FrameLayout.LayoutParams(-1, -1));
        android.widget.ScrollView ds = new android.widget.ScrollView(this);
        ds.setBackgroundColor(bg);
        LinearLayout dcol = new LinearLayout(this);
        dcol.setOrientation(LinearLayout.VERTICAL);
        dcol.setPadding(pad, Math.round(24 * d), pad, pad);
        Button close = Ui.bigButton(this, "Close navigation drawer", "Close navigation drawer", 0xFF455A64);
        close.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { closeDrawer(); } });
        dcol.addView(close);
        TextView dt = new TextView(this);
        dt.setText("QuickSense");
        dt.setTextSize(32);
        dt.setTypeface(null, android.graphics.Typeface.BOLD);
        dt.setTextColor(0xFF4527A0);
        dt.setAccessibilityHeading(true);
        dt.setFocusable(true);
        dt.setPadding(0, Math.round(12 * d), 0, Math.round(6 * d));
        dcol.addView(dt);
        plainAction(dcol, "Settings", 0xFF8E24AA, new View.OnClickListener() { @Override public void onClick(View v) { closeDrawer(); startActivity(new Intent(MainActivity.this, SettingsActivity.class)); } });
        plainAction(dcol, "About us", 0xFF1E88E5, new View.OnClickListener() { @Override public void onClick(View v) { closeDrawer(); startActivity(new Intent(MainActivity.this, AboutActivity.class)); } });
        plainAction(dcol, "Contact us", 0xFF00897B, new View.OnClickListener() { @Override public void onClick(View v) { closeDrawer(); startActivity(new Intent(MainActivity.this, ContactActivity.class)); } });
        plainAction(dcol, "Send feedback", 0xFF6A1B9A, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeDrawer();
                try {
                    Intent i = new Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:mohitqqq000@gmail.com"));
                    i.putExtra(Intent.EXTRA_SUBJECT, "QuickSense feedback");
                    startActivity(i);
                } catch (Exception e) {
                    android.widget.Toast.makeText(MainActivity.this, "No email app was found on this phone.", android.widget.Toast.LENGTH_LONG).show();
                }
            }
        });
        ds.addView(dcol);
        int w = Math.round(getResources().getDisplayMetrics().widthPixels * 0.85f);
        over.addView(ds, new android.widget.FrameLayout.LayoutParams(w, -1, android.view.Gravity.START));
        root.addView(over, new android.widget.FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        openDrawerBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { openDrawer(); } });
        more.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { Telemetry.feature(MainActivity.this, "More options"); startActivity(new Intent(MainActivity.this, MoreActivity.class)); }
        });
    }

    private void openDrawer() {
        drawer.setVisibility(View.VISIBLE);
        main.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        ((android.view.ViewGroup) main).setDescendantFocusability(android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        main.setVisibility(View.INVISIBLE); // invisible views are not in the accessibility tree at all, so Jieshuo and TalkBack cannot reach them
        drawer.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        drawer.setAccessibilityPaneTitle("Navigation drawer");
        final View first = ((android.view.ViewGroup) ((android.view.ViewGroup) ((android.view.ViewGroup) drawer).getChildAt(1)).getChildAt(0)).getChildAt(0);
        first.post(new Runnable() { @Override public void run() { first.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED); first.requestFocus(); } });
    }

    private void closeDrawer() {
        drawer.setVisibility(View.GONE);
        main.setVisibility(View.VISIBLE);
        main.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        ((android.view.ViewGroup) main).setDescendantFocusability(android.view.ViewGroup.FOCUS_AFTER_DESCENDANTS);
        openDrawerBtn.post(new Runnable() { @Override public void run() { openDrawerBtn.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED); } });
    }

    @Override
    public void onBackPressed() {
        if (drawer != null && drawer.getVisibility() == View.VISIBLE) closeDrawer(); else super.onBackPressed();
    }

    private Intent placeholder(String title, String text) {
        Intent i = new Intent(this, PlaceholderActivity.class);
        i.putExtra("title", title);
        i.putExtra("text", text);
        return i;
    }

    private void click(View v, final Intent i) {
        v.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                CharSequence n = x.getContentDescription();
                Telemetry.feature(MainActivity.this, n == null ? "unknown" : n.toString());
                startActivity(i);
            }
        });
    }
}
