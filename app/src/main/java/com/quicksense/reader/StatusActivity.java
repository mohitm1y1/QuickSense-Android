package com.quicksense.reader;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.BatteryManager;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.DateFormat;
import java.util.Date;

/** Status: time, date, battery, charging and connection in one place. Press Refresh to update. Offline. */
public class StatusActivity extends Activity {
    private LinearLayout box;
    private TextView live;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, "Status", "Time, date, battery and connection at a glance.", false, true);
        Button refresh = Ui.bigButton(this, "Refresh", "Refresh", 0xFF2E7D32);
        Button say = Ui.bigButton(this, "Say all", "Say all", 0xFF1565C0);
        body.addView(refresh);
        body.addView(say);
        live = Ui.text(this, "", 18, true);
        live.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(live);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        body.addView(box);
        refresh.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { draw(); live.setText("Updated."); } });
        say.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { live.setText(""); live.setText(all()); } });
        draw();
    }

    @Override protected void onResume() { super.onResume(); if (box != null) draw(); }

    private String[] lines() {
        Date now = new Date();
        String time = DateFormat.getTimeInstance(DateFormat.SHORT).format(now);
        String date = DateFormat.getDateInstance(DateFormat.FULL).format(now);
        String bat = "Battery: unknown", chg = "Charging: unknown";
        try {
            Intent i = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (i != null) {
                int lvl = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), sc = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                int st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                if (lvl >= 0 && sc > 0) bat = "Battery: " + (lvl * 100 / sc) + " percent";
                boolean c = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL;
                chg = c ? (st == BatteryManager.BATTERY_STATUS_FULL ? "Charging: battery full, plugged in" : "Charging: yes") : "Charging: no";
            }
        } catch (Exception ignored) {}
        String net = "Connection: unknown";
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkInfo ni = cm == null ? null : cm.getActiveNetworkInfo();
            if (ni == null || !ni.isConnected()) net = "Connection: none, you are offline";
            else if (ni.getType() == ConnectivityManager.TYPE_WIFI) net = "Connection: Wi-Fi connected";
            else if (ni.getType() == ConnectivityManager.TYPE_MOBILE) net = "Connection: mobile data";
            else net = "Connection: connected";
        } catch (Exception ignored) {}
        return new String[] {"Time: " + time, "Date: " + date, bat, chg, net};
    }

    private String all() {
        StringBuilder sb = new StringBuilder();
        for (String s : lines()) sb.append(s).append(". ");
        return sb.toString().trim();
    }

    private void draw() {
        box.removeAllViews();
        for (String s : lines()) {
            TextView t = Ui.text(this, s, 24, true);
            t.setPadding(0, 14, 0, 14);
            box.addView(t);
        }
    }
}
