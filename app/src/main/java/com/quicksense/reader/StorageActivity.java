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

import java.io.File;

/**
 * What the app is using, and what can be cleared.
 *
 * Two of the things on this screen are not rubbish: the Text to Audio parts are what lets a stopped
 * conversion carry on, and the recovery copy is the undo of the last restore. Both say so in the
 * question before anything is cleared.
 */
public class StorageActivity extends Activity {
    private TextView status;
    private LinearLayout rows;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, Strings.t(this, "Storage"),
                "How much room QuickSense is using, and what can be cleared safely.", true, true);
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        body.addView(rows);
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

    private void line(String label, long bytes) {
        TextView t = Ui.text(this, label + ": " + Storage.sizeText(bytes), 20, true);
        rows.addView(t);
    }

    private void draw() {
        rows.removeAllViews();
        long lib = Storage.library(this);
        long cache = Storage.cache(this);
        long tta = Storage.textToAudio(this);
        long share = Storage.sharedFiles(this);
        long drafts = Storage.drafts(this);
        long bin = RecycleStore.size(this);
        long rec = Storage.recoveryCopy(this);
        long app = Storage.appData(this);
        long free = Storage.free(this);
        long total = Storage.total(this);

        line("Application data", app);
        line("Library", lib);
        line("Cached documents and conversions", cache);
        line("Text to Audio parts", tta);
        line("Shared and exported files", share);
        line("Recording drafts", drafts);
        line("Recycle bin", bin);
        line("Recovery copy", rec);
        line(Strings.t(this, "Free space"), free);
        line(Strings.t(this, "Total space"), total);

        Button clearCache = Ui.bigButton(this, "Clear cached files", "Clear cached documents and shared files. Books, notes and recordings are not touched.", 0xFF546E7A);
        Button clearTta = Ui.bigButton(this, "Clear Text to Audio parts", "Clear the parts of a conversion that stopped", 0xFFEF6C00);
        Button clearRec = Ui.bigButton(this, "Clear recovery copy", "Clear the copy that Restore previous state puts back", 0xFFC62828);
        Button openBin = Ui.bigButton(this, Strings.t(this, "Recycle Bin"), "Open the recycle bin", 0xFF2E7D32);
        Button openLib = Ui.bigButton(this, "Library", "Open the library", 0xFF1565C0);
        rows.addView(clearCache);
        rows.addView(clearTta);
        rows.addView(clearRec);
        rows.addView(openBin);
        rows.addView(openLib);

        clearCache.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { askClearCache(); }
        });
        clearTta.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { askClearTta(); }
        });
        clearRec.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { askClearRecovery(); }
        });
        openBin.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new Intent(StorageActivity.this, RecycleActivity.class)); }
        });
        openLib.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new Intent(StorageActivity.this, LibraryActivity.class)); }
        });
        say("Using " + Storage.sizeText(app + lib + drafts + bin + rec) + " of your space. "
                + Storage.sizeText(free) + " free.");
    }

    private void askClearCache() {
        long size = Storage.cache(this) - Storage.textToAudio(this);
        if (size < 0) size = 0;
        new AlertDialog.Builder(this).setTitle("Clear cached files?")
                .setMessage(Storage.sizeText(size) + " of temporary files will be deleted: copies made while opening documents and files you exported. "
                        + "Your books, notes, links, reminders, recordings and settings are not touched.")
                .setPositiveButton("Clear", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        clearCacheNow();
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void clearCacheNow() {
        try { Library.cleanCache(this); } catch (Throwable ignored) { }
        File share = new File(getCacheDir(), "share");
        deleteTree(share);
        File restore = new File(getCacheDir(), "restore");
        deleteTree(restore);
        draw();
        say("Cached files cleared.");
    }

    private void askClearTta() {
        long size = Storage.textToAudio(this);
        new AlertDialog.Builder(this).setTitle("Clear Text to Audio parts?")
                .setMessage(Storage.sizeText(size) + " of audio parts will be deleted. "
                        + "A conversion that stopped will start again from the beginning instead of carrying on from where it stopped. "
                        + "Finished audio files you saved are not touched.")
                .setPositiveButton("Clear", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        deleteTree(new File(getCacheDir(), "tta"));
                        draw();
                        say("Text to Audio parts cleared.");
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void askClearRecovery() {
        long size = Storage.recoveryCopy(this);
        if (size == 0) { say("There is no recovery copy on this phone. One is made each time a restore runs."); return; }
        new AlertDialog.Builder(this).setTitle("Clear the recovery copy?")
                .setMessage("This copy, " + Storage.sizeText(size) + ", is what Restore previous state puts back. "
                        + "If you clear it, the last restore cannot be undone. Nothing else is affected.")
                .setPositiveButton("Clear", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        boolean ok = new File(getFilesDir(), "before-restore.qsb").delete();
                        draw();
                        say(ok ? "Recovery copy cleared. The last restore can no longer be undone." : "It could not be cleared.");
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    private static void deleteTree(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] l = f.listFiles();
            if (l != null) for (File x : l) deleteTree(x);
        }
        f.delete();
    }
}
