package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Button;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TimePicker;
import android.widget.TextView;

import java.util.Calendar;

/** Add or edit one alarm: AM/PM, hours, minutes, repeat, tone, snooze. Ends with Cancel and OK. */
public class AlarmEditActivity extends Activity {
    private static final int REQ_TONE = 31;
    private ClockStore.Alarm alarm = new ClockStore.Alarm();
    private Button timeBtn, repeatBtn, toneBtn, snoozeBtn;
    private TextView status;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        int id = getIntent().getIntExtra("id", 0);
        if (id != 0) { ClockStore.Alarm e = ClockStore.get(this, id); if (e != null) alarm = e; }
        else { alarm.tone = ClockStore.defaultTone(this); }
        LinearLayout body = Ui.page(this, id == 0 ? "Add new alarm" : "Edit alarm",
                "Press Choose time, then choose when to repeat, the alarm tone and how many times to snooze. Press OK to save, or Cancel to leave.", true, true);
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        timeBtn = Ui.bigButton(this, "Choose time", "Choose time", 0xFF1E88E5);
        body.addView(timeBtn);
        timeBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new TimePickerDialog(AlarmEditActivity.this, android.R.style.Theme_Holo_Light_Dialog, new TimePickerDialog.OnTimeSetListener() {
                    @Override
                    public void onTimeSet(TimePicker p, int hh, int mm) {
                        alarm.pm = hh >= 12;
                        alarm.hour12 = hh % 12 == 0 ? 12 : hh % 12;
                        alarm.minute = mm;
                        refreshTime();
                        status.setText(timeBtn.getText() + ".");
                    }
                }, (alarm.hour12 % 12) + (alarm.pm ? 12 : 0), alarm.minute, android.text.format.DateFormat.is24HourFormat(AlarmEditActivity.this)).show();
            }
        });
        body.addView(heading("When to repeat"));
        repeatBtn = Ui.bigButton(this, "", "", 0xFF6D4C41);
        body.addView(repeatBtn);
        repeatBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { pickRepeat(); } });
        body.addView(heading("Alarm tone"));
        toneBtn = Ui.bigButton(this, "", "", 0xFF00897B);
        body.addView(toneBtn);
        toneBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivityForResult(new Intent(AlarmEditActivity.this, AlarmToneActivity.class).putExtra("tone", alarm.tone), REQ_TONE);
            }
        });
        body.addView(heading("How many times do you want to snooze?"));
        snoozeBtn = Ui.bigButton(this, "", "", 0xFF1E88E5);
        body.addView(snoozeBtn);
        snoozeBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { pickSnooze(); } });
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        Button cancel = Ui.bigButton(this, "Cancel", "Cancel", 0xFF455A64);
        Button ok = Ui.bigButton(this, "OK", "OK", 0xFF2E7D32);
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        l1.setMargins(0, 24, 8, 0);
        l2.setMargins(8, 24, 0, 0);
        cancel.setLayoutParams(l1);
        ok.setLayoutParams(l2);
        bar.addView(cancel);
        bar.addView(ok);
        body.addView(bar);
        cancel.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { finish(); } });
        ok.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { save(); } });
        refreshTime();
        refreshRest();
    }

    private TextView heading(String t) {
        TextView h = Ui.text(this, t, 22, true);
        h.setTypeface(null, android.graphics.Typeface.BOLD);
        h.setAccessibilityHeading(true);
        h.setPadding(0, Math.round(16 * getResources().getDisplayMetrics().density), 0, 0);
        return h;
    }

    private static int parse(String s, int def) { try { return Integer.parseInt(s.trim()); } catch (Exception e) { return def; } }

    private void refreshTime() {
        timeBtn.setText("Time: " + ClockStore.timeText(alarm));
        timeBtn.setContentDescription(timeBtn.getText());
    }

    private void refreshRest() {
        repeatBtn.setText(ClockStore.repeatText(alarm));
        repeatBtn.setContentDescription("When to repeat. Now: " + ClockStore.repeatText(alarm));
        toneBtn.setText(ClockStore.toneName(this, alarm.tone));
        toneBtn.setContentDescription("Choose alarm tone. Now: " + ClockStore.toneName(this, alarm.tone));
        snoozeBtn.setText("Snooze: " + ClockStore.snoozeText(alarm.snoozes));
        snoozeBtn.setContentDescription("Snooze. Now: " + ClockStore.snoozeText(alarm.snoozes));
    }

    private void pickRepeat() {
        new AlertDialog.Builder(this).setTitle("When to repeat").setItems(ClockStore.REPEAT_NAMES, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface d, int w) {
                if (w == 2) { chooseDate(); return; }
                alarm.mode = w;
                refreshRest();
                status.setText(ClockStore.repeatText(alarm) + ".");
            }
        }).show();
    }

    private void chooseDate() {
        Calendar c = Calendar.getInstance();
        new DatePickerDialog(this, new DatePickerDialog.OnDateSetListener() {
            @Override
            public void onDateSet(DatePicker p, int y, int m, int d) {
                Calendar x = Calendar.getInstance();
                x.set(y, m, d, 0, 0, 0);
                x.set(Calendar.MILLISECOND, 0);
                alarm.mode = 2;
                alarm.date = x.getTimeInMillis();
                refreshRest();
                status.setText("Date: " + ClockStore.repeatText(alarm) + ".");
            }
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void pickSnooze() {
        final String[] names = new String[6];
        for (int i = 0; i <= 5; i++) names[i] = ClockStore.snoozeText(i);
        new AlertDialog.Builder(this).setTitle("How many times do you want to snooze?").setItems(names, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface d, int w) { alarm.snoozes = w; refreshRest(); status.setText("Snooze: " + names[w] + "."); }
        }).show();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_TONE && res == RESULT_OK && data != null && data.getStringExtra("tone") != null) {
            alarm.tone = data.getStringExtra("tone");
            refreshRest();
            status.setText("Alarm tone: " + ClockStore.toneName(this, alarm.tone) + ".");
        }
    }

    private void save() {
        alarm.enabled = true;
        long now = System.currentTimeMillis();
        long t = ClockStore.next(alarm, now);
        if (t < 0) { status.setText("That date and time has passed. Choose a later one."); return; }
        ClockStore.put(this, alarm);
        String msg = "You have set an alarm. Your alarm will play after " + ClockStore.span(t - now) + ".";
        Calendar today = Calendar.getInstance(), at = Calendar.getInstance();
        at.setTimeInMillis(t);
        if (alarm.mode == 1 && at.get(Calendar.DAY_OF_YEAR) != today.get(Calendar.DAY_OF_YEAR)) msg += " That time has passed today, so it is set for tomorrow.";
        setResult(RESULT_OK, new Intent().putExtra("msg", msg));
        finish();
    }
}
