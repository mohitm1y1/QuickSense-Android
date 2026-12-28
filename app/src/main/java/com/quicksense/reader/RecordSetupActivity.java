package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

/** One screen for a new recording: title, format, quality, mode and channel, then OK. */
public class RecordSetupActivity extends Activity {
    private EditText title;
    private TextView status;
    private Button bFmt, bQual, bMode, bCh;
    private String fmt, mode;
    private int rate, ch;   // 0 means not chosen yet

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, "New recording", "Set the title and options, then press OK. The recording screen opens next.");
        TextView th = Ui.text(this, "Title", 20, true);
        th.setAccessibilityHeading(true);
        body.addView(th);
        title = new EditText(this);
        title.setText("Recording " + new SimpleDateFormat("yyyy-MM-dd HH-mm", Locale.US).format(new Date()));
        title.setSelectAllOnFocus(true);
        title.setSingleLine(true);
        title.setContentDescription("Recording title, edit box");
        body.addView(title);
        // defaults from Settings; "ask" starts unselected
        String f = RecTools.defFormat(this);
        fmt = f.equals("ask") ? null : f;
        String m = RecTools.defMode(this);
        if (!m.equals("ask") && (m.equals("dual") || m.equals("internal")) && Build.VERSION.SDK_INT < 29) m = "mic";
        mode = m.equals("ask") ? null : m;
        String c = RecTools.defChannels(this);
        ch = c.equals("ask") ? 0 : (c.equals("2") ? 2 : 1);
        String q = RecTools.defQuality(this);
        rate = 0;
        if (!q.equals("ask")) { try { rate = Integer.parseInt(q); } catch (Exception e) { rate = 44100; } }
        bFmt = picker(body, new View.OnClickListener() { @Override public void onClick(View v) { pickFormat(); } });
        bQual = picker(body, new View.OnClickListener() { @Override public void onClick(View v) { pickQuality(); } });
        bMode = picker(body, new View.OnClickListener() { @Override public void onClick(View v) { pickMode(); } });
        bCh = picker(body, new View.OnClickListener() { @Override public void onClick(View v) { pickChannels(); } });
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        Button ok = Ui.bigButton(this, "OK", "OK, start the recording screen", 0xFF2E7D32);
        body.addView(ok);
        ok.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { done(); } });
        refresh();
    }

    private Button picker(LinearLayout body, View.OnClickListener l) {
        Button x = Ui.bigButton(this, "-", "-", 0xFF455A64);
        x.setOnClickListener(l);
        body.addView(x);
        return x;
    }

    private void set(Button x, String label, String value) {
        String t = label + ": " + (value == null ? "not chosen" : value);
        x.setText(t);
        x.setContentDescription(t + ". Press to change.");
    }

    private void refresh() {
        set(bFmt, "Format", fmt == null ? null : RecTools.formatName(fmt));
        set(bQual, "Quality", rate == 0 ? null : RecTools.rateName(rate));
        set(bMode, "Mode", mode == null ? null : RecTools.modeName(mode));
        set(bCh, "Channel", "stereo".equals(mode) ? "Stereo, set by the mode" : (ch == 0 ? null : (ch == 2 ? "Stereo" : "Mono")));
    }

    private void choose(String name, final String[] items, final java.util.function.IntConsumer pick) {
        new AlertDialog.Builder(this).setTitle(name).setItems(items, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface x, int w) { pick.accept(w); refresh(); }
        }).setNegativeButton("Cancel", null).show();
    }

    private void pickFormat() {
        choose("Format", new String[] {RecTools.formatName("m4a"), RecTools.formatName("wav"), RecTools.formatName("mp3")}, new java.util.function.IntConsumer() {
            @Override public void accept(int w) { fmt = w == 0 ? "m4a" : w == 1 ? "wav" : "mp3"; }
        });
    }

    private final int[] rates = {16000, 22050, 44100, 48000};

    private void pickQuality() {
        String[] n = new String[4];
        for (int i = 0; i < 4; i++) n[i] = RecTools.rateName(rates[i]);
        choose("Quality", n, new java.util.function.IntConsumer() {
            @Override public void accept(int w) { rate = rates[w]; }
        });
    }

    private boolean dualMicSupported() {
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            return Build.VERSION.SDK_INT >= 28 && am.getMicrophones().size() >= 2;
        } catch (Exception e) { return false; }
    }

    private void pickMode() {
        final ArrayList<String> ids = new ArrayList<String>(), names = new ArrayList<String>();
        ids.add("mic"); names.add("Microphone");
        if (Build.VERSION.SDK_INT >= 29) { ids.add("internal"); names.add("Internal audio only, Android 10 and newer"); }
        if (dualMicSupported()) { ids.add("stereo"); names.add("Dual microphone stereo"); }
        choose("Mode", names.toArray(new String[0]), new java.util.function.IntConsumer() {
            @Override public void accept(int w) { mode = ids.get(w); }
        });
    }

    private void pickChannels() {
        if ("stereo".equals(mode)) { status.setText("The mode Dual microphone stereo always records in stereo."); return; }
        choose("Channel", new String[] {"Mono", "Stereo"}, new java.util.function.IntConsumer() {
            @Override public void accept(int w) { ch = w + 1; }
        });
    }

    private void done() {
        if (fmt == null) { status.setText("Choose the format first."); bFmt.requestFocus(); return; }
        if (rate == 0) { status.setText("Choose the quality first."); bQual.requestFocus(); return; }
        if (mode == null) { status.setText("Choose the mode first."); bMode.requestFocus(); return; }
        if (ch == 0 && !"stereo".equals(mode)) { status.setText("Choose the channel first."); bCh.requestFocus(); return; }
        if ("mic".equals(mode) && RecTools.sysSound(this) && Build.VERSION.SDK_INT >= 29) mode = "dual";
        String n = RecTools.safeName(title.getText().toString());
        if (n.isEmpty()) n = "Recording";
        Intent i = new Intent(this, RecordScreenActivity.class);
        i.putExtra("title", n).putExtra("fmt", fmt).putExtra("mode", mode).putExtra("rate", rate).putExtra("ch", "stereo".equals(mode) ? 2 : ch);
        startActivity(i);
        finish();
    }
}
