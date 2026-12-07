package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;

/**
 * Optional anonymous usage counts and crash reports. Off until the user chooses Allow, and the choice can be
 * changed in Settings. No names, no content, no account. The app works the same with or without it, and offline.
 */
final class Telemetry {
    private Telemetry() {}

    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("telemetry", Context.MODE_PRIVATE); }

    static boolean asked(Context c) { return sp(c).contains("allowed"); }

    static boolean enabled(Context c) { return sp(c).getBoolean("allowed", false); }

    static void setEnabled(Context c, boolean on) {
        sp(c).edit().putBoolean("allowed", on).apply();
        TelemetryBackend.setCollection(c.getApplicationContext(), on);
    }

    /** Apply the saved choice at start. Collection stays off when nothing was chosen. */
    static void init(Context c) { TelemetryBackend.setCollection(c.getApplicationContext(), enabled(c)); }

    /** Counts that a feature was opened. Only the feature name is sent, and only when allowed. */
    static void feature(Context c, String name) {
        if (!enabled(c)) return;
        TelemetryBackend.event(c.getApplicationContext(), name);
    }

    static void askIfNeeded(final Activity a) {
        if (asked(a) || !TelemetryBackend.AVAILABLE) return;
        new AlertDialog.Builder(a).setTitle("Help improve QuickSense")
                .setMessage("You can send anonymous usage counts and crash reports. They show which features are used and what breaks, "
                        + "so the app can be fixed. No names, no documents, no notes, no passwords and no account are sent. "
                        + "It is off until you choose. You can change it later in Settings. The app works the same either way.")
                .setPositiveButton("Allow", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { setEnabled(a, true); }
                })
                .setNegativeButton("Don't allow", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { setEnabled(a, false); }
                }).show();
    }
}
