package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.OutputStream;
import java.util.List;

/** Notepad, third screen: read, edit, share, export or delete one note. */
public class NoteActivity extends Activity {
    private static final int REQ_EXPORT = 71;
    private String catId;
    private String noteId;
    private boolean editing;
    private LinearLayout body;
    private TextView status;
    private EditText titleField;
    private EditText bodyField;
    private String curTitle = "";
    private String curBody = "";
    /** A draft kept from the last time this note was open, before it was saved. */
    private boolean draftRestored;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        catId = getIntent().getStringExtra("cat");
        noteId = getIntent().getStringExtra("note");
        editing = getIntent().getBooleanExtra("edit", false) || noteId == null;
        NotepadStore.Category c = NotepadStore.find(NotepadStore.load(this), catId);
        if (c == null) { finish(); return; }
        NotepadStore.Note n = NotepadStore.findNote(c, noteId);
        if (n != null) { curTitle = n.title; curBody = n.body; }
        else if (noteId != null) { finish(); return; }
        // A rotation or a return to this screen must not lose what was typed.
        if (editing) {
            String t = null, bd = null;
            if (b != null && b.containsKey("draft_title")) {
                t = b.getString("draft_title");
                bd = b.getString("draft_body");
            } else {
                android.content.SharedPreferences dp = getSharedPreferences("note_draft", MODE_PRIVATE);
                String dcat = dp.getString("cat", "");
                String dnote = dp.getString("note", "");
                if (catId.equals(dcat) && (noteId == null ? dnote.isEmpty() : noteId.equals(dnote))) {
                    t = dp.getString("title", null);
                    bd = dp.getString("body", null);
                }
            }
            if (t != null || bd != null) {
                curTitle = t == null ? curTitle : t;
                curBody = bd == null ? curBody : bd;
                draftRestored = true;
            }
        }
        build(c.name);
    }

    private void build(String catName) {
        String title = editing ? (noteId == null ? "New note" : "Edit note") : (curTitle.isEmpty() ? "Note" : curTitle);
        body = Ui.page(this, title, "In category " + catName + ". " + (editing ? "Type a title and the note text, then press Save." : "Read the note here. You can edit, share, export or delete it."));
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        if (editing) {
            body.addView(Ui.text(this, "Title", 18, true));
            titleField = new EditText(this);
            titleField.setId(101);
            titleField.setText(curTitle);
            titleField.setContentDescription("Title");
            titleField.setSingleLine(true);
            titleField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            body.addView(titleField);
            body.addView(Ui.text(this, "Note text", 18, true));
            bodyField = new EditText(this);
            bodyField.setId(102);
            bodyField.setText(curBody);
            bodyField.setContentDescription("Note text");
            bodyField.setMinLines(8);
            bodyField.setGravity(android.view.Gravity.TOP);
            bodyField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            body.addView(bodyField);
            Button save = Ui.bigButton(this, "Save", "Save the note", 0xFF2E7D32);
            Button cancel = Ui.bigButton(this, "Cancel", "Cancel without saving", 0xFF546E7A);
            body.addView(save);
            body.addView(cancel);
            body.addView(status);
            save.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { save(); }
            });
            cancel.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { confirmDiscard(); }
            });
            return;
        }
        TextView t = Ui.text(this, curTitle.isEmpty() ? "Untitled note" : curTitle, 24, true);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        t.setAccessibilityHeading(true);
        body.addView(t);
        body.addView(Ui.text(this, curBody.isEmpty() ? "(This note is empty.)" : curBody, 18, true));
        Button edit = Ui.bigButton(this, "Edit", "Edit this note", 0xFF1E88E5);
        Button share = Ui.bigButton(this, "Share", "Share this note", 0xFF00897B);
        Button listenBtn = Ui.bigButton(this, "Listen", "Listen to this note", 0xFFF4511E);
        Button copy = Ui.bigButton(this, "Copy note", "Copy note", 0xFF1E88E5);
        Button export = Ui.bigButton(this, "Export", "Export this note as a text file", 0xFF8E24AA);
        Button del = Ui.bigButton(this, "Delete", "Delete this note", 0xFFC62828);
        body.addView(edit);
        body.addView(share);
        body.addView(copy);
        body.addView(listenBtn);
        body.addView(export);
        body.addView(del);
        body.addView(status);
        edit.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(NoteActivity.this, NoteActivity.class);
                i.putExtra("cat", catId);
                i.putExtra("note", noteId);
                i.putExtra("edit", true);
                startActivity(i);
                finish();
            }
        });
        share.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType("text/plain");
                i.putExtra(Intent.EXTRA_SUBJECT, curTitle);
                i.putExtra(Intent.EXTRA_TEXT, (curTitle.isEmpty() ? "" : curTitle + "\n\n") + curBody);
                startActivity(Intent.createChooser(i, "Share note"));
            }
        });
        listenBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    java.io.File dir = new java.io.File(getFilesDir(), "open_books");
                    dir.mkdirs();
                    java.io.File out = new java.io.File(dir, "book-note-" + System.currentTimeMillis() + ".txt");
                    java.io.FileOutputStream fo = new java.io.FileOutputStream(out);
                    fo.write(((curTitle.isEmpty() ? "" : curTitle + "\n\n") + curBody).getBytes("UTF-8"));
                    fo.close();
                    Intent i = new Intent(NoteActivity.this, ReaderActivity.class);
                    i.putExtra(ReaderActivity.EXTRA_PATH, out.getAbsolutePath());
                    i.putExtra(ReaderActivity.EXTRA_NAME, (curTitle.isEmpty() ? "Note" : curTitle.replaceAll("[\\\\/:*?\"<>|]", "_")) + ".txt");
                    i.putExtra(ReaderActivity.EXTRA_TYPE, "txt");
                    startActivity(i);
                } catch (Exception e) {
                    status.setText("The note could not be opened.");
                }
            }
        });
        copy.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                cm.setPrimaryClip(android.content.ClipData.newPlainText("Note", (curTitle.isEmpty() ? "" : curTitle + "\n\n") + curBody));
                status.setText("Note copied.");
            }
        });
        export.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("text/plain");
                String base = (curTitle.isEmpty() ? "Note" : curTitle).replaceAll("[\\\\/:*?\"<>|]", "_");
                i.putExtra(Intent.EXTRA_TITLE, base + ".txt");
                try { startActivityForResult(i, REQ_EXPORT); } catch (Exception e) { status.setText("The phone's save screen could not be opened."); }
            }
        });
        del.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { confirmDelete(); }
        });
    }

    /** True when what is on the screen differs from what is stored. */
    private boolean changed() {
        if (!editing) return false;
        String t = titleField == null ? curTitle : titleField.getText().toString();
        String bd = bodyField == null ? curBody : bodyField.getText().toString();
        return !t.equals(curTitle) || !bd.equals(curBody);
    }

    private void clearDraft() {
        getSharedPreferences("note_draft", MODE_PRIVATE).edit().clear().apply();
        draftRestored = false;
    }

    /** Leaving with unsaved words: Save, Discard, or stay here. */
    private void confirmDiscard() {
        if (!changed()) { clearDraft(); finish(); return; }
        new AlertDialog.Builder(this).setTitle("You have unsaved changes")
                .setMessage("This note has not been saved. Save it, discard what you typed, or carry on editing.")
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dlg, int w) { save(); }
                })
                .setNeutralButton("Discard", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dlg, int w) { clearDraft(); finish(); }
                })
                .setNegativeButton("Continue editing", null).show();
    }

    @Override
    public void onBackPressed() {
        if (editing && changed()) { confirmDiscard(); return; }
        super.onBackPressed();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (editing) {
            out.putString("draft_title", titleField == null ? curTitle : titleField.getText().toString());
            out.putString("draft_body", bodyField == null ? curBody : bodyField.getText().toString());
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (!editing) return;
        String t = titleField == null ? curTitle : titleField.getText().toString();
        String bd = bodyField == null ? curBody : bodyField.getText().toString();
        if (t.equals(curTitle) && bd.equals(curBody)) return;
        // Kept on the phone as well as in the saved state, so a kill in the background loses nothing.
        getSharedPreferences("note_draft", MODE_PRIVATE).edit()
                .putString("cat", catId == null ? "" : catId)
                .putString("note", noteId == null ? "" : noteId)
                .putString("title", t)
                .putString("body", bd)
                .apply();
    }

    private void save() {
        String t = titleField.getText().toString().trim();
        String bd = bodyField.getText().toString();
        if (t.isEmpty() && bd.trim().isEmpty()) { status.setText("The note is empty. Type a title or some text."); return; }
        List<NotepadStore.Category> cats = NotepadStore.load(this);
        NotepadStore.Category c = NotepadStore.find(cats, catId);
        if (c == null) { finish(); return; }
        NotepadStore.Note n = NotepadStore.findNote(c, noteId);
        if (n == null) {
            n = new NotepadStore.Note();
            n.id = NotepadStore.newId();
            c.notes.add(0, n);
        }
        n.title = t;
        n.body = bd;
        n.time = System.currentTimeMillis();
        if (!NotepadStore.save(this, cats)) {
            String msg = NotepadStore.isDamaged(this)
                    ? "Your notes could not be loaded, so this note was not saved. Open Notepad and restore the last backup first."
                    : "The note could not be saved. Nothing was changed on the phone. Try again.";
            status.setText(msg);
            status.announceForAccessibility(msg);
            return;
        }
        clearDraft();
        Intent i = new Intent(this, NoteActivity.class);
        i.putExtra("cat", catId);
        i.putExtra("note", n.id);
        i.putExtra("edit", false);
        startActivity(i);
        finish();
    }

    private void confirmDelete() {
        new AlertDialog.Builder(this).setTitle("Delete this note?").setMessage("This note will move to the recycle bin, where you can put it back.")
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dlg, int w) {
                        List<NotepadStore.Category> cats = NotepadStore.load(NoteActivity.this);
                        NotepadStore.Category c = NotepadStore.find(cats, catId);
                        NotepadStore.Note x = NotepadStore.findNote(c, noteId);
                        if (x != null) {
                            String binId = null;
                            try {
                                String payload = new org.json.JSONObject()
                                        .put("catId", c.id).put("catName", c.name)
                                        .put("note", new org.json.JSONObject().put("id", x.id).put("title", x.title)
                                                .put("body", x.body).put("time", x.time)).toString();
                                binId = RecycleStore.put(NoteActivity.this, RecycleStore.NOTE, x.title, c.name, payload, null);
                            } catch (Throwable ignored) {
                                binId = null;
                            }
                            if (binId == null) {
                                String msg = "The note could not be moved to the recycle bin, so it was not deleted.";
                                status.setText(msg);
                                status.announceForAccessibility(msg);
                                return;
                            }
                            c.notes.remove(x);
                        }
                        if (!NotepadStore.save(NoteActivity.this, cats)) {
                            String msg = "The note could not be deleted. Please try again.";
                            status.setText(msg);
                            status.announceForAccessibility(msg);
                            return;
                        }
                        clearDraft();
                        finish();
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_EXPORT) return;
        if (res != RESULT_OK || data == null || data.getData() == null) { status.setText("Not exported."); return; }
        Uri u = data.getData();
        try {
            OutputStream os = getContentResolver().openOutputStream(u);
            if (os == null) throw new Exception("no output");
            os.write(((curTitle.isEmpty() ? "" : curTitle + "\n\n") + curBody).getBytes("UTF-8"));
            os.close();
            status.setText("Exported. The file is in " + where(u) + ".");
        } catch (Exception e) {
            status.setText("The note could not be exported there. Try another folder.");
        }
    }

    private static String where(Uri u) {
        String seg = u.getLastPathSegment();
        if (seg == null) return "the folder you chose";
        seg = Uri.decode(seg);
        int c = seg.indexOf(':');
        String path = c >= 0 ? seg.substring(c + 1) : seg;
        String root = c >= 0 ? seg.substring(0, c) : "";
        int slash = path.lastIndexOf('/');
        String folder = slash >= 0 ? path.substring(0, slash) : "";
        if (root.equals("primary")) root = "phone storage";
        if (folder.isEmpty()) return (root.isEmpty() ? "the folder you chose" : "the main folder of " + root);
        return "the folder " + folder + (root.isEmpty() ? "" : ", in " + root);
    }
}
