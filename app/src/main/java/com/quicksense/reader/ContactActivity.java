package com.quicksense.reader;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;

public class ContactActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, "Contact us", "Get in touch with the developer");
        final String email = getString(R.string.contact_email);
        final String github = getString(R.string.contact_github);
        final String linkedin = getString(R.string.contact_linkedin);
        add(body, "Email", "Email. " + email, 0xFFD32F2F, new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + email)));
        add(body, "GitHub", "GitHub", 0xFF37474F, new Intent(Intent.ACTION_VIEW, Uri.parse(github)));
        if (linkedin != null && linkedin.trim().startsWith("http")) {
            add(body, "LinkedIn", "LinkedIn", 0xFF0A66C2, new Intent(Intent.ACTION_VIEW, Uri.parse(linkedin.trim())));
        }
    }

    private void add(LinearLayout body, String label, String desc, int color, final Intent intent) {
        android.widget.Button bt = Ui.bigButton(this, label, desc, color);
        body.addView(bt);
        bt.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try { startActivity(intent); } catch (Exception e) {
                    android.widget.Toast.makeText(ContactActivity.this, "No app found to open this.", android.widget.Toast.LENGTH_LONG).show();
                }
            }
        });
    }
}
