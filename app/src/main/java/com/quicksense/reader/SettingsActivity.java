package com.quicksense.reader;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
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
    private static final int REQ_SOUND = 51, REQ_FOLDER = 52, REQ_BACKUP = 53, REQ_RESTORE = 54;
    private TextToSpeech tts;
    private boolean ttsReady;
    private TextView rateText, pitchText, sizeText, status, folderText, soundText;
    private LinearLayout body;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        body = Ui.page(this, "Settings", "Theme, reading, voice and files.");
        status = Ui.text(this, "", 16, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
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

        body.addView(sw("Volume keys turn pages", rv.getBoolean("volume_keys", false), new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton c, boolean on) { rv.edit().putBoolean("volume_keys", on).apply(); status.setText(on ? "Volume keys will turn pages in the reader." : "Volume keys back to normal."); }
        }));
        body.addView(sw("Page change sound", AppSettings.pageSound(this), new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton c, boolean on) { AppSettings.setPageSound(SettingsActivity.this, on); }
        }));
        soundText = Ui.text(this, "", 16, true);
        body.addView(soundText);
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

        // OCR
        head("Scanned PDFs");
        body.addView(sw("Read scanned pages automatically with OCR", AppSettings.autoOcr(this), new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton c, boolean on) {
                AppSettings.setAutoOcr(SettingsActivity.this, on);
                status.setText(on ? "Scanned pages are read automatically." : "Scanned pages wait for you to press the OCR button.");
            }
        }));
        body.addView(Ui.text(this, "OCR reads Hindi and English together, so there is no language choice.", 16, true));

        // voice
        head("Read aloud voice engine");
        RadioGroup eg = new RadioGroup(this);
        final List<AppSettings.Engine> engines = AppSettings.installedEngines(this);
        RadioButton def = radio("Phone default");
        def.setId(200);
        eg.addView(def);
        String cur = AppSettings.engine(this);
        int checked = 200;
        for (int i = 0; i < engines.size(); i++) {
            RadioButton rb = radio(engines.get(i).label);
            rb.setId(201 + i);
            eg.addView(rb);
            if (engines.get(i).pkg.equals(cur)) checked = 201 + i;
        }
        eg.check(checked);
        eg.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup g, int id) {
                AppSettings.setEngine(SettingsActivity.this, id == 200 ? "" : engines.get(id - 201).pkg);
                status.setText("Voice engine changed. Press Test voice to hear it.");
                restartTts();
            }
        });
        body.addView(eg);
        if (engines.isEmpty()) body.addView(Ui.text(this, "No other voice engines were found. The phone default is used.", 16, true));

        rateText = Ui.text(this, "", 18, true);
        rateText.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(rateText);
        body.addView(btn("Slower", 0xFF546E7A, new View.OnClickListener() {
            @Override
            public void onClick(View v) { AppSettings.setRate(SettingsActivity.this, AppSettings.rate(SettingsActivity.this) - AppSettings.RATE_STEP); showVoice(); }
        }));
        body.addView(btn("Faster", 0xFF546E7A, new View.OnClickListener() {
            @Override
            public void onClick(View v) { AppSettings.setRate(SettingsActivity.this, AppSettings.rate(SettingsActivity.this) + AppSettings.RATE_STEP); showVoice(); }
        }));
        pitchText = Ui.text(this, "", 18, true);
        pitchText.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(pitchText);
        body.addView(btn("Lower pitch", 0xFF546E7A, new View.OnClickListener() {
            @Override
            public void onClick(View v) { AppSettings.setPitch(SettingsActivity.this, AppSettings.pitch(SettingsActivity.this) - 0.25f); showVoice(); }
        }));
        body.addView(btn("Higher pitch", 0xFF546E7A, new View.OnClickListener() {
            @Override
            public void onClick(View v) { AppSettings.setPitch(SettingsActivity.this, AppSettings.pitch(SettingsActivity.this) + 0.25f); showVoice(); }
        }));
        showVoice();
        body.addView(btn("Test voice", 0xFF00897B, new View.OnClickListener() {
            @Override
            public void onClick(View v) { speakTest(); }
        }));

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
        body.addView(status);
        restartTts();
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

    private void showVoice() {
        rateText.setText("Speech speed: " + String.format(Locale.US, "%.2f", AppSettings.rate(this)) + " times normal");
        pitchText.setText("Pitch: " + String.format(Locale.US, "%.2f", AppSettings.pitch(this)) + " times normal");
        if (ttsReady) { tts.setSpeechRate(AppSettings.rate(this)); tts.setPitch(AppSettings.pitch(this)); }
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

    private void restartTts() {
        ttsReady = false;
        if (tts != null) { tts.stop(); tts.shutdown(); }
        tts = AppSettings.newTts(this, new TextToSpeech.OnInitListener() {
            @Override
            public void onInit(int st) { ttsReady = st == TextToSpeech.SUCCESS; }
        });
    }

    private void speakTest() {
        if (!ttsReady) {
            status.setText("The voice engine is not ready yet. Try again in a moment.");
            return;
        }
        tts.setLanguage(Locale.getDefault());
        tts.setSpeechRate(AppSettings.rate(this));
        tts.setPitch(AppSettings.pitch(this));
        tts.speak("This is how Read aloud sounds in QuickSense.", TextToSpeech.QUEUE_FLUSH, null, "test");
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (tts != null) { tts.stop(); tts.shutdown(); }
    }
}
