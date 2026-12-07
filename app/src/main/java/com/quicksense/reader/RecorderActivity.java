package com.quicksense.reader;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.projection.MediaProjectionManager;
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

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Voice Recorder: microphone or internal audio, drafts, background recording, saving where you choose. */
public class RecorderActivity extends Activity {
    private static final int REQ_MIC = 101, REQ_SAVE = 102, REQ_PROJ = 104, REQ_NOTIF = 105;
    private final Handler main = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private LinearLayout permBox, draftBox, savedBox;
    private Button startBtn, pauseBtn, stopBtn, fmtBtn, rateBtn, chBtn, modeBtn;
    private TextView status, timer;
    private MediaPlayer player;
    private String playingKey = "";
    private Draft pendingDraft;      // draft being saved or resumed after a permission step
    private boolean pendingNew;
    private boolean lastRunning;
    private String lastEventSeen = "";
    private long lastListAt;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        prefs = getSharedPreferences("rec_prefs", MODE_PRIVATE);
        LinearLayout body = Ui.page(this, "Voice Recorder", "Record from the microphone or, on Android 10 and newer, the sound playing inside the phone. "
                + "Allow the microphone first, then choose the format, sound detail, channels and recording mode. Start, Pause, Resume and Stop control the recording. "
                + "Recording goes on in the background with a notification, and finished parts are kept if it is interrupted. "
                + "Every recording is first a private draft. Press a draft to preview it, add more audio, rename it, save it where you choose, share it or discard it. "
                + "Internal audio asks for the phone's permission every time you start or resume, and some apps do not allow their sound to be recorded. "
                + "Dual microphone stereo is offered only if the phone reports two microphones.");
        permBox = new LinearLayout(this);
        permBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(permBox);
        timer = Ui.text(this, "0:00", 40, true);
        timer.setGravity(android.view.Gravity.CENTER);
        body.addView(timer);
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        startBtn = Ui.bigButton(this, "Start", "Start recording", 0xFFC62828);
        pauseBtn = Ui.bigButton(this, "Pause", "Pause", 0xFF546E7A);
        stopBtn = Ui.bigButton(this, "Stop", "Stop", 0xFF37474F);
        body.addView(startBtn);
        body.addView(pauseBtn);
        body.addView(stopBtn);
        fmtBtn = Ui.bigButton(this, "", "Format", 0xFF1E88E5);
        rateBtn = Ui.bigButton(this, "", "Sound detail", 0xFF1E88E5);
        chBtn = Ui.bigButton(this, "", "Channels", 0xFF1E88E5);
        modeBtn = Ui.bigButton(this, "", "Recording mode", 0xFF1E88E5);
        body.addView(fmtBtn); body.addView(rateBtn); body.addView(chBtn); body.addView(modeBtn);
        body.addView(heading("Drafts"));
        draftBox = new LinearLayout(this);
        draftBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(draftBox);
        body.addView(heading("Saved recordings"));
        savedBox = new LinearLayout(this);
        savedBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(savedBox);
        startBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { startPressed(); } });
        pauseBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { onPause2(); } });
        stopBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { sendService(RecordService.ACT_STOP); } });
        fmtBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { pickFormat(); } });
        rateBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { pickRate(); } });
        chBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { pickChannels(); } });
        modeBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { pickMode(); } });
        // drafts left "recording" by a stopped app are interrupted
        if (!RecordService.running) for (Draft d : Draft.all(this)) if (d.status.equals("recording")) { d.repairAll(); d.touch("interrupted"); }
        refreshSettings();
        refreshAll();
        if (!hasMic()) askMic();
        main.post(tick);
    }

    private TextView heading(String t) {
        TextView h = Ui.text(this, t, 24, true);
        h.setAccessibilityHeading(true);
        h.setTypeface(null, android.graphics.Typeface.BOLD);
        return h;
    }

    // ---- settings
    private String fmt() { return prefs.getString("fmt", "m4a"); }
    private int rate() { return prefs.getInt("rate", 44100); }
    private int channels() { return mode().equals("stereo") ? 2 : prefs.getInt("ch", 1); }
    private String mode() { return prefs.getString("mode", "mic"); }

    private static String rateName(int r) {
        if (r == 16000) return "Voice, 16 kilohertz";
        if (r == 22050) return "Normal, 22 kilohertz";
        if (r == 44100) return "High, 44 kilohertz";
        return "Highest, 48 kilohertz";
    }

    private static String modeName(String m) {
        if (m.equals("internal")) return "Internal audio";
        if (m.equals("stereo")) return "Dual microphone stereo";
        return "Microphone";
    }

    private void refreshSettings() {
        boolean idle = !RecordService.running;
        fmtBtn.setText("Format: " + (fmt().equals("m4a") ? "M4A" : "WAV"));
        rateBtn.setText("Sound detail: " + rateName(rate()));
        chBtn.setText("Channels: " + (channels() == 2 ? "Stereo" : "Mono"));
        modeBtn.setText("Mode: " + modeName(mode()));
        for (Button x : new Button[] {fmtBtn, rateBtn, chBtn, modeBtn}) { x.setContentDescription(x.getText() + ". Press to change"); x.setEnabled(idle); }
    }

    private void pickFormat() {
        new AlertDialog.Builder(this).setTitle("Format").setItems(new String[] {"M4A, small files", "WAV, full quality, large files"}, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) { prefs.edit().putString("fmt", w == 0 ? "m4a" : "wav").apply(); refreshSettings(); }
        }).setNegativeButton("Cancel", null).show();
    }

    private void pickRate() {
        final int[] r = {16000, 22050, 44100, 48000};
        String[] n = new String[4];
        for (int i = 0; i < 4; i++) n[i] = rateName(r[i]);
        new AlertDialog.Builder(this).setTitle("Sound detail").setItems(n, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) { prefs.edit().putInt("rate", r[w]).apply(); refreshSettings(); }
        }).setNegativeButton("Cancel", null).show();
    }

    private void pickChannels() {
        if (mode().equals("stereo")) { status.setText("Dual microphone stereo always records two channels."); return; }
        new AlertDialog.Builder(this).setTitle("Channels").setItems(new String[] {"Mono", "Stereo"}, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) { prefs.edit().putInt("ch", w + 1).apply(); refreshSettings(); }
        }).setNegativeButton("Cancel", null).show();
    }

    private boolean dualMicSupported() {
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            return Build.VERSION.SDK_INT >= 28 && am.getMicrophones().size() >= 2;
        } catch (Exception e) { return false; }
    }

    private void pickMode() {
        final java.util.ArrayList<String> ids = new java.util.ArrayList<String>();
        java.util.ArrayList<String> names = new java.util.ArrayList<String>();
        ids.add("mic"); names.add("Microphone");
        if (Build.VERSION.SDK_INT >= 29) { ids.add("internal"); names.add("Internal audio, Android 10 and newer"); }
        if (dualMicSupported()) { ids.add("stereo"); names.add("Dual microphone stereo"); }
        new AlertDialog.Builder(this).setTitle("Recording mode").setItems(names.toArray(new String[0]), new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) { prefs.edit().putString("mode", ids.get(w)).apply(); refreshSettings(); }
        }).setNegativeButton("Cancel", null).show();
    }

    // ---- permissions
    private boolean hasMic() {
        return Build.VERSION.SDK_INT < 23 || checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    private void askMic() {
        permBox.removeAllViews();
        permBox.addView(Ui.text(this, "Microphone permission needed. Voice Recorder records sound and keeps it on this phone only. Press Allow microphone, then choose Allow in the phone's question.", 18, true));
        Button a = Ui.bigButton(this, "Allow microphone", "Allow microphone", 0xFF2E7D32);
        permBox.addView(a);
        a.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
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
        if (hasMic()) { status.setText("Microphone allowed. Press Start."); return; }
        permBox.addView(Ui.text(this, "The microphone is not allowed, so recording cannot work. Press Open app settings, choose Permissions, then Microphone.", 18, true));
        Button s = Ui.bigButton(this, "Open app settings", "Open app settings", 0xFF1E88E5);
        permBox.addView(s);
        s.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); }
        });
    }

    // ---- start, pause, resume, stop
    private void sendService(String act) {
        Intent i = new Intent(this, RecordService.class).setAction(act);
        try { startService(i); } catch (Exception e) { status.setText("The recorder could not be reached."); }
    }

    private void startPressed() {
        if (RecordService.running) { status.setText("Already recording."); return; }
        if (!hasMic()) { askMic(); status.setText("Allow the microphone first."); return; }
        stopPlay();
        if (mode().equals("internal") && Build.VERSION.SDK_INT < 29) { status.setText("Internal audio needs Android 10 or newer."); return; }
        String name = "Recording " + new SimpleDateFormat("yyyy-MM-dd HH-mm", Locale.US).format(new Date());
        pendingDraft = Draft.create(this, name, fmt(), mode(), rate(), channels());
        pendingNew = true;
        begin();
    }

    private void onPause2() {
        if (RecordService.running) { sendService(RecordService.ACT_PAUSE); return; }
        // Resume: the latest paused or interrupted draft
        List<Draft> ds = Draft.all(this);
        for (Draft d : ds) if (d.status.equals("paused") || d.status.equals("interrupted") || d.status.equals("stopped")) { resume(d); return; }
        status.setText("There is nothing to resume.");
    }

    private void resume(Draft d) {
        if (RecordService.running) { status.setText("Stop the current recording first."); return; }
        if (!hasMic()) { askMic(); status.setText("Allow the microphone first."); return; }
        stopPlay();
        d.repairAll();
        pendingDraft = d;
        pendingNew = false;
        begin();
    }

    private void begin() {
        if (pendingDraft.mode.equals("internal")) {
            status.setText("Android will ask for permission to record the sound inside the phone. Choose Start now.");
            MediaProjectionManager mp = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
            try { startActivityForResult(mp.createScreenCaptureIntent(), REQ_PROJ); }
            catch (Exception e) { status.setText("This phone cannot record internal audio."); if (pendingNew) pendingDraft.deleteAll(); }
        } else launch(null, 0);
    }

    private void launch(Intent data, int code) {
        Intent i = new Intent(this, RecordService.class).setAction(RecordService.ACT_START).putExtra("draft", pendingDraft.id);
        if (data != null) i.putExtra("code", code).putExtra("data", data);
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
            status.setText("Starting.");
        } catch (Exception e) {
            status.setText("Recording could not start.");
        }
    }

    // ---- polling
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            boolean run = RecordService.running;
            long s = RecordService.elapsed() / 1000;
            timer.setText(s / 60 + ":" + String.format(Locale.US, "%02d", s % 60));
            if (run != lastRunning) {
                lastRunning = run;
                refreshSettings();
                refreshAll();
            }
            String ev = RecordService.lastEvent;
            if (!ev.equals(lastEventSeen)) { lastEventSeen = ev; status.setText(ev); refreshAll(); }
            startBtn.setEnabled(!run);
            pauseBtn.setEnabled(true);
            boolean paused = false;
            if (run) { pauseBtn.setText("Pause"); pauseBtn.setContentDescription("Pause"); }
            else { pauseBtn.setText("Resume"); pauseBtn.setContentDescription("Resume last draft"); }
            stopBtn.setEnabled(run);
            main.postDelayed(this, 500);
        }
    };

    // ---- lists
    private void refreshAll() { refreshDrafts(); refreshSaved(); }

    private static String dur(long ms) {
        long s = ms / 1000;
        return s / 60 + " minutes " + s % 60 + " seconds";
    }

    private static String statusWord(String s) {
        if (s.equals("recording")) return "recording now";
        if (s.equals("paused")) return "paused";
        if (s.equals("stopped")) return "stopped";
        return "interrupted";
    }

    private void refreshDrafts() {
        draftBox.removeAllViews();
        List<Draft> ds = Draft.all(this);
        if (ds.isEmpty()) { draftBox.addView(Ui.text(this, "No drafts. Finished and unfinished recordings appear here.", 18, true)); return; }
        for (final Draft d : ds) {
            boolean live = RecordService.running && d.id.equals(RecordService.draftId);
            String st = live ? "recording now" : statusWord(d.status);
            String label = d.name + ", " + dur(live ? RecordService.elapsed() : d.durationMs()) + ", " + st + ", updated "
                    + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(d.updated));
            Button bt = Ui.bigButton(this, label, label + ". Press for actions", 0xFF6D4C41);
            bt.setTextSize(18);
            draftBox.addView(bt);
            bt.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { draftActions(d); } });
        }
    }

    private void draftActions(final Draft d) {
        if (RecordService.running && d.id.equals(RecordService.draftId)) { status.setText("This draft is recording now. Stop it first."); return; }
        final boolean prev = playingKey.equals("draft:" + d.id);
        String[] items = {"Keep as a draft", prev ? "Stop preview" : "Preview", "Append more audio", "Rename", "Save", "Share", "Discard"};
        new AlertDialog.Builder(this).setTitle(d.name).setItems(items, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface x, int w) {
                if (w == 0) status.setText("Draft kept.");
                else if (w == 1) { if (prev) stopPlay(); else preview(d); }
                else if (w == 2) resume(d);
                else if (w == 3) rename(d);
                else if (w == 4) save(d);
                else if (w == 5) share(d);
                else confirmDiscard(d);
            }
        }).setNegativeButton("Close", null).show();
    }

    private void rename(final Draft d) {
        final EditText in = new EditText(this);
        in.setText(d.name);
        in.setSelectAllOnFocus(true);
        in.setContentDescription("Draft name");
        FrameLayout box = new FrameLayout(this);
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(in);
        new AlertDialog.Builder(this).setTitle("Rename draft").setView(box).setPositiveButton("OK", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface x, int w) {
                String n = in.getText().toString().trim().replaceAll("[\\\\/:*?\"<>|]", "_");
                if (n.isEmpty()) { status.setText("The name was empty, so it was not changed."); return; }
                d.name = n;
                d.touch(d.status);
                status.setText("Renamed to " + n + ".");
                refreshDrafts();
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private void confirmDiscard(final Draft d) {
        new AlertDialog.Builder(this).setTitle("Discard draft").setMessage("This permanently removes " + d.name + " and all its recorded parts. It cannot be undone.")
                .setPositiveButton("Discard", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface x, int w) {
                        stopPlay();
                        d.deleteAll();
                        status.setText("Draft discarded.");
                        refreshDrafts();
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    private String ext(Draft d) { return d.format.equals("wav") ? "wav" : "m4a"; }

    private void export(final Draft d, final File out, final Runnable done, final String verb) {
        status.setText(verb + ". Processing " + d.name + ".");
        new Thread(new Runnable() {
            @Override
            public void run() {
                boolean ok = true;
                final int[] last = {0};
                try {
                    d.repairAll();
                    List<File> segs = d.segments();
                    if (segs.isEmpty()) throw new Exception("empty");
                    if (d.format.equals("wav")) WavUtil.writeWav(segs, d.rate, d.channels, out);
                    else WavUtil.writeM4a(segs, d.rate, d.channels, out, new WavUtil.Progress() {
                        @Override
                        public void percent(final int p) {
                            if (p / 25 > last[0] / 25) { last[0] = p; main.post(new Runnable() { public void run() { status.setText("Processing, " + p + " percent."); } }); }
                        }
                    });
                } catch (Throwable e) { ok = false; }
                final boolean fok = ok;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (isDestroyed()) return;
                        if (!fok) { status.setText("The recording could not be processed."); out.delete(); return; }
                        done.run();
                    }
                });
            }
        }).start();
    }

    private void preview(final Draft d) {
        if (RecordService.running) { status.setText("Stop recording first."); return; }
        stopPlay();
        final File tmp = new File(getCacheDir(), "preview.wav");
        Draft w = d;
        status.setText("Preparing the preview.");
        new Thread(new Runnable() {
            @Override
            public void run() {
                boolean ok = true;
                try { d.repairAll(); WavUtil.writeWav(d.segments(), d.rate, d.channels, tmp); } catch (Throwable e) { ok = false; }
                final boolean fok = ok;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (isDestroyed()) return;
                        if (!fok) { status.setText("The preview could not be made."); return; }
                        play(Uri.fromFile(tmp), "draft:" + d.id);
                    }
                });
            }
        }).start();
    }

    private void play(Uri u, String key) {
        stopPlay();
        try {
            player = new MediaPlayer();
            player.setDataSource(this, u);
            player.prepare();
            player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(MediaPlayer m) { stopPlay(); status.setText("Finished playing."); }
            });
            player.start();
            playingKey = key;
            status.setText("Playing. Open the item again and choose Stop to stop.");
        } catch (Exception e) {
            player = null;
            playingKey = "";
            status.setText("This could not be played.");
        }
    }

    private void stopPlay() {
        if (player != null) { try { player.stop(); } catch (Exception ignored) {} player.release(); player = null; }
        playingKey = "";
    }

    private void share(Draft d) {
        File dir = new File(getCacheDir(), "share");
        dir.mkdirs();
        final File out = new File(dir, d.name + "." + ext(d));
        export(d, out, new Runnable() {
            @Override
            public void run() {
                try {
                    Uri u = FileProvider.getUriForFile(RecorderActivity.this, "com.quicksense.reader.fileprovider", out);
                    Intent i = new Intent(Intent.ACTION_SEND);
                    i.setType(out.getName().endsWith("wav") ? "audio/wav" : "audio/mp4");
                    i.putExtra(Intent.EXTRA_STREAM, u);
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(i, "Share recording"));
                } catch (Exception e) { status.setText("It could not be shared."); }
            }
        }, "Preparing to share");
    }

    private void save(Draft d) {
        if (RecordService.running) { status.setText("Stop recording first."); return; }
        pendingDraft = d;
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(d.format.equals("wav") ? "audio/wav" : "audio/mp4");
        i.putExtra(Intent.EXTRA_TITLE, d.name + "." + ext(d));
        status.setText("Choose the folder and file name.");
        try { startActivityForResult(i, REQ_SAVE); } catch (Exception e) { status.setText("The phone's save screen could not be opened."); }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_PROJ) {
            if (res != RESULT_OK || data == null) {
                status.setText("Internal audio was not allowed, so recording did not start.");
                if (pendingNew && pendingDraft != null && pendingDraft.segments().isEmpty()) pendingDraft.deleteAll();
                refreshDrafts();
                return;
            }
            launch(data, res);
        } else if (req == REQ_SAVE) {
            if (res != RESULT_OK || data == null || data.getData() == null || pendingDraft == null) { status.setText("Not saved."); return; }
            final Uri target = data.getData();
            try { getContentResolver().takePersistableUriPermission(target, data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION)); } catch (Exception ignored) {}
            final Draft d = pendingDraft;
            final File tmp = new File(getCacheDir(), "save." + ext(d));
            export(d, tmp, new Runnable() {
                @Override
                public void run() {
                    status.setText("Saving.");
                    new Thread(new Runnable() {
                        @Override
                        public void run() {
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
                                @Override
                                public void run() {
                                    if (isDestroyed()) return;
                                    if (!fok) { status.setText("It could not be saved there. The draft is still kept."); return; }
                                    addSaved(d.name + "." + ext(d), target);
                                    status.setText("Saved " + d.name + "." + ext(d) + ". The draft is still kept until you discard it.");
                                    refreshSaved();
                                }
                            });
                        }
                    }).start();
                }
            }, "Saving");
        }
    }

    // ---- saved recordings (the ones this screen saved)
    private void addSaved(String name, Uri u) {
        try {
            JSONArray a = new JSONArray(prefs.getString("saved", "[]"));
            a.put(new JSONObject().put("name", name).put("uri", u.toString()).put("time", System.currentTimeMillis()));
            prefs.edit().putString("saved", a.toString()).apply();
        } catch (Exception ignored) {}
    }

    private void refreshSaved() {
        savedBox.removeAllViews();
        try {
            final JSONArray a = new JSONArray(prefs.getString("saved", "[]"));
            if (a.length() == 0) { savedBox.addView(Ui.text(this, "Nothing saved yet. Recordings you save from a draft are listed here for playing.", 18, true)); return; }
            for (int i = a.length() - 1; i >= 0; i--) {
                final JSONObject o = a.getJSONObject(i);
                final int ix = i;
                String label = o.getString("name") + ", saved " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(o.optLong("time")));
                Button bt = Ui.bigButton(this, label, label + ". Press to play or stop", 0xFF455A64);
                bt.setTextSize(18);
                savedBox.addView(bt);
                bt.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        try {
                            String key = "saved:" + o.getString("uri");
                            if (playingKey.equals(key)) { stopPlay(); status.setText("Stopped."); }
                            else play(Uri.parse(o.getString("uri")), key);
                        } catch (Exception e) { status.setText("This could not be played."); }
                    }
                });
                bt.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) { removeSaved(ix); return true; }
                });
            }
            savedBox.addView(Ui.text(this, "Press and hold a saved recording to remove it from this list. The file itself stays where you saved it.", 16, true));
        } catch (Exception ignored) {}
    }

    private void removeSaved(int ix) {
        try {
            JSONArray a = new JSONArray(prefs.getString("saved", "[]"));
            JSONArray b = new JSONArray();
            for (int i = 0; i < a.length(); i++) if (i != ix) b.put(a.get(i));
            prefs.edit().putString("saved", b.toString()).apply();
            status.setText("Removed from the list.");
            refreshSaved();
        } catch (Exception ignored) {}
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
