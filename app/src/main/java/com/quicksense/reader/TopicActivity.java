package com.quicksense.reader;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;

/**
 * Study Hub topic: the topic page is fetched, saved as a text file in the app's cache and opened in the
 * Document Reader itself, so it reads, turns pages, listens, searches and bookmarks exactly like a document.
 */
public class TopicActivity extends Activity {
    private String lang;
    private String title;
    private TextView status;
    private boolean opened;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        lang = getIntent().getStringExtra("lang");
        title = getIntent().getStringExtra("title");
        if (lang == null || title == null) { finish(); return; }
        LinearLayout body = Ui.page(this, "Topic Reader", "Opening the topic in the reader. It then works like any document: swipe or use the page buttons, Listen, search, bookmarks, Add to library and Share.");
        status = Ui.text(this, "Loading " + title + " ...", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        new Thread(new Runnable() {
            @Override
            public void run() {
                String[] r = null;
                try { r = WikiApi.fetchTopic(lang, title); } catch (Exception e) { r = null; }
                final String[] fr = r;
                File out = null;
                if (fr != null) {
                    try {
                        File dir = new File(getFilesDir(), "open_books");
                        dir.mkdirs();
                        out = new File(dir, fr[0].replaceAll("[\\\\/:*?\"<>|]", "_") + ".txt");
                        String credit = "Source: Wikipedia, " + WikiApi.pageUrl(lang, fr[0]) + "\nLicence: Creative Commons Attribution-ShareAlike 4.0 (CC BY-SA 4.0), https://creativecommons.org/licenses/by-sa/4.0/";
                        String text = fr[0] + "\n\n" + credit + "\n\n" + fr[1] + "\n\n" + credit + "\n";
                        FileOutputStream fo = new FileOutputStream(out);
                        fo.write(text.getBytes("UTF-8"));
                        fo.close();
                    } catch (Exception e) { out = null; }
                }
                final File fout = out;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isDestroyed()) return;
                        if (fr == null || fout == null) { status.setText("This topic could not be loaded. Check your internet and try again."); return; }
                        opened = true;
                        Intent i = new Intent(TopicActivity.this, ReaderActivity.class);
                        i.putExtra(ReaderActivity.EXTRA_PATH, fout.getAbsolutePath());
                        i.putExtra(ReaderActivity.EXTRA_NAME, fr[0] + ".txt");
                        i.putExtra(ReaderActivity.EXTRA_TYPE, "txt");
                        startActivity(i);
                        finish();
                    }
                });
            }
        }).start();
    }
}
