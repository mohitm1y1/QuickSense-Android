package com.quicksense.reader;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;

/** Home screen. */
public class MainActivity extends Activity {
    private static boolean startChecked;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, "QuickSense", "Read, describe, analyze and convert documents.");
        body.addView(Ui.bigButton(this, "Document Reader", "Document Reader. Read PDF, Word, text and EPUB files, and your library.", 0xFF1E88E5));
        body.addView(Ui.bigButton(this, "Image Describer", "Image Describer. Describe a picture on your phone.", 0xFF00897B));
        body.addView(Ui.bigButton(this, "Document Analyzer", "Document Analyzer. Counts, outline, keywords, key sentences and find, for any document.", 0xFFF4511E));
        body.addView(Ui.bigButton(this, "Document Converter", "Document Converter. Convert between PDF, Word, text and EPUB.", 0xFF8E24AA));
        body.addView(Ui.bigButton(this, "Document Creator", "Document Creator. Write a new document and save it as EPUB, PDF, TXT or DOCX.", 0xFF6D4C41));
        body.addView(Ui.bigButton(this, "More options", "More options. About us and Contact us.", 0xFF546E7A));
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
        click(body.getChildAt(2), new Intent(this, DocumentAnalyzerActivity.class));
        click(body.getChildAt(3), new Intent(this, ConverterStartActivity.class));
        click(body.getChildAt(4), new Intent(this, CreatorActivity.class));
        click(body.getChildAt(5), new Intent(this, MoreActivity.class));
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
            public void onClick(View x) { startActivity(i); }
        });
    }
}
