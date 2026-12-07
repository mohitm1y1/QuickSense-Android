package com.quicksense.reader;

import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** The Alarm tab: Add new alarm, a permission check, and the list of alarms. */
final class AlarmTab implements ClockTab {
    @Override
    public void show(final ClockActivity a, LinearLayout box) {
        Button add = Ui.bigButton(a, "Add new alarm", "Add new alarm", 0xFF2E7D32);
        box.addView(add);
        add.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { a.startActivityForResult(new Intent(a, AlarmEditActivity.class), ClockActivity.REQ_ALARM); }
        });
        permissions(a, box);
        TextView h = Ui.text(a, "Your alarms", 24, true);
        h.setTypeface(null, android.graphics.Typeface.BOLD);
        h.setAccessibilityHeading(true);
        h.setPadding(0, Math.round(16 * a.getResources().getDisplayMetrics().density), 0, 0);
        box.addView(h);
        List<ClockStore.Alarm> l = ClockStore.list(a);
        if (l.isEmpty()) { box.addView(Ui.text(a, "You have not set any alarm", 18, true)); return; }
        for (final ClockStore.Alarm m : l) {
            String line = ClockStore.timeText(m) + ", " + ClockStore.repeatText(m) + ", " + (m.enabled ? "on" : "off");
            if (m.snoozes > 0) line += ", snooze " + ClockStore.snoozeText(m.snoozes);
            TextView t = Ui.text(a, line, 20, true);
            t.setTypeface(null, android.graphics.Typeface.BOLD);
            t.setPadding(0, Math.round(14 * a.getResources().getDisplayMetrics().density), 0, 0);
            box.addView(t);
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            final String tt = ClockStore.timeText(m);
            Button edit = small(a, "Edit", "Edit alarm " + tt, 0xFF1E88E5);
            Button on = small(a, m.enabled ? "Turn off" : "Turn on", (m.enabled ? "Turn off alarm " : "Turn on alarm ") + tt, 0xFF6D4C41);
            Button del = small(a, "Delete", "Delete alarm " + tt, 0xFFC62828);
            row.addView(edit);
            row.addView(on);
            row.addView(del);
            box.addView(row);
            edit.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { a.startActivityForResult(new Intent(a, AlarmEditActivity.class).putExtra("id", m.id), ClockActivity.REQ_ALARM); }
            });
            on.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    ClockStore.setEnabled(a, m.id, !m.enabled);
                    ClockStore.Alarm n = ClockStore.get(a, m.id);
                    String msg;
                    if (n != null && n.enabled) msg = "Alarm " + tt + " is on. It will play after " + ClockStore.span(ClockStore.next(n, System.currentTimeMillis()) - System.currentTimeMillis()) + ".";
                    else if (!m.enabled) msg = "That date has passed, so the alarm stays off.";
                    else msg = "Alarm " + tt + " is off.";
                    a.say(msg);
                    refresh(a);
                }
            });
            del.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    new AlertDialog.Builder(a).setTitle("Delete alarm").setMessage(tt + ", " + ClockStore.repeatText(m))
                            .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                                @Override public void onClick(DialogInterface d, int w) { ClockStore.remove(a, m.id); a.say("Alarm deleted."); refresh(a); }
                            }).setNegativeButton("Cancel", null).show();
                }
            });
        }
    }

    private static void refresh(ClockActivity a) { a.onResume(); }

    private static Button small(ClockActivity a, String t, String d, int color) {
        Button b = Ui.bigButton(a, t, d, color);
        b.setTextSize(17);
        b.setMinHeight(Math.round(56 * a.getResources().getDisplayMetrics().density));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(3, 6, 3, 2);
        b.setLayoutParams(lp);
        return b;
    }

    /** Shows only the settings that still need the user's action, each with a button. */
    private void permissions(final ClockActivity a, LinearLayout box) {
        if (!a.notifAllowed()) {
            box.addView(Ui.text(a, "Notification permission needed. Alarms use a notification to show on the lock screen.", 18, true));
            Button b = Ui.bigButton(a, "Allow notifications", "Allow notifications", 0xFF2E7D32);
            box.addView(b);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { if (Build.VERSION.SDK_INT >= 33) a.requestPermissions(new String[] {android.Manifest.permission.POST_NOTIFICATIONS}, ClockActivity.REQ_NOTIF); }
            });
        }
        if (Build.VERSION.SDK_INT >= 34) {
            NotificationManager nm = (NotificationManager) a.getSystemService(Context.NOTIFICATION_SERVICE);
            if (!nm.canUseFullScreenIntent()) {
                box.addView(Ui.text(a, "To show the Stop screen over the lock screen, allow full screen alarms. Without it, the alarm still rings and the notification has Stop.", 18, true));
                Button b = Ui.bigButton(a, "Allow full screen", "Allow full screen alarms", 0xFF2E7D32);
                box.addView(b);
                b.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        a.startActivity(new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:" + a.getPackageName())));
                    }
                });
            }
        }
        PowerManager pm = (PowerManager) a.getSystemService(Context.POWER_SERVICE);
        if (Build.VERSION.SDK_INT >= 23 && !pm.isIgnoringBatteryOptimizations(a.getPackageName())) {
            box.addView(Ui.text(a, "For the most reliable alarms, open app settings, choose Battery, then choose Unrestricted. Some phones stop apps that run in the background.", 18, true));
            Button b = Ui.bigButton(a, "App settings", "Open app settings", 0xFF1E88E5);
            box.addView(b);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { a.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.getPackageName()))); }
            });
        }
    }

    @Override public void hide() {}
}
