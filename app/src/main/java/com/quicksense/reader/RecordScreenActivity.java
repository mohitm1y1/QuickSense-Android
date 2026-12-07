package com.quicksense.reader;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.MediaPlayer;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.Locale;

/** The recording screen: Start, Pause, Stop, a timer and, while paused, play, rewind, forward and resume. */
public class RecordScreenActivity extends Activity {
    private static final int REQ_PROJ = 104;
    private final Handler main = new Handler(Looper.getMainLooper());
    private TextView status, timer;
    private boolean fresh;
    private Button startBtn, pauseBtn, stopBtn, saveBtn, discardBtn;
    private LinearLayout pausedBox;
    private Button playBtn;
    private Draft draft;
    private String title, fmt, mode;
    private int rate, ch;
    private MediaPlayer player;
    private boolean lastRunning;
    private String lastEventSeen = "";
    private boolean saving;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, "Recording", "Press Start to begin. Pause stops for a moment and lets you listen back. "
                + "Resume carries on in the same recording. Stop finishes it, then press Save recording to name it and keep it. "
                + "Recording keeps going in the background if you leave this screen, and a notification shows it.");
        timer = Ui.text(this, "0:00", 56, true);
        timer.setGravity(android.view.Gravity.CENTER);
        body.addView(timer);
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        startBtn = Ui.bigButton(this, "Start", "Start recording", 0xFFC62828);
        pauseBtn = Ui.bigButton(this, "Pause", "Pause recording", 0xFF546E7A);
        stopBtn = Ui.bigButton(this, "Stop", "Stop recording", 0xFF37474F);
        body.addView(startBtn);
        body.addView(pauseBtn);
        body.addView(stopBtn);
        pausedBox = new LinearLayout(this);
        pausedBox.setOrientation(LinearLayout.VERTICAL);
        playBtn = Ui.bigButton(this, "Play", "Play what is recorded", 0xFF1E88E5);
        Button rew = Ui.bigButton(this, "Rewind 10 seconds", "Rewind 10 seconds", 0xFF1E88E5);
        Button fwd = Ui.bigButton(this, "Fast forward 10 seconds", "Fast forward 10 seconds", 0xFF1E88E5);
        Button res = Ui.bigButton(this, "Resume recording", "Resume recording", 0xFFC62828);
        pausedBox.addView(playBtn);
        pausedBox.addView(rew);
        pausedBox.addView(fwd);
        pausedBox.addView(res);
        body.addView(pausedBox);
        saveBtn = Ui.bigButton(this, "Save recording", "Save recording", 0xFF2E7D32);
        body.addView(saveBtn);
        discardBtn = Ui.bigButton(this, "Discard recording", "Discard recording", 0xFFC62828);
        body.addView(discardBtn);
        discardBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { discardDialog(); } });

        Intent in = getIntent();
        String id = in.getStringExtra("draft");
        if (id != null && !id.isEmpty()) {
            for (Draft d : Draft.all(this)) if (d.id.equals(id)) draft = d;
        }
        fresh = id == null || id.isEmpty();
        title = in.getStringExtra("title");
        fmt = in.getStringExtra("fmt");
        mode = in.getStringExtra("mode");
        rate = in.getIntExtra("rate", 44100);
        ch = in.getIntExtra("ch", 1);
        if (draft != null) { title = draft.name; status.setText("Press Resume recording to add more audio to " + draft.name + "."); }
        else status.setText("Ready. Press Start.");

        startBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { startPressed(); } });
        pauseBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { sendService(RecordService.ACT_PAUSE); } });
        stopBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { stopPressed(); } });
        res.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { resumePressed(); } });
        playBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { playPressed(); } });
        rew.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { seek(-10000); } });
        fwd.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { seek(10000); } });
        saveBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { saveDialog(); } });
        main.post(tick);
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
    }

    private boolean hasMic() {
        return Build.VERSION.SDK_INT < 23 || checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    private void sendService(String act) {
        try { startService(new Intent(this, RecordService.class).setAction(act)); } catch (Exception e) { status.setText("The recorder could not be reached."); }
    }

    private void stopPressed() {
        if (RecordService.running) { sendService(RecordService.ACT_STOP); return; }
        if (draft != null) { stopPlay(); draft.touch("stopped"); status.setText("Recording stopped. Press Save recording."); }
    }

    private void startPressed() {
        if (RecordService.running) { status.setText("Already recording."); return; }
        if (!hasMic()) { status.setText("The microphone is not allowed. Go back, then use Allow microphone."); return; }
        if (draft == null) {
            draft = Draft.create(this, title == null || title.isEmpty() ? "Recording" : title, fmt == null ? "m4a" : fmt, mode == null ? "mic" : mode, rate, ch);
        }
        begin();
    }

    private void resumePressed() {
        if (RecordService.running) { status.setText("Already recording."); return; }
        if (!hasMic()) { status.setText("The microphone is not allowed."); return; }
        stopPlay();
        draft.repairAll();
        begin();
    }

    private void begin() {
        stopPlay();
        if (draft.mode.equals("internal") || draft.mode.equals("dual")) {
            if (Build.VERSION.SDK_INT < 29) { status.setText("This needs Android 10 or newer."); return; }
            status.setText("Android will ask for permission to record the sound inside the phone. Choose Start now.");
            MediaProjectionManager mp = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
            try { startActivityForResult(mp.createScreenCaptureIntent(), REQ_PROJ); }
            catch (Exception e) { status.setText("This phone cannot record the sound inside the phone."); }
        } else launch(null, 0);
    }

    private void launch(Intent data, int code) {
        Intent i = new Intent(this, RecordService.class).setAction(RecordService.ACT_START).putExtra("draft", draft.id);
        if (data != null) i.putExtra("code", code).putExtra("data", data);
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
            status.setText("Starting.");
        } catch (Exception e) {
            status.setText("Recording could not start.");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_PROJ) return;
        if (res != RESULT_OK || data == null) {
            status.setText("Permission to record the sound inside the phone was not given, so recording did not start. "
                    + (draft != null && draft.segments().isEmpty() ? "" : ""));
            if (draft != null && draft.segments().isEmpty()) { draft.deleteAll(); draft = null; }
            return;
        }
        launch(data, res);
    }

    // ---- listening back while paused
    private void playPressed() {
        if (draft == null || RecordService.running) return;
        if (player != null && player.isPlaying()) { player.pause(); status.setText("Paused playing."); playBtn.setText("Play"); return; }
        if (player != null) { player.start(); status.setText("Playing."); playBtn.setText("Pause playing"); return; }
        final File tmp = new File(getCacheDir(), "preview.wav");
        status.setText("Preparing to play.");
        new Thread(new Runnable() {
            @Override public void run() {
                boolean ok = true;
                try { draft.repairAll(); WavUtil.writeWav(draft.segments(), draft.rate, draft.channels, tmp); } catch (Throwable e) { ok = false; }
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
                            status.setText("Playing.");
                            playBtn.setText("Pause playing");
                        } catch (Exception e) { stopPlay(); status.setText("It could not be played."); }
                    }
                });
            }
        }).start();
    }

    private void seek(int deltaMs) {
        if (draft == null || RecordService.running) return;
        if (player == null) { status.setText("Press Play first."); return; }
        int pos = Math.max(0, Math.min(player.getDuration(), player.getCurrentPosition() + deltaMs));
        player.seekTo(pos);
        status.setText((deltaMs < 0 ? "Back to " : "Forward to ") + RecTools.clock(pos) + ".");
    }

    private void stopPlay() {
        if (player != null) { try { player.stop(); } catch (Exception ignored) {} player.release(); player = null; }
        if (playBtn != null) playBtn.setText("Play");
    }

    // ---- save
    private void saveDialog() {
        if (draft == null || saving) return;
        if (RecordService.running) { status.setText("Stop the recording first."); return; }
        stopPlay();
        final EditText in = new EditText(this);
        in.setText(draft.name);
        in.setSelectAllOnFocus(true);
        in.setContentDescription("Recording name, edit box");
        FrameLayout box = new FrameLayout(this);
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(in);
        new AlertDialog.Builder(this).setTitle("Save recording").setView(box).setPositiveButton("OK", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface x, int w) {
                String n = RecTools.safeName(in.getText().toString());
                if (n.isEmpty()) n = draft.name;
                draft.name = n;
                draft.touch("stopped");
                doSave();
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private void discardDialog() {
        if (!fresh || draft == null || saving) return;
        if (RecordService.running) { status.setText("Stop the recording first."); return; }
        stopPlay();
        new AlertDialog.Builder(this).setTitle("Discard recording").setMessage("Do you want to discard your recording?")
            .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface x, int w) {
                    if (draft != null) draft.deleteAll();
                    draft = null;
                    android.widget.Toast.makeText(RecordScreenActivity.this, "Recording discarded.", android.widget.Toast.LENGTH_SHORT).show();
                    finish();
                }
            }).setNegativeButton("Cancel", null).show();
    }

    @Override
    public void onBackPressed() {
        if (fresh && draft != null && !saving && !RecordService.running && !draft.segments().isEmpty()) { discardDialog(); return; }
        super.onBackPressed();
    }

    private void doSave() {
        saving = true;
        status.setText("Saving " + draft.name + ".");
        final Draft d = draft;
        new Thread(new Runnable() {
            @Override public void run() {
                String msg;
                File tmp = new File(getCacheDir(), "save." + RecTools.ext(d));
                try {
                    RecTools.exportTo(d, tmp, null);
                    Uri u = RecTools.saveToMusic(RecordScreenActivity.this, d, tmp);
                    msg = u != null ? "Saved " + d.name + "." + RecTools.ext(d) + " in Music, QuickSense, and in your recordings list."
                            : "Saved " + d.name + " in your recordings list. Use More options, then Save to folder, to put a copy in a folder.";
                } catch (Throwable e) {
                    boolean m = RecTools.mp3Failed; RecTools.mp3Failed = false;
                    msg = m ? "MP3 could not be made. Your recording is kept and was changed to WAV. Press Save recording again to save it as WAV."
                            : "It could not be processed. Your recording is still kept in the list.";
                }
                tmp.delete();
                final String fm = msg;
                main.post(new Runnable() {
                    @Override public void run() {
                        saving = false;
                        if (isDestroyed()) return;
                        status.setText(fm);
                        android.widget.Toast.makeText(RecordScreenActivity.this, fm, android.widget.Toast.LENGTH_LONG).show();
                        finish();
                    }
                });
            }
        }).start();
    }

    // ---- polling
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            boolean run = RecordService.running && draft != null && draft.id.equals(RecordService.draftId);
            if (draft == null && RecordService.running) {
                for (Draft d : Draft.all(RecordScreenActivity.this)) if (d.id.equals(RecordService.draftId)) { draft = d; title = d.name; }
            }
            long ms = run ? RecordService.elapsed() : draft == null ? 0 : draft.durationMs();
            timer.setText(RecTools.clock(ms));
            timer.setContentDescription("Recording length " + RecTools.dur(ms));
            if (run != lastRunning) {
                lastRunning = run;
                if (!run && draft != null) { Draft f = null; for (Draft d : Draft.all(RecordScreenActivity.this)) if (d.id.equals(draft.id)) f = d; if (f != null) draft = f; }
            }
            String ev = RecordService.lastEvent;
            if (!ev.equals(lastEventSeen)) { lastEventSeen = ev; if (!ev.isEmpty()) status.setText(ev); }
            boolean has = draft != null && !draft.segments().isEmpty();
            boolean ended = draft != null && draft.status.equals("stopped");
            startBtn.setVisibility(draft == null || (!has && !run) ? View.VISIBLE : View.GONE);
            pauseBtn.setVisibility(run ? View.VISIBLE : View.GONE);
            stopBtn.setVisibility(run || (has && !ended) ? View.VISIBLE : View.GONE);
            pausedBox.setVisibility(!run && has ? View.VISIBLE : View.GONE);
            saveBtn.setVisibility(!run && has ? View.VISIBLE : View.GONE);
            discardBtn.setVisibility(fresh && !run && has ? View.VISIBLE : View.GONE);
            main.postDelayed(this, 500);
        }
    };

    @Override
    protected void onPause() {
        stopPlay();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        stopPlay();
        super.onDestroy();
    }
}
