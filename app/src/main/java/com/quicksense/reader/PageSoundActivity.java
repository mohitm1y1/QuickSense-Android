package com.quicksense.reader;

import android.app.Activity;
import android.content.Intent;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;

/** Choose page sound: seven sounds, each with a preview. Cancel and Save at the bottom. */
public class PageSoundActivity extends Activity {
    private int selected;
    private final Button[] rows = new Button[8];
    private TextView status;
    private MediaPlayer mp;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        selected = AppSettings.pageSoundChoice(this);
        LinearLayout body = Ui.page(this, "Choose page sound", "Pick the sound that plays when a page turns. Press a sound to choose it and hear it once. "
                + "Press Preview to hear it again. Press Save to keep your choice, or Cancel to leave without changing. Page 7 is the original page sound.", false, true);
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        float d = getResources().getDisplayMetrics().density;
        for (int i = 1; i <= 7; i++) {
            final int n = i;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            Button pick = Ui.bigButton(this, "Page " + n, "", 0xFF1E88E5);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(0, Math.round(10 * d), Math.round(6 * d), Math.round(4 * d));
            pick.setLayoutParams(lp);
            Button prev = Ui.bigButton(this, "Preview", "Preview Page " + n, 0xFF546E7A);
            LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp2.setMargins(0, Math.round(10 * d), 0, Math.round(4 * d));
            prev.setLayoutParams(lp2);
            prev.setTextSize(18);
            rows[n] = pick;
            row.addView(pick);
            row.addView(prev);
            body.addView(row);
            pick.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { selected = n; refresh(); play(n); status.setText("Page " + n + ", selected."); }
            });
            prev.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { play(n); status.setText("Playing Page " + n + "."); }
            });
        }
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
            @Override public void onClick(View v) {
                AppSettings.setPageSoundChoice(PageSoundActivity.this, selected);
                AppSettings.setPageSound(PageSoundActivity.this, true);
                finish();
            }
        });
        // Help last: the same bar as other screens, placed under the page.
        refresh();
    }

    private void refresh() {
        for (int i = 1; i <= 7; i++) {
            String s = "Page " + i + (i == selected ? ", selected" : ", not selected");
            rows[i].setText(s);
            rows[i].setContentDescription(s);
        }
    }

    private void play(int n) {
        try {
            if (mp != null) { mp.release(); mp = null; }
            if (n < 7) {
                int rid = getResources().getIdentifier("page" + n, "raw", getPackageName());
                mp = MediaPlayer.create(this, rid);
            } else {
                File c = AppSettings.customSound(this);
                if (c.exists() && c.length() > 0) {
                    mp = new MediaPlayer();
                    mp.setDataSource(c.getAbsolutePath());
                    mp.prepare();
                } else mp = MediaPlayer.create(this, R.raw.page_flip);
            }
            if (mp != null) mp.start();
        } catch (Exception e) {
            status.setText("That sound could not be played.");
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (mp != null) { mp.release(); mp = null; }
    }
}
