package com.quicksense.reader;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** The Stopwatch tab: Start, Stop, Lap and Reset. Keeps counting while you use other tabs. */
final class StopwatchTab implements ClockTab {
    private static boolean running;
    private static long base;   // elapsedRealtime when it last started
    private static long before; // time counted before the last start
    private static final List<Long> laps = new ArrayList<>();
    private final Handler h = new Handler(Looper.getMainLooper());
    private Runnable tick;
    private ClockActivity act;
    private LinearLayout box;

    private static long elapsed() { return running ? before + SystemClock.elapsedRealtime() - base : before; }

    static String fmt(long ms) {
        long cs = ms / 10, s = cs / 100, m = s / 60, hh = m / 60;
        return hh > 0 ? String.format(java.util.Locale.US, "%d:%02d:%02d.%02d", hh, m % 60, s % 60, cs % 100)
                : String.format(java.util.Locale.US, "%02d:%02d.%02d", m, s % 60, cs % 100);
    }

    /** Whole seconds: 00:01, 00:02 ... with hours when needed. */
    static String big(long ms) {
        long s = ms / 1000;
        return s >= 3600 ? String.format(java.util.Locale.US, "%02d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
                : String.format(java.util.Locale.US, "%02d:%02d", s / 60, s % 60);
    }

    static String spoken(long ms) {
        long s = ms / 1000, m = s / 60, hh = m / 60;
        StringBuilder sb = new StringBuilder();
        if (hh > 0) sb.append(hh).append(hh == 1 ? " hour " : " hours ");
        if (m % 60 > 0) sb.append(m % 60).append(m % 60 == 1 ? " minute " : " minutes ");
        sb.append(s % 60).append(" point ").append(String.format(java.util.Locale.US, "%02d", (ms / 10) % 100)).append(" seconds");
        return sb.toString();
    }

    @Override
    public void show(final ClockActivity a, LinearLayout b) {
        hide();
        act = a;
        box = b;
        final TextView time = Ui.text(a, big(elapsed()), 44, true);
        time.setTypeface(null, android.graphics.Typeface.BOLD);
        // Focusable text that always holds the current value; no live region, so no announcement on each tick.
        time.setFocusable(true);
        time.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        box.addView(time);
        Button go = Ui.bigButton(a, running ? "Stop" : "Start", running ? "Stop stopwatch" : "Start stopwatch", running ? 0xFFC62828 : 0xFF2E7D32);
        Button lap = Ui.bigButton(a, "Lap", "Lap", 0xFF1E88E5);
        Button reset = Ui.bigButton(a, "Reset", "Reset stopwatch", 0xFF455A64);
        box.addView(go);
        box.addView(lap);
        box.addView(reset);
        if (!laps.isEmpty()) {
            TextView hd = Ui.text(a, "Laps", 24, true);
            hd.setTypeface(null, android.graphics.Typeface.BOLD);
            hd.setAccessibilityHeading(true);
            box.addView(hd);
            for (int i = laps.size() - 1; i >= 0; i--) {
                long split = laps.get(i) - (i == 0 ? 0 : laps.get(i - 1));
                box.addView(Ui.text(a, "Lap " + (i + 1) + ", " + fmt(split) + ", total " + fmt(laps.get(i)), 18, true));
            }
        }
        go.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (running) { before = elapsed(); running = false; a.say("Stopped at " + spoken(before) + "."); }
                else { base = SystemClock.elapsedRealtime(); running = true; a.say("Started."); }
                rebuild();
            }
        });
        lap.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!running) { a.say("Start the stopwatch first."); return; }
                long e = elapsed();
                long split = e - (laps.isEmpty() ? 0 : laps.get(laps.size() - 1));
                laps.add(e);
                a.say("Lap " + laps.size() + ", " + spoken(split) + ".");
                rebuild();
            }
        });
        reset.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { running = false; before = 0; laps.clear(); a.say("Stopwatch reset."); rebuild(); }
        });
        if (running) {
            tick = new Runnable() {
                @Override public void run() {
                    String t = big(elapsed());
                    if (!t.contentEquals(time.getText())) time.setText(t);
                    h.postDelayed(this, 100);
                }
            };
            h.postDelayed(tick, 100);
        }
    }

    private void rebuild() {
        box.removeAllViews();
        show(act, box);
    }

    @Override
    public void hide() {
        if (tick != null) { h.removeCallbacks(tick); tick = null; }
    }
}
