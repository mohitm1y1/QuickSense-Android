package com.quicksense.reader;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioFormat;
import android.media.AudioPlaybackCaptureConfiguration;
import android.media.AudioAttributes;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;

import java.io.File;
import java.io.RandomAccessFile;

/** Records in the background with a notification. Each pause or stop closes a finished segment. */
public class RecordService extends Service {
    static final String ACT_START = "start", ACT_PAUSE = "pause", ACT_STOP = "stop";
    private static final String CH = "recording";
    private static final int NID = 77;

    // state read by the screen
    static volatile boolean running;
    static volatile boolean paused;
    static volatile String draftId = "";
    static volatile long elapsedBase;      // ms recorded in earlier segments
    static volatile long segmentStart;     // uptime when the current segment started
    static volatile String lastEvent = "";

    static long elapsed() { return elapsedBase + (running && !paused ? SystemClock.uptimeMillis() - segmentStart : 0); }

    private volatile Thread worker;
    private volatile boolean stopFlag;
    private MediaProjection projection;
    private Draft draft;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable notifTick = new Runnable() {
        @Override
        public void run() {
            if (running) { update(); h.postDelayed(this, 2000); }
        }
    };

    @Override public IBinder onBind(Intent i) { return null; }

    private void channel() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm.getNotificationChannel(CH) == null) nm.createNotificationChannel(new NotificationChannel(CH, "Recording", NotificationManager.IMPORTANCE_LOW));
    }

    private Notification build(String text) {
        Intent open = new Intent(this, RecordScreenActivity.class).putExtra("draft", draftId);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int fl = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, fl);
        Intent stop = new Intent(this, RecordService.class).setAction(ACT_STOP);
        PendingIntent ps = PendingIntent.getService(this, 1, stop, fl);
        Notification.Builder nb = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CH) : new Notification.Builder(this);
        nb.setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle("QuickSense recording").setContentText(text)
                .setContentIntent(pi).setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "Stop", ps).build());
        return nb.build();
    }

    private void update() {
        long s = elapsed() / 1000;
        String t = (paused ? "Paused, " : "Recording, ") + s / 60 + " minutes " + s % 60 + " seconds";
        try { ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(NID, build(t)); } catch (Exception ignored) {}
    }

    @Override
    public int onStartCommand(Intent i, int flags, int startId) {
        if (i == null) { stopSelf(); return START_NOT_STICKY; }
        String a = i.getAction();
        if (ACT_STOP.equals(a)) { finishSegment("stopped"); return START_NOT_STICKY; }
        if (ACT_PAUSE.equals(a)) { finishSegment("paused"); return START_NOT_STICKY; }
        if (!ACT_START.equals(a)) return START_NOT_STICKY;
        if (running && !paused) return START_NOT_STICKY;
        String id = i.getStringExtra("draft");
        File dir = new File(Draft.root(this), id == null ? "" : id);
        draft = Draft.load(dir);
        if (draft == null) { lastEvent = "The draft could not be found."; stopSelf(); return START_NOT_STICKY; }
        boolean internal = "internal".equals(draft.mode) || "dual".equals(draft.mode);
        boolean dual = "dual".equals(draft.mode);
        channel();
        Notification n = build("Starting");
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                int type = dual ? (ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION | ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
                        : internal ? ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION : ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
                startForeground(NID, n, type);
            } else startForeground(NID, n);
        } catch (Exception e) {
            lastEvent = "Android did not allow background recording.";
            running = false;
            stopSelf();
            return START_NOT_STICKY;
        }
        if (internal) {
            try {
                MediaProjectionManager mp = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
                projection = mp.getMediaProjection(i.getIntExtra("code", 0), (Intent) i.getParcelableExtra("data"));
            } catch (Exception e) { projection = null; }
            if (projection == null) {
                lastEvent = "Internal audio was not allowed.";
                draft.touch("paused");
                running = false;
                stopForeground(true);
                stopSelf();
                return START_NOT_STICKY;
            }
        }
        draftId = draft.id;
        elapsedBase = draft.durationMs();
        segmentStart = SystemClock.uptimeMillis();
        paused = false;
        running = true;
        stopFlag = false;
        stopReason = false;
        lastEvent = "Recording started.";
        draft.touch("recording");
        final File seg = draft.nextSegment();
        worker = new Thread(new Runnable() { @Override public void run() { record(seg); } });
        worker.start();
        h.removeCallbacks(notifTick);
        h.post(notifTick);
        return START_NOT_STICKY;
    }

    private void record(File seg) {
        AudioRecord ar = null;
        AudioRecord mic2 = null;
        android.media.audiofx.AcousticEchoCanceler aec = null;
        RandomAccessFile out = null;
        long written = 0;
        String endStatus = "paused";
        try {
            int chCfg = draft.channels == 2 ? AudioFormat.CHANNEL_IN_STEREO : AudioFormat.CHANNEL_IN_MONO;
            AudioFormat af = new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(draft.rate).setChannelMask(chCfg).build();
            int min = AudioRecord.getMinBufferSize(draft.rate, chCfg, AudioFormat.ENCODING_PCM_16BIT);
            int size = Math.max(min * 2, 16384);
            if ("internal".equals(draft.mode) || "dual".equals(draft.mode)) {
                AudioPlaybackCaptureConfiguration cfg = new AudioPlaybackCaptureConfiguration.Builder(projection)
                        .addMatchingUsage(AudioAttributes.USAGE_MEDIA).addMatchingUsage(AudioAttributes.USAGE_GAME)
                        .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).build();
                ar = new AudioRecord.Builder().setAudioFormat(af).setBufferSizeInBytes(size).setAudioPlaybackCaptureConfig(cfg).build();
                if ("dual".equals(draft.mode)) {
                    mic2 = new AudioRecord.Builder().setAudioSource(MediaRecorder.AudioSource.MIC).setAudioFormat(af).setBufferSizeInBytes(size).build();
                    if (mic2.getState() != AudioRecord.STATE_INITIALIZED) throw new IllegalStateException("mic not ready");
                }
            } else {
                ar = new AudioRecord.Builder().setAudioSource(MediaRecorder.AudioSource.MIC).setAudioFormat(af).setBufferSizeInBytes(size).build();
                try {
                    if (android.media.audiofx.AcousticEchoCanceler.isAvailable()) {
                        aec = android.media.audiofx.AcousticEchoCanceler.create(ar.getAudioSessionId());
                        if (aec != null) aec.setEnabled(true);
                    }
                } catch (Throwable ignored) { }
            }
            if (ar.getState() != AudioRecord.STATE_INITIALIZED) throw new IllegalStateException("not ready");
            out = new RandomAccessFile(seg, "rw");
            out.setLength(0);
            WavUtil.writeHeader(out, draft.rate, draft.channels, 0);
            out.seek(WavUtil.HEADER);
            ar.startRecording();
            if (mic2 != null) mic2.startRecording();
            byte[] buf = new byte[size];
            byte[] buf2 = new byte[size];
            long lastFlush = SystemClock.uptimeMillis();
            while (!stopFlag) {
                int n;
                if (mic2 != null) {
                    // Dual audio: the microphone sets the pace; the phone's own sound is added when it is available.
                    n = mic2.read(buf, 0, buf.length);
                    if (n > 0) {
                        int m = ar.read(buf2, 0, n, AudioRecord.READ_NON_BLOCKING);
                        for (int q = 0; q + 1 < Math.min(n, Math.max(m, 0)); q += 2) {
                            int a1 = (short) ((buf[q] & 0xFF) | (buf[q + 1] << 8));
                            int b1 = (short) ((buf2[q] & 0xFF) | (buf2[q + 1] << 8));
                            int s1 = Math.max(-32768, Math.min(32767, a1 + b1));
                            buf[q] = (byte) (s1 & 0xFF);
                            buf[q + 1] = (byte) ((s1 >> 8) & 0xFF);
                        }
                    }
                } else n = ar.read(buf, 0, buf.length);
                if (n > 0) {
                    out.write(buf, 0, n);
                    written += n;
                } else if (n < 0) throw new IllegalStateException("read error");
                long now = SystemClock.uptimeMillis();
                if (now - lastFlush > 5000) {
                    // keep the header right so a crash loses at most a few seconds
                    long pos = out.getFilePointer();
                    WavUtil.writeHeader(out, draft.rate, draft.channels, written);
                    out.seek(pos);
                    lastFlush = now;
                }
            }
        } catch (Throwable e) {
            endStatus = "interrupted";
            lastEvent = "Recording was interrupted. Finished parts are kept.";
        } finally {
            try { if (aec != null) aec.release(); } catch (Exception ignored) {}
            try { if (mic2 != null) { try { mic2.stop(); } catch (Exception ignored) {} mic2.release(); } } catch (Exception ignored) {}
            try { if (ar != null) { try { ar.stop(); } catch (Exception ignored) {} ar.release(); } } catch (Exception ignored) {}
            try {
                if (out != null) { WavUtil.writeHeader(out, draft.rate, draft.channels, written); out.close(); }
            } catch (Exception ignored) {}
        }
        final String es = endStatus;
        final boolean wasStop = stopReason;
        h.post(new Runnable() {
            @Override
            public void run() {
                String st = es.equals("interrupted") ? "interrupted" : (wasStop ? "stopped" : "paused");
                draft.touch(st);
                if (st.equals("interrupted")) lastEvent = "Recording was interrupted. Finished parts are kept.";
                else lastEvent = st.equals("stopped") ? "Recording stopped." : "Recording paused.";
                paused = true;
                elapsedBase = draft.durationMs();
                if (projection != null) { try { projection.stop(); } catch (Exception ignored) {} projection = null; }
                running = false;
                h.removeCallbacks(notifTick);
                stopForeground(true);
                stopSelf();
            }
        });
    }

    private volatile boolean stopReason;

    private void finishSegment(String why) {
        stopReason = "stopped".equals(why);
        stopFlag = true;
        if (worker == null || !worker.isAlive()) {
            running = false;
            stopForeground(true);
            stopSelf();
        }
    }

    @Override
    public void onTaskRemoved(Intent root) {
        // The app was swiped away: keep what is recorded so far.
        super.onTaskRemoved(root);
    }

    @Override
    public void onDestroy() {
        stopFlag = true;
        h.removeCallbacks(notifTick);
        super.onDestroy();
    }
}
