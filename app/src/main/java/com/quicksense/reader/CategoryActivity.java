package com.quicksense.reader;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;

/** One home category: lists its features. */
public class CategoryActivity extends android.app.Activity {
    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        int c = getIntent().getIntExtra("cat", 0);
        if (c < 0 || c >= MainActivity.CATS.length) c = 0;
        LinearLayout body = Ui.page(this, MainActivity.CATS[c], "Choose a feature.");
        for (final String n : MainActivity.CAT_ITEMS[c]) {
            Button bt = Ui.bigButton(this, n, n, MainActivity.colorFor(n));
            body.addView(bt);
            final Class<?> t = MainActivity.targetFor(n);
            if (t == null) {
                // Say it in plain words and leave the rest of the list working, instead of dying.
                bt.setEnabled(false);
                bt.setContentDescription(n + ". This feature has no screen in this build.");
                body.addView(Ui.text(CategoryActivity.this, n + " cannot open in this build. The other entries still work.", 18, true));
                continue;
            }
            bt.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View x) {
                    Telemetry.feature(CategoryActivity.this, n);
                    startActivity(new Intent(CategoryActivity.this, t));
                }
            });
        }
    }
}
