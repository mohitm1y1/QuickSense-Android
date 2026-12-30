package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Password Saver: sign-in details kept encrypted on the phone. */
public class PasswordSaverActivity extends Activity {
    private static final long CLEAR_AFTER_MS = 60000;
    private static final Handler HANDLER = new Handler(Looper.getMainLooper());
    private static int copyGen;

    private EditText labelField;
    private EditText userField;
    private EditText passField;
    private Button saveBtn;
    private Button cancelEdit;
    private Button showTyping;
    private TextView status;
    private LinearLayout listBox;
    private String editingId;
    private boolean typingVisible;
    private final Set<String> shown = new HashSet<String>();

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE);
        LinearLayout body = Ui.page(this, "Password Saver", "Keep sign-in details for sites and apps. Enter what the sign-in is for, the user ID and the password, then choose Save. "
                + "A saved item can show, copy, edit or delete its details. Passwords stay hidden until you choose Show password. "
                + "Important: anyone who can unlock this app and your phone can show or copy these details. Copied details can stay on the clipboard for other apps. "
                + "This app marks them as sensitive and clears them after about a minute. Details are stored encrypted on this phone only, and screenshots are blocked on this screen.");
        body.addView(Ui.text(this, "What is this sign-in for?", 18, true));
        labelField = new EditText(this);
        labelField.setContentDescription("What is this sign-in for");
        labelField.setHint("For example: Bank website");
        labelField.setSingleLine(true);
        labelField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        body.addView(labelField);
        body.addView(Ui.text(this, "User ID", 18, true));
        userField = new EditText(this);
        userField.setContentDescription("User ID");
        userField.setSingleLine(true);
        userField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        body.addView(userField);
        body.addView(Ui.text(this, "Password", 18, true));
        passField = new EditText(this);
        passField.setContentDescription("Password");
        passField.setSingleLine(true);
        passField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        body.addView(passField);
        showTyping = Ui.bigButton(this, "Show password while typing", "Show password while typing. Password is hidden", 0xFF546E7A);
        showTyping.setTextSize(16);
        body.addView(showTyping);
        saveBtn = Ui.bigButton(this, "Save", "Save", 0xFF2E7D32);
        body.addView(saveBtn);
        cancelEdit = Ui.bigButton(this, "Cancel edit", "Cancel edit", 0xFF546E7A);
        cancelEdit.setVisibility(View.GONE);
        body.addView(cancelEdit);
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        TextView head = Ui.text(this, "Saved sign-ins", 22, true);
        head.setTypeface(null, android.graphics.Typeface.BOLD);
        head.setAccessibilityHeading(true);
        body.addView(head);
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(listBox);

        saveBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { save(); }
        });
        cancelEdit.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { endEdit("Edit cancelled."); }
        });
        showTyping.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                typingVisible = !typingVisible;
                int sel = passField.getSelectionStart();
                passField.setInputType(InputType.TYPE_CLASS_TEXT | (typingVisible ? InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD : InputType.TYPE_TEXT_VARIATION_PASSWORD));
                if (sel >= 0) passField.setSelection(Math.min(sel, passField.length()));
                String s = typingVisible ? "Password is visible while typing" : "Password is hidden";
                showTyping.setText(typingVisible ? "Hide password while typing" : "Show password while typing");
                showTyping.setContentDescription(showTyping.getText() + ". " + s);
                status.setText(s + ".");
            }
        });
        render();
    }

    private void save() {
        String l = labelField.getText().toString().trim();
        String u = userField.getText().toString().trim();
        String p = passField.getText().toString();
        if (l.isEmpty()) { status.setText("Enter what the sign-in is for first."); labelField.requestFocus(); return; }
        if (u.isEmpty() && p.isEmpty()) { status.setText("Enter a user ID or a password."); return; }
        List<PasswordStore.Entry> list = PasswordStore.load(this);
        if (PasswordStore.lastLoadFailed) { status.setText("The saved details could not be opened, so nothing was changed."); return; }
        PasswordStore.Entry e = null;
        boolean updated = false;
        if (editingId != null) {
            for (PasswordStore.Entry x : list) if (x.id.equals(editingId)) e = x;
            updated = e != null;
        } else {
            for (PasswordStore.Entry x : list) if (x.label.equalsIgnoreCase(l) && x.user.equals(u)) { e = x; updated = true; }
        }
        if (e == null) {
            e = new PasswordStore.Entry();
            e.id = NotepadStore.newId();
            list.add(0, e);
        }
        e.label = l;
        e.user = u;
        e.pass = p;
        if (!PasswordStore.save(this, list)) { status.setText("The details could not be saved."); return; }
        editingId = null;
        labelField.setText("");
        userField.setText("");
        passField.setText("");
        saveBtn.setText("Save");
        saveBtn.setContentDescription("Save");
        cancelEdit.setVisibility(View.GONE);
        render();
        status.setText(updated ? "Updated " + l + "." : "Saved " + l + ".");
    }

    private void endEdit(String msg) {
        editingId = null;
        labelField.setText("");
        userField.setText("");
        passField.setText("");
        saveBtn.setText("Save");
        saveBtn.setContentDescription("Save");
        cancelEdit.setVisibility(View.GONE);
        status.setText(msg);
    }

    private void render() {
        listBox.removeAllViews();
        List<PasswordStore.Entry> list = PasswordStore.load(this);
        if (PasswordStore.lastLoadFailed) {
            listBox.addView(Ui.text(this, "The saved details could not be opened on this phone.", 18, true));
            return;
        }
        if (list.isEmpty()) {
            listBox.addView(Ui.text(this, "Nothing saved yet.", 18, true));
            return;
        }
        float d = getResources().getDisplayMetrics().density;
        for (final PasswordStore.Entry e : list) {
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setPadding(0, Math.round(14 * d), 0, Math.round(8 * d));
            final boolean vis = shown.contains(e.id);
            String text = e.label + "\nUser ID: " + (e.user.isEmpty() ? "none" : e.user) + "\nPassword: " + (vis ? (e.pass.isEmpty() ? "none" : e.pass) : "hidden");
            TextView tv = Ui.text(this, text, 18, true);
            tv.setContentDescription(e.label + ". User ID " + (e.user.isEmpty() ? "none" : e.user) + ". Password " + (vis ? "visible. " + (e.pass.isEmpty() ? "none" : e.pass) : "hidden"));
            item.addView(tv);
            item.addView(btn(vis ? "Hide password" : "Show password", (vis ? "Hide password" : "Show password") + " for " + e.label, 0xFF1E88E5, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (shown.contains(e.id)) shown.remove(e.id); else shown.add(e.id);
                    render();
                    status.setText("Password for " + e.label + (shown.contains(e.id) ? " is visible." : " is hidden."));
                }
            }));
            item.addView(btn("Copy User ID", "Copy User ID for " + e.label, 0xFF00897B, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (e.user.isEmpty()) { status.setText("There is no user ID to copy."); return; }
                    copy("User ID", e.user);
                    status.setText("User ID for " + e.label + " copied. It is cleared from the clipboard in about a minute.");
                }
            }));
            item.addView(btn("Copy password", "Copy password for " + e.label, 0xFF00897B, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (e.pass.isEmpty()) { status.setText("There is no password to copy."); return; }
                    copy("Password", e.pass);
                    status.setText("Password for " + e.label + " copied. It is cleared from the clipboard in about a minute.");
                }
            }));
            item.addView(btn("Edit", "Edit " + e.label, 0xFF8E24AA, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    editingId = e.id;
                    labelField.setText(e.label);
                    userField.setText(e.user);
                    passField.setText(e.pass);
                    saveBtn.setText("Update entry");
                    saveBtn.setContentDescription("Update entry");
                    cancelEdit.setVisibility(View.VISIBLE);
                    status.setText("Editing " + e.label + ". Change the details at the top, then press Update entry.");
                    labelField.requestFocus();
                }
            }));
            item.addView(btn("Delete", "Delete " + e.label, 0xFFC62828, new View.OnClickListener() {
                @Override
                public void onClick(View v) { confirmDelete(e); }
            }));
            listBox.addView(item);
        }
    }

    private Button btn(String label, String desc, int color, View.OnClickListener l) {
        Button x = Ui.bigButton(this, label, desc, color);
        x.setTextSize(18);
        x.setMinHeight(Math.round(56 * getResources().getDisplayMetrics().density));
        x.setOnClickListener(l);
        return x;
    }

    private void confirmDelete(final PasswordStore.Entry e) {
        new AlertDialog.Builder(this).setTitle("Delete " + e.label + "?").setMessage("The saved details will be deleted. This cannot be undone.")
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dlg, int w) {
                        List<PasswordStore.Entry> list = PasswordStore.load(PasswordSaverActivity.this);
                        // A vault that could not be opened is left exactly as it is: saving now would
                        // write an empty list over it and the saved details would be gone for good.
                        if (PasswordStore.lastLoadFailed) {
                            status.setText("The saved details could not be opened, so nothing was deleted.");
                            return;
                        }
                        PasswordStore.Entry x = null;
                        for (PasswordStore.Entry y : list) if (y.id.equals(e.id)) x = y;
                        if (x == null) {
                            status.setText("That saved detail is not there any more.");
                            render();
                            return;
                        }
                        list.remove(x);
                        boolean ok = PasswordStore.save(PasswordSaverActivity.this, list);
                        shown.remove(e.id);
                        render();
                        status.setText(ok ? "Deleted " + e.label + "." : "Could not delete.");
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    /** Copies text marked as sensitive and clears the clipboard after about a minute. */
    private void copy(String label, final String text) {
        final Context app = getApplicationContext();
        final ClipboardManager cm = (ClipboardManager) app.getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData cd = ClipData.newPlainText(label, text);
        PersistableBundle pb = new PersistableBundle();
        pb.putBoolean("android.content.extra.IS_SENSITIVE", true);
        cd.getDescription().setExtras(pb);
        cm.setPrimaryClip(cd);
        final int gen = ++copyGen;
        HANDLER.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (gen != copyGen) return;
                try {
                    ClipData cur = cm.getPrimaryClip();
                    if (cur != null && cur.getItemCount() > 0) {
                        CharSequence t = cur.getItemAt(0).getText();
                        if (t != null && !text.contentEquals(t)) return; // something else was copied since
                    }
                    if (Build.VERSION.SDK_INT >= 28) cm.clearPrimaryClip();
                    else cm.setPrimaryClip(ClipData.newPlainText("", ""));
                } catch (Exception ignored) {
                    // the phone did not allow it
                }
            }
        }, CLEAR_AFTER_MS);
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (!shown.isEmpty()) { shown.clear(); if (listBox != null) render(); }
    }
}
