package com.quicksense.reader;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** Fires when an alarm, the timer or a snooze is due, and starts the ringing service. */
public class AlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent in) {
        String kind = in.getStringExtra("kind");
        int id = in.getIntExtra("id", 0);
        String tone = in.getStringExtra("tone");
        String label = "Alarm";
        int left = 0;
        if ("alarm".equals(kind)) {
            ClockStore.Alarm a = ClockStore.get(c, id);
            if (a == null || !a.enabled) return;
            tone = a.tone;
            left = a.snoozes;
            label = "Alarm " + ClockStore.timeText(a);
            ClockStore.afterRing(c, id);
        } else if ("timer".equals(kind)) {
            ClockStore.timerClear(c);
            label = "Timer finished";
            tone = ClockStore.defaultTone(c);
        } else if ("snooze".equals(kind)) {
            label = "Alarm";
            left = in.getIntExtra("left", 0);
        } else {
            return;
        }
        Intent s = new Intent(c, AlarmRingService.class);
        s.putExtra("tone", tone == null ? "" : tone).putExtra("label", label).putExtra("left", left);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(s); else c.startService(s);
    }
}
