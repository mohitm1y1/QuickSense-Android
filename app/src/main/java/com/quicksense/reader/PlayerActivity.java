package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/** Plays one file or a folder playlist: audio or full-screen video. */
public class PlayerActivity extends Activity implements SurfaceHolder.Callback {
    private static final int REQ_DELETE = 121;
    private final Handler h = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private final List<Uri> uris = new ArrayList<Uri>();
    private final List<String> names = new ArrayList<String>();
    private int index;
    private boolean video;
    private MediaPlayer mp;
    private boolean prepared;
    private boolean wantPlay = true;
    private SurfaceView surface;
    private SurfaceHolder holder;
    private FrameLayout videoFrame;
    private LinearLayout panel;
    private TextView titleView, timeView, status;
    private SeekBar seek;
    private Button playBtn, repeatBtn, shuffleBtn, speedBtn, fullBtn;
    private Button showBtn;
    private boolean full;
    private boolean dragging;
    private float speed;
    private boolean shuffle;
    private int repeat; // 0 off, 1 one, 2 all

    // What the player is actually doing, so it never says Playing when it is not.
    private static final int IDLE = 0, LOADING = 1, READY = 2, PLAYING = 3, PAUSED = 4, COMPLETED = 5, ERROR = 6;
    private int state = IDLE;
    /** Tracks already played, most recent last, so Previous goes back through what was heard. */
    private final List<Integer> history = new ArrayList<Integer>();
    /** A shuffled order, played once through, so Shuffle cannot loop for ever. */
    private final List<Integer> order = new ArrayList<Integer>();
    private int orderPos = -1;
    private AudioManager am;
    private AudioFocusRequest focus;
    private Uri deleting;
    private final Random rnd = new Random();
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (mp != null && prepared && !dragging) {
                try {
                    seek.setProgress(mp.getCurrentPosition() / 1000);
                    seek.setStateDescription(timeText());
                    timeView.setText(timeText());
                } catch (Exception ignored) {}
            }
            h.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        prefs = getSharedPreferences("my_player", MODE_PRIVATE);
        speed = prefs.getFloat("speed", 1.0f);
        shuffle = prefs.getBoolean("shuffle", false);
        repeat = prefs.getInt("repeat", 0);
        am = (AudioManager) getSystemService(AUDIO_SERVICE);
        Intent in = getIntent();
        String[] us = in.getStringArrayExtra("uris");
        if (us != null) {
            String[] ns = in.getStringArrayExtra("names");
            for (int i = 0; i < us.length; i++) { uris.add(Uri.parse(us[i])); names.add(ns != null && i < ns.length ? ns[i] : "File"); }
            index = Math.max(0, Math.min(uris.size() - 1, in.getIntExtra("index", 0)));
            video = in.getBooleanExtra("video", false);
        } else if (in.getData() != null) {
            uris.add(in.getData());
            names.add(nameOf(in.getData()));
            String t = in.getType() == null ? getContentResolver().getType(in.getData()) : in.getType();
            video = t != null && t.startsWith("video");
        }
        if (uris.isEmpty()) { finish(); return; }
        buildUi();
        h.post(tick);
        if (!video) load(index);
    }

    private String nameOf(Uri u) {
        try {
            android.database.Cursor c = getContentResolver().query(u, new String[] {android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (c != null) { try { if (c.moveToFirst() && c.getString(0) != null) return c.getString(0); } finally { c.close(); } }
        } catch (Exception ignored) {}
        String s = u.getLastPathSegment();
        return s == null ? "File" : s;
    }

    private Button small(String label, int color) {
        Button bt = Ui.bigButton(this, label, label, color);
        bt.setTextSize(17);
        bt.setMinHeight(Math.round(56 * getResources().getDisplayMetrics().density));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        int m = Math.round(3 * getResources().getDisplayMetrics().density);
        lp.setMargins(m, m, m, m);
        bt.setLayoutParams(lp);
        return bt;
    }

    private LinearLayout row(Button... bs) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        for (Button x : bs) r.addView(x);
        return r;
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(12 * getResources().getDisplayMetrics().density);
        col.setPadding(pad, pad * 2, pad, pad);
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        titleView = Ui.text(this, "", 20, true);
        titleView.setTypeface(null, android.graphics.Typeface.BOLD);
        titleView.setAccessibilityHeading(true);
        col.addView(titleView);
        videoFrame = new FrameLayout(this);
        surface = new SurfaceView(this);
        surface.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        videoFrame.addView(surface, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        surface.getHolder().addCallback(this);
        videoFrame.setBackgroundColor(0xFF000000);
        col.addView(videoFrame, new LinearLayout.LayoutParams(-1, 0, 1f));
        videoFrame.setVisibility(video ? View.VISIBLE : View.GONE);
        videoFrame.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (full) setFull(false); }
        });
        videoFrame.setContentDescription("Video");
        if (!video) col.addView(new View(this), new LinearLayout.LayoutParams(-1, 0, 1f));
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        col.addView(panel);
        timeView = Ui.text(this, "0:00 of 0:00", 20, true);
        timeView.setGravity(Gravity.CENTER);
        panel.addView(timeView);
        seek = new SeekBar(this);
        seek.setContentDescription("Seek");
        seek.setKeyProgressIncrement(10);
        panel.addView(seek);
        status = Ui.text(this, "", 16, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        panel.addView(status);
        Button prev = small("Previous", 0xFF546E7A);
        playBtn = small("Pause", 0xFFC62828);
        Button next = small("Next", 0xFF546E7A);
        panel.addView(row(prev, playBtn, next));
        repeatBtn = small("", 0xFF1E88E5);
        shuffleBtn = small("", 0xFF1E88E5);
        speedBtn = small("", 0xFF1E88E5);
        panel.addView(row(repeatBtn, shuffleBtn, speedBtn));
        Button more = small("More Options", 0xFF6D4C41);
        fullBtn = small("Full screen", 0xFF3949AB);
        if (video) panel.addView(row(more, fullBtn)); else panel.addView(row(more));
        showBtn = Ui.bigButton(this, "Show player controls", "Show player controls", 0xCC000000);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.setMargins(0, 0, 0, pad * 3);
        root.addView(showBtn, lp);
        showBtn.setVisibility(View.GONE);
        setContentView(root);
        refreshLabels();
        prev.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { previous(); } });
        next.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { next(true); } });
        playBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { togglePlay(); } });
        repeatBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                repeat = (repeat + 1) % 3;
                prefs.edit().putInt("repeat", repeat).apply();
                refreshLabels();
                status.setText(repeatBtn.getContentDescription());
            }
        });
        shuffleBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                shuffle = !shuffle;
                prefs.edit().putBoolean("shuffle", shuffle).apply();
                order.clear();
                orderPos = -1;
                if (shuffle) newOrder();
                refreshLabels();
                status.setText(shuffleBtn.getContentDescription());
            }
        });
        speedBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { pickSpeed(); } });
        more.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { moreOptions(); } });
        fullBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { setFull(true); } });
        showBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { setFull(false); } });
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                if (!fromUser) return;
                timeView.setText(fmt(p * 1000L) + " of " + fmt(dur()));
                s.setStateDescription(fmt(p * 1000L) + " of " + fmt(dur()));
                if (mp != null && prepared && !dragging) { mp.seekTo(p * 1000); announce(fmt(p * 1000L) + " of " + fmt(dur())); }
            }
            @Override public void onStartTrackingTouch(SeekBar s) { dragging = true; }
            @Override
            public void onStopTrackingTouch(SeekBar s) {
                dragging = false;
                if (mp != null && prepared) { mp.seekTo(s.getProgress() * 1000); announce(fmt(s.getProgress() * 1000L) + " of " + fmt(dur())); }
            }
        });
    }

    private void announce(String m) { status.setText(m); }

    private void refreshLabels() {
        String r = repeat == 0 ? "Repeat off" : (repeat == 1 ? "Repeat one" : "Repeat all");
        repeatBtn.setText(r);
        repeatBtn.setContentDescription(r + ". Press to change");
        String s = shuffle ? "Shuffle on" : "Shuffle off";
        shuffleBtn.setText(s);
        shuffleBtn.setContentDescription(s + ". Press to change");
        String sp = "Speed " + String.format(Locale.US, "%.2f", speed).replaceAll("0+$", "").replaceAll("\\.$", "") + "x";
        speedBtn.setText(sp);
        speedBtn.setContentDescription(sp + ". Press to change");
    }

    private static String fmt(long ms) {
        long s = ms / 1000;
        long hh = s / 3600, mm = (s % 3600) / 60, ss = s % 60;
        return hh > 0 ? String.format(Locale.US, "%d:%02d:%02d", hh, mm, ss) : String.format(Locale.US, "%d:%02d", mm, ss);
    }

    private long dur() { try { return mp != null && prepared ? mp.getDuration() : 0; } catch (Exception e) { return 0; } }

    private String timeText() {
        try { return fmt(mp.getCurrentPosition()) + " of " + fmt(dur()); } catch (Exception e) { return ""; }
    }

    // ---- surface
    @Override
    public void surfaceCreated(SurfaceHolder sh) {
        holder = sh;
        if (video && mp == null) load(index);
        else if (mp != null) { try { mp.setDisplay(sh); } catch (Exception ignored) {} }
    }
    @Override public void surfaceChanged(SurfaceHolder sh, int f, int w, int hh) {}
    @Override
    public void surfaceDestroyed(SurfaceHolder sh) {
        holder = null;
        if (mp != null) { try { mp.setDisplay(null); } catch (Exception ignored) {} }
    }

    // ---- playback
    private void load(int i) {
        releasePlayer();
        index = i;
        titleView.setText(names.get(i) + ", " + (i + 1) + " of " + uris.size());
        prepared = false;
        state = LOADING;
        mp = new MediaPlayer();
        try {
            mp.setAudioAttributes(new AudioAttributes.Builder().setContentType(video ? AudioAttributes.CONTENT_TYPE_MOVIE : AudioAttributes.CONTENT_TYPE_MUSIC).setUsage(AudioAttributes.USAGE_MEDIA).build());
            mp.setDataSource(this, uris.get(i));
            if (video && holder != null) mp.setDisplay(holder);
            mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override
                public void onPrepared(MediaPlayer m) {
                    prepared = true;
                    state = READY;
                    seek.setMax(Math.max(1, m.getDuration() / 1000));
                    timeView.setText("0:00 of " + fmt(m.getDuration()));
                    if (!wantPlay) { setPlayLabel(false); return; }
                    if (!requestFocus()) {
                        // Another app has the audio: say exactly that, and stay ready to try again.
                        setPlayLabel(false);
                        state = READY;
                        status.setText("Playback could not start because another application is using audio. Please try again.");
                        status.announceForAccessibility("Playback could not start because another application is using audio.");
                        return;
                    }
                    if (startPlay()) {
                        status.setText("Playing " + names.get(index) + ", " + fmt(m.getDuration()) + " long.");
                    } else {
                        status.setText("This file could not be started. Press Play to try again.");
                    }
                }
            });
            mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(MediaPlayer m) { completed(); }
            });
            mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override
                public boolean onError(MediaPlayer m, int what, int extra) {
                    prepared = false;
                    state = ERROR;
                    setPlayLabel(false);
                    String msg = "This file cannot be played on this phone. Press Play to try again, or Next for the next file.";
                    status.setText(msg);
                    status.announceForAccessibility(msg);
                    return true;
                }
            });
            mp.prepareAsync();
        } catch (Exception e) {
            status.setText("This file cannot be opened.");
        }
    }

    private boolean requestFocus() {
        if (Build.VERSION.SDK_INT >= 26) {
            if (focus == null) focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
                    .setOnAudioFocusChangeListener(new AudioManager.OnAudioFocusChangeListener() {
                        @Override
                        public void onAudioFocusChange(int c) {
                            if (c == AudioManager.AUDIOFOCUS_LOSS || c == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) pausePlay();
                        }
                    }).build();
            return am.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        }
        return true;
    }

    private void applySpeed() {
        try {
            PlaybackParams p = mp.getPlaybackParams();
            p.setSpeed(speed);
            mp.setPlaybackParams(p);
        } catch (Exception ignored) {}
    }

    private boolean startPlay() {
        if (mp == null || !prepared) return false;
        try {
            mp.start();
        } catch (Exception e) {
            state = ERROR;
            setPlayLabel(false);
            return false;
        }
        applySpeed();
        wantPlay = true;
        state = PLAYING;
        setPlayLabel(true);
        // Sound only: a video is watched, so it stops when he leaves. Sound carries on with the screen off.
        if (!video && AppSettings.keepPlaying(this)) PlaybackKeepAlive.start(this, names.isEmpty() ? "" : names.get(index));
        return true;
    }

    private void pausePlay() {
        if (mp != null && prepared && mp.isPlaying()) mp.pause();
        wantPlay = false;
        state = PAUSED;
        setPlayLabel(false);
        PlaybackKeepAlive.stop(this);
    }

    private void setPlayLabel(boolean playing) {
        playBtn.setText(playing ? "Pause" : "Play");
        playBtn.setContentDescription(playing ? "Pause" : "Play");
    }

    private void togglePlay() {
        if (state == ERROR) {
            // Recovery: try the same file again from the start rather than leaving him stuck.
            status.setText("Trying this file again.");
            status.announceForAccessibility("Trying this file again.");
            wantPlay = true;
            load(index);
            return;
        }
        if (mp == null || !prepared) { status.setText(state == LOADING ? "Still loading." : "There is nothing loaded to play."); return; }
        if (mp.isPlaying()) {
            pausePlay();
            status.setText("Paused at " + timeText());
            return;
        }
        if (!requestFocus()) {
            String msg = "Playback could not start because another application is using audio. Please try again.";
            status.setText(msg);
            status.announceForAccessibility(msg);
            return;
        }
        if (startPlay()) status.setText("Playing " + names.get(index) + ".");
        else status.setText("This file could not be started. Press Play to try again.");
    }

    private void completed() {
        if (repeat == 1) { mp.seekTo(0); startPlay(); return; }
        state = COMPLETED;
        next(false);
    }

    /** A fresh shuffled order: every track once, the current one first so it does not jump. */
    private void newOrder() {
        order.clear();
        for (int i = 0; i < uris.size(); i++) order.add(i);
        java.util.Collections.shuffle(order, rnd);
        int at = order.indexOf(index);
        if (at > 0) { order.remove(at); order.add(0, index); }
        orderPos = 0;
    }

    private void next(boolean user) {
        if (uris.size() == 1) {
            if (repeat == 2 || user) { wantPlay = true; load(0); } else { setPlayLabel(false); state = COMPLETED; status.setText("Finished."); }
            return;
        }
        int n;
        if (shuffle) {
            if (order.size() != uris.size() || orderPos < 0) newOrder();
            orderPos++;
            if (orderPos >= order.size()) {
                // Every track has been played once. Repeat All starts a new order; otherwise it ends.
                if (repeat == 2) newOrder();
                else {
                    setPlayLabel(false);
                    state = COMPLETED;
                    status.setText("End of the list. Every track has been played once.");
                    status.announceForAccessibility("End of the list.");
                    return;
                }
            }
            n = order.get(orderPos);
        } else {
            n = index + 1;
            if (n >= uris.size()) {
                if (repeat == 2 || user) n = 0;
                else { setPlayLabel(false); state = COMPLETED; status.setText("End of the list."); return; }
            }
        }
        history.add(index);
        wantPlay = true;
        load(n);
    }

    private void previous() {
        try { if (mp != null && prepared && mp.getCurrentPosition() > 3000) { mp.seekTo(0); status.setText("Back to the start."); return; } } catch (Exception ignored) {}
        if (!history.isEmpty()) {
            // Back through what was actually played, which is what Previous means in Shuffle.
            int n = history.remove(history.size() - 1);
            if (n >= 0 && n < uris.size()) {
                if (shuffle && order.size() == uris.size()) orderPos = order.indexOf(n);
                wantPlay = true;
                load(n);
                return;
            }
        }
        int n = index - 1;
        if (n < 0) n = uris.size() - 1;
        wantPlay = true;
        load(n);
    }

    private void pickSpeed() {
        final float[] v = {0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f};
        String[] n = new String[v.length];
        int checked = 2;
        for (int i = 0; i < v.length; i++) { n[i] = String.format(Locale.US, "%.2f", v[i]).replaceAll("0+$", "").replaceAll("\\.$", "") + "x"; if (Math.abs(v[i] - speed) < 0.01f) checked = i; }
        new AlertDialog.Builder(this).setTitle("Playback speed").setSingleChoiceItems(n, checked, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface d, int w) {
                d.dismiss();
                speed = v[w];
                prefs.edit().putFloat("speed", speed).apply();
                refreshLabels();
                if (mp != null && prepared && mp.isPlaying()) applySpeed();
                status.setText(speedBtn.getContentDescription());
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private void moreOptions() {
        new AlertDialog.Builder(this).setTitle("More Options").setItems(new String[] {"Share", "Delete"}, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface d, int w) { if (w == 0) share(); else confirmDelete(); }
        }).setNegativeButton("Cancel", null).show();
    }

    private void share() {
        try {
            Intent i = new Intent(Intent.ACTION_SEND);
            String t = getContentResolver().getType(uris.get(index));
            i.setType(t == null ? (video ? "video/*" : "audio/*") : t);
            i.putExtra(Intent.EXTRA_STREAM, uris.get(index));
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, "Share"));
        } catch (Exception e) { status.setText("It could not be shared."); }
    }

    private void confirmDelete() {
        new AlertDialog.Builder(this).setTitle("Delete file").setMessage("Delete " + names.get(index) + " from the phone? This cannot be undone.")
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { doDelete(); }
                }).setNegativeButton("Cancel", null).show();
    }

    private void doDelete() {
        Uri u = uris.get(index);
        deleting = u;
        try {
            if (Build.VERSION.SDK_INT >= 30 && "media".equals(u.getAuthority())) {
                List<Uri> l = new ArrayList<Uri>();
                l.add(u);
                startIntentSenderForResult(MediaStore.createDeleteRequest(getContentResolver(), l).getIntentSender(), REQ_DELETE, null, 0, 0, 0);
            } else {
                int n = getContentResolver().delete(u, null, null);
                if (n > 0) removeCurrent(); else status.setText("This file could not be deleted.");
            }
        } catch (Exception e) { status.setText("This file could not be deleted."); }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_DELETE) {
            if (res == RESULT_OK) removeCurrent(); else status.setText("Not deleted.");
        }
    }

    private void removeCurrent() {
        releasePlayer();
        uris.remove(index);
        names.remove(index);
        status.setText("File deleted.");
        if (uris.isEmpty()) { finish(); return; }
        if (index >= uris.size()) index = 0;
        wantPlay = true;
        load(index);
    }

    // ---- full screen
    private void setFull(boolean on) {
        if (!video) return;
        full = on;
        panel.setVisibility(on ? View.GONE : View.VISIBLE);
        titleView.setVisibility(on ? View.GONE : View.VISIBLE);
        showBtn.setVisibility(on ? View.VISIBLE : View.GONE);
        int f = on ? (View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN) : View.SYSTEM_UI_FLAG_VISIBLE;
        getWindow().getDecorView().setSystemUiVisibility(f);
        if (on) { showBtn.announceForAccessibility("Full screen. Press Show player controls to bring the controls back."); showBtn.requestFocus(); }
        else { status.setText("Player controls shown."); playBtn.requestFocus(); }
    }

    private void releasePlayer() {
        prepared = false;
        if (mp != null) { try { mp.reset(); } catch (Exception ignored) {} mp.release(); mp = null; }
    }

    @Override
    protected void onPause() {
        // The screen going off pauses the screen, not the sound. Sound keeps playing unless he has
        // turned that off in Settings, and a video still stops because it is being watched.
        boolean keep = !video && AppSettings.keepPlaying(this) && mp != null && prepared && mp.isPlaying();
        if (!keep) pausePlay();
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (full) { setFull(false); return; }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        PlaybackKeepAlive.stop(this);
        releasePlayer();
        if (Build.VERSION.SDK_INT >= 26 && focus != null) am.abandonAudioFocusRequest(focus);
        super.onDestroy();
    }
}
