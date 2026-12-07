package com.quicksense.reader;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

/** Fires when a reminder is due: shows a notification and speaks the title. */
public class ReminderReceiver extends BroadcastReceiver {
    static final String CHANNEL = "reminders";

    static void ensureChannel(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm.getNotificationChannel(CHANNEL) != null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription("Reminders you set in QuickSense");
        ch.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build());
        nm.createNotificationChannel(ch);
    }

    @Override
    public void onReceive(final Context ctx, Intent intent) {
        final int id = intent.getIntExtra("id", 0);
        String t = intent.getStringExtra("title");
        final String title = t == null ? "" : t;
        ensureChannel(ctx);
        Intent open = new Intent(ctx, RemindersActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(ctx, 0, open, PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        Notification.Builder nb = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(ctx, CHANNEL) : new Notification.Builder(ctx);
        nb.setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle("Reminder")
                .setContentText(title)
                .setContentIntent(pi)
                .setAutoCancel(true);
        if (Build.VERSION.SDK_INT < 26) nb.setPriority(Notification.PRIORITY_HIGH).setDefaults(Notification.DEFAULT_ALL);
        try {
            ((NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE)).notify(1000 + id, nb.build());
        } catch (Exception ignored) {}
        final PendingResult pr = goAsync();
        final Handler h = new Handler(Looper.getMainLooper());
        final TextToSpeech[] box = new TextToSpeech[1];
        final boolean[] finished = {false};
        final Runnable finish = new Runnable() {
            @Override
            public void run() {
                if (finished[0]) return;
                finished[0] = true;
                try { if (box[0] != null) { box[0].stop(); box[0].shutdown(); } } catch (Exception ignored) {}
                pr.finish();
            }
        };
        h.postDelayed(finish, 20000);
        box[0] = AppSettings.newTts(ctx.getApplicationContext(), new TextToSpeech.OnInitListener() {
            @Override
            public void onInit(int st) {
                if (st != TextToSpeech.SUCCESS || box[0] == null) { h.post(finish); return; }
                box[0].setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String u) {}
                    @Override public void onError(String u) { h.post(finish); }
                    @Override public void onDone(String u) { h.post(finish); }
                });
                box[0].speak("Reminder: " + title, TextToSpeech.QUEUE_FLUSH, null, "reminder");
            }
        });
    }
}
