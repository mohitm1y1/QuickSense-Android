package com.quicksense.reader;

import android.app.Activity;
import android.os.Bundle;
import android.widget.LinearLayout;

public class PlaceholderActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, getIntent().getStringExtra("title"), "Coming soon");
        body.addView(Ui.text(this, getIntent().getStringExtra("text"), 20, true));
    }
}
