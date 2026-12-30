package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.Switch;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.List;
import java.util.Locale;

public class SettingsActivity extends Activity {
    private static final int REQ_SOUND = 51, REQ_FOLDER = 52, REQ_BACKUP = 53, REQ_RESTORE = 54, REQ_NOTIFY = 55;
    private TextView sizeText, status, folderText, soundText;
    private LinearLayout gen, tr, snd, ai, pref;
    private Button fromLangBtn, toLangBtn, otherLangBtn;
    private final Button[] tabBtns = new Button[5];
    private static final String[] TAB_NAMES = {"General", "Translation", "Sound", "AI", "Preferences"};
    private static final int[] TAB_COLORS = {0xFF1E88E5, 0xFF00897B, 0xFFEF6C00, 0xFF6A1B9A, 0xFF00695C};
    private LinearLayout body;

    /**
     * The notification permission is asked here, at the moment update checks are switched on, and
     * nowhere else. Nothing asks for it when the app opens.
     */
    private void updateCheckTurnedOn() {
        if (UpdateNotifier.allowed(this)) {
            status.setText("Update checks are on. QuickSense asks GitHub for the latest version when it opens, once a day at most, and shows one notification when a newer version is out. No data from your phone is sent.");
            return;
        }
        status.setText("Update checks are on. Allow notifications so QuickSense can tell you when a newer version is out.");
        requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFY);
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req != REQ_NOTIFY) return;
        boolean ok = res != null && res.length > 0 && res[0] == android.content.pm.PackageManager.PERMISSION_GRANTED;
        status.setText(ok
                ? "Notifications allowed. You will get one notification when a newer version of QuickSense is out."
                : "Notifications are blocked for QuickSense, so a newer version only shows inside the app when you open it. You can allow notifications in Android settings.");
    }

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        // A tab can be opened as its own screen, reached from Settings. That screen has Navigate up
        // at the top right and no Back button, so going back to Settings is always one clear press.
        int openTabAt = -1;
        try { openTabAt = getIntent() == null ? -1 : getIntent().getIntExtra("tab", -1); } catch (Throwable ignored) { }
        final boolean oneTab = openTabAt >= 0 && openTabAt < TAB_NAMES.length;
        final int tabIndex = openTabAt;
        // A tab opened as its own screen carries Save at the top right, next to Navigate up. The AI tab
        // holds only a notice, so it has nothing to apply and gets no Save.
        body = oneTab
                ? Ui.page(this, TAB_NAMES[tabIndex] + " settings", null, true, true, "Navigate up", false,
                        tabIndex == 3 ? null : "Save",
                        new Runnable() { @Override public void run() { saveTab(tabIndex); } })
                : Ui.page(this, "Settings", "Choose what to change. Each one opens on its own screen.");
        status = Ui.text(this, "", 16, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        Button profile = Ui.bigButton(this, "Profile", "Profile", 0xFF00695C);
        body.addView(profile);
        if (!oneTab) {
            Button lang = Ui.bigButton(this, "App language", "App language", 0xFF283593);
            body.addView(lang);
            lang.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { askLanguage(); }
            });
        }
        profile.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new Intent(SettingsActivity.this, ProfileActivity.class)); }
        });
        // Four tabs, so the screen is short enough to move around in. Only the chosen one is shown.
        LinearLayout tabRow = new LinearLayout(this);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        if (!oneTab) body.addView(tabRow);
        body.addView(status);
        gen = new LinearLayout(this); gen.setOrientation(LinearLayout.VERTICAL);
        tr = new LinearLayout(this); tr.setOrientation(LinearLayout.VERTICAL);
        snd = new LinearLayout(this); snd.setOrientation(LinearLayout.VERTICAL);
        ai = new LinearLayout(this); ai.setOrientation(LinearLayout.VERTICAL);
        pref = new LinearLayout(this); pref.setOrientation(LinearLayout.VERTICAL);
        body.addView(gen);
        body.addView(tr);
        body.addView(snd);
        body.addView(ai);
        body.addView(pref);
        for (int i = 0; i < TAB_NAMES.length; i++) {
            final int ix = i;
            Button tb = Ui.bigButton(this, TAB_NAMES[i], TAB_NAMES[i] + " settings", TAB_COLORS[i]);
            tb.setTextSize(16);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            int m = Math.round(3 * getResources().getDisplayMetrics().density);
            lp.setMargins(m, m, m, m);
            tb.setLayoutParams(lp);
            tabRow.addView(tb);
            tabBtns[i] = tb;
            tb.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openTab(ix); }
            });
        }
        // Backup is its own screen, opened from here like the other tabs.
        Button backupTab = Ui.bigButton(this, "Backup", "Backup settings", 0xFF00695C);
        backupTab.setTextSize(16);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        int bm = Math.round(3 * getResources().getDisplayMetrics().density);
        blp.setMargins(bm, bm, bm, bm);
        backupTab.setLayoutParams(blp);
        tabRow.addView(backupTab);
        backupTab.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new Intent(SettingsActivity.this, BackupActivity.class)); }
        });

        body = gen;
        final android.content.SharedPreferences rv = getSharedPreferences("reader_views", MODE_PRIVATE);

        // 1 Theme
        head("Theme");
        RadioGroup tg = new RadioGroup(this);
        String[] tn = {"System default", "Light", "Dark"};
        for (int i = 0; i < 3; i++) {
            RadioButton rb = radio(tn[i]);
            rb.setId(100 + i);
            tg.addView(rb);
        }
        tg.check(100 + AppSettings.theme(this));
        tg.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup g, int id) {
                if (id - 100 == AppSettings.theme(SettingsActivity.this)) return;
                AppSettings.setTheme(SettingsActivity.this, id - 100);
                recreate();
            }
        });
        body.addView(tg);

        // start page
        head("When the app opens");
        RadioGroup sg = new RadioGroup(this);
        RadioButton s0 = radio("Home screen");
        s0.setId(300);
        RadioButton s1 = radio("Open the last book you read");
        s1.setId(301);
        sg.addView(s0);
        sg.addView(s1);
        sg.check(AppSettings.startWithLastBook(this) ? 301 : 300);
        sg.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup g, int id) {
                AppSettings.setStartWithLastBook(SettingsActivity.this, id == 301);
                status.setText(id == 301 ? "The app will open your last book from your library." : "The app will open on the Home screen.");
            }
        });
        body.addView(sg);

        // reading
        head("Reading");
        sizeText = Ui.text(this, "", 18, true);
        sizeText.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(sizeText);
        body.addView(btn("Smaller text", 0xFF546E7A, new View.OnClickListener() {
            @Override
            public void onClick(View v) { AppSettings.setTextScale(SettingsActivity.this, AppSettings.textScale(SettingsActivity.this) - 0.2f); showSize(); }
        }));
        body.addView(btn("Larger text", 0xFF546E7A, new View.OnClickListener() {
            @Override
            public void onClick(View v) { AppSettings.setTextScale(SettingsActivity.this, AppSettings.textScale(SettingsActivity.this) + 0.2f); showSize(); }
        }));
        showSize();

        TextView mh = Ui.text(this, "Reading mode for books you open the first time", 18, true);
        mh.setPadding(0, 24, 0, 0);
        body.addView(mh);
        RadioGroup mg = new RadioGroup(this);
        RadioButton m0 = radio("Document view: one line or paragraph at a time");
        m0.setId(400);
        RadioButton m1 = radio("Reader view: the whole page as flowing text");
        m1.setId(401);
        mg.addView(m0);
        mg.addView(m1);
        mg.check(AppSettings.defaultReaderView(this) ? 401 : 400);
        mg.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup g, int id) {
                AppSettings.setDefaultReaderView(SettingsActivity.this, id == 401);
                status.setText("Saved. Books you already opened keep their own view.");
            }
        });
        body.addView(mg);

        if (TelemetryBackend.AVAILABLE) {
            body.addView(sw("Send anonymous usage counts and crash reports", Telemetry.enabled(this), new CompoundButton.OnCheckedChangeListener() {
                @Override
                public void onCheckedChanged(CompoundButton c, boolean on) {
                    Telemetry.setEnabled(SettingsActivity.this, on);
                    status.setText(on ? "Usage counts and crash reports are on. No names or content are sent." : "Usage counts and crash reports are off.");
                }
            }));
        }
        body = snd;
        body.addView(sw("Volume keys turn pages", rv.getBoolean("volume_keys", false), new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton c, boolean on) { rv.edit().putBoolean("volume_keys", on).apply(); status.setText(on ? "Volume keys will turn pages in the reader." : "Volume keys back to normal."); }
        }));
        body.addView(sw("Page change sound", AppSettings.pageSound(this), new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton c, boolean on) { AppSettings.setPageSound(SettingsActivity.this, on); }
        }));
        body = gen;
        body.addView(sw("Check for updates when QuickSense opens", UpdateActivity.enabled(this), new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton c, boolean on) {
                UpdateActivity.setEnabled(SettingsActivity.this, on);
                if (!on) { status.setText("Update checks are off."); return; }
                updateCheckTurnedOn();
            }
        }));
        body.addView(btn("Check for updates now", 0xFF6A1B9A, new View.OnClickListener() {
            @Override
            public void onClick(View v) { startActivity(new Intent(SettingsActivity.this, UpdateActivity.class)); }
        }));
        body.addView(Ui.text(this, "What opens when a file comes from another app is now in the Preferences tab.", 16, true));

        body = snd;
        soundText = Ui.text(this, "", 16, true);
        body.addView(soundText);
        body.addView(btn("Choose page sound", 0xFF00897B, new View.OnClickListener() {
            @Override
            public void onClick(View v) { startActivity(new Intent(SettingsActivity.this, PageSoundActivity.class)); }
        }));
        body.addView(btn("Choose my own page sound", 0xFF00897B, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("audio/*");
                startActivityForResult(i, REQ_SOUND);
            }
        }));
        body.addView(btn("Use the default page sound", 0xFF546E7A, new View.OnClickListener() {
            @Override
            public void onClick(View v) { AppSettings.customSound(SettingsActivity.this).delete(); showSound(); status.setText("Default page sound restored."); }
        }));
        showSound();
        body.addView(sw("Keep playing when the screen turns off, on unless you turn it off", AppSettings.keepPlaying(this), new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton c, boolean on) {
                AppSettings.setKeepPlaying(SettingsActivity.this, on);
                status.setText(on
                        ? "On. A playing audio file carries on with the screen off, and a notification shows what is playing."
                        : "Off. Playing stops when the screen turns off or you leave the app.");
            }
        }));
        body.addView(Ui.text(this, "This is for audio. A video still stops when you leave it. The notification takes you back to the player.", 16, true));
        body.addView(btn("Clear saved voice samples", 0xFF546E7A, new View.OnClickListener() {
            @Override public void onClick(View v) {
                int n = VoiceSamples.count(SettingsActivity.this);
                VoiceSamples.clear(SettingsActivity.this);
                String msg = n == 0
                        ? "There were no saved voice samples."
                        : "Cleared " + n + (n == 1 ? " saved voice sample." : " saved voice samples.") + " The next preview of each voice is made once again.";
                status.setText(msg);
                status.announceForAccessibility(msg);
            }
        }));
        body.addView(Ui.text(this, "Sarvam AI voices ship with a sample built into the app, so their previews cost nothing and send nothing. Gnani AI and ElevenLabs voices are made once, on the first preview, and then kept on your phone. The phone's own voices are spoken by the engine on this phone, so they cost nothing and are the right voice for that device.", 16, true));

        body = ai;
        head("AI features");
        body.addView(Ui.text(this, "These are ready to use, with no switch to turn on first. The AI option sits inside the feature itself, where you use it.", 18, true));
        body.addView(Ui.text(this, "Warning: when you use one, the text or the picture you choose is sent over the internet to an AI service. Do not use them for private documents. Ask about this document is under More options in the reader. The picture description is what Image Describer gives you, up to " + AiVision.DAILY_CAP + " pictures a day.", 18, true));
        body = gen;
        body.addView(sw("Show page picture first in Document view", AppSettings.pictureFirst(this), new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton c, boolean on) {
                AppSettings.setPictureFirst(SettingsActivity.this, on);
                status.setText(on ? "The PDF page picture comes before the text." : "The page text comes first and the picture after it.");
            }
        }));

        // OCR
        head("Scanned PDFs");
        body.addView(sw("Read scanned pages automatically with OCR, default for new documents", AppSettings.autoOcr(this), new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton c, boolean on) {
                AppSettings.setAutoOcr(SettingsActivity.this, on);
                status.setText(on ? "Scanned pages are read automatically." : "Scanned pages wait for you to press the OCR button.");
            }
        }));
        body.addView(Ui.text(this, "OCR reads Hindi and English together, so there is no language choice. Each PDF can change this in the reader, under More options. Voice, speed and pitch are also in the reader, under More options, then Change voice.", 16, true));

        // converted files
        head("Where converted files are saved");
        RadioGroup fg = new RadioGroup(this);
        String[] fn = {"Downloads folder, in QuickSense", "Documents folder, in QuickSense", "A folder I choose"};
        for (int i = 0; i < 3; i++) {
            RadioButton rb = radio(fn[i]);
            rb.setId(500 + i);
            fg.addView(rb);
        }
        String sm = AppSettings.saveMode(this);
        fg.check("documents".equals(sm) ? 501 : "custom".equals(sm) ? 502 : 500);
        fg.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup g, int id) {
                if (id == 500) { AppSettings.setSave(SettingsActivity.this, "downloads", ""); status.setText("Converted files go to Downloads."); }
                else if (id == 501) { AppSettings.setSave(SettingsActivity.this, "documents", ""); status.setText("Converted files go to Documents."); }
                else {
                    if (!AppSettings.saveTree(SettingsActivity.this).isEmpty()) { AppSettings.setSave(SettingsActivity.this, "custom", AppSettings.saveTree(SettingsActivity.this)); status.setText("Converted files go to your chosen folder."); }
                    else pickFolder();
                }
                showFolder();
            }
        });
        body.addView(fg);
        folderText = Ui.text(this, "", 16, true);
        body.addView(folderText);
        body.addView(btn("Choose folder", 0xFF00897B, new View.OnClickListener() {
            @Override
            public void onClick(View v) { pickFolder(); }
        }));
        showFolder();

        // backup
        head("Library backup");
        body.addView(btn("Back up library", 0xFF1E88E5, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("application/zip");
                i.putExtra(Intent.EXTRA_TITLE, "QuickSense-library-backup.zip");
                startActivityForResult(i, REQ_BACKUP);
            }
        }));
        body.addView(btn("Restore library from backup", 0xFF1E88E5, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                startActivityForResult(i, REQ_RESTORE);
            }
        }));
        body.addView(Ui.text(this, "Restore adds the books from a backup. It never removes or replaces books you already have.", 16, true));

        // translation
        body = tr;
        head("Translation");
        tr.addView(Ui.text(this, "These two languages are used by the Text Translator and by Translate description in the image describer. From is Auto-detect unless you choose a language. To is English unless you change it. Changing them here changes both screens, and changing them in either screen changes here.", 16, true));
        fromLangBtn = Ui.bigButton(this, "", "From language", 0xFF546E7A);
        toLangBtn = Ui.bigButton(this, "", "To language", 0xFF546E7A);
        tr.addView(fromLangBtn);
        tr.addView(toLangBtn);
        fromLangBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickLang(true); }
        });
        toLangBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickLang(false); }
        });
        otherLangBtn = Ui.bigButton(this, "", "Secondary language", 0xFF546E7A);
        tr.addView(otherLangBtn);
        otherLangBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                LangPick.pickSecondary(SettingsActivity.this, new Runnable() {
                    @Override public void run() {
                        refreshLangButtons();
                        status.setText("Secondary language: " + LangStore.name(LangStore.other(SettingsActivity.this)));
                    }
                });
            }
        });
        tr.addView(btn("Swap languages", 0xFF6A1B9A, new View.OnClickListener() {
            @Override public void onClick(View v) {
                LangStore.swapTarget(SettingsActivity.this);
                refreshLangButtons();
                String msg = "Swapped. To is now " + LangStore.name(LangStore.target(SettingsActivity.this))
                        + ", and the secondary language is " + LangStore.name(LangStore.other(SettingsActivity.this)) + ".";
                status.setText(msg);
                status.announceForAccessibility(msg);
            }
        }));
        tr.addView(Ui.text(this, "Swap puts the secondary language into To and puts the old To into secondary, so the same text can be translated the other way with one press. From is not changed.", 16, true));
        refreshLangButtons();

        buildPreferences();

        body = gen;
        if (oneTab) {
            // Only this tab, and no tab row, because this screen is that tab.
            showTab(tabIndex);
            tabRow.setVisibility(View.GONE);
            status.setText(TAB_NAMES[tabIndex] + " settings. Press Navigate up to go back to Settings.");
        } else {
            // This screen is the list of tabs and nothing else: nothing is expanded until one is pressed.
            showTab(-1);
            status.setText("Choose what to change: " + TAB_NAMES[0] + ", " + TAB_NAMES[1] + ", " + TAB_NAMES[2]
                    + " or " + TAB_NAMES[3] + ". Each one opens on its own screen.");
        }
        // Said once, on the screen that replaced the one that reset the preferences.
        String resetDone = null;
        try { resetDone = getIntent() == null ? null : getIntent().getStringExtra("reset_done"); } catch (Throwable ignored) { }
        if (resetDone != null && !resetDone.isEmpty()) {
            getIntent().removeExtra("reset_done");
            status.setText(resetDone);
            status.announceForAccessibility(resetDone);
        }
    }

    /**
     * The Preferences tab: what opens when a file arrives from another app, in three groups. The
     * remembering itself happens in the chooser he already sees, with its tick box; this screen is
     * where he reviews it, changes it, or forgets it.
     */
    private void buildPreferences() {
        body = pref;
        head("Preferences");
        body.addView(Ui.text(this, "What happens when a file comes from another app, such as from a file manager or a chat. The first time, QuickSense asks. Tick Remember my preferences on that list and it stops asking for that kind of file. This is where you see that choice, change it, or forget it.", 16, true));
        preferenceGroup("audio", "Audio preferences", "Audio files, such as a recording someone sends you.");
        preferenceGroup("document", "Document preferences", "Documents: PDF, Word, text, EPUB and PowerPoint.");
        preferenceGroup("image", "Image preferences", "Pictures, such as a photo shared from a chat.");
        head("Reset");
        body.addView(btn("Reset Preferences", 0xFFC62828, new View.OnClickListener() {
            @Override public void onClick(View v) { askResetPreferences(); }
        }));
        body.addView(Ui.text(this, "Puts every setting back to its default, and forgets the file choices remembered here. Your profile and the translation languages are kept.", 16, true));
    }

    /** Asks first, because a reset throws away choices he made on purpose. */
    private void askResetPreferences() {
        new AlertDialog.Builder(this).setTitle("Reset Preferences")
                .setMessage("Every setting goes back to its default, and the file choices remembered here are forgotten. "
                        + "Your profile and the translation languages are kept. Reset now?")
                .setPositiveButton("Reset", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dlg, int w) { doResetPreferences(); }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void doResetPreferences() {
        AppSettings.resetPreferences(this);
        // The other tabs were built with the old values, so the screen is rebuilt from scratch. The
        // sentence below is handed to the new screen through the same intent, which is what recreate keeps.
        getIntent().putExtra("reset_done", "Preferences reset. Every setting is back to its default, and remembered file choices are forgotten. Your profile and translation languages are kept.");
        recreate();
    }

    private void preferenceGroup(final String kind, String title, String what) {
        float d = getResources().getDisplayMetrics().density;
        TextView h = Ui.text(this, title, 20, true);
        h.setAccessibilityHeading(true);
        h.setTypeface(null, android.graphics.Typeface.BOLD);
        h.setPadding(0, Math.round(20 * d), 0, 0);
        body.addView(h);
        body.addView(Ui.text(this, what, 16, true));
        final String target = AppSettings.remembered(this, kind);
        final Switch remember = new Switch(this);
        remember.setText("Remember my preferences");
        remember.setContentDescription("Remember my preferences for " + AppSettings.kindName(kind));
        remember.setTextSize(20);
        remember.setMinHeight(Math.round(56 * d));
        remember.setChecked(!target.isEmpty());
        remember.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton c, boolean on) {
                if (on) {
                    if (AppSettings.remembered(SettingsActivity.this, kind).isEmpty()) {
                        // Nothing to remember yet, so ask which one.
                        remember.setChecked(false);
                        choosePreference(kind);
                        return;
                    }
                    String msg = "Remembered. " + AppSettings.kindName(kind) + " open in " + AppSettings.targetName(AppSettings.remembered(SettingsActivity.this, kind)) + ".";
                    status.setText(msg);
                    status.announceForAccessibility(msg);
                } else {
                    AppSettings.forgetRemembered(SettingsActivity.this, kind);
                    String msg = "Forgotten. " + AppSettings.kindName(kind) + " will ask every time.";
                    status.setText(msg);
                    status.announceForAccessibility(msg);
                }
            }
        });
        body.addView(remember);
        body.addView(btn("Change preferences", 0xFF00695C, new View.OnClickListener() {
            @Override public void onClick(View v) { choosePreference(kind); }
        }));
        body.addView(Ui.text(this, target.isEmpty()
                ? "Now: asks every time."
                : "Now: opens in " + AppSettings.targetName(target) + ".", 16, true));
    }

    /** The list of what this kind of file can open in, with the current choice marked. */
    private void choosePreference(final String kind) {
        final String[] names = preferenceNames(kind);
        final String[] targets = preferenceTargets(kind);
        String current = AppSettings.remembered(this, kind);
        String[] items = new String[names.length];
        for (int i = 0; i < names.length; i++) {
            items[i] = names[i] + (targets[i].equals(current) ? ", chosen" : "");
        }
        new AlertDialog.Builder(this).setTitle("Change preferences")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dlg, int w) {
                        AppSettings.setRemembered(SettingsActivity.this, kind, targets[w]);
                        String msg = "Saved. " + AppSettings.kindName(kind) + " will open in " + names[w] + " from now on.";
                        status.setText(msg);
                        status.announceForAccessibility(msg);
                        pref.removeAllViews();
                        buildPreferences();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static String[] preferenceNames(String kind) {
        if ("audio".equals(kind)) return new String[] {"My Player", "Audio Editor"};
        if ("image".equals(kind)) return new String[] {"AI Image Describer", "Text Reader", "Scanner", "QR Codes"};
        return new String[] {"Document Reader", "Document Analyzer", "Document Converter", "Add to library"};
    }

    private static String[] preferenceTargets(String kind) {
        if ("audio".equals(kind)) return new String[] {"player", "editor"};
        if ("image".equals(kind)) return new String[] {"describer", "textreader", "scanner", "qr"};
        return new String[] {"reader", "analyzer", "converter", "library"};
    }

    /** Opens one tab as its own screen, with Settings left underneath so Navigate up returns to it. */
    private void openTab(int i) {
        Intent in = new Intent(this, SettingsActivity.class);
        in.putExtra("tab", i);
        startActivity(in);
    }

    /** Applies what is on a tab and says so. Every control already saves as it changes; this is the
     *  same apply, run on purpose, so a person can finish a screen with one press. */
    private void saveTab(int i) {
        if (i == 0) { showSize(); showFolder(); }
        else if (i == 1) { refreshLangButtons(); }
        else if (i == 2) { showSound(); }
        String msg = "Saved. Everything on this screen is applied.";
        status.setText(msg);
        status.announceForAccessibility(msg);
    }

    private void showTab(int i) {
        gen.setVisibility(i == 0 ? View.VISIBLE : View.GONE);
        pref.setVisibility(i == 4 ? View.VISIBLE : View.GONE);
        tr.setVisibility(i == 1 ? View.VISIBLE : View.GONE);
        snd.setVisibility(i == 2 ? View.VISIBLE : View.GONE);
        ai.setVisibility(i == 3 ? View.VISIBLE : View.GONE);
        for (int k = 0; k < tabBtns.length; k++) {
            Button b = tabBtns[k];
            if (b == null) continue;
            b.setAlpha(i < 0 || k == i ? 1f : 0.55f);
            b.setContentDescription(TAB_NAMES[k] + " settings" + (i < 0 ? "" : (k == i ? ", showing" : ", press to show")));
        }
        if (status != null && i >= 0) status.setText(TAB_NAMES[i] + " settings.");
    }

    private String fromLangLabel() { return "From language: " + LangStore.name(LangStore.source(this)) + ". Press to change"; }

    private String toLangLabel() { return "To language: " + LangStore.name(LangStore.target(this)) + ". Press to change"; }

    private void refreshLangButtons() {
        if (fromLangBtn == null || toLangBtn == null) return;
        fromLangBtn.setText("From: " + LangStore.name(LangStore.source(this)));
        fromLangBtn.setContentDescription(fromLangLabel());
        toLangBtn.setText("To: " + LangStore.name(LangStore.target(this)));
        toLangBtn.setContentDescription(toLangLabel());
        if (otherLangBtn != null) {
            String o = "Secondary: " + LangStore.name(LangStore.other(this)) + ". Press to change";
            otherLangBtn.setText("Secondary: " + LangStore.name(LangStore.other(this)));
            otherLangBtn.setContentDescription(o);
        }
    }

    private void pickLang(final boolean isFrom) {
        String[] names = LangStore.names(isFrom);
        int cur = isFrom
                ? ("auto".equals(LangStore.source(this)) ? 0 : LangStore.indexOf(LangStore.source(this), true))
                : LangStore.indexOf(LangStore.target(this), false);
        new AlertDialog.Builder(this).setTitle(isFrom ? "From language" : "To language")
                .setSingleChoiceItems(names, cur, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        String code = LangStore.codeAt(which, isFrom);
                        if (isFrom) LangStore.setSource(SettingsActivity.this, code);
                        else LangStore.setTarget(SettingsActivity.this, code);
                        refreshLangButtons();
                        d.dismiss();
                        status.setText((isFrom ? "From language: " : "To language: ") + LangStore.name(code));
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    private void pickFolder() {
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION), REQ_FOLDER);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) {
            if (req == REQ_FOLDER && AppSettings.saveTree(this).isEmpty() && "custom".equals(AppSettings.saveMode(this))) AppSettings.setSave(this, "downloads", "");
            return;
        }
        final Uri uri = data.getData();
        if (req == REQ_FOLDER) {
            try { getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION); } catch (Exception ignored) {}
            AppSettings.setSave(this, "custom", uri.toString());
            showFolder();
            status.setText("Converted files will be saved in the folder you chose.");
        } else if (req == REQ_SOUND) {
            copySound(uri);
        } else if (req == REQ_BACKUP) {
            status.setText("Backing up your library ...");
            new Thread(new Runnable() {
                @Override
                public void run() {
                    String m;
                    try { int n = LibraryBackup.backup(SettingsActivity.this, uri); m = "Backup done. " + n + " book" + (n == 1 ? "" : "s") + " saved."; }
                    catch (Exception e) { m = "The backup failed."; }
                    say(m);
                }
            }).start();
        } else if (req == REQ_RESTORE) {
            status.setText("Restoring ...");
            new Thread(new Runnable() {
                @Override
                public void run() {
                    String m;
                    try { int[] r = LibraryBackup.restore(SettingsActivity.this, uri); m = "Restore done. " + r[0] + " added, " + r[1] + " already in your library."; }
                    catch (Exception e) { m = "That file is not a QuickSense library backup, or it could not be read."; }
                    say(m);
                }
            }).start();
        }
    }

    private void say(final String m) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() { status.setText(m); }
        });
    }

    private void copySound(Uri uri) {
        try {
            InputStream in = getContentResolver().openInputStream(uri);
            if (in == null) throw new Exception();
            File tmp = new File(getFilesDir(), "custom_flip.tmp");
            FileOutputStream fo = new FileOutputStream(tmp);
            byte[] buf = new byte[32768];
            int n;
            long total = 0;
            while ((n = in.read(buf)) > 0) { total += n; if (total > 1024 * 1024) break; fo.write(buf, 0, n); }
            fo.close();
            in.close();
            if (total > 1024 * 1024 || total == 0) {
                tmp.delete();
                status.setText("That sound file is too long. Choose a short sound under 1 megabyte.");
                return;
            }
            File dst = AppSettings.customSound(this);
            dst.delete();
            tmp.renameTo(dst);
            showSound();
            status.setText("Your page sound is saved. It plays when the reader turns a page.");
        } catch (Exception e) {
            status.setText("Could not use that sound file.");
        }
    }

    /** What is remembered for files opened from other apps, and a plain way to forget it. */
    private void showOpenPrefs() {
        final java.util.List<String> kinds = AppSettings.rememberedKinds(this);
        if (kinds.isEmpty()) {
            status.setText("Nothing is remembered. Files opened from other apps will always ask what to do.");
            new AlertDialog.Builder(this).setTitle("Change preference")
                    .setMessage("Nothing is remembered yet. When a file is opened from another app, tick Remember my preferences on that list and QuickSense will stop asking for that kind of file.")
                    .setPositiveButton("Close", null).show();
            return;
        }
        String[] items = new String[kinds.size() + 1];
        for (int i = 0; i < kinds.size(); i++) {
            String k = kinds.get(i);
            items[i] = AppSettings.kindName(k) + ": opens in " + AppSettings.targetName(AppSettings.remembered(this, k)) + ". Press to forget";
        }
        items[kinds.size()] = "Forget all";
        new AlertDialog.Builder(this).setTitle("Change preference").setItems(items, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                if (w == kinds.size()) {
                    for (String k : kinds) AppSettings.forgetRemembered(SettingsActivity.this, k);
                    status.setText("Forgotten. Files opened from other apps will ask what to do again.");
                    return;
                }
                String k = kinds.get(w);
                String was = AppSettings.targetName(AppSettings.remembered(SettingsActivity.this, k));
                AppSettings.forgetRemembered(SettingsActivity.this, k);
                String msg = "Forgotten. " + AppSettings.kindName(k) + " used to open in " + was + ", and will ask again from now on.";
                status.setText(msg);
                status.announceForAccessibility(msg);
            }
        }).setNegativeButton("Close", null).show();
    }

    private void showSound() {
        soundText.setText(AppSettings.customSound(this).exists() ? "Page sound: your own sound" : "Page sound: default");
    }

    private void showFolder() {
        String m = AppSettings.saveMode(this);
        folderText.setText("Converted files go to: " + ("custom".equals(m) ? "the folder you chose" : "documents".equals(m) ? "Documents, in QuickSense" : "Downloads, in QuickSense"));
    }

    private void showSize() {
        sizeText.setText("Reading text size: " + Math.round(AppSettings.textScale(this) * 100) + " percent");
    }

    private void head(String t) {
        TextView v = Ui.text(this, t, 24, true);
        v.setTypeface(null, android.graphics.Typeface.BOLD);
        float d = getResources().getDisplayMetrics().density;
        v.setPadding(0, Math.round(22 * d), 0, Math.round(6 * d));
        v.setAccessibilityHeading(true);
        body.addView(v);
    }

    private Button btn(String label, int color, View.OnClickListener l) {
        Button x = Ui.bigButton(this, label, label, color);
        x.setOnClickListener(l);
        return x;
    }

    private Switch sw(String label, boolean on, CompoundButton.OnCheckedChangeListener l) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextSize(20);
        s.setChecked(on);
        s.setMinHeight(Math.round(56 * getResources().getDisplayMetrics().density));
        s.setOnCheckedChangeListener(l);
        return s;
    }

    private RadioButton radio(String label) {
        RadioButton rb = new RadioButton(this);
        rb.setText(label);
        rb.setTextSize(20);
        rb.setMinHeight(Math.round(56 * getResources().getDisplayMetrics().density));
        return rb;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
    }

    /** The app's own language: the phone's own, English, or Hindi. */
    private void askLanguage() {
        final String[] names = new String[Strings.CODES.length];
        for (int i = 0; i < names.length; i++) names[i] = Strings.nameFor(Strings.CODES[i]);
        int at = 0;
        for (int i = 0; i < Strings.CODES.length; i++) if (Strings.CODES[i].equals(Strings.chosen(this))) at = i;
        new AlertDialog.Builder(this).setTitle("App language")
                .setMessage("This changes the words of the app itself. Documents are read as they are, in their own language.")
                .setSingleChoiceItems(names, at, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        Strings.set(SettingsActivity.this, Strings.CODES[which]);
                        d.dismiss();
                        recreate();
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }
}
