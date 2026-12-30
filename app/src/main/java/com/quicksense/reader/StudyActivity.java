package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Study mode: what he saved while reading, in one place. A highlight, a note taken from a page, a
 * question with its answer, and revision lists that gather any of them for the exam.
 *
 * Every item remembers the book, the page and the paragraph it came from, so pressing it opens the
 * book at that page. Nothing here is read out on its own: speech starts only when he asks for it.
 */
public class StudyActivity extends Activity {
    private TextView status;
    private LinearLayout listBox;
    private StudyStore.Data data;
    private TextToSpeech tts;
    private boolean reading;
    private Button stopReading;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, Strings.t(this, "Study Mode"),
                "Everything you saved while reading: highlights, notes, questions with answers, and revision lists. "
                        + "Press an item to open the book at the page it came from.", true, true);
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);

        Button readList = Ui.bigButton(this, Strings.t(this, "Read my revision list"), Strings.t(this, "Read my revision list"), 0xFF2E7D32);
        Button newQ = Ui.bigButton(this, "New question", "New question", 0xFF1565C0);
        Button newList = Ui.bigButton(this, Strings.t(this, "Revision list"), Strings.t(this, "Revision list"), 0xFF6A1B9A);
        Button export = Ui.bigButton(this, Strings.t(this, "Export study notes"), Strings.t(this, "Export study notes"), 0xFFEF6C00);
        stopReading = Ui.bigButton(this, "Stop reading", "Stop reading aloud", 0xFFC62828);
        stopReading.setVisibility(View.GONE);
        body.addView(readList);
        body.addView(newQ);
        body.addView(newList);
        body.addView(export);
        body.addView(stopReading);

        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(listBox);

        readList.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { askReadRevision(); }
        });
        newQ.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { askNewQuestion(); }
        });
        newList.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { askNewList(); }
        });
        export.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { exportNotes(); }
        });
        stopReading.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { stopReading(); }
        });
        tts = new TextToSpeech(this, new TextToSpeech.OnInitListener() {
            @Override public void onInit(int st) { }
        });
        load();
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try { if (tts != null) { tts.stop(); tts.shutdown(); } } catch (Throwable ignored) { }
    }

    private void load() {
        data = StudyStore.read(this);
        draw();
    }

    private void say(String msg) {
        status.setText(msg);
        status.announceForAccessibility(msg);
    }

    private void draw() {
        listBox.removeAllViews();
        if (data.damaged) {
            say("The study file could not be read. Nothing was changed. A backup can put it back.");
        }
        if (data.items.isEmpty() && data.lists.isEmpty()) {
            TextView t = Ui.text(this, "Nothing saved yet. While reading, open More options, then Save to study.", 20, true);
            listBox.addView(t);
            say("Nothing saved yet.");
            return;
        }
        section("Highlights", StudyStore.TYPE_HIGHLIGHT);
        section("Notes", StudyStore.TYPE_NOTE);
        section("Questions", StudyStore.TYPE_QA);
        if (!data.lists.isEmpty()) {
            TextView h = Ui.text(this, "Revision lists", 24, true);
            h.setAccessibilityHeading(true);
            listBox.addView(h);
            for (final StudyStore.Revision r : data.lists) {
                final int n = StudyStore.inList(data, r).size();
                Button bt = Ui.bigButton(this, r.name + ", " + n + (n == 1 ? " item" : " items"),
                        r.name + ", revision list, " + n + (n == 1 ? " item" : " items") + ". Press to read it.", 0xFF6A1B9A);
                bt.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { readList(r); }
                });
                listBox.addView(bt);
                Button more = Ui.bigButton(this, "More options", "More options for " + r.name, 0xFF546E7A);
                more.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { listMore(r); }
                });
                listBox.addView(more);
            }
        }
        say(data.items.size() + " study items and " + data.lists.size() + " revision lists.");
    }

    private void section(String title, String type) {
        int n = StudyStore.count(data, type);
        if (n == 0) return;
        TextView h = Ui.text(this, Strings.t(this, title) + " (" + n + ")", 24, true);
        h.setAccessibilityHeading(true);
        listBox.addView(h);
        for (final StudyStore.Item it : data.items) {
            if (!type.equals(it.type)) continue;
            String full = StudyStore.words(it);
            String label = shortLabel(it);
            Button bt = Ui.bigButton(this, label, full + ". Press to open the book at this place.", 0xFF1565C0);
            bt.setTextSize(18);
            bt.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { open(it); }
            });
            listBox.addView(bt);
            Button more = Ui.bigButton(this, "More options", "More options for " + label, 0xFF546E7A);
            more.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { itemMore(it); }
            });
            listBox.addView(more);
        }
    }

    private static String shortLabel(StudyStore.Item it) {
        String base;
        if (StudyStore.TYPE_QA.equals(it.type)) base = it.question == null || it.question.trim().isEmpty() ? "Question" : it.question.trim();
        else base = it.text == null ? "" : it.text.trim();
        if (base.isEmpty()) base = StudyStore.TYPE_HIGHLIGHT.equals(it.type) ? "Highlight" : "Note";
        if (base.length() > 70) base = base.substring(0, 70) + " ...";
        return base;
    }

    /** Opens the book at the page the item came from. */
    private void open(StudyStore.Item it) {
        if (it.path == null || it.path.isEmpty() || !new java.io.File(it.path).exists()) {
            say("That book is not on this phone any more. The saved words are still here.");
            return;
        }
        Intent i = new Intent(this, ReaderActivity.class);
        i.putExtra(ReaderActivity.EXTRA_PATH, it.path);
        i.putExtra(ReaderActivity.EXTRA_NAME, it.book);
        i.putExtra(ReaderActivity.EXTRA_TYPE, it.bookKey == null || it.bookKey.isEmpty() ? "pdf" : extOf(it.path));
        i.putExtra("startPage", it.page);
        startActivity(i);
    }

    private static String extOf(String path) {
        int dot = path.lastIndexOf('.');
        return dot > 0 ? path.substring(dot + 1).toLowerCase(java.util.Locale.US) : "pdf";
    }

    private void itemMore(final StudyStore.Item it) {
        final List<String> items = new ArrayList<String>();
        final List<Runnable> acts = new ArrayList<Runnable>();
        items.add("Read this aloud");
        acts.add(new Runnable() { public void run() { speakOne(StudyStore.words(it)); } });
        items.add("Add to a revision list");
        acts.add(new Runnable() { public void run() { addToList(it); } });
        items.add("Delete");
        acts.add(new Runnable() { public void run() { confirmDelete(it); } });
        new AlertDialog.Builder(this).setTitle("More options")
                .setItems(items.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) { acts.get(which).run(); }
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void confirmDelete(final StudyStore.Item it) {
        new AlertDialog.Builder(this).setTitle("Delete this?")
                .setMessage("This study item will be deleted. This cannot be undone.")
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        StudyStore.remove(data, it.id);
                        boolean ok = StudyStore.save(StudyActivity.this, data);
                        load();
                        say(ok ? "Deleted." : "Could not delete it. Nothing was changed.");
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void listMore(final StudyStore.Revision r) {
        new AlertDialog.Builder(this).setTitle(r.name)
                .setMessage("Read this list, rename it, or delete it. Deleting a list keeps the items it holds.")
                .setPositiveButton("Read", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { readList(r); }
                })
                .setNeutralButton("Rename", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { renameList(r); }
                })
                .setNegativeButton("Delete", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        StudyStore.Revision was = r;
                        data.lists.remove(r);
                        if (!StudyStore.save(StudyActivity.this, data)) {
                            data.lists.add(was);
                            say("The list could not be deleted.");
                            return;
                        }
                        load();
                        say("List deleted. The items are still in study mode.");
                    }
                }).show();
    }

    private void renameList(final StudyStore.Revision r) {
        final EditText e = field("New name for this list", r.name);
        new AlertDialog.Builder(this).setTitle("Rename list").setView(e)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String n = e.getText().toString().trim();
                        if (n.isEmpty()) { say("Type a name first."); return; }
                        r.name = n;
                        StudyStore.save(StudyActivity.this, data);
                        load();
                        say("List renamed to " + n + ".");
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    private EditText field(String hint, String value) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setContentDescription(hint);
        e.setTextSize(20);
        e.setText(value == null ? "" : value);
        return e;
    }

    private void askNewQuestion() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final EditText q = field("Question", "");
        final EditText a = field("Answer", "");
        a.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        box.addView(q);
        box.addView(a);
        new AlertDialog.Builder(this).setTitle("New question").setView(box)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String question = q.getText().toString().trim();
                        String answer = a.getText().toString().trim();
                        if (question.isEmpty()) { say("Type the question first."); return; }
                        StudyStore.Item it = new StudyStore.Item();
                        it.id = StudyStore.newId();
                        it.type = StudyStore.TYPE_QA;
                        it.question = question;
                        it.answer = answer;
                        it.at = System.currentTimeMillis();
                        data.items.add(0, it);
                        boolean ok = StudyStore.save(StudyActivity.this, data);
                        load();
                        say(ok ? "Question saved." : "Could not save the question.");
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void askNewList() {
        final EditText e = field("Name of the list", "");
        new AlertDialog.Builder(this).setTitle("New revision list").setView(e)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String n = e.getText().toString().trim();
                        if (n.isEmpty()) { say("Type a name first."); return; }
                        StudyStore.Revision r = new StudyStore.Revision();
                        r.id = StudyStore.newId();
                        r.name = n;
                        r.at = System.currentTimeMillis();
                        data.lists.add(r);
                        boolean ok = StudyStore.save(StudyActivity.this, data);
                        if (!ok) data.lists.remove(r);
                        load();
                        say(ok ? "List made. Add items to it from their More options." : "Could not save the list.");
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void addToList(final StudyStore.Item it) {
        if (data.lists.isEmpty()) { say("There is no list yet. Make one with the Revision list button."); return; }
        final String[] names = new String[data.lists.size() + 1];
        for (int i = 0; i < data.lists.size(); i++) names[i] = data.lists.get(i).name;
        names[names.length - 1] = "Make a new list";
        new AlertDialog.Builder(this).setTitle("Add to which list?")
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        if (which == names.length - 1) { askNewListThenAdd(it); return; }
                        StudyStore.Revision r = data.lists.get(which);
                        if (r.ids.contains(it.id)) { say("It is already in " + r.name + "."); return; }
                        r.ids.add(it.id);
                        if (!StudyStore.save(StudyActivity.this, data)) {
                            r.ids.remove(it.id);   // keep the screen and the file in step
                            say("It could not be added. The list was not changed.");
                            return;
                        }
                        say("Added to " + r.name + ".");
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void askNewListThenAdd(final StudyStore.Item it) {
        final EditText e = field("Name of the list", "");
        new AlertDialog.Builder(this).setTitle("New revision list").setView(e)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String n = e.getText().toString().trim();
                        if (n.isEmpty()) { say("Type a name first."); return; }
                        StudyStore.Revision r = new StudyStore.Revision();
                        r.id = StudyStore.newId();
                        r.name = n;
                        r.at = System.currentTimeMillis();
                        r.ids.add(it.id);
                        data.lists.add(r);
                        if (!StudyStore.save(StudyActivity.this, data)) {
                            data.lists.remove(r);
                            say("The list could not be saved.");
                            return;
                        }
                        load();
                        say("List " + n + " made with this item in it.");
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void askReadRevision() {
        if (data.lists.isEmpty()) { say("There is no revision list yet."); return; }
        final String[] names = new String[data.lists.size()];
        for (int i = 0; i < data.lists.size(); i++) names[i] = data.lists.get(i).name;
        new AlertDialog.Builder(this).setTitle("Read which list?")
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) { readList(data.lists.get(which)); }
                })
                .setNegativeButton("Cancel", null).show();
    }

    /** Reads a revision list out, one item after another. */
    private void readList(StudyStore.Revision r) {
        List<StudyStore.Item> items = StudyStore.inList(data, r);
        if (items.isEmpty()) { say(r.name + " is empty."); return; }
        StringBuilder sb = new StringBuilder();
        sb.append(r.name).append(". ").append(items.size()).append(items.size() == 1 ? " item." : " items.");
        for (StudyStore.Item it : items) sb.append(" ").append(StudyStore.words(it)).append(".");
        speakOne(sb.toString());
        say("Reading " + r.name + ". Press Stop reading to stop.");
    }

    private void speakOne(String text) {
        if (tts == null || text == null || text.trim().isEmpty()) { say("There is nothing to read."); return; }
        reading = true;
        stopReading.setVisibility(View.VISIBLE);
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "study");
    }

    private void stopReading() {
        reading = false;
        stopReading.setVisibility(View.GONE);
        try { if (tts != null) tts.stop(); } catch (Throwable ignored) { }
        say("Stopped.");
    }

    /** Sends everything he saved as text, so it can go to a file, a message or a printout. */
    private void exportNotes() {
        String text = StudyStore.exportText(this);
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_SUBJECT, "QuickSense study notes");
        i.putExtra(Intent.EXTRA_TEXT, text);
        try {
            startActivity(Intent.createChooser(i, "Send study notes"));
        } catch (Throwable t) {
            say("No app on this phone can take the notes.");
        }
    }
}
