package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/** The Listen screen: Sleep timer, Speed and Change voices above; Previous page, Play/Pause, Next page at the bottom. */
final class ListenUi {
    interface Host {
        void onPlayPause();
        void onPrev();
        void onNext();
        void onSleep();
        void onSpeed();
        void onVoices();
        void onUp();
    }

    static final float[] SPEEDS = {1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.25f, 2.5f, 3.0f, 4.0f, 5.0f};

    final LinearLayout view;
    final TextView pageText, status;
    final Button play, prev, next, sleep, speed, voices;

    ListenUi(Activity a, String intro, final Host h) {
        float d = a.getResources().getDisplayMetrics().density;
        view = new LinearLayout(a);
        view.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(16 * d);
        view.setPadding(pad, Math.round(36 * d), pad, pad);
        Button up = Ui.bigButton(a, "Navigate Up", "Navigate Up", 0xFF455A64);
        up.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { h.onUp(); } });
        view.addView(up);
        TextView title = Ui.text(a, "Listen", 34, true);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setAccessibilityHeading(true);
        view.addView(title);
        view.addView(Ui.text(a, intro, 16, true));
        pageText = Ui.text(a, "", 24, true);
        pageText.setGravity(Gravity.CENTER);
        pageText.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        view.addView(pageText);
        status = Ui.text(a, "", 18, true);
        status.setGravity(Gravity.CENTER);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        view.addView(status);
        view.addView(new View(a), new LinearLayout.LayoutParams(-1, 0, 1f));
        sleep = Ui.bigButton(a, "Sleep timer", "Sleep timer", 0xFF3949AB);
        speed = Ui.bigButton(a, "Speed", "Speed", 0xFF6D4C41);
        voices = Ui.bigButton(a, "Change voices", "Change voices", 0xFF00838F);
        view.addView(sleep);
        view.addView(speed);
        view.addView(voices);
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        prev = small(a, "Previous page", 0xFF546E7A);
        play = small(a, "Play", 0xFFC62828);
        next = small(a, "Next page", 0xFF546E7A);
        row.addView(prev);
        row.addView(play);
        row.addView(next);
        view.addView(row);
        play.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { h.onPlayPause(); } });
        prev.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { h.onPrev(); } });
        next.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { h.onNext(); } });
        sleep.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { h.onSleep(); } });
        speed.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { h.onSpeed(); } });
        voices.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { h.onVoices(); } });
        setPlaying(false);
        setSpeedLabel(a);
    }

    private static Button small(Activity a, String label, int color) {
        Button bt = Ui.bigButton(a, label, label, color);
        bt.setTextSize(18);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        int m = Math.round(3 * a.getResources().getDisplayMetrics().density);
        lp.setMargins(m, m, m, m);
        bt.setLayoutParams(lp);
        return bt;
    }

    void setPlaying(boolean on) {
        play.setText(on ? "Pause" : "Play");
        play.setContentDescription(on ? "Pause" : "Play");
    }

    void setPages(int current, int count) {
        pageText.setText("Page " + (current + 1) + " of " + count);
        prev.setEnabled(current > 0);
        next.setEnabled(current < count - 1);
    }

    static String speedName(float v) {
        return String.format(Locale.US, "%.2f", v).replaceAll("0+$", "").replaceAll("\\.$", "") + "x";
    }

    void setSpeedLabel(Activity a) {
        String s = "Speed " + speedName(AppSettings.rate(a));
        speed.setText(s);
        speed.setContentDescription(s + ". Press to change");
    }

    /** The Listen speed list, 1x to 5x. The speed is the speech rate only: pitch is set apart and does not move. */
    static void pickSpeed(final Activity a, final Runnable changed) {
        String[] n = new String[SPEEDS.length];
        int checked = -1;
        float cur = AppSettings.rate(a);
        for (int i = 0; i < n.length; i++) { n[i] = speedName(SPEEDS[i]); if (Math.abs(SPEEDS[i] - cur) < 0.01f) checked = i; }
        new AlertDialog.Builder(a).setTitle("Speed, now " + speedName(cur)).setSingleChoiceItems(n, checked, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface d, int w) {
                d.dismiss();
                AppSettings.setRate(a, SPEEDS[w]);
                changed.run();
            }
        }).setNegativeButton("Cancel", null).show();
    }
}
