package com.quicksense.reader;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;

public class MoreActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, "More options", null);
        android.widget.Button upd = Ui.bigButton(this, "Check for updates", "Check for updates", 0xFF2E7D32);
        body.addView(upd);
        upd.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { startActivity(new Intent(MoreActivity.this, UpdateActivity.class)); }
        });
    }
}
