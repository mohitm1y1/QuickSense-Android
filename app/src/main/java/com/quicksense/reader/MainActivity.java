package com.quicksense.reader;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;

/** Home screen. */
public class MainActivity extends Activity {
    private static boolean startChecked;
    private static boolean reopened;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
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
        LinearLayout body = Ui.page(this, "QuickSense", "Read, describe, analyze and convert documents.");
        body.addView(Ui.bigButton(this, "Document Reader", "Document Reader", 0xFF1E88E5));
        body.addView(Ui.bigButton(this, "Image Describer", "Image Describer", 0xFF00897B));
        body.addView(Ui.bigButton(this, "Text Reader", "Text Reader", 0xFFEF6C00));
        body.addView(Ui.bigButton(this, "Text Tools", "Text Tools", 0xFF283593));
        body.addView(Ui.bigButton(this, "Document Analyzer", "Document Analyzer", 0xFFF4511E));
        body.addView(Ui.bigButton(this, "Document Converter", "Document Converter", 0xFF8E24AA));
        body.addView(Ui.bigButton(this, "Document Creator", "Document Creator", 0xFF6D4C41));
        body.addView(Ui.bigButton(this, "PDF Tools", "PDF Tools", 0xFFC62828));
        body.addView(Ui.bigButton(this, "Link Saver", "Link Saver", 0xFF3949AB));
        body.addView(Ui.bigButton(this, "Notepad", "Notepad", 0xFF00838F));
        body.addView(Ui.bigButton(this, "Password Saver", "Password Saver", 0xFF5D4037));
        body.addView(Ui.bigButton(this, "Study Hub", "Study Hub", 0xFF2E7D32));
        body.addView(Ui.bigButton(this, "Text Translator", "Text Translator", 0xFF00695C));
        body.addView(Ui.bigButton(this, "Selfie", "Selfie", 0xFFD81B60));
        body.addView(Ui.bigButton(this, "Unit Converter", "Unit Converter", 0xFF558B2F));
        body.addView(Ui.bigButton(this, "Scanner", "Scanner", 0xFF0277BD));
        body.addView(Ui.bigButton(this, "Color Identifier", "Color Identifier", 0xFFAD1457));
        body.addView(Ui.bigButton(this, "Voice Recorder", "Voice Recorder", 0xFFD84315));
        body.addView(Ui.bigButton(this, "My Player", "My Player", 0xFF00695C));
        body.addView(Ui.bigButton(this, "Reminders", "Reminders", 0xFF4527A0));
        body.addView(Ui.bigButton(this, "More options", "More options", 0xFF546E7A));
        if (b == null) Telemetry.askIfNeeded(this);
        if (b == null) new Thread(new Runnable() { @Override public void run() { Library.cleanCache(MainActivity.this); } }).start();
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
        click(body.getChildAt(0), new Intent(this, DocReaderActivity.class));
        click(body.getChildAt(1), new Intent(this, ImageDescriberActivity.class));
        click(body.getChildAt(2), new Intent(this, TextReaderActivity.class));
        click(body.getChildAt(3), new Intent(this, TextToolsActivity.class));
        click(body.getChildAt(4), new Intent(this, DocumentAnalyzerActivity.class));
        click(body.getChildAt(5), new Intent(this, ConverterStartActivity.class));
        click(body.getChildAt(6), new Intent(this, CreatorActivity.class));
        click(body.getChildAt(7), new Intent(this, PdfToolsActivity.class));
        click(body.getChildAt(8), new Intent(this, LinkSaverActivity.class));
        click(body.getChildAt(9), new Intent(this, NotepadActivity.class));
        click(body.getChildAt(10), new Intent(this, PasswordSaverActivity.class));
        click(body.getChildAt(11), new Intent(this, KnowledgeHubActivity.class));
        click(body.getChildAt(12), new Intent(this, TranslatorActivity.class));
        click(body.getChildAt(13), new Intent(this, SelfieActivity.class));
        click(body.getChildAt(14), new Intent(this, UnitConverterActivity.class));
        click(body.getChildAt(15), new Intent(this, ScannerActivity.class));
        click(body.getChildAt(16), new Intent(this, ColorActivity.class));
        click(body.getChildAt(17), new Intent(this, RecorderActivity.class));
        click(body.getChildAt(18), new Intent(this, MyPlayerActivity.class));
        click(body.getChildAt(19), new Intent(this, RemindersActivity.class));
        click(body.getChildAt(20), new Intent(this, MoreActivity.class));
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
