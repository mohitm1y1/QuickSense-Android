package com.quicksense.reader;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;

/** My Player: choose audio or video. */
public class MyPlayerActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, "My Player", "Play audio and video files from your phone. Choose Audios or Videos, open a folder, then open a file. "
                + "The player has play, pause, seek, previous, next, repeat, shuffle and playback speed. Speed, shuffle and repeat are remembered. "
                + "Only formats the phone's own player supports will play. You can also open a media file from another app with My Player. "
                + "The phone asks for permission to see your audio and video files.");
        android.widget.Button a = Ui.bigButton(this, "Audios", "Audios", 0xFF00897B);
        android.widget.Button v = Ui.bigButton(this, "Videos", "Videos", 0xFF3949AB);
        body.addView(a);
        body.addView(v);
        a.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View x) { startActivity(new Intent(MyPlayerActivity.this, MediaBrowseActivity.class).putExtra("video", false)); }
        });
        v.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View x) { startActivity(new Intent(MyPlayerActivity.this, MediaBrowseActivity.class).putExtra("video", true)); }
        });
    }
}
