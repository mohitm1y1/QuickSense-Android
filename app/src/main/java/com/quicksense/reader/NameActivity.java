package com.quicksense.reader;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The last step of the welcome flow: a name, so the app can speak to him by it. */
public class NameActivity extends Activity {
    private EditText field;
    private TextView status;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, "Enter your name",
                "Your name stays on this phone, and goes into your own backup so it is there on your next phone.",
                false, false);
        field = new EditText(this);
        field.setHint("Your name");
        field.setContentDescription("Your name");
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        field.setTextSize(22);
        field.setText(Account.name(this));
        body.addView(field);
        Button save = Ui.bigButton(this, "Save", "Save", 0xFF2E7D32);
        body.addView(save);
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        save.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { save(); }
        });
    }

    private void save() {
        String n = field.getText().toString().trim();
        if (n.isEmpty()) {
            status.setText("Type your name first, or press Back to skip.");
            status.announceForAccessibility("Type your name first");
            return;
        }
        Account.setName(this, n);
        Account.setWelcomed(this);
        status.setText("Saved.");
        startActivity(new Intent(NameActivity.this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
        finish();
    }
}
