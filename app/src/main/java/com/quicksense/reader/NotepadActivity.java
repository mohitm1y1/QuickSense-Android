package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** Notepad, first screen: the categories. */
public class NotepadActivity extends Activity {
    private LinearLayout listBox;
    private TextView status;
    /** True while the notes file is unreadable, so nothing is written over it. */
    private boolean blocked;

    /** Why a save was refused, in words that say what to do about it. */
    private String saveFailed() {
        return blocked || NotepadStore.isDamaged(this)
                ? "Your notes could not be loaded, so nothing was saved. Restore the last backup first."
                : "Could not save. Nothing was changed on the phone. Try again.";
    }

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, "Notepad", "Plain text notes, kept in categories on this phone. "
                + "Add a category and open it. Add a note with a title and text. Open a note to read, edit, share, export or delete it. "
                + "Each category and note has a More options button for rename, edit and delete. "
                + "Example: a Shopping category with one note for each planned trip. Deleting cannot be undone.");
        Button add = Ui.bigButton(this, "Add category", "Add category", 0xFF2E7D32);
        body.addView(add);
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        TextView head = Ui.text(this, "Categories", 22, true);
        head.setTypeface(null, android.graphics.Typeface.BOLD);
        head.setAccessibilityHeading(true);
        body.addView(head);
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(listBox);
        add.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { askName("New category", "", null); }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    private void render() {
        listBox.removeAllViews();
        NotepadStore.Load got = NotepadStore.read(this);
        if (got.damaged) {
            // The file is there but unreadable. Nothing is written over it until he chooses.
            blocked = true;
            listBox.addView(Ui.text(this, "Your notes could not be loaded. Your existing data has been preserved. "
                    + (NotepadStore.hasBackup(this)
                        ? "Press Restore backup to bring back the last saved copy, or Start empty to keep the damaged file and begin again."
                        : "There is no earlier copy to go back to. Press Start empty to keep the damaged file and begin again."), 18, true));
            if (NotepadStore.hasBackup(this)) {
                Button restore = Ui.bigButton(this, "Restore backup", "Restore backup", 0xFF2E7D32);
                listBox.addView(restore);
                restore.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        boolean ok = NotepadStore.restoreBackup(NotepadActivity.this);
                        String msg = ok ? "Restored. Your notes from the last saved copy are back."
                                : "The last saved copy could not be read either. Nothing was changed.";
                        status.setText(msg);
                        status.announceForAccessibility(msg);
                        render();
                    }
                });
            }
            Button empty = Ui.bigButton(this, "Start empty", "Start empty and keep the damaged file", 0xFF546E7A);
            listBox.addView(empty);
            empty.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    boolean ok = NotepadStore.keepDamagedAndStartEmpty(NotepadActivity.this);
                    String msg = ok ? "The damaged file is kept on this phone as notepad.json.bad, and the notepad is empty now."
                            : "The damaged file could not be set aside. Nothing was changed.";
                    status.setText(msg);
                    status.announceForAccessibility(msg);
                    render();
                }
            });
            status.setText("Your notes could not be loaded.");
            return;
        }
        blocked = false;
        final List<NotepadStore.Category> cats = got.cats;
        if (cats.isEmpty()) {
            listBox.addView(Ui.text(this, "No categories yet. Press Add category.", 18, true));
            return;
        }
        float d = getResources().getDisplayMetrics().density;
        for (final NotepadStore.Category c : cats) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, Math.round(8 * d), 0, Math.round(8 * d));
            TextView tv = Ui.text(this, c.name + "\n" + c.notes.size() + (c.notes.size() == 1 ? " note" : " notes"), 20, true);
            tv.setClickable(true);
            tv.setContentDescription(c.name + ", " + c.notes.size() + (c.notes.size() == 1 ? " note" : " notes") + ". Double tap to open");
            tv.setMinHeight(Math.round(64 * d));
            tv.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.addView(tv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            Button more = Ui.bigButton(this, "More options", "More options for " + c.name, 0xFF546E7A);
            more.setTextSize(16);
            more.setMinHeight(Math.round(56 * d));
            more.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            row.addView(more);
            listBox.addView(row);
            tv.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Intent i = new Intent(NotepadActivity.this, NotesActivity.class);
                    i.putExtra("cat", c.id);
                    startActivity(i);
                }
            });
            more.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { options(c); }
            });
        }
    }

    private void options(final NotepadStore.Category c) {
        String[] items = {"Open", "Rename", "Delete"};
        new AlertDialog.Builder(this).setTitle(c.name).setItems(items, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dlg, int which) {
                if (which == 0) {
                    Intent i = new Intent(NotepadActivity.this, NotesActivity.class);
                    i.putExtra("cat", c.id);
                    startActivity(i);
                } else if (which == 1) askName("Rename category", c.name, c.id);
                else confirmDelete(c);
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private void askName(String title, String current, final String id) {
        final EditText et = new EditText(this);
        et.setText(current);
        et.setSelectAllOnFocus(true);
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        et.setContentDescription("Category name");
        new AlertDialog.Builder(this).setTitle(title).setView(et)
                .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dlg, int w) {
                        if (blocked) {
                            String msg = "Your notes could not be loaded, so nothing is saved yet. Restore the backup first.";
                            status.setText(msg);
                            status.announceForAccessibility(msg);
                            return;
                        }
                        String n = et.getText().toString().trim();
                        if (n.isEmpty()) { status.setText("The name is empty. Nothing was changed."); return; }
                        List<NotepadStore.Category> cats = NotepadStore.load(NotepadActivity.this);
                        for (NotepadStore.Category x : cats) {
                            if (x.name.equalsIgnoreCase(n) && (id == null || !x.id.equals(id))) {
                                status.setText("A category named " + n + " already exists.");
                                return;
                            }
                        }
                        if (id == null) {
                            NotepadStore.Category c = new NotepadStore.Category();
                            c.id = NotepadStore.newId();
                            c.name = n;
                            cats.add(c);
                            status.setText(NotepadStore.save(NotepadActivity.this, cats) ? "Category " + n + " added." : saveFailed());
                        } else {
                            NotepadStore.Category c = NotepadStore.find(cats, id);
                            if (c != null) c.name = n;
                            status.setText(NotepadStore.save(NotepadActivity.this, cats) ? "Renamed to " + n + "." : saveFailed());
                        }
                        render();
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    private void confirmDelete(final NotepadStore.Category c) {
        String msg = c.notes.isEmpty() ? "This category will be deleted."
                : "This category and its " + c.notes.size() + (c.notes.size() == 1 ? " note" : " notes")
                        + " will be deleted. The notes go to the recycle bin, where you can put them back.";
        new AlertDialog.Builder(this).setTitle("Delete " + c.name + "?").setMessage(msg)
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dlg, int w) {
                        List<NotepadStore.Category> cats = NotepadStore.load(NotepadActivity.this);
                        NotepadStore.Category x = NotepadStore.find(cats, c.id);
                        if (x != null) {
                            // Every note goes to the bin first, and the category only goes if every
                            // note reached it. One failure stops the whole delete.
                            boolean all = true;
                            for (NotepadStore.Note n : x.notes) {
                                String binId = null;
                                try {
                                    String payload = new org.json.JSONObject()
                                            .put("catId", x.id).put("catName", x.name)
                                            .put("note", new org.json.JSONObject().put("id", n.id).put("title", n.title)
                                                    .put("body", n.body).put("time", n.time)).toString();
                                    binId = RecycleStore.put(NotepadActivity.this, RecycleStore.NOTE, n.title, x.name, payload, null);
                                } catch (Throwable ignored) {
                                    binId = null;
                                }
                                if (binId == null) { all = false; break; }
                            }
                            if (!all) {
                                status.setText("The notes could not be moved to the recycle bin, so nothing was deleted.");
                                render();
                                return;
                            }
                            cats.remove(x);
                        }
                        status.setText(NotepadStore.save(NotepadActivity.this, cats) ? "Deleted " + c.name + "." : saveFailed());
                        render();
                    }
                }).setNegativeButton("Cancel", null).show();
    }
}
