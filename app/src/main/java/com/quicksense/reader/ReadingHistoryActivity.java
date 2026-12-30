package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.List;

/** The books he has read, newest first, so he can carry on where he stopped. */
public class ReadingHistoryActivity extends Activity {
    private TextView status;
    private LinearLayout listBox;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, Strings.t(this, "Reading History"),
                "The books you have read, most recent first. Press one to carry on from the page you were on.",
                true, true);
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        Button clear = Ui.bigButton(this, "Clear history", "Clear history", 0xFFC62828);
        body.addView(clear);
        clear.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { confirmClear(); }
        });
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(listBox);
        draw();
    }

    private void say(String msg) {
        status.setText(msg);
        status.announceForAccessibility(msg);
    }

    private void draw() {
        listBox.removeAllViews();
        List<ReadingHistory.Entry> all = ReadingHistory.list(this);
        if (all.isEmpty()) {
            listBox.addView(Ui.text(this, "No books read yet. Open a document and it appears here.", 20, true));
            say("No books read yet.");
            return;
        }
        for (final ReadingHistory.Entry e : all) {
            String name = e.name == null || e.name.isEmpty() ? "A book" : e.name;
            String label = name + ", page " + (e.page + 1);
            Button bt = Ui.bigButton(this, label, label + ". Press to carry on reading.", 0xFF1565C0);
            bt.setTextSize(18);
            bt.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { open(e); }
            });
            listBox.addView(bt);
            Button more = Ui.bigButton(this, "More options", "More options for " + name, 0xFF546E7A);
            more.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { entryMore(e, name); }
            });
            listBox.addView(more);
        }
        say(all.size() + (all.size() == 1 ? " book in your history." : " books in your history."));
    }

    private void open(ReadingHistory.Entry e) {
        if (e.path == null || e.path.isEmpty() || !new File(e.path).exists()) {
            say("That book is not on this phone any more. It may have been deleted or moved.");
            return;
        }
        Intent i = new Intent(this, ReaderActivity.class);
        i.putExtra(ReaderActivity.EXTRA_PATH, e.path);
        i.putExtra(ReaderActivity.EXTRA_NAME, e.name);
        i.putExtra(ReaderActivity.EXTRA_TYPE, extOf(e.path));
        i.putExtra("startPage", e.page);
        startActivity(i);
    }

    private static String extOf(String path) {
        int dot = path.lastIndexOf('.');
        return dot > 0 ? path.substring(dot + 1).toLowerCase(java.util.Locale.US) : "pdf";
    }

    private void entryMore(final ReadingHistory.Entry e, String name) {
        new AlertDialog.Builder(this).setTitle(name)
                .setMessage("Remove this book from the history? The book itself stays where it is.")
                .setPositiveButton("Remove", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        ReadingHistory.forget(ReadingHistoryActivity.this, e.key);
                        draw();
                        say("Removed from the history.");
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void confirmClear() {
        new AlertDialog.Builder(this).setTitle("Clear history?")
                .setMessage("The list of books you have read will be emptied. The books and your reading positions stay.")
                .setPositiveButton("Clear", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        ReadingHistory.clear(ReadingHistoryActivity.this);
                        draw();
                        say("History cleared.");
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }
}
