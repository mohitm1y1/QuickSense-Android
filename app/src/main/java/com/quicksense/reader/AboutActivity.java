package com.quicksense.reader;

import android.app.Activity;
import android.os.Bundle;
import android.widget.LinearLayout;

public class AboutActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, "About us", "QuickSense");
        String v = "";
        try { v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) {}
        body.addView(Ui.text(this, "QuickSense is an accessible reading app, made to work well with screen readers such as TalkBack and Jieshuo. "
                + "It reads PDF, Word, text and EPUB documents page by page, keeps your place in every book, reads aloud, "
                + "recognizes text in scanned pages, and converts old Hindi fonts such as Kruti Dev to Unicode.", 20, true));
        body.addView(Ui.text(this, "\nThe Hindi font converter is a Java port of the Kruti Dev converter in QuickSense for NVDA, written by Girish Kapale and used under the MIT license.", 18, true));
        body.addView(Ui.text(this, "\nVersion " + v, 18, true));
    }
}
