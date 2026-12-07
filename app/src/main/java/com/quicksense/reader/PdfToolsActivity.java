package com.quicksense.reader;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;

/** PDF Tools: the list of tools. */
public class PdfToolsActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, "PDF Tools", "Combine, separate, rearrange, compress and export PDF files. "
                + "Choose a tool, select one or more PDFs, enter the pages or options, process, review the ready file, then choose its name and folder. "
                + "Your original files are never changed. Every result is a new copy. Works without internet. Large PDFs take time.");
        add(body, "Combine PDFs", "combine", 0xFF1E88E5);
        add(body, "Separate pages", "separate", 0xFF00897B);
        add(body, "Rotate pages", "rotate", 0xFF3949AB);
        add(body, "Delete pages", "delete", 0xFFC62828);
        add(body, "Rearrange pages", "rearrange", 0xFF8E24AA);
        add(body, "Compress and clean", "compress", 0xFFF4511E);
        add(body, "Export text and details", "export", 0xFF546E7A);
    }

    private void add(LinearLayout body, String label, final String tool, int color) {
        Button x = Ui.bigButton(this, label, label, color);
        body.addView(x);
        x.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(PdfToolsActivity.this, PdfToolActivity.class);
                i.putExtra("tool", tool);
                startActivity(i);
            }
        });
    }
}
