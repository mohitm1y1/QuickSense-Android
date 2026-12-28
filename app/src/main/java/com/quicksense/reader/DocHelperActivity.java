package com.quicksense.reader;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;

/** Doc Helper: check a file, list headings, fill a PDF form, or scan pages to a PDF. */
public class DocHelperActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, "Doc Helper", "Four helpers for documents. Check a file tells you if it has real text or only pictures, its title and its headings. "
                + "Headings list shows the headings and opens the document at one. Fill a form fills the fields of a PDF form. Scan to PDF turns camera photos into one PDF. Works without internet.");
        add(body, "Check a file", "Check a file", 0xFF1E88E5, "check");
        add(body, "Headings list", "Headings list", 0xFF3949AB, "headings");
        add(body, "Fill a form", "Fill a form", 0xFF8E24AA, "form");
        Button s = Ui.bigButton(this, "Scan to PDF", "Scan to PDF", 0xFF00897B);
        body.addView(s);
        s.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new Intent(DocHelperActivity.this, DocScanActivity.class)); }
        });
    }

    private void add(LinearLayout body, String label, String desc, int color, final String mode) {
        Button x = Ui.bigButton(this, label, desc, color);
        body.addView(x);
        x.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(DocHelperActivity.this, DocHelperTaskActivity.class).putExtra("mode", mode));
            }
        });
    }
}
