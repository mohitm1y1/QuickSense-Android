package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;

/** Recorder settings: a default for each choice, or Ask every time. */
public class RecorderSettingsActivity extends Activity {
    private SharedPreferences prefs;
    private Button fmtB, modeB, chB, qB, sysB;
    private TextView status;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        prefs = RecTools.prefs(this);
        LinearLayout body = Ui.page(this, "Recorder settings", "Choose a default for each setting, or Ask every time. "
                + "A setting with a default is not asked when you press Record. Press a setting to change it.");
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        fmtB = Ui.bigButton(this, "", "Default format", 0xFF1E88E5);
        modeB = Ui.bigButton(this, "", "Default mode", 0xFF1E88E5);
        chB = Ui.bigButton(this, "", "Default channels", 0xFF1E88E5);
        qB = Ui.bigButton(this, "", "Default quality", 0xFF1E88E5);
        body.addView(fmtB); body.addView(modeB); body.addView(chB); body.addView(qB);
        sysB = Ui.bigButton(this, "", "Record system sound", 0xFF1E88E5);
        body.addView(sysB);
        sysB.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
            boolean on = !prefs.getBoolean("sys_sound", false);
            prefs.edit().putBoolean("sys_sound", on).apply();
            refresh();
            status.setText(on ? "Record system sound is on. Needs Android 10 or newer. Use headphones to avoid echo." : "Record system sound is off."); } });
        fmtB.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
            pick("Default format", "d_fmt", new String[] {"ask", "m4a", "wav", "mp3"}, new String[] {"Ask every time", RecTools.formatName("m4a"), RecTools.formatName("wav"), RecTools.formatName("mp3")}); } });
        modeB.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
            ArrayList<String> ids = new ArrayList<String>(), names = new ArrayList<String>();
            ids.add("ask"); names.add("Ask every time");
            ids.add("mic"); names.add("Microphone");
            if (Build.VERSION.SDK_INT >= 29) { ids.add("internal"); names.add("Internal audio only"); }
            pick("Default mode", "d_mode", ids.toArray(new String[0]), names.toArray(new String[0])); } });
        chB.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
            pick("Default channels", "d_ch", new String[] {"ask", "1", "2"}, new String[] {"Ask every time", "Mono", "Stereo"}); } });
        qB.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
            pick("Default quality", "d_rate", new String[] {"ask", "16000", "22050", "44100", "48000"},
                    new String[] {"Ask every time", RecTools.rateName(16000), RecTools.rateName(22050), RecTools.rateName(44100), RecTools.rateName(48000)}); } });
        refresh();
    }

    private static String nameOf(String v, String[] ids, String[] names) {
        for (int i = 0; i < ids.length; i++) if (ids[i].equals(v)) return names[i];
        return "Ask every time";
    }

    private void refresh() {
        String f = prefs.getString("d_fmt", "ask"), m = prefs.getString("d_mode", "ask"), c = prefs.getString("d_ch", "ask"), q = prefs.getString("d_rate", "ask");
        set(sysB, "Record system sound", prefs.getBoolean("sys_sound", false) ? "On" : "Off");
        set(fmtB, "Default format", f.equals("ask") ? "Ask every time" : f.equals("m4a") ? "M4A" : f.equals("mp3") ? "MP3" : "WAV");
        set(modeB, "Default mode", m.equals("ask") ? "Ask every time" : RecTools.modeName(m));
        set(chB, "Default channels", c.equals("ask") ? "Ask every time" : c.equals("2") ? "Stereo" : "Mono");
        set(qB, "Default quality", q.equals("ask") ? "Ask every time" : RecTools.rateName(Integer.parseInt(q)));
    }

    private void set(Button b, String label, String val) {
        b.setText(label + ": " + val);
        b.setContentDescription(label + ": " + val + ". Press to change");
    }

    private void pick(String title, final String key, final String[] ids, final String[] names) {
        new AlertDialog.Builder(this).setTitle(title).setItems(names, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                prefs.edit().putString(key, ids[w]).apply();
                refresh();
                status.setText("Saved. " + names[w] + ".");
            }
        }).setNegativeButton("Cancel", null).show();
    }
}
