package com.quicksense.reader;

import android.app.Activity;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Help: a step by step tutorial for one feature. Works without internet. */
public class HelpActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        String[] h = HelpTexts.forKey(getIntent().getStringExtra("key"));
        LinearLayout body = Ui.page(this, "Help: " + h[0], "A step by step guide. Swipe to move through the steps.", true, false);
        String[] paras = h[1].split("\n");
        for (String p : paras) {
            if (p.trim().isEmpty()) continue;
            TextView t;
            if (p.startsWith("# ")) {
                t = Ui.text(this, p.substring(2), 22, true);
                t.setAccessibilityHeading(true);
                t.setTypeface(null, android.graphics.Typeface.BOLD);
                t.setPadding(0, 28, 0, 6);
            } else {
                t = Ui.text(this, p, 18, true);
                t.setPadding(0, 10, 0, 10);
                t.setLineSpacing(0, 1.15f);
            }
            body.addView(t);
        }
    }
}
