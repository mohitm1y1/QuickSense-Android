package com.quicksense.reader;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Voice Recorder: recent recordings, a Record button and Settings. With "all" it lists every recording. */
public class RecorderActivity extends Activity {
    private static final int REQ_MIC = 101, REQ_SAVE = 102;
    private final Handler main = new Handler(Looper.getMainLooper());
    private LinearLayout permBox, listBox;
    private TextView status;
    private MediaPlayer player;
    private String playingKey = "";
    private boolean all;
    private Draft pendingSave;
    // choices for the recording being set up
    private String cTitle, cFmt, cMode;
    private int cRate, cCh;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        all = getIntent().getBooleanExtra("all", false);
        LinearLayout body = Ui.page(this, all ? "All recordings" : "Voice Recorder",
                all ? "Every recording you made. Press a recording to play or stop it. Each one has a More options button."
                    : "Record from the microphone, or the sound playing inside the phone on Android 10 and newer. "
                    + "Press Record at the bottom, then answer the questions. Your recent recordings are listed below. "
                    + "Press one to play it. Press its More options button to append, trim, rename, save to a folder, share or delete it. "
                    + "Settings lets you choose defaults so you are not asked each time.", false, true);
        permBox = new LinearLayout(this);
        permBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(permBox);
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        TextView h = Ui.text(this, all ? "Recordings" : "Recent recordings", 24, true);
        h.setAccessibilityHeading(true);
        h.setTypeface(null, android.graphics.Typeface.BOLD);
        body.addView(h);
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(listBox);
        if (!all) {
            Button viewAll = Ui.bigButton(this, "View all recordings", "View all recordings", 0xFF455A64);
            body.addView(viewAll);
            viewAll.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { startActivity(new Intent(RecorderActivity.this, RecorderActivity.class).putExtra("all", true)); }
            });
            Button set = Ui.bigButton(this, "Settings", "Recorder settings", 0xFF8E24AA);
            body.addView(set);
            set.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { startActivity(new Intent(RecorderActivity.this, RecorderSettingsActivity.class)); }
            });
        }
        // Record sits just above Back and Help at the bottom.
        android.view.ViewGroup c = (android.view.ViewGroup) findViewById(android.R.id.content);
        android.view.View root = c.getChildAt(0);
        c.removeView(root);
        LinearLayout w = new LinearLayout(this);
        w.setOrientation(LinearLayout.VERTICAL);
        w.addView(root, new LinearLayout.LayoutParams(-1, 0, 1f));
        if (!all) {
            Button rec = Ui.bigButton(this, "Record", "Record", 0xFFC62828);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) rec.getLayoutParams();
            int m = Math.round(16 * getResources().getDisplayMetrics().density);
            lp.setMargins(m, 8, m, 0);
            w.addView(rec);
            rec.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { recordPressed(); } });
        }
        w.addView(Ui.bar(this, true));
        c.addView(w);
        // drafts left "recording" by a stopped app are interrupted
        if (!RecordService.running) for (Draft d : Draft.all(this)) if (d.status.equals("recording")) { d.repairAll(); d.touch("interrupted"); }
        if (!hasMic()) askMic();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshList();
    }

    // ---- list
    private void refreshList() {
        listBox.removeAllViews();
        List<Draft> ds = Draft.all(this);
        java.util.Collections.sort(ds, new java.util.Comparator<Draft>() {
            @Override public int compare(Draft a, Draft b2) { return Long.compare(b2.updated, a.updated); }
        });
        int n = 0;
        for (final Draft d : ds) {
            if (d.segments().isEmpty()) continue;
            if (!all && n >= 5) break;
            n++;
            boolean live = RecordService.running && d.id.equals(RecordService.draftId);
            String label = d.name + ", " + RecTools.dur(live ? RecordService.elapsed() : d.durationMs()) + ", " + RecTools.when(d.updated) + (live ? ", recording now" : "");
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            Button play = Ui.bigButton(this, label, label + ". Press to play or stop", 0xFF455A64);
            play.setTextSize(17);
            LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            l1.setMargins(0, 10, 6, 4);
            play.setLayoutParams(l1);
            Button more = Ui.bigButton(this, "More options", "More options for " + d.name, 0xFF6D4C41);
            more.setTextSize(16);
            LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            l2.setMargins(0, 10, 0, 4);
            more.setLayoutParams(l2);
            row.addView(play);
            row.addView(more);
            listBox.addView(row);
            play.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { togglePlay(d); } });
            more.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { actions(d); } });
        }
        if (n == 0) listBox.addView(Ui.text(this, "No recordings yet. Press Record to make one.", 18, true));
    }

    private void actions(final Draft d) {
        if (RecordService.running && d.id.equals(RecordService.draftId)) { status.setText("This recording is in progress. Open the recording screen to stop it."); return; }
        final boolean playing = playingKey.equals(d.id);
        String[] items = {playing ? "Stop playing" : "Play", "Append", "Trim", "Rename", "Save to folder", "Share", "Delete"};
        new AlertDialog.Builder(this).setTitle(d.name).setItems(items, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface x, int w) {
                if (w == 0) togglePlay(d);
                else if (w == 1) append(d);
                else if (w == 2) trimDialog(d);
                else if (w == 3) rename(d);
                else if (w == 4) saveToFolder(d);
                else if (w == 5) share(d);
                else confirmDelete(d);
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private void append(Draft d) {
        if (RecordService.running) { status.setText("Stop the current recording first."); return; }
        if (!hasMic()) { askMic(); status.setText("Allow the microphone first."); return; }
        stopPlay();
        startActivity(new Intent(this, RecordScreenActivity.class).putExtra("draft", d.id));
    }

    private void togglePlay(final Draft d) {
        if (RecordService.running && d.id.equals(RecordService.draftId)) { status.setText("This recording is in progress."); return; }
        if (playingKey.equals(d.id)) { stopPlay(); status.setText("Stopped."); return; }
        stopPlay();
        final File tmp = new File(getCacheDir(), "preview.wav");
        status.setText("Preparing to play.");
        new Thread(new Runnable() {
            @Override public void run() {
                boolean ok = true;
                try { d.repairAll(); WavUtil.writeWav(d.segments(), d.rate, d.channels, tmp); } catch (Throwable e) { ok = false; }
                final boolean fok = ok;
                main.post(new Runnable() {
                    @Override public void run() {
                        if (isDestroyed()) return;
                        if (!fok) { status.setText("It could not be played."); return; }
                        try {
                            player = new MediaPlayer();
                            player.setDataSource(tmp.getAbsolutePath());
                            player.prepare();
                            player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                                @Override public void onCompletion(MediaPlayer m) { stopPlay(); status.setText("Finished playing."); }
                            });
                            player.start();
                            playingKey = d.id;
                            status.setText("Playing " + d.name + ". Press it again to stop.");
                        } catch (Exception e) { stopPlay(); status.setText("It could not be played."); }
                    }
                });
            }
        }).start();
    }

    private void stopPlay() {
        if (player != null) { try { player.stop(); } catch (Exception ignored) {} player.release(); player = null; }
        playingKey = "";
    }

    private FrameLayout boxOf(View... v) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        for (View x : v) col.addView(x);
        FrameLayout box = new FrameLayout(this);
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(col);
        return box;
    }

    private void rename(final Draft d) {
        final EditText in = new EditText(this);
        in.setText(d.name);
        in.setSelectAllOnFocus(true);
        in.setContentDescription("Recording name, edit box");
        new AlertDialog.Builder(this).setTitle("Rename").setView(boxOf(in)).setPositiveButton("OK", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface x, int w) {
                String n = RecTools.safeName(in.getText().toString());
                if (n.isEmpty()) { status.setText("The name was empty, so it was not changed."); return; }
                d.name = n;
                d.touch(d.status);
                status.setText("Renamed to " + n + ".");
                refreshList();
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private void confirmDelete(final Draft d) {
        new AlertDialog.Builder(this).setTitle("Delete").setMessage("This permanently removes " + d.name + " from QuickSense. A copy you saved in Music or a folder stays there. It cannot be undone.")
                .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface x, int w) {
                        stopPlay();
                        d.deleteAll();
                        status.setText("Deleted.");
                        refreshList();
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    private void trimDialog(final Draft d) {
        final long total = d.durationMs();
        final EditText from = new EditText(this), to = new EditText(this);
        from.setHint("Start, in seconds");
        from.setContentDescription("Start, in seconds, edit box");
        from.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        from.setText("0");
        to.setHint("End, in seconds");
        to.setContentDescription("End, in seconds, edit box");
        to.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        to.setText(String.valueOf(total / 1000));
        TextView info = Ui.text(this, "Keep only the part between start and end. The recording is " + RecTools.dur(total) + " long. This changes the recording.", 16, true);
        new AlertDialog.Builder(this).setTitle("Trim").setView(boxOf(info, from, to)).setPositiveButton("OK", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface x, int w) {
                long a, b2;
                try { a = Long.parseLong(from.getText().toString().trim()) * 1000; b2 = Long.parseLong(to.getText().toString().trim()) * 1000; }
                catch (Exception e) { status.setText("Type whole numbers of seconds."); return; }
                if (b2 > total) b2 = total;
                if (a < 0 || a >= b2) { status.setText("The start must be before the end."); return; }
                final long fa = a, fb = b2;
                status.setText("Trimming.");
                stopPlay();
                new Thread(new Runnable() {
                    @Override public void run() {
                        boolean ok = true;
                        try { RecTools.trim(d, fa, fb); } catch (Throwable e) { ok = false; }
                        final boolean fok = ok;
                        main.post(new Runnable() {
                            @Override public void run() {
                                if (isDestroyed()) return;
                                status.setText(fok ? "Trimmed. The recording is now " + RecTools.dur(d.durationMs()) + " long." : "It could not be trimmed.");
                                refreshList();
                            }
                        });
                    }
                }).start();
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private void process(final Draft d, final File out, final String verb, final Runnable done) {
        status.setText(verb + ". Processing " + d.name + ".");
        new Thread(new Runnable() {
            @Override public void run() {
                boolean ok = true;
                try { RecTools.exportTo(d, out, null); } catch (Throwable e) { ok = false; }
                final boolean fok = ok;
                main.post(new Runnable() {
                    @Override public void run() {
                        if (isDestroyed()) return;
                        if (!fok) { status.setText("The recording could not be processed."); out.delete(); return; }
                        done.run();
                    }
                });
            }
        }).start();
    }

    private void share(Draft d) {
        File dir = new File(getCacheDir(), "share");
        dir.mkdirs();
        final File out = new File(dir, d.name + "." + RecTools.ext(d));
        process(d, out, "Preparing to share", new Runnable() {
            @Override public void run() {
                try {
                    Uri u = FileProvider.getUriForFile(RecorderActivity.this, "com.quicksense.reader.fileprovider", out);
                    Intent i = new Intent(Intent.ACTION_SEND);
                    i.setType(out.getName().endsWith("wav") ? "audio/wav" : "audio/mp4");
                    i.putExtra(Intent.EXTRA_STREAM, u);
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(i, "Share recording"));
                } catch (Exception e) { status.setText("It could not be shared."); }
            }
        });
    }

    private void saveToFolder(Draft d) {
        pendingSave = d;
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(d.format.equals("wav") ? "audio/wav" : "audio/mp4");
        i.putExtra(Intent.EXTRA_TITLE, d.name + "." + RecTools.ext(d));
        status.setText("Choose the folder and file name.");
        try { startActivityForResult(i, REQ_SAVE); } catch (Exception e) { status.setText("The phone's save screen could not be opened."); }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_SAVE) return;
        if (res != RESULT_OK || data == null || data.getData() == null || pendingSave == null) { status.setText("Not saved."); return; }
        final Uri target = data.getData();
        final Draft d = pendingSave;
        final File tmp = new File(getCacheDir(), "save." + RecTools.ext(d));
        process(d, tmp, "Saving", new Runnable() {
            @Override public void run() {
                new Thread(new Runnable() {
                    @Override public void run() {
                        boolean ok = true;
                        try {
                            OutputStream os = getContentResolver().openOutputStream(target, "wt");
                            FileInputStream in = new FileInputStream(tmp);
                            byte[] buf = new byte[65536];
                            int n;
                            while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                            in.close();
                            os.close();
                        } catch (Throwable e) { ok = false; }
                        tmp.delete();
                        final boolean fok = ok;
                        main.post(new Runnable() {
                            @Override public void run() {
                                if (isDestroyed()) return;
                                status.setText(fok ? "Saved " + d.name + "." + RecTools.ext(d) + "." : "It could not be saved there.");
                            }
                        });
                    }
                }).start();
            }
        });
    }

    // ---- permissions
    private boolean hasMic() {
        return Build.VERSION.SDK_INT < 23 || checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    private void askMic() {
        permBox.removeAllViews();
        permBox.addView(Ui.text(this, "Microphone permission needed. Voice Recorder keeps sound on this phone only. Press Allow microphone, then choose Allow in the phone's question.", 18, true));
        Button a = Ui.bigButton(this, "Allow microphone", "Allow microphone", 0xFF2E7D32);
        permBox.addView(a);
        a.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS}, REQ_MIC);
                else if (Build.VERSION.SDK_INT >= 23) requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req != REQ_MIC) return;
        permBox.removeAllViews();
        if (hasMic()) { status.setText("Microphone allowed. Press Record."); return; }
        permBox.addView(Ui.text(this, "The microphone is not allowed, so recording cannot work. Press Open app settings, choose Permissions, then Microphone.", 18, true));
        Button s = Ui.bigButton(this, "Open app settings", "Open app settings", 0xFF1E88E5);
        permBox.addView(s);
        s.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); }
        });
    }

    // ---- the Record flow: title, then only the questions that have no default
    private void recordPressed() {
        if (RecordService.running) {
            startActivity(new Intent(this, RecordScreenActivity.class).putExtra("draft", RecordService.draftId));
            return;
        }
        if (!hasMic()) { askMic(); status.setText("Allow the microphone first."); return; }
        stopPlay();
        final EditText in = new EditText(this);
        in.setText("Recording " + new SimpleDateFormat("yyyy-MM-dd HH-mm", Locale.US).format(new Date()));
        in.setSelectAllOnFocus(true);
        in.setContentDescription("Recording title, edit box");
        new AlertDialog.Builder(this).setTitle("Recording title").setView(boxOf(in)).setPositiveButton("OK", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface x, int w) {
                String n = RecTools.safeName(in.getText().toString());
                cTitle = n.isEmpty() ? "Recording" : n;
                askFormat();
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private void askFormat() {
        String d = RecTools.defFormat(this);
        if (!d.equals("ask")) { cFmt = d; askMode(); return; }
        new AlertDialog.Builder(this).setTitle("Format").setItems(new String[] {"M4A, small files", "WAV, full quality, large files"}, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface x, int w) { cFmt = w == 0 ? "m4a" : "wav"; askMode(); }
        }).setNegativeButton("Cancel", null).show();
    }

    private boolean dualMicSupported() {
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            return Build.VERSION.SDK_INT >= 28 && am.getMicrophones().size() >= 2;
        } catch (Exception e) { return false; }
    }

    private void askMode() {
        String d = RecTools.defMode(this);
        if (!d.equals("ask")) {
            if ((d.equals("dual") || d.equals("internal")) && Build.VERSION.SDK_INT < 29) d = "mic";
            cMode = d;
            askChannels();
            return;
        }
        final ArrayList<String> ids = new ArrayList<String>(), names = new ArrayList<String>();
        ids.add("mic"); names.add("Microphone");
        if (Build.VERSION.SDK_INT >= 29) { ids.add("dual"); names.add("Dual audio, microphone and phone sound, Android 10 and newer"); ids.add("internal"); names.add("Internal audio only, Android 10 and newer"); }
        if (dualMicSupported()) { ids.add("stereo"); names.add("Dual microphone stereo"); }
        new AlertDialog.Builder(this).setTitle("Mode").setItems(names.toArray(new String[0]), new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface x, int w) { cMode = ids.get(w); askChannels(); }
        }).setNegativeButton("Cancel", null).show();
    }

    private void askChannels() {
        if (cMode.equals("stereo")) { cCh = 2; askQuality(); return; }
        String d = RecTools.defChannels(this);
        if (!d.equals("ask")) { cCh = d.equals("2") ? 2 : 1; askQuality(); return; }
        new AlertDialog.Builder(this).setTitle("Channels").setItems(new String[] {"Mono", "Stereo"}, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface x, int w) { cCh = w + 1; askQuality(); }
        }).setNegativeButton("Cancel", null).show();
    }

    private void askQuality() {
        String d = RecTools.defQuality(this);
        if (!d.equals("ask")) { try { cRate = Integer.parseInt(d); } catch (Exception e) { cRate = 44100; } confirmStart(); return; }
        final int[] r = {16000, 22050, 44100, 48000};
        String[] n = new String[4];
        for (int i = 0; i < 4; i++) n[i] = RecTools.rateName(r[i]);
        new AlertDialog.Builder(this).setTitle("Quality").setItems(n, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface x, int w) { cRate = r[w]; confirmStart(); }
        }).setNegativeButton("Cancel", null).show();
    }

    private void confirmStart() {
        String msg = cTitle + ". " + (cFmt.equals("m4a") ? "M4A" : "WAV") + ", " + RecTools.modeName(cMode) + ", " + (cCh == 2 ? "stereo" : "mono") + ", " + RecTools.rateName(cRate) + ".";
        new AlertDialog.Builder(this).setTitle("Start recording").setMessage(msg).setPositiveButton("OK", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface x, int w) {
                Intent i = new Intent(RecorderActivity.this, RecordScreenActivity.class);
                i.putExtra("title", cTitle).putExtra("fmt", cFmt).putExtra("mode", cMode).putExtra("rate", cRate).putExtra("ch", cCh);
                startActivity(i);
            }
        }).setNegativeButton("Cancel", null).show();
    }

    @Override
    protected void onPause() {
        stopPlay();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
