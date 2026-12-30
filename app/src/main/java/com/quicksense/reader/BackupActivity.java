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

import java.io.File;
import java.io.FileOutputStream;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Backup and restore, in the shape he asked for: five entries, each asking before it does anything,
 * then the tick list of what to include, then the phone's own save screen so Google Drive and the
 * rest can be the place the file goes.
 *
 * A backup that carries passwords is encrypted with a password he types for the file. Restoring one
 * asks for that same password and refuses plainly if it is wrong, before anything is overwritten.
 */
public class BackupActivity extends Activity {
    private static final int REQ_SAVE = 71;
    private static final int REQ_OPEN = 72;

    private TextView status;
    private String filePassword;
    private boolean encrypt;
    private boolean[] partTicked = new boolean[Backup.PARTS.length];
    private Set<String> chosen = new LinkedHashSet<String>();
    private Backup.Summary pending;
    private File pendingUnlocked;
    private String pendingPassword;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, "Backup and restore",
                "Carry your settings, library, notes, reminders, links and passwords to another phone. "
                        + "It is one file, saved where you choose. Google Drive shows up there if the phone has it. No account, no key, nothing sent anywhere else.",
                true, true, "Navigate up", false);
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);

        Button localBackup = Ui.bigButton(this, "Local backup", "Local backup", 0xFF2E7D32);
        Button localRestore = Ui.bigButton(this, "Local restore", "Local restore", 0xFFEF6C00);
        Button previous = Ui.bigButton(this, "Restore previous state", "Restore previous state", 0xFF6A1B9A);
        Button cloudBackup = Ui.bigButton(this, "Cloud backup", "Cloud backup", 0xFF546E7A);
        Button cloudRestore = Ui.bigButton(this, "Cloud restore", "Cloud restore", 0xFF546E7A);
        Button exportAll = Ui.bigButton(this, "Export all", "Export all", 0xFF1E88E5);
        body.addView(localBackup);
        body.addView(localRestore);
        body.addView(previous);
        body.addView(cloudBackup);
        body.addView(cloudRestore);
        body.addView(exportAll);
        body.addView(Ui.text(this, "Cloud backup and cloud restore are still in the testing phase. Use Local backup and Local restore instead. "
                + "Restore previous state puts back what this phone held before the last restore.", 16, true));

        localBackup.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { askLocalBackup(); }
        });
        localRestore.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { askLocalRestore(); }
        });
        previous.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { askPreviousState(); }
        });
        exportAll.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { askExportAll(); }
        });
        cloudBackup.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { cloudTesting(true); }
        });
        cloudRestore.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { cloudTesting(false); }
        });

        // Everything ticked to begin with: all ticked means everything is backed up.
        for (int i = 0; i < partTicked.length; i++) partTicked[i] = true;
        status.setText("Choose what you want to do.");
        // A backup tapped on the phone arrives here and goes down the same restore path.
        handleIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    /** A backup file opened from the phone's file manager. Same path as Local restore, one wording. */
    private void handleIntent(Intent i) {
        if (i == null || !Intent.ACTION_VIEW.equals(i.getAction())) return;
        Uri u = i.getData();
        if (u == null) return;
        i.setAction(Intent.ACTION_MAIN);
        fromTap = true;
        doPeek(u);
    }

    private boolean fromTap;

    // ------------------------------------------------------------------ local backup

    private void askLocalBackup() {
        new AlertDialog.Builder(this).setTitle("Local backup")
                .setMessage("Selecting this option lets you create a full backup of your current settings. Please note that this option will overwrite your current backup.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { askParts(); }
                }).show();
    }

    /**
     * The tick list: everything ticked to begin with, and what he leaves ticked is what is written.
     * Encrypting is a choice of its own at the bottom of the same list. Ticking it asks for the
     * password straight away, so it is settled before OK.
     */
    private void askParts() {
        final String[] ids = new String[Backup.PARTS.length];
        final String[] names = new String[Backup.PARTS.length + 1];
        final boolean[] ticked = new boolean[Backup.PARTS.length + 1];
        for (int i = 0; i < Backup.PARTS.length; i++) {
            ids[i] = Backup.PARTS[i][0];
            names[i] = Backup.PARTS[i][1];
            ticked[i] = partTicked[i];
        }
        names[Backup.PARTS.length] = "Encrypt using password";
        ticked[Backup.PARTS.length] = encrypt;
        final AlertDialog[] holder = new AlertDialog[1];
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle("What to include")
                .setMultiChoiceItems(names, ticked, new DialogInterface.OnMultiChoiceClickListener() {
                    @Override public void onClick(DialogInterface d, int which, boolean on) {
                        if (which == Backup.PARTS.length) {
                            encrypt = on;
                            if (on) askListPassword(holder[0]);
                        } else {
                            partTicked[which] = on;
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { fromParts(); }
                });
        holder[0] = b.create();
        holder[0].show();
    }

    /** The password, asked at the moment Encrypt is ticked. Cancelling leaves the box unticked. */
    private void askListPassword(final AlertDialog list) {
        final EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        e.setHint("Password for this file");
        e.setContentDescription("Password for this file");
        e.setTextSize(20);
        new AlertDialog.Builder(this).setTitle("Password for this file")
                .setMessage("Saved passwords and everything else in this file will be locked with this password. You will need the same password to restore it. If you lose it, the file cannot be opened.")
                .setView(e)
                .setNegativeButton("Cancel", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        encrypt = false;
                        if (list != null) list.dismiss();
                        askParts();
                    }
                })
                .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String p = e.getText().toString();
                        if (p.length() < 4) {
                            say("Use at least four characters for the file password.");
                            encrypt = false;
                            if (list != null) list.dismiss();
                            askParts();
                            return;
                        }
                        filePassword = p;
                        encrypt = true;
                        if (list == null) { startSave(); return; }
                        list.dismiss();
                        askParts();
                    }
                }).show();
    }

    /** OK on the tick list: checks the one combination that is not allowed, then writes. */
    private void fromParts() {
        chosen = new LinkedHashSet<String>();
        for (int i = 0; i < Backup.PARTS.length; i++) if (partTicked[i]) chosen.add(Backup.PARTS[i][0]);
        if (chosen.isEmpty() && !encrypt) { say("Nothing was ticked, so nothing was backed up."); return; }
        if (chosen.contains(Backup.PART_PASSWORDS) && !encrypt) {
            // Never silently dropped and never written in the clear: he chooses, in one sentence.
            new AlertDialog.Builder(this).setTitle("Passwords need encryption")
                    .setMessage("Saved passwords need encryption. Tick Encrypt using password, or untick Saved passwords.")
                    .setNegativeButton("Untick passwords", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) {
                            for (int i = 0; i < Backup.PARTS.length; i++) {
                                if (Backup.PART_PASSWORDS.equals(Backup.PARTS[i][0])) partTicked[i] = false;
                            }
                            askParts();
                        }
                    })
                    .setPositiveButton("Tick Encrypt", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) {
                            encrypt = true;
                            askParts();
                        }
                    }).show();
            return;
        }
        if (encrypt && (filePassword == null || filePassword.isEmpty())) { askListPassword(null); return; }
        if (!encrypt) filePassword = null;
        startSave();
    }

    /** Export all: everything, no tick list. Passwords still need the file password. */
    private void askExportAll() {
        new AlertDialog.Builder(this).setTitle("Export all")
                .setMessage("This puts everything QuickSense saves into one file: settings, preferences, the library and its reading positions, notes, reminders, links and saved passwords.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        chosen = Backup.everything();
                        encrypt = true;
                        partTicked = new boolean[Backup.PARTS.length];
                        for (int i = 0; i < Backup.PARTS.length; i++) partTicked[i] = true;
                        filePassword = null;
                        askListPassword(null);
                    }
                }).show();
    }

    /** The password that protects the file, asked only when passwords travel in it. */
    private void askFilePassword(final boolean forRestore) {
        final EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        e.setHint("Password for this file");
        e.setContentDescription("Password for this file");
        e.setTextSize(20);
        new AlertDialog.Builder(this)
                .setTitle(forRestore ? "Password for this backup" : "Password for this file")
                .setMessage(forRestore
                        ? "This backup is protected by a password. Type the same one you gave when it was made."
                        : "Saved passwords are going into this file, so it is locked with a password you choose here. You will need the same password to restore it. If you lose it, the file cannot be opened.")
                .setView(e)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String p = e.getText().toString();
                        if (p.length() < 4) {
                            say("Use at least four characters for the file password.");
                            return;
                        }
                        if (forRestore) unlockWith(p);
                        else { filePassword = p; startSave(); }
                    }
                }).show();
    }

    private void startSave() {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(Backup.MIME);
        String day = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        i.putExtra(Intent.EXTRA_TITLE, "QuickSense-backup-" + day + "." + Backup.EXT);
        try {
            startActivityForResult(i, REQ_SAVE);
        } catch (Throwable e) {
            say("This phone has nowhere to save the file. Add a storage provider or an account that can save files, then try again.");
        }
    }

    // ------------------------------------------------------------------ local restore

    private void askLocalRestore() {
        fromTap = false;
        new AlertDialog.Builder(this).setTitle("Local restore")
                .setMessage("Selecting this option lets you restore settings from a previously created backup. Please note that this option will overwrite your current settings.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { startOpen(); }
                }).show();
    }

    private void startOpen() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try {
            startActivityForResult(i, REQ_OPEN);
        } catch (Throwable e) {
            say("This phone has nowhere to read the file from.");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri u = data.getData();
        if (req == REQ_SAVE) doSave(u);
        else if (req == REQ_OPEN) doPeek(u);
    }

    private void doSave(final Uri u) {
        say("Writing the backup ...");
        final Set<String> parts = new LinkedHashSet<String>(chosen);
        final String pw = filePassword;
        new Thread(new Runnable() {
            @Override public void run() {
                String problem = null;
                Backup.Summary s = null;
                try {
                    OutputStream os = getContentResolver().openOutputStream(u);
                    if (os == null) throw new Exception("no stream");
                    s = Backup.write(BackupActivity.this, os, parts, pw);
                    os.close();
                } catch (Throwable e) {
                    problem = "The backup could not be written. Try another place to save it.";
                }
                final String p = problem;
                final Backup.Summary sum = s;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (p != null) { say(p); return; }
                        done("The backup has been completed. The requested data have been successfully saved to the appropriate folder.",
                                sum.words() + (sum.encrypted ? ". The file is locked with your password." : ".")
                                        + (sum.warn == null ? "" : " " + sum.warn));
                    }
                });
            }
        }).start();
    }

    private void doPeek(final Uri u) {
        say("Reading the backup ...");
        new Thread(new Runnable() {
            @Override public void run() {
                Backup.Summary s = null;
                String problem = null;
                try {
                    InputStream in = getContentResolver().openInputStream(u);
                    if (in == null) throw new Exception("no stream");
                    s = Backup.peek(in);
                    in.close();
                    // Every part must parse before anything on the phone is touched.
                    InputStream check = getContentResolver().openInputStream(u);
                    if (check == null) throw new Exception("no stream");
                    Backup.validate(check);
                    check.close();
                } catch (Throwable e) {
                    problem = e.getMessage() == null || e.getMessage().isEmpty()
                            ? "That file could not be read as a QuickSense backup." : e.getMessage();
                }
                final Backup.Summary sum = s;
                final String p = problem;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (p != null) { say(p); return; }
                        pending = sum;
                        pendingUri = u;
                        if (sum.encrypted) askFilePassword(true);
                        else confirmThenApply(u);
                    }
                });
            }
        }).start();
    }

    /** After the password, the file is opened once into a temp copy. A wrong password stops here. */
    private void unlockWith(final String password) {
        say("Opening the backup ...");
        new Thread(new Runnable() {
            @Override public void run() {
                String problem = null;
                File tmp = null;
                try {
                    InputStream in = getContentResolver().openInputStream(pendingUri);
                    if (in == null) throw new Exception("no stream");
                    tmp = new File(getCacheDir(), "backup-restore.tmp");
                    Backup.unlock(in, password, tmp);
                    in.close();
                    // The opened copy must be a whole, readable backup before it is offered.
                    Backup.validate(new FileInputStream(tmp));
                } catch (Backup.WrongPassword e) {
                    problem = "That password does not open this backup. Nothing was changed.";
                } catch (Throwable e) {
                    problem = "This backup could not be opened. Nothing was changed.";
                }
                final String p = problem;
                final File f = tmp;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (p != null) { say(p); return; }
                        pendingUnlocked = f;
                        pendingPassword = password;
                        confirmThenApply(null);
                    }
                });
            }
        }).start();
    }

    private Uri pendingUri;

    /** What this phone holds now, in one short line, so a restore is not a blind choice. */
    private String localWords() {
        try {
            int books = Library.list(this).size();
            int notes = 0;
            NotepadStore.Load l = NotepadStore.read(this);
            for (NotepadStore.Category c : l.cats) notes += c.notes.size();
            int rem = ReminderStore.list(this).size();
            StringBuilder sb = new StringBuilder();
            sb.append(books).append(books == 1 ? " book" : " books");
            sb.append(", ").append(notes).append(notes == 1 ? " note" : " notes");
            sb.append(" and ").append(rem).append(rem == 1 ? " reminder" : " reminders");
            return sb.toString();
        } catch (Throwable e) {
            return "some data";
        }
    }

    /**
     * Nothing is written until a choice is made. Merge adds the backup to what is here, Replace
     * selected restores only the parts that are ticked, and Cancel changes nothing at all.
     */
    private void confirmThenApply(final Uri u) {
        pendingUri = u;
        Backup.Summary s = pending;
        String when = "";
        try { when = " It was made on " + new SimpleDateFormat("d MMM yyyy", Locale.US).format(new Date(s.created)) + "."; } catch (Throwable ignored) { }
        String holds = "This backup holds " + s.words() + "." + when;
        String here = "This phone holds " + localWords() + ".";
        String choice = "Merge adds the backup to what is on this phone and keeps what is here. Replace selected restores only the parts you tick. Cancel changes nothing.";
        say(holds);
        String head = fromTap ? "Import all settings. This file will override your current settings with the settings in the backup.\n\n" : "";
        new AlertDialog.Builder(this)
                .setTitle(fromTap ? "Import all settings" : "Restore this backup?")
                .setMessage(head + holds + " " + here + "\n\n" + choice)
                .setPositiveButton("Merge", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { doApply(true, null); }
                })
                .setNeutralButton("Replace selected", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { choosePartsThenApply(); }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Which parts of the backup to restore, all ticked to begin with. */
    private void choosePartsThenApply() {
        Backup.Summary s = pending;
        final java.util.List<String> parts = s == null || s.parts.isEmpty()
                ? new java.util.ArrayList<String>(Backup.everything()) : s.parts;
        final String[] labels = new String[parts.size()];
        final boolean[] ticked = new boolean[parts.size()];
        for (int i = 0; i < parts.size(); i++) {
            labels[i] = Backup.nameOf(parts.get(i));
            ticked[i] = true;
        }
        new AlertDialog.Builder(this).setTitle("Restore which parts?")
                .setMultiChoiceItems(labels, ticked, new DialogInterface.OnMultiChoiceClickListener() {
                    @Override public void onClick(DialogInterface d, int which, boolean on) { ticked[which] = on; }
                })
                .setPositiveButton("Restore", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        Set<String> only = new LinkedHashSet<String>();
                        for (int i = 0; i < parts.size(); i++) if (ticked[i]) only.add(parts.get(i));
                        if (only.isEmpty()) { say("Nothing was ticked, so nothing was restored."); return; }
                        doApply(false, only);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void doApply(final boolean merge, final Set<String> only) {
        say(merge ? "Merging the backup ..." : "Restoring ...");
        final File unlocked = pendingUnlocked;
        final Uri u = pendingUri;
        new Thread(new Runnable() {
            @Override public void run() {
                // A copy of what is on the phone right now, made and checked before anything is written.
                // A restore without its undo is not started at all.
                File recovery = new File(getFilesDir(), "before-restore.qsb");
                File temp = new File(getFilesDir(), "before-restore.tmp");
                boolean kept = false;
                try {
                    FileOutputStream ro = new FileOutputStream(temp);
                    Backup.write(BackupActivity.this, ro, Backup.everything(), null, true);
                    ro.close();
                    // The new copy has to be a whole, readable backup before it may take the place of
                    // the last good one, which is left alone if anything about this fails.
                    Backup.validate(new FileInputStream(temp));
                    kept = temp.renameTo(recovery) || (recovery.delete() && temp.renameTo(recovery));
                } catch (Throwable e) {
                    kept = false;
                }
                if (!kept) {
                    if (temp.exists()) temp.delete();
                    if (unlocked != null) unlocked.delete();
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            say("A recovery copy could not be created, so nothing has been changed. Free some space on the phone and try again.");
                        }
                    });
                    return;
                }
                Backup.Summary s = null;
                String problem = null;
                try {
                    InputStream in = unlocked != null ? new FileInputStream(unlocked)
                            : getContentResolver().openInputStream(u);
                    if (in == null) throw new Exception("no stream");
                    s = Backup.apply(BackupActivity.this, in, merge, only);
                    in.close();
                } catch (Throwable e) {
                    problem = "The restore did not finish. " + (e.getMessage() == null ? "" : e.getMessage());
                }
                if (unlocked != null) unlocked.delete();
                final Backup.Summary sum = s;
                final String p = problem;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        pendingUnlocked = null;
                        pendingPassword = null;
                        if (p != null) {
                            say(p + " A copy of what this phone held before the restore was kept, so Restore previous state puts it back.");
                            return;
                        }
                        // Restored reminders and alarms have to be set with the alarm service again, or a
                        // restored alarm sits in the list and never rings.
                        ReminderStore.RestoreReport rr = ReminderStore.afterRestore(BackupActivity.this);
                        ClockStore.rescheduleAll(BackupActivity.this);
                        say(restoreWords(merge, sum, rr));
                    }
                });
            }
        }).start();
    }

    /** What the restore did, in one sentence that matches it, plus anything that did not go through. */
    private String restoreWords(boolean merge, Backup.Summary s, ReminderStore.RestoreReport rr) {
        StringBuilder sb = new StringBuilder();
        if (s.parts.isEmpty()) {
            sb.append("Nothing was restored from that file.");
        } else if (merge) {
            sb.append("Merged. ").append(s.words()).append(" are now on this phone, and everything that was already here was kept.");
        } else {
            sb.append("Restored. ").append(s.words()).append(" are now on this phone.");
            if (pending != null && s.parts.size() < pending.parts.size()) sb.append(" Nothing else was changed.");
        }
        if (s.prefsFailed > 0) sb.append(" Some settings could not be restored.");
        if (s.warn != null) sb.append(" ").append(s.warn);
        sb.append(" ").append(rr.words());
        sb.append(" Open the library to see the books.");
        return sb.toString();
    }

    /**
     * Puts back what this phone held before the last restore. The copy is this phone's own, so it is
     * read directly, and no new copy is made over the top of it.
     */
    private void askPreviousState() {
        final File rec = new File(getFilesDir(), "before-restore.qsb");
        boolean usable = false;
        try { Backup.validate(new FileInputStream(rec)); usable = true; } catch (Throwable ignored) { usable = false; }
        if (!usable) {
            say("There is no previous state saved on this phone. One is kept each time a restore replaces what is here.");
            return;
        }
        new AlertDialog.Builder(this).setTitle("Restore previous state")
                .setMessage("This puts back what this phone held before the last restore. Merge adds it to what is here and keeps what is here. Replace puts it back as it was. Cancel changes nothing.")
                .setPositiveButton("Merge", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { doRestorePrevious(true, rec); }
                })
                .setNeutralButton("Replace", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { doRestorePrevious(false, rec); }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void doRestorePrevious(final boolean merge, final File rec) {
        say(merge ? "Merging the previous state ..." : "Restoring the previous state ...");
        new Thread(new Runnable() {
            @Override public void run() {
                Backup.Summary s = null;
                String problem = null;
                try {
                    InputStream in = new FileInputStream(rec);
                    s = Backup.apply(BackupActivity.this, in, merge, null, true);
                    in.close();
                } catch (Throwable e) {
                    problem = "The previous state could not be put back. " + (e.getMessage() == null ? "" : e.getMessage());
                }
                final Backup.Summary sum = s;
                final String p = problem;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (p != null) {
                            say(p + " The copy is still on this phone.");
                            return;
                        }
                        ReminderStore.RestoreReport rr = ReminderStore.afterRestore(BackupActivity.this);
                        ClockStore.rescheduleAll(BackupActivity.this);
                        // The copy has been used: it describes a state this phone is now in again.
                        rec.delete();
                        say("Previous state put back. " + sum.words() + " are on this phone again. " + rr.words());
                    }
                });
            }
        }).start();
    }

    /**
     * Cloud backup and cloud restore are not ready to hand out yet: pressing either one says so, in one
     * sentence, and points at the local pair that does work. Nothing is attempted and nothing changes.
     */
    private void cloudTesting(boolean backup) {
        String what = backup ? "Cloud backup" : "Cloud restore";
        String msg = what + " is still in the testing phase. Use Local " + (backup ? "backup" : "restore") + " instead.";
        say(msg);
        new AlertDialog.Builder(this).setTitle(what)
                .setMessage(msg)
                .setPositiveButton("OK", null).show();
    }

    /** One message with OK, in his words, plus the detail underneath. */
    private void done(String headline, String detail) {
        say(headline);
        new AlertDialog.Builder(this).setTitle("Backup")
                .setMessage(headline + (detail == null || detail.isEmpty() ? "" : "\n\n" + detail))
                .setPositiveButton("OK", null).show();
    }

    private void say(String msg) {
        status.setText(msg);
        status.announceForAccessibility(msg);
    }
}
