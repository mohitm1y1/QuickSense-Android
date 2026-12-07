package com.quicksense.reader;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Clock: Alarm, Timer, Stopwatch and World clock tabs at the bottom. */
public class ClockActivity extends Activity {
    static final int REQ_ALARM = 21, REQ_NOTIF = 22;
    private LinearLayout box;
    private TextView status;
    private final ClockTab[] tabs = {new AlarmTab(), new TimerTab(), new StopwatchTab(), new WorldClockTab()};
    private final String[] names = {"Alarm", "Timer", "Stopwatch", "World clock"};
    private final Button[] btns = new Button[4];
    private int tab;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, "Clock", null, false, false);
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        body.addView(box);
        LinearLayout root = (LinearLayout) ((android.view.ViewGroup) findViewById(android.R.id.content)).getChildAt(0);
        float d = getResources().getDisplayMetrics().density;
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(Math.round(8 * d), Math.round(4 * d), Math.round(8 * d), 0);
        for (int i = 0; i < 4; i++) {
            final int n = i;
            Button t = Ui.bigButton(this, names[i], names[i], 0xFF455A64);
            t.setTextSize(15);
            t.setMinHeight(Math.round(60 * d));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(Math.round(3 * d), 0, Math.round(3 * d), 0);
            t.setLayoutParams(lp);
            t.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { select(n, true); } });
            btns[i] = t;
            row.addView(t);
        }
        root.addView(row);
        root.addView(Ui.bar(this, true));
        select(0, false);
    }

    private void select(int n, boolean say) {
        tabs[tab].hide();
        tab = n;
        for (int i = 0; i < 4; i++) {
            boolean on = i == n;
            ((android.graphics.drawable.GradientDrawable) btns[i].getBackground()).setColor(on ? 0xFF4527A0 : 0xFF455A64);
            btns[i].setContentDescription(names[i] + (on ? ", selected" : ""));
        }
        box.removeAllViews();
        tabs[n].show(this, box);
        if (say) say(names[n] + " tab.");
    }

    /** Short spoken and visible message at the top. */
    void say(String s) {
        status.setText("");
        status.setText(s);
    }

    @Override
    protected void onResume() {
        super.onResume();
        box.removeAllViews();
        tabs[tab].show(this, box);
    }

    @Override
    protected void onPause() {
        super.onPause();
        tabs[tab].hide();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_ALARM && res == RESULT_OK && data != null && data.getStringExtra("msg") != null) say(data.getStringExtra("msg"));
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req == REQ_NOTIF) {
            say(res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED ? "Notifications allowed." : "Notifications are not allowed, so alarms may not show on the lock screen.");
            box.removeAllViews();
            tabs[tab].show(this, box);
        }
    }

    boolean notifAllowed() {
        return Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
    }
}
