package com.quicksense.reader;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

/**
 * Keeps a playing file alive while the screen is off or the app is in the background. It holds no
 * sound of its own: the player does that. What it does is keep the app out of the freezer and give
 * him a notification he can press to come back to the player.
 *
 * Started when a file starts playing and stopped when it stops, so it never runs for nothing.
 */
public class PlaybackKeepAlive extends Service {
    static final String CHANNEL = "playback";
    static final int NID = 4211;

    static void start(Context c, String title) {
        Intent i = new Intent(c, PlaybackKeepAlive.class);
        i.putExtra("title", title == null ? "" : title);
        try {
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
        } catch (Throwable ignored) { }
    }

    static void stop(Context c) {
        try { c.stopService(new Intent(c, PlaybackKeepAlive.class)); } catch (Throwable ignored) { }
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String title = intent == null ? "" : intent.getStringExtra("title");
        if (title == null || title.isEmpty()) title = "Your file";
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Playing", NotificationManager.IMPORTANCE_LOW);
            ch.setSound(null, null);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(this, PlayerActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int f = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent full = PendingIntent.getActivity(this, 12, open, f);
        Notification.Builder nb = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        nb.setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("Playing: " + title)
                .setContentText("Press to open the player.")
                .setCategory(Notification.CATEGORY_TRANSPORT)
                .setOngoing(true)
                .setContentIntent(full);
        if (Build.VERSION.SDK_INT >= 29) startForeground(NID, nb.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        else startForeground(NID, nb.build());
        // If the system ever kills this, there is no point restarting it without the player.
        return START_NOT_STICKY;
    }
}
