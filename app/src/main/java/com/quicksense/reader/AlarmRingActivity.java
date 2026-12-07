package com.quicksense.reader;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

/** The screen shown over the lock screen while an alarm or timer rings: Stop and Snooze. */
public class AlarmRingActivity extends Activity {
    private final BroadcastReceiver done = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { finish(); }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true); }
        else getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        String label = getIntent().getStringExtra("label");
        float d = getResources().getDisplayMetrics().density;
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(android.view.Gravity.CENTER_VERTICAL);
        col.setPadding(Math.round(24 * d), Math.round(24 * d), Math.round(24 * d), Math.round(24 * d));
        col.setBackgroundColor(0xFFFFFFFF);
        TextView t = Ui.text(this, label == null ? "Alarm" : label, 34, true);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        t.setTextColor(0xFF4527A0);
        t.setAccessibilityHeading(true);
        col.addView(t);
        Button stop = Ui.bigButton(this, "Stop", "Stop", 0xFFC62828);
        int left = getIntent().getIntExtra("left", 0);
        Button snooze = Ui.bigButton(this, "Snooze", "Snooze, " + left + (left == 1 ? " time left" : " times left") + ". Rings again in " + ClockStore.SNOOZE_MINUTES + " minutes", 0xFF1E88E5);
        col.addView(stop);
        if (left > 0) {
            snooze.setText("Snooze, " + left + " left");
            col.addView(snooze);
        }
        setContentView(col);
        stop.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { send(AlarmRingService.ACTION_STOP); }
        });
        snooze.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { send(AlarmRingService.ACTION_SNOOZE); }
        });
        ContextCompat.registerReceiver(this, done, new IntentFilter(AlarmRingService.STOPPED), ContextCompat.RECEIVER_NOT_EXPORTED);
    }

    private void send(String action) {
        Intent i = new Intent(this, AlarmRingService.class).setAction(action);
        startService(i);
        finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try { unregisterReceiver(done); } catch (Exception ignored) {}
    }
}
