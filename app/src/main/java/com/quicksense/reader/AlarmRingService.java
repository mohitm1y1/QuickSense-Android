package com.quicksense.reader;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;

/** Plays the alarm tone (rising volume, looping) and vibrates until Stop or Snooze, or for five minutes. */
public class AlarmRingService extends Service {
    static final String ACTION_STOP = "com.quicksense.reader.ALARM_STOP";
    static final String ACTION_SNOOZE = "com.quicksense.reader.ALARM_SNOOZE";
    static final String STOPPED = "com.quicksense.reader.ALARM_STOPPED";
    private static final String CHANNEL = "alarm_ring";
    private static final int NID = 4242;
    private final Handler h = new Handler(Looper.getMainLooper());
    private MediaPlayer mp;
    private PowerManager.WakeLock wl;
    private String tone = "", label = "Alarm";
    private int left;
    private float vol = 0.1f;
    private boolean ringing;

    @Override public IBinder onBind(Intent i) { return null; }

    @Override
    public int onStartCommand(Intent in, int flags, int startId) {
        String a = in == null ? null : in.getAction();
        if (ACTION_STOP.equals(a)) { finishRinging(); return START_NOT_STICKY; }
        if (ACTION_SNOOZE.equals(a)) { if (left > 0) ClockStore.scheduleSnooze(this, tone, left - 1); finishRinging(); return START_NOT_STICKY; }
        if (in != null && in.hasExtra("left")) left = in.getIntExtra("left", 0);
        if (in != null) {
            tone = in.getStringExtra("tone") == null ? "" : in.getStringExtra("tone");
            label = in.getStringExtra("label") == null ? "Alarm" : in.getStringExtra("label");
        }
        if (ringing) return START_NOT_STICKY;
        ringing = true;
        startForegroundNow();
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "quicksense:alarm");
        wl.acquire(6 * 60 * 1000L);
        playTone();
        vibrate();
        h.postDelayed(new Runnable() { @Override public void run() { finishRinging(); } }, 5 * 60 * 1000L);
        return START_NOT_STICKY;
    }

    private PendingIntent self(String action, int code) {
        Intent i = new Intent(this, AlarmRingService.class).setAction(action);
        int f = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        return Build.VERSION.SDK_INT >= 26 ? PendingIntent.getForegroundService(this, code, i, f) : PendingIntent.getService(this, code, i, f);
    }

    private void startForegroundNow() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Alarms and timers", NotificationManager.IMPORTANCE_HIGH);
            ch.setSound(null, null);
            ch.setBypassDnd(true);
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(this, AlarmRingActivity.class).putExtra("label", label).putExtra("left", left)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int f = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent full = PendingIntent.getActivity(this, 11, open, f);
        Notification.Builder nb = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        nb.setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(label)
                .setContentText("Press Stop to silence it.")
                .setCategory(Notification.CATEGORY_ALARM)
                .setOngoing(true)
                .setContentIntent(full)
                .setFullScreenIntent(full, true)
                .addAction(new Notification.Action.Builder(null, "Stop", self(ACTION_STOP, 12)).build());
        if (left > 0) nb.addAction(new Notification.Action.Builder(null, "Snooze, " + left + " left", self(ACTION_SNOOZE, 13)).build());
        if (Build.VERSION.SDK_INT < 26) nb.setPriority(Notification.PRIORITY_MAX);
        if (Build.VERSION.SDK_INT >= 29) startForeground(NID, nb.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        else startForeground(NID, nb.build());
        try { startActivity(open); } catch (Exception ignored) {} // works when the app is allowed to show over others
    }

    private void playTone() {
        try {
            mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            boolean set = false;
            if (tone.startsWith("raw:")) {
                int n = 1;
                try { n = Integer.parseInt(tone.substring(4)); } catch (Exception ignored) {}
                int rid = ClockStore.toneRes(this, n);
                if (rid != 0) {
                    AssetFileDescriptor afd = getResources().openRawResourceFd(rid);
                    mp.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
                    afd.close();
                    set = true;
                }
            } else if (tone.startsWith("uri:")) {
                try { mp.setDataSource(this, Uri.parse(tone.substring(4))); set = true; } catch (Exception ignored) {}
            }
            if (!set) {
                mp.reset();
                mp.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build());
                mp.setDataSource(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM));
            }
            mp.setLooping(true);
            mp.setVolume(vol, vol);
            mp.prepare();
            mp.start();
            h.postDelayed(new Runnable() {
                @Override public void run() {
                    if (mp == null) return;
                    vol = Math.min(1f, vol + 0.1f);
                    try { mp.setVolume(vol, vol); } catch (Exception ignored) {}
                    if (vol < 1f) h.postDelayed(this, 1000);
                }
            }, 1000);
        } catch (Exception e) {
            // No sound could be played: the notification and vibration still tell the user.
        }
    }

    private void vibrate() {
        try {
            Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            long[] p = {0, 700, 500};
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createWaveform(p, 0), new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build());
            else v.vibrate(p, 0);
        } catch (Exception ignored) {}
    }

    private void finishRinging() {
        h.removeCallbacksAndMessages(null);
        try { if (mp != null) { mp.stop(); mp.release(); } } catch (Exception ignored) {}
        mp = null;
        try { ((Vibrator) getSystemService(Context.VIBRATOR_SERVICE)).cancel(); } catch (Exception ignored) {}
        try { if (wl != null && wl.isHeld()) wl.release(); } catch (Exception ignored) {}
        ringing = false;
        sendBroadcast(new Intent(STOPPED).setPackage(getPackageName()));
        stopForeground(true);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        try { if (mp != null) { mp.release(); mp = null; } } catch (Exception ignored) {}
        try { if (wl != null && wl.isHeld()) wl.release(); } catch (Exception ignored) {}
    }
}
