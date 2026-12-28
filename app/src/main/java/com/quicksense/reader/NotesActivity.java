package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** Notepad, second screen: the notes in one category. */
public class NotesActivity extends Activity {
    /** Why a save was refused, in words that say what to do about it. */
    private String saveFailed() {
        return NotepadStore.isDamaged(this)
                ? "Your notes could not be loaded, so nothing was saved. Open Notepad and restore the last backup first."
                : "Could not save. Nothing was changed on the phone. Try again.";
    }

    private String catId;
    private LinearLayout listBox;
    private TextView status;
    private TextView headTv;
    private android.widget.EditText search;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        catId = getIntent().getStringExtra("cat");
        NotepadStore.Category c = NotepadStore.find(NotepadStore.load(this), catId);
        if (c == null) { finish(); return; }
        LinearLayout body = Ui.page(this, c.name, "Notes in this category. Add a note, search your notes, or double tap a note to open it. Each note has a More options button for edit, share, export and delete.");
        Button add = Ui.bigButton(this, "Add note", "Add note", 0xFF2E7D32);
        body.addView(add);
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        search = new android.widget.EditText(this);
        search.setHint("Search notes");
        search.setContentDescription("Search notes, edit box");
        search.setSingleLine(true);
        search.setTextSize(20);
        search.setMinHeight(Math.round(56 * getResources().getDisplayMetrics().density));
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b2, int d2) {}
            @Override public void onTextChanged(CharSequence c, int a, int b2, int d2) {}
            @Override public void afterTextChanged(android.text.Editable e) { if (listBox != null) render(); }
        });
        body.addView(search);
        headTv = Ui.text(this, "Notes", 22, true);
        headTv.setTypeface(null, android.graphics.Typeface.BOLD);
        headTv.setAccessibilityHeading(true);
        body.addView(headTv);
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(listBox);
        add.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { open(null, true); }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (listBox != null) render();
    }

    private void open(String noteId, boolean edit) {
        Intent i = new Intent(this, NoteActivity.class);
        i.putExtra("cat", catId);
        if (noteId != null) i.putExtra("note", noteId);
        i.putExtra("edit", edit);
        startActivity(i);
    }

    private void render() {
        listBox.removeAllViews();
        NotepadStore.Category c = NotepadStore.find(NotepadStore.load(this), catId);
        if (c == null) { finish(); return; }
        if (c.notes.isEmpty()) {
            listBox.addView(Ui.text(this, "No notes yet. Press Add note.", 18, true));
            return;
        }
        float d = getResources().getDisplayMetrics().density;
        String q = search == null ? "" : search.getText().toString().trim().toLowerCase();
        int shown = 0;
        for (final NotepadStore.Note n : c.notes) {
            if (!q.isEmpty() && !n.title.toLowerCase().contains(q) && !n.body.toLowerCase().contains(q)) continue;
            shown++;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, Math.round(8 * d), 0, Math.round(8 * d));
            String t = n.title.isEmpty() ? "Untitled note" : n.title;
            TextView tv = Ui.text(this, t, 20, true);
            tv.setClickable(true);
            tv.setContentDescription(t + ". Double tap to open");
            tv.setMinHeight(Math.round(64 * d));
            tv.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.addView(tv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            Button more = Ui.bigButton(this, "More options", "More options for " + t, 0xFF546E7A);
            more.setTextSize(16);
            more.setMinHeight(Math.round(56 * d));
            more.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            row.addView(more);
            listBox.addView(row);
            tv.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { open(n.id, false); }
            });
            more.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { options(n); }
            });
        }
        if (!q.isEmpty()) status.setText(shown == 0 ? "No note matches that search." : shown + (shown == 1 ? " note found." : " notes found."));
        else status.setText("");
    }

    private void options(final NotepadStore.Note n) {
        String[] items = {"Open", "Edit", "Share", "Copy note", "Delete"};
        new AlertDialog.Builder(this).setTitle(n.title.isEmpty() ? "Untitled note" : n.title).setItems(items, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dlg, int which) {
                if (which == 0) open(n.id, false);
                else if (which == 1) open(n.id, true);
                else if (which == 2) {
                    Intent i = new Intent(Intent.ACTION_SEND);
                    i.setType("text/plain");
                    i.putExtra(Intent.EXTRA_SUBJECT, n.title);
                    i.putExtra(Intent.EXTRA_TEXT, (n.title.isEmpty() ? "" : n.title + "\n\n") + n.body);
                    startActivity(Intent.createChooser(i, "Share note"));
                } else if (which == 3) {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("Note", (n.title.isEmpty() ? "" : n.title + "\n\n") + n.body));
                    android.widget.Toast.makeText(NotesActivity.this, "Note copied", android.widget.Toast.LENGTH_SHORT).show();
                } else confirmDelete(n);
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private void confirmDelete(final NotepadStore.Note n) {
        String t = n.title.isEmpty() ? "Untitled note" : n.title;
        new AlertDialog.Builder(this).setTitle("Delete " + t + "?").setMessage("This note will be deleted. This cannot be undone.")
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dlg, int w) {
                        List<NotepadStore.Category> cats = NotepadStore.load(NotesActivity.this);
                        NotepadStore.Category c = NotepadStore.find(cats, catId);
                        NotepadStore.Note x = NotepadStore.findNote(c, n.id);
                        if (x != null) c.notes.remove(x);
                        status.setText(NotepadStore.save(NotesActivity.this, cats) ? "Deleted " + t0(n) + "." : saveFailed());
                        render();
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    private static String t0(NotepadStore.Note n) { return n.title.isEmpty() ? "the note" : n.title; }
}
