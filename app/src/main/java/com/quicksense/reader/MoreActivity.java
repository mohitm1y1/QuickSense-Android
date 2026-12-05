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
        android.widget.Button about = Ui.bigButton(this, "About us", "About us. About QuickSense.", 0xFF1E88E5);
        android.widget.Button contact = Ui.bigButton(this, "Contact us", "Contact us. Email, GitHub and LinkedIn.", 0xFF00897B);
        android.widget.Button settings = Ui.bigButton(this, "Settings", "Settings. Theme, voice engine and speech speed.", 0xFF8E24AA);
        body.addView(settings);
        settings.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { startActivity(new Intent(MoreActivity.this, SettingsActivity.class)); }
        });
        body.addView(about);
        body.addView(contact);
        about.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { startActivity(new Intent(MoreActivity.this, AboutActivity.class)); }
        });
        contact.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { startActivity(new Intent(MoreActivity.this, ContactActivity.class)); }
        });
    }
}
