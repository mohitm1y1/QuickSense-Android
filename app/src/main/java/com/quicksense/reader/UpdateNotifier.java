package com.quicksense.reader;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

/**
 * One notification when a newer QuickSense is published. The same version is never announced twice:
 * the version that was announced is remembered, and the notification is only posted when the check
 * finds something newer than that.
 */
final class UpdateNotifier {
    static final String CHANNEL = "updates";
    static final int ID = 2001;

    private UpdateNotifier() {}

    /** True when this exact version was already announced. */
    static boolean alreadyAnnounced(Context c, String version) {
        if (version == null || version.isEmpty()) return true;
        return version.equals(c.getSharedPreferences("update", Context.MODE_PRIVATE).getString("notified", ""));
    }

    static void createChannel(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null || nm.getNotificationChannel(CHANNEL) != null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL, "App updates", NotificationManager.IMPORTANCE_DEFAULT);
        ch.setDescription("One notification when a newer version of QuickSense is published.");
        ch.setShowBadge(true);
        nm.createNotificationChannel(ch);
    }

    /** True when Android will let us post a notification at all. */
    static boolean allowed(Context c) {
        if (Build.VERSION.SDK_INT < 33) return true;
        return c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
    }

    /** Posts the one notification for this version, or does nothing if it was already posted. */
    static void announce(Context c, String version) {
        if (version == null || version.isEmpty() || alreadyAnnounced(c, version)) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null || !allowed(c)) return;
        createChannel(c);
        Intent in = new Intent(c, UpdateActivity.class);
        in.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 0, in, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String text = "QuickSense " + version + " is available. Open to see what is new and install it.";
        Notification.Builder b = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("QuickSense " + version + " is available")
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true);
        nm.notify(ID, b.build());
        c.getSharedPreferences("update", Context.MODE_PRIVATE).edit().putString("notified", version).apply();
    }
}
