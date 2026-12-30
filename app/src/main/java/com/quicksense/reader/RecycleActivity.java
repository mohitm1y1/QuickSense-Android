package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * The recycle bin: what he deleted, kept for a while so a wrong press is not the end of it.
 * Nothing here is in a backup, and a restore never touches it.
 */
public class RecycleActivity extends Activity {
    private TextView status;
    private LinearLayout listBox;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, Strings.t(this, "Recycle Bin"),
                "Everything you deleted waits here until it is put back or the time you chose runs out. "
                        + "Nothing in the bin goes into a backup.", true, true);
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);

        Button keep = Ui.bigButton(this, Strings.t(this, "Keep for"), "Keep deleted items for how long", 0xFF1565C0);
        Button empty = Ui.bigButton(this, Strings.t(this, "Empty the bin"), "Empty the bin. This deletes everything in it for good.", 0xFFC62828);
        body.addView(keep);
        body.addView(empty);
        keep.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { askDays(); }
        });
        empty.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { confirmEmpty(); }
        });

        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(listBox);
        draw();
    }

    @Override
    protected void onResume() {
        super.onResume();
        draw();
    }

    private void say(String msg) {
        status.setText(msg);
        status.announceForAccessibility(msg);
    }

    private void draw() {
        listBox.removeAllViews();
        RecycleStore.sweep(this);
        List<RecycleStore.Item> all = RecycleStore.list(this);
        int days = RecycleStore.days(this);
        String keepLine = days <= 0
                ? "Items are kept until you empty the bin."
                : "Items are kept for " + days + (days == 1 ? " day." : " days.");
        listBox.addView(Ui.text(this, keepLine + " Using " + Storage.sizeText(RecycleStore.size(this)) + ".", 18, true));
        if (all.isEmpty()) {
            listBox.addView(Ui.text(this, "The bin is empty.", 20, true));
            say("The bin is empty. " + keepLine);
            return;
        }
        for (final RecycleStore.Item it : all) {
            String label = RecycleStore.words(it);
            Button bt = Ui.bigButton(this, label, label + ". Press to put it back or delete it for good.", 0xFF546E7A);
            bt.setTextSize(18);
            bt.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { item(it); }
            });
            listBox.addView(bt);
        }
        say(all.size() + (all.size() == 1 ? " item in the bin. " : " items in the bin. ") + keepLine);
    }

    private void item(final RecycleStore.Item it) {
        new AlertDialog.Builder(this).setTitle(RecycleStore.words(it))
                .setMessage("Put it back where it came from, or delete it for good?")
                .setPositiveButton(Strings.t(this, "Restore"), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { restore(it); }
                })
                .setNegativeButton(Strings.t(this, "Delete for good"), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { purge(it); }
                })
                .setNeutralButton("Cancel", null)
                .show();
    }

    private void restore(final RecycleStore.Item it) {
        boolean ok = RecycleStore.restore(this, it.id);
        draw();
        if (!ok) {
            say("It could not be put back. Something with the same name is already there, or the file is gone.");
        } else {
            say("Put back: " + it.title + ".");
        }
    }

    private void purge(final RecycleStore.Item it) {
        boolean ok = RecycleStore.purge(this, it.id);
        draw();
        say(ok ? "Deleted for good: " + it.title + "." : "It could not be deleted.");
    }

    private void askDays() {
        final int[] values = {0, 1, 7, 30, 90};
        final String[] names = {"Keep for ever", "1 day", "7 days", "30 days", "90 days"};
        int current = RecycleStore.days(this);
        int at = 3;
        for (int i = 0; i < values.length; i++) if (values[i] == current) at = i;
        new AlertDialog.Builder(this).setTitle(Strings.t(this, "Keep for"))
                .setSingleChoiceItems(names, at, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        RecycleStore.setDays(RecycleActivity.this, values[which]);
                        d.dismiss();
                        draw();
                        say("Deleted items are kept " + (values[which] == 0 ? "until you empty the bin." : "for " + values[which] + (values[which] == 1 ? " day." : " days.")));
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void confirmEmpty() {
        new AlertDialog.Builder(this).setTitle("Empty the bin?")
                .setMessage("Everything in the bin will be deleted for good. This cannot be undone.")
                .setPositiveButton(Strings.t(this, "Empty the bin"), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        int n = RecycleStore.empty(RecycleActivity.this);
                        draw();
                        if (n == 0 && !RecycleStore.list(RecycleActivity.this).isEmpty()) {
                            say("Nothing was deleted. The bin could not be written, so everything is still in it.");
                        } else {
                            say("Bin emptied. " + n + (n == 1 ? " item deleted for good." : " items deleted for good."));
                        }
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }
}
