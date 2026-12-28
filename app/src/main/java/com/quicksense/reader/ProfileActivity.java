package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The profile: name, email, gender and date of birth. Edit profile changes them, View your profile
 * reads them out as sentences. There is no sharing, on purpose.
 */
public class ProfileActivity extends Activity {
    private static final int REQ_SIGNIN = 62;
    private LinearLayout body;
    private TextView status;
    private boolean editing;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        body = Ui.page(this, "Profile", "Your name and details. They stay on this phone and go into your own backup.", true, true);
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        showView();
    }

    private void showView() {
        editing = false;
        body.removeAllViews();
        body.addView(status);
        body.addView(Ui.text(this, "Name: " + orNone(Account.name(this)), 20, true));
        body.addView(Ui.text(this, "Gender: " + orNone(Account.gender(this)), 20, true));
        body.addView(Ui.text(this, "Date of birth: " + orNone(Account.birth(this)), 20, true));
        Button edit = Ui.bigButton(this, "Edit profile", "Edit profile", 0xFF1E88E5);
        Button view = Ui.bigButton(this, "View your profile", "View your profile", 0xFF2E7D32);
        body.addView(edit);
        body.addView(view);
        edit.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showEdit(); }
        });
        view.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { readOut(); }
        });
        status.setText("Profile.");
    }

    private void showEdit() {
        editing = true;
        body.removeAllViews();
        body.addView(status);
        final EditText name = field("Your name", Account.name(this), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        final EditText gender = field("Gender", Account.gender(this), InputType.TYPE_CLASS_TEXT);
        final EditText birth = field("Date of birth", Account.birth(this), InputType.TYPE_CLASS_TEXT);
        body.addView(Ui.text(this, "Name", 18, true));
        body.addView(name);
        body.addView(Ui.text(this, "Gender", 18, true));
        body.addView(gender);
        body.addView(Ui.text(this, "Date of birth", 18, true));
        body.addView(birth);
        Button save = Ui.bigButton(this, "Save", "Save", 0xFF2E7D32);
        Button cancel = Ui.bigButton(this, "Cancel", "Cancel", 0xFF546E7A);
        body.addView(save);
        body.addView(cancel);
        save.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (name.getText().toString().trim().isEmpty()) {
                    say("Type your name first.");
                    return;
                }
                Account.setName(ProfileActivity.this, name.getText().toString());
                Account.setGender(ProfileActivity.this, gender.getText().toString());
                Account.setBirth(ProfileActivity.this, birth.getText().toString());
                showView();
                say("Profile saved.");
            }
        });
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showView(); }
        });
        status.setText("Editing your profile.");
    }

    private EditText field(String hint, String value, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setContentDescription(hint);
        e.setInputType(type);
        e.setTextSize(22);
        e.setText(value);
        return e;
    }

    /** The whole profile in sentences, for reading out. Nothing is shared. */
    private void readOut() {
        StringBuilder sb = new StringBuilder();
        sb.append("Your name is ").append(orNone(Account.name(this))).append(".");
        sb.append(" Gender: ").append(orNone(Account.gender(this))).append(".");
        sb.append(" Date of birth: ").append(orNone(Account.birth(this))).append(".");
        String text = sb.toString();
        say(text);
        new AlertDialog.Builder(this).setTitle("Your profile").setMessage(text)
                .setPositiveButton("OK", null).show();
    }

    private static String orNone(String s) { return s == null || s.trim().isEmpty() ? "not set" : s; }

    private void say(String msg) {
        status.setText(msg);
        status.announceForAccessibility(msg);
    }
}
