package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.DialogInterface;
import android.content.Intent;
import android.database.Cursor;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** Audio Editor: convert, trim or change the speed of an audio file. Everything happens on the phone. */
public class AudioEditorActivity extends Activity {
    private static final int REQ_PICK = 61;
    private static final long MAX_MS = 40L * 60 * 1000;

    private LinearLayout tools, outBox;
    private TextView status, info;
    private AudioIn src;
    private File workWav;
    private volatile boolean working;
    private volatile int token;
    private File result;
    private MediaPlayer player;
    private Button playBtn;
    private File playingFile;
    private boolean previewing;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable stopPlayerTask = new Runnable() {
        @Override public void run() { stopPlayer(); }
    };

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, "Audio Editor",
                "Convert an audio file to another format, keep only a part of it, or make it faster or slower. "
                        + "The format is recognised from the file itself. Everything happens on your phone, nothing is sent anywhere.");
        Button pick = Ui.bigButton(this, "Choose audio file", "Choose an audio file from your phone", 0xFF00897B);
        body.addView(pick);
        info = Ui.text(this, "", 18, true);
        body.addView(info);
        status = Ui.text(this, "Choose an audio file to start.", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);

        tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.VERTICAL);
        tools.setVisibility(View.GONE);
        body.addView(tools);
        Button conv = Ui.bigButton(this, "Convert", "Convert to another format", 0xFF1E88E5);
        Button trim = Ui.bigButton(this, "Trim", "Trim, keep only a part of the file", 0xFF6A1B9A);
        Button spd = Ui.bigButton(this, "Speed", "Change the speed and keep the voices natural", 0xFFEF6C00);
        tools.addView(conv);
        tools.addView(trim);
        tools.addView(spd);

        outBox = new LinearLayout(this);
        outBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(outBox);

        pick.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickFile(); }
        });
        // Opened from another app, or from the "what would you like to do" list.
        String extra = getIntent() == null ? null : getIntent().getStringExtra("uri");
        if (extra != null && !extra.isEmpty()) openUri(Uri.parse(extra), getIntent().getStringExtra("name"));
        else if (getIntent() != null && Intent.ACTION_VIEW.equals(getIntent().getAction()) && getIntent().getData() != null) openUri(getIntent().getData(), null);
        conv.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { chooseFormat(); }
        });
        trim.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { askTrim(); }
        });
        spd.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { chooseSpeed(); }
        });
    }

    private void pickFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("audio/*");
        startActivityForResult(i, REQ_PICK);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_PICK || res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        String name = null;
        try {
            Cursor c = getContentResolver().query(uri, null, null, null, null);
            if (c != null) {
                int ix = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (c.moveToFirst() && ix >= 0) name = c.getString(ix);
                c.close();
            }
        } catch (Exception ignored) { }
        openUri(uri, name);
    }

    /** Reads one audio file into the editor. Called from the picker and from an incoming file. */
    private void openUri(final Uri uri, final String name) {
        closeFile();
        final String nm = name;
        final int my = ++token;
        working = true;
        status.setText("Reading the file ...");
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final AudioIn a = AudioIn.open(AudioEditorActivity.this, uri, nm);
                    if (my != token) { a.delete(); return; }
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (my != token) return;
                            working = false;
                            src = a;
                            info.setText("Chosen: " + a.name + ". " + a.describe());
                            status.setText("Choose Convert, Trim or Speed.");
                            tools.setVisibility(View.VISIBLE);
                            info.announceForAccessibility("Chosen " + a.name + ". " + a.describe());
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (my != token) return;
                            working = false;
                            status.setText("Sorry, this file could not be opened. It may not be an audio file this phone can read.");
                        }
                    });
                }
            }
        }).start();
    }

    // ---------- convert ----------

    private void chooseFormat() {
        if (!ready()) return;
        // The file's own format is never offered: it already is that.
        java.util.List<String> labels = new java.util.ArrayList<String>();
        final java.util.List<String> exts = new java.util.ArrayList<String>();
        if (!"wav".equals(src.ext)) { labels.add("WAV, full quality, large file"); exts.add("wav"); }
        if (!"m4a".equals(src.ext)) { labels.add("M4A, small file"); exts.add("m4a"); }
        if (!"mp3".equals(src.ext)) { labels.add("MP3, works everywhere"); exts.add("mp3"); }
        if (labels.isEmpty()) {
            status.setText("This file is already in the only format QuickSense can write. Use Trim or Speed instead.");
            status.announceForAccessibility("Nothing to convert to");
            return;
        }
        new AlertDialog.Builder(this).setTitle("Convert to").setItems(labels.toArray(new String[0]), new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) { doConvert(exts.get(w)); }
        }).setNegativeButton("Cancel", null).show();
    }

    private void doConvert(final String target) {
        final int my = ++token;
        startWork("Converting to " + target.toUpperCase(java.util.Locale.US) + " ...");
        new Thread(new Runnable() {
            @Override public void run() {
                File wav = null;
                try {
                    long t0 = android.os.SystemClock.uptimeMillis();
                    wav = ensureWav(my);
                    if (wav == null) return;
                    long t1 = android.os.SystemClock.uptimeMillis();
                    File out = new File(shareDir(), src.baseName() + "." + target);
                    post(my, "Writing the " + target.toUpperCase(java.util.Locale.US) + " file ...");
                    WavOps.encode(wav, src.rate, src.channels, target, out, null);
                    long t2 = android.os.SystemClock.uptimeMillis();
                    finish(my, out, target, durationOf(wav), timing(t0, t1, t2));
                } catch (Throwable e) {
                    fail(my, "The conversion failed. Please try another file.");
                }
            }
        }).start();
    }

    // ---------- trim ----------

    private void askTrim() {
        if (!ready()) return;
        final EditText from = new EditText(this);
        from.setHint("Start, like 1:20");
        from.setContentDescription("Start time, minutes and seconds, like 1 colon 20");
        from.setInputType(InputType.TYPE_CLASS_TEXT);
        from.setTextSize(20);
        final EditText to = new EditText(this);
        to.setHint("End, like 2:05");
        to.setContentDescription("End time, minutes and seconds, like 2 colon 5");
        to.setInputType(InputType.TYPE_CLASS_TEXT);
        to.setTextSize(20);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(12 * getResources().getDisplayMetrics().density);
        col.setPadding(pad, pad, pad, pad);
        col.addView(Ui.text(this, "The file is " + RecTools.clock(src.durationMs) + " long. Leave End empty to keep the rest of the file.", 16, false));
        col.addView(from);
        col.addView(to);
        new AlertDialog.Builder(this).setTitle("Trim").setView(col)
                .setPositiveButton("Trim and save", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        long a = parseTime(from.getText().toString());
                        long b = parseTime(to.getText().toString());
                        if (a < 0 || (b > 0 && b <= a)) {
                            status.setText("Please give a start time, and an end time after it, like 1:20 and 2:05.");
                            return;
                        }
                        doTrim(a, b);
                    }
                })
                .setNeutralButton(previewing ? "Stop playing" : "Play the part", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        if (previewing) { stopPlayer(); status.setText("Stopped."); return; }
                        long a = parseTime(from.getText().toString());
                        long b = parseTime(to.getText().toString());
                        if (a < 0) { status.setText("Please give a start time first, like 1:20."); return; }
                        preview(a, b);
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    /** Accepts 1:20, 0:05, or plain seconds. Returns -1 when it cannot be read. */
    static long parseTime(String s) {
        if (s == null) return -1;
        s = s.trim().replace(',', ':').replace('.', ':');
        if (s.isEmpty()) return -1;
        try {
            String[] p = s.split(":");
            if (p.length == 1) return Math.max(0, Math.round(Double.parseDouble(p[0].trim()) * 1000));
            if (p.length == 2) {
                long m = Long.parseLong(p[0].trim());
                double sec = Double.parseDouble(p[1].trim());
                return Math.max(0, m * 60000L + Math.round(sec * 1000));
            }
            if (p.length == 3) {
                long h = Long.parseLong(p[0].trim());
                long m = Long.parseLong(p[1].trim());
                double sec = Double.parseDouble(p[2].trim());
                return Math.max(0, h * 3600000L + m * 60000L + Math.round(sec * 1000));
            }
        } catch (Exception ignored) { }
        return -1;
    }

    private void doTrim(final long startMs, final long endMs) {
        final int my = ++token;
        startWork("Trimming ...");
        new Thread(new Runnable() {
            @Override public void run() {
                File cut = null;
                try {
                    long t0 = android.os.SystemClock.uptimeMillis();
                    File wav = ensureWav(my);
                    if (wav == null) return;
                    long end = endMs <= 0 ? durationOf(wav) : endMs;
                    if (end > durationOf(wav)) end = durationOf(wav);
                    cut = new File(getCacheDir(), "trimmed.wav");
                    post(my, "Cutting the part ...");
                    long t1 = android.os.SystemClock.uptimeMillis();
                    WavOps.trim(wav, src.rate, src.channels, startMs, end, cut);
                    String target = sameFormat();
                    File out = new File(shareDir(), src.baseName() + "-trim." + target);
                    post(my, "Writing the " + target.toUpperCase(java.util.Locale.US) + " file ...");
                    WavOps.encode(cut, src.rate, src.channels, target, out, null);
                    long t2 = android.os.SystemClock.uptimeMillis();
                    finish(my, out, target, end - startMs, timing(t0, t1, t2));
                } catch (Throwable e) {
                    fail(my, "The trim failed. Check the times and try again.");
                } finally {
                    if (cut != null) cut.delete();
                }
            }
        }).start();
    }

    // ---------- speed ----------

    private void chooseSpeed() {
        if (!ready()) return;
        final String[] labels = {"Half speed, 0.5 times", "Slower, 0.75 times", "Faster, 1.25 times", "One and a half times, 1.5", "Double speed, 2 times"};
        final double[] vals = {0.5, 0.75, 1.25, 1.5, 2.0};
        new AlertDialog.Builder(this).setTitle("Speed").setItems(labels, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) { doSpeed(vals[w]); }
        }).setNegativeButton("Cancel", null).show();
    }

    private void doSpeed(final double factor) {
        final int my = ++token;
        startWork("Changing the speed ...");
        new Thread(new Runnable() {
            @Override public void run() {
                File made = null;
                try {
                    long t0 = android.os.SystemClock.uptimeMillis();
                    File wav = ensureWav(my);
                    if (wav == null) return;
                    made = new File(getCacheDir(), "speed.wav");
                    post(my, "Changing the speed ...");
                    long t1 = android.os.SystemClock.uptimeMillis();
                    WavOps.speed(wav, src.rate, src.channels, factor, made, new WavOps.Progress() {
                        @Override public void percent(int p) { post(my, "Changing the speed, " + p + " percent ..."); }
                    });
                    long t2 = android.os.SystemClock.uptimeMillis();
                    String target = sameFormat();
                    File out = new File(shareDir(), src.baseName() + "-" + factor + "x." + target);
                    post(my, "Writing the " + target.toUpperCase(java.util.Locale.US) + " file ...");
                    WavOps.encode(made, src.rate, src.channels, target, out, null);
                    long t3 = android.os.SystemClock.uptimeMillis();
                    finish(my, out, target, durationOf(made), timing(t0, t2, t3));
                } catch (Throwable e) {
                    fail(my, "The speed change failed. Please try another file.");
                } finally {
                    if (made != null) made.delete();
                }
            }
        }).start();
    }

    // ---------- shared ----------

    private boolean ready() {
        if (working) { status.setText("Please wait, the last job is still running."); return false; }
        if (src == null) { status.setText("Choose an audio file first."); return false; }
        if (src.durationMs > MAX_MS) {
            status.setText("This file is longer than 40 minutes, which is too long for this phone. Try a shorter file.");
            return false;
        }
        return true;
    }

    private void startWork(String msg) {
        working = true;
        tools.setEnabled(false);
        setToolsEnabled(false);
        outBox.removeAllViews();
        result = null;
        status.setText(msg);
        status.announceForAccessibility(msg);
    }

    private void setToolsEnabled(boolean on) {
        for (int i = 0; i < tools.getChildCount(); i++) tools.getChildAt(i).setEnabled(on);
    }

    /** The decoded sound of the chosen file, made once and reused. */
    private File ensureWav(final int my) throws Exception {
        if (workWav != null && workWav.exists()) return workWav;
        post(my, "Reading the sound ...");
        File wav = new File(getCacheDir(), "work.wav");
        src.decodeToWav(wav, new AudioIn.Progress() {
            @Override public void percent(int p) { post(my, "Reading the sound, " + p + " percent ..."); }
        });
        workWav = wav;
        return wav;
    }

    private String sameFormat() {
        if ("wav".equals(src.ext) || "mp3".equals(src.ext) || "m4a".equals(src.ext)) return src.ext;
        return "wav";
    }

    private long durationOf(File wav) {
        long data = WavUtil.dataLength(wav);
        long perMs = (long) src.rate * Math.max(1, src.channels) * 2 / 1000;
        return perMs <= 0 ? 0 : data / perMs;
    }

    private File shareDir() {
        File d = new File(getCacheDir(), "share");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private void post(final int my, final String msg) {
        runOnUiThread(new Runnable() {
            @Override public void run() {
                if (my != token) return;
                status.setText(msg);
            }
        });
    }

    private void fail(final int my, final String msg) {
        runOnUiThread(new Runnable() {
            @Override public void run() {
                if (my != token) return;
                working = false;
                setToolsEnabled(true);
                status.setText(msg);
                status.announceForAccessibility(msg);
            }
        });
    }

    /** Plain seconds, so he can see where the time went. */
    private static String timing(long t0, long t1, long t2) {
        long read = Math.max(0, (t1 - t0) / 1000);
        long write = Math.max(0, (t2 - t1) / 1000);
        return " Read in " + read + " seconds, wrote the file in " + write + " seconds.";
    }

    private void finish(final int my, final File out, final String target, final long ms, final String note) {
        runOnUiThread(new Runnable() {
            @Override public void run() {
                if (my != token) return;
                working = false;
                setToolsEnabled(true);
                result = out;
                final String msg = "Done. " + out.getName() + ", " + sizeText(out.length())
                        + (ms > 0 ? ", " + RecTools.clock(ms) + " long" : "") + "." + note;
                status.setText(msg);
                status.announceForAccessibility(msg);
                outBox.removeAllViews();
                playBtn = Ui.bigButton(AudioEditorActivity.this, "Play", "Play the new file", 0xFF00897B);
                Button play = playBtn;
                Button share = Ui.bigButton(AudioEditorActivity.this, "Share", "Share the new file", 0xFF546E7A);
                Button save = Ui.bigButton(AudioEditorActivity.this, "Save to Downloads", "Save the new file to your Downloads folder", 0xFF1E88E5);
                outBox.addView(play);
                outBox.addView(share);
                outBox.addView(save);
                play.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { togglePlay(out); }
                });
                share.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { shareFile(out, target); }
                });
                save.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { saveToDownloads(out, target); }
                });
            }
        });
    }

    private static String sizeText(long b) {
        if (b < 1024) return b + " bytes";
        if (b < 1024 * 1024) return Math.round(b / 1024.0) + " kilobytes";
        return String.format(java.util.Locale.US, "%.1f megabytes", b / 1048576.0);
    }

    private static String mimeFor(String ext) {
        if ("mp3".equals(ext)) return "audio/mpeg";
        if ("m4a".equals(ext)) return "audio/mp4";
        if ("wav".equals(ext)) return "audio/wav";
        return "audio/*";
    }

    private void shareFile(File f, String ext) {
        try {
            Uri u = FileProvider.getUriForFile(this, "com.quicksense.reader.fileprovider", f);
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType(mimeFor(ext));
            i.putExtra(Intent.EXTRA_STREAM, u);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, "Share " + f.getName()));
        } catch (Exception e) {
            status.setText("Could not share the file.");
        }
    }

    private void saveToDownloads(File f, String ext) {
        String mime = mimeFor(ext);
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.MediaColumns.DISPLAY_NAME, f.getName());
                cv.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                cv.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/QuickSense");
                Uri u = getContentResolver().insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cv);
                if (u != null) {
                    OutputStream os = getContentResolver().openOutputStream(u);
                    InputStream in = new FileInputStream(f);
                    byte[] buf = new byte[1048576];
                    int n;
                    while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                    in.close();
                    os.close();
                    status.setText("Saved in your Music folder, in the QuickSense folder.");
                    return;
                }
            }
            File dir = getExternalFilesDir(Environment.DIRECTORY_MUSIC);
            if (dir == null) dir = getFilesDir();
            File to = new File(dir, f.getName());
            WavOps.copy(f, to);
            status.setText("Saved as " + to.getAbsolutePath());
        } catch (Exception e) {
            status.setText("Could not save the file. Use Share to keep it.");
        }
    }

    /** One button that plays and pauses, the way every other player in the app already works. */
    private void togglePlay(final File f) {
        if (player != null && f.equals(playingFile)) {
            if (player.isPlaying()) {
                player.pause();
                setPlayLabel("Play", "Play the new file");
                status.setText("Paused. Press Play to carry on.");
            } else {
                player.start();
                setPlayLabel("Pause", "Pause the new file");
                status.setText("Playing " + f.getName() + ".");
            }
            return;
        }
        stopPlayer();
        try {
            player = new MediaPlayer();
            player.setDataSource(f.getAbsolutePath());
            player.prepare();
            player.start();
            playingFile = f;
            setPlayLabel("Pause", "Pause the new file");
            status.setText("Playing " + f.getName() + ".");
            player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(MediaPlayer mp) { stopPlayer(); status.setText("Finished playing."); }
            });
        } catch (Exception e) {
            status.setText("Could not play the file.");
        }
    }

    private void setPlayLabel(String label, String desc) {
        if (playBtn == null) return;
        playBtn.setText(label);
        playBtn.setContentDescription(desc);
    }

    private void preview(final long startMs, final long endMs) {
        final int my = token;
        if (working) { status.setText("Please wait, the last job is still running."); return; }
        working = true;
        setToolsEnabled(false);
        status.setText("Getting the sound ready to play ...");
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final File wav = ensureWav(my);
                    if (wav == null || my != token) return;
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (my != token) return;
                            working = false;
                            setToolsEnabled(true);
                            stopPlayer();
                            try {
                                player = new MediaPlayer();
                                player.setDataSource(wav.getAbsolutePath());
                                player.prepare();
                                player.seekTo((int) startMs);
                                player.start();
                                previewing = true;
                                final long len = (endMs > startMs ? endMs : durationOf(wav)) - startMs;
                                ui.postDelayed(stopPlayerTask, Math.max(500, len));
                                status.setText("Playing the part. Press Trim again to save it, or the same button to stop.");
                            } catch (Exception e) {
                                status.setText("Could not play the part.");
                            }
                        }
                    });
                } catch (Exception e) {
                    fail(my, "Could not prepare the preview.");
                }
            }
        }).start();
    }

    private void stopPlayer() {
        ui.removeCallbacks(stopPlayerTask);
        if (player != null) {
            try { player.stop(); } catch (Exception ignored) { }
            try { player.release(); } catch (Exception ignored) { }
            player = null;
        }
        playingFile = null;
        previewing = false;
        setPlayLabel("Play", "Play the new file");
    }

    private void closeFile() {
        stopPlayer();
        token++;
        working = false;
        if (workWav != null) { workWav.delete(); workWav = null; }
        if (src != null) { src.delete(); src = null; }
        tools.setVisibility(View.GONE);
        setToolsEnabled(true);
        outBox.removeAllViews();
        result = null;
        info.setText("");
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopPlayer();
        token++;
        if (workWav != null) workWav.delete();
        if (src != null) src.delete();
    }
}
