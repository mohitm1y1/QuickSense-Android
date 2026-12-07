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
        body.addView(Ui.text(this, "\nMP3 recording uses jump3r, a Java port of the LAME MP3 encoder, under the LGPL 2.1 license. Its source code is at github.com/Sciss/jump3r. See Open source licenses below for the full license.", 18, true));
        body.addView(Ui.text(this, "\nThe Hindi font converter is a Java port of the Kruti Dev converter in QuickSense for NVDA, written by Girish Kapale and used under the MIT license.", 18, true));
        body.addView(Ui.text(this, "\nWorks offline: reading, notes, the voice recorder, text tools, PDF tools, scanning and QR codes work on your phone without internet. "
                + "Uses the internet only for: currency rates in Unit Converter, topics in Study Hub, the optional update check, and translation language packs the first time. "
                + "Anonymous usage counts and crash reports are sent only if you allow them in Settings. None of these send your documents, notes or recordings.", 18, true));
        body.addView(Ui.text(this, "\nFeedback email: mohitqqq000@gmail.com", 18, true));
        android.widget.Button lic = Ui.bigButton(this, "Open source licenses", "Open source licenses", 0xFF455A64);
        body.addView(lic);
        lic.setOnClickListener(new android.view.View.OnClickListener() { @Override public void onClick(android.view.View v) { startActivity(new android.content.Intent(AboutActivity.this, LicensesActivity.class)); } });
        body.addView(Ui.text(this, "\nVersion " + v, 18, true));
    }
}
