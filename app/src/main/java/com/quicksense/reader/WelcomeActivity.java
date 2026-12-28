package com.quicksense.reader;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shown once, on the first run after this update: welcome, then make an account, or skip it. */
public class WelcomeActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        Account.setWelcomed(this);
        LinearLayout body = Ui.page(this, "Welcome to QuickSense",
                "QuickSense reads your documents and does its work on your phone. Nothing is sent anywhere.",
                false, false);
        TextView head = Ui.text(this, "Welcome to QuickSense.", 22, true);
        head.setAccessibilityHeading(true);
        body.addView(head);
        body.addView(Ui.text(this, "Everything works on this phone. Backup in Settings keeps a copy of your settings, library and notes in one file, saved where you choose.", 16, true));
        Button next = Ui.bigButton(this, "Continue", "Continue", 0xFF2E7D32);
        body.addView(next);
        next.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { done(); }
        });
        next.requestFocus();
    }

    private void done() {
        Account.setWelcomed(this);
        startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
        finish();
    }
}
