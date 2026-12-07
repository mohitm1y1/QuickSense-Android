package com.quicksense.reader;

import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The Timer tab: set hours, minutes and seconds, then Start, Pause and Reset. Rings even when the app is closed. */
final class TimerTab implements ClockTab {
    private final Handler h = new Handler(Looper.getMainLooper());
    private Runnable tick;
    private ClockActivity act;
    private LinearLayout box;
    private static long lastH, lastM, lastS = 30; // remembered between visits

    @Override
    public void show(final ClockActivity a, LinearLayout b) {
        hide();
        act = a;
        box = b;
        final int st = ClockStore.timerState(a);
        final TextView time = Ui.text(a, "", 40, true);
        time.setTypeface(null, android.graphics.Typeface.BOLD);
        final EditText eh = field(a, "Hours", lastH), em = field(a, "Minutes", lastM), es = field(a, "Seconds", lastS);
        if (st == 0) {
            box.addView(Ui.text(a, "Set your timer", 22, true));
            box.addView(eh);
            box.addView(em);
            box.addView(es);
        } else {
            box.addView(time);
        }
        final Button go = Ui.bigButton(a, st == 1 ? "Pause" : "Start", st == 1 ? "Pause timer" : "Start timer", st == 1 ? 0xFF6D4C41 : 0xFF2E7D32);
        Button reset = Ui.bigButton(a, "Reset", "Reset timer", 0xFF455A64);
        box.addView(go);
        box.addView(reset);
        go.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int s = ClockStore.timerState(a);
                if (s == 1) { ClockStore.timerPause(a); a.say("Timer paused. " + spoken(ClockStore.timerRemain(a)) + " left."); }
                else if (s == 2) { ClockStore.timerStart(a, ClockStore.timerRemain(a), ClockStore.timerTotal(a)); a.say("Timer resumed. " + spoken(ClockStore.timerRemain(a)) + " left."); }
                else {
                    long total = (num(eh) * 3600L + num(em) * 60L + num(es)) * 1000L;
                    if (total <= 0) { a.say("Set a time greater than zero first."); return; }
                    lastH = num(eh); lastM = num(em); lastS = num(es);
                    ClockStore.timerStart(a, total, total);
                    a.say("Timer started for " + spoken(total) + ".");
                }
                rebuild();
            }
        });
        reset.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { ClockStore.timerClear(a); a.say("Timer reset."); rebuild(); }
        });
        if (st != 0) {
            time.setText(clock(left(a)));
            // Focusable text that always holds the current value. No live region, so nothing is announced on each tick;
            // the screen reader reads the up-to-date value when the text is focused.
            time.setFocusable(true);
            time.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            if (st == 1) {
                tick = new Runnable() {
                    @Override
                    public void run() {
                        if (ClockStore.timerState(a) != 1) { rebuild(); return; }
                        String t = clock(left(a));
                        if (!t.contentEquals(time.getText())) time.setText(t);
                        h.postDelayed(this, 200);
                    }
                };
                h.postDelayed(tick, 200);
            }
        }
    }

    private void rebuild() {
        box.removeAllViews();
        show(act, box);
    }

    private static long left(ClockActivity a) {
        int s = ClockStore.timerState(a);
        if (s == 1) return Math.max(0, ClockStore.timerEnd(a) - System.currentTimeMillis());
        return ClockStore.timerRemain(a);
    }

    private static EditText field(ClockActivity a, String hint, long v) {
        EditText e = new EditText(a);
        e.setHint(hint);
        e.setContentDescription(hint);
        e.setText(String.valueOf(v));
        e.setTextSize(22);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setFilters(new android.text.InputFilter[] {new android.text.InputFilter.LengthFilter(3)});
        e.setMinHeight(Math.round(56 * a.getResources().getDisplayMetrics().density));
        return e;
    }

    private static long num(EditText e) { try { return Long.parseLong(e.getText().toString().trim()); } catch (Exception x) { return 0; } }

    static String clock(long ms) {
        long s = (ms + 999) / 1000;
        return s >= 3600 ? String.format(java.util.Locale.US, "%02d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
                : String.format(java.util.Locale.US, "%02d:%02d", s / 60, s % 60);
    }

    static String spoken(long ms) {
        long s = (ms + 999) / 1000, hh = s / 3600, mm = (s % 3600) / 60, ss = s % 60;
        StringBuilder sb = new StringBuilder();
        if (hh > 0) sb.append(hh).append(hh == 1 ? " hour " : " hours ");
        if (mm > 0) sb.append(mm).append(mm == 1 ? " minute " : " minutes ");
        if (ss > 0 || sb.length() == 0) sb.append(ss).append(ss == 1 ? " second" : " seconds");
        return sb.toString().trim();
    }

    @Override
    public void hide() {
        if (tick != null) { h.removeCallbacks(tick); tick = null; }
    }
}
