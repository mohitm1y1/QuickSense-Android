package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** The sleep timer chooser, same design as the Document Reader: 1 to 30 minutes. */
final class SleepDialog {
    interface OnChosen { void minutes(int m); }

    static String minutesText(int m) { return m + (m == 1 ? " minute" : " minutes"); }

    static void show(final Activity a, final OnChosen cb, final Runnable announceMin, final Runnable announceMax) {
        final int[] mins = {1};
        float d = a.getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(16 * d);
        box.setPadding(pad, pad, pad, pad);
        TextView intro = new TextView(a);
        intro.setText("Reading aloud keeps going and pages turn by themselves until the time ends. Then reading stops. Choose 1 to 30 minutes, then press OK.");
        intro.setTextSize(16);
        intro.setFocusable(true);
        box.addView(intro);
        final TextView time = new TextView(a);
        time.setTextSize(32);
        time.setGravity(android.view.Gravity.CENTER);
        time.setFocusable(true);
        time.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        time.setText(minutesText(1));
        box.addView(time);
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button dec = new Button(a);
        dec.setText("Decrease time");
        dec.setAllCaps(false);
        Button inc = new Button(a);
        inc.setText("Increase time");
        inc.setAllCaps(false);
        row.addView(dec, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(inc, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(row);
        dec.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mins[0] <= 1) { announceMin.run(); return; }
                mins[0]--;
                time.setText(minutesText(mins[0]));
            }
        });
        inc.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mins[0] >= 30) { announceMax.run(); return; }
                mins[0]++;
                time.setText(minutesText(mins[0]));
            }
        });
        LinearLayout quick = new LinearLayout(a);
        quick.setOrientation(LinearLayout.HORIZONTAL);
        final int[] opts = {1, 5, 10, 15};
        for (int i = 0; i < opts.length; i++) {
            final int o = opts[i];
            Button qb = new Button(a);
            qb.setText(String.valueOf(o));
            qb.setContentDescription(minutesText(o));
            qb.setAllCaps(false);
            quick.addView(qb, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            qb.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { mins[0] = o; time.setText(minutesText(o)); }
            });
        }
        box.addView(quick);
        ScrollView sv = new ScrollView(a);
        sv.addView(box);
        new AlertDialog.Builder(a).setTitle("Sleep timer").setView(sv)
                .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dlg, int w) { cb.minutes(mins[0]); }
                }).setNegativeButton("Cancel", null).show();
    }
}
