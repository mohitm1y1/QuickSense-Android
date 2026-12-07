package com.quicksense.reader;

import android.app.Activity;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Choose alarm tone: bundled tones each with a preview, or the phone's own sound picker. Cancel and Save at the bottom. */
public class AlarmToneActivity extends Activity {
    private static final int REQ_OWN = 41;
    private String tone;
    private final Button[] rows = new Button[ClockStore.TONES + 1];
    private Button own;
    private TextView status;
    private MediaPlayer mp;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        tone = getIntent().getStringExtra("tone");
        if (tone == null) tone = "raw:1";
        LinearLayout body = Ui.page(this, "Choose alarm tone", "Press a tone to choose it and hear it once. Press Preview to hear it again. "
                + "Press Choose your own alarm tone to use a sound from your phone. Press Save to keep your choice, or Cancel to leave without changing.", false, true);
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        float d = getResources().getDisplayMetrics().density;
        for (int i = 1; i <= ClockStore.TONES; i++) {
            final int n = i;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            Button pick = Ui.bigButton(this, "Tone " + n, "", 0xFF1E88E5);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(0, Math.round(10 * d), Math.round(6 * d), Math.round(4 * d));
            pick.setLayoutParams(lp);
            Button prev = Ui.bigButton(this, "Preview", "Preview Tone " + n, 0xFF546E7A);
            LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp2.setMargins(0, Math.round(10 * d), 0, Math.round(4 * d));
            prev.setLayoutParams(lp2);
            prev.setTextSize(18);
            rows[n] = pick;
            row.addView(pick);
            row.addView(prev);
            body.addView(row);
            pick.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { tone = "raw:" + n; refresh(); playRaw(n); status.setText("Tone " + n + ", selected."); }
            });
            prev.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { playRaw(n); status.setText("Playing Tone " + n + "."); }
            });
        }
        own = Ui.bigButton(this, "Choose your own alarm tone", "Choose your own alarm tone", 0xFF00897B);
        body.addView(own);
        own.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER);
                i.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM | RingtoneManager.TYPE_RINGTONE);
                i.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true);
                i.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false);
                i.putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Your own alarm tone");
                if (tone.startsWith("uri:")) i.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(tone.substring(4)));
                startActivityForResult(i, REQ_OWN);
            }
        });
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        Button cancel = Ui.bigButton(this, "Cancel", "Cancel", 0xFF455A64);
        Button save = Ui.bigButton(this, "Save", "Save", 0xFF2E7D32);
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        l1.setMargins(0, Math.round(20 * d), Math.round(6 * d), 0);
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        l2.setMargins(Math.round(6 * d), Math.round(20 * d), 0, 0);
        cancel.setLayoutParams(l1);
        save.setLayoutParams(l2);
        bar.addView(cancel);
        bar.addView(save);
        body.addView(bar);
        cancel.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { finish(); } });
        save.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setResult(RESULT_OK, new Intent().putExtra("tone", tone)); finish(); }
        });
        refresh();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_OWN || res != RESULT_OK || data == null) return;
        Uri u = data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
        tone = u == null ? "" : "uri:" + u;
        refresh();
        status.setText("Your own tone: " + ClockStore.toneName(this, tone) + ", selected.");
        play(u == null ? RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) : u);
    }

    private void refresh() {
        for (int i = 1; i <= ClockStore.TONES; i++) {
            String s = "Tone " + i + (tone.equals("raw:" + i) ? ", selected" : ", not selected");
            rows[i].setText(s);
            rows[i].setContentDescription(s);
        }
        boolean mine = !tone.startsWith("raw:");
        String s = mine ? "Your own alarm tone: " + ClockStore.toneName(this, tone) + ", selected" : "Choose your own alarm tone";
        own.setText(s);
        own.setContentDescription(s);
    }

    private void stopPlayer() {
        try { if (mp != null) { mp.release(); } } catch (Exception ignored) {}
        mp = null;
    }

    private void playRaw(int n) {
        try {
            stopPlayer();
            int rid = ClockStore.toneRes(this, n);
            mp = MediaPlayer.create(this, rid, new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build(), 0);
            if (mp != null) mp.start();
        } catch (Exception e) { status.setText("That tone could not be played."); }
    }

    private void play(Uri u) {
        try {
            stopPlayer();
            mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build());
            mp.setDataSource(this, u);
            mp.prepare();
            mp.start();
        } catch (Exception e) { status.setText("That tone could not be played."); }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopPlayer();
    }
}
