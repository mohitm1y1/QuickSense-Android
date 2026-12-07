package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.TimePicker;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Timetable: weekly classes or tasks. Hear today's schedule in one press. Kept on the phone. */
public class TimetableActivity extends Activity {
    private static final String[] DAYS = {"Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"};
    private SharedPreferences sp;
    private final List<int[]> keys = new ArrayList<>();
    private final List<String> subj = new ArrayList<>();
    private int day = -1, minute = -1;
    private Button dayBtn, timeBtn;
    private EditText subject;
    private TextView status;
    private LinearLayout listBox;

    private static String t12(int m) {
        int h = m / 60, mm = m % 60;
        return (h % 12 == 0 ? 12 : h % 12) + ":" + (mm < 10 ? "0" : "") + mm + (h >= 12 ? " PM" : " AM");
    }

    private void load() {
        keys.clear(); subj.clear();
        try {
            JSONArray a = new JSONArray(sp.getString("items", "[]"));
            List<Object[]> l = new ArrayList<>();
            for (int i = 0; i < a.length(); i++) { JSONObject o = a.getJSONObject(i); l.add(new Object[] {o.getInt("d"), o.getInt("m"), o.getString("s")}); }
            Collections.sort(l, new Comparator<Object[]>() {
                @Override public int compare(Object[] x, Object[] y) {
                    int c = Integer.compare((Integer) x[0], (Integer) y[0]);
                    return c != 0 ? c : Integer.compare((Integer) x[1], (Integer) y[1]);
                }
            });
            for (Object[] o : l) { keys.add(new int[] {(Integer) o[0], (Integer) o[1]}); subj.add((String) o[2]); }
        } catch (Exception ignored) {}
    }

    private void save() {
        JSONArray a = new JSONArray();
        try { for (int i = 0; i < keys.size(); i++) a.put(new JSONObject().put("d", keys.get(i)[0]).put("m", keys.get(i)[1]).put("s", subj.get(i))); } catch (Exception ignored) {}
        sp.edit().putString("items", a.toString()).apply();
    }

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        sp = getSharedPreferences("timetable", MODE_PRIVATE);
        LinearLayout body = Ui.page(this, "Timetable", "Add classes or tasks for each day, then hear today's schedule.", false, true);
        status = Ui.text(this, "", 20, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        Button today = Ui.bigButton(this, "Today", "Today's schedule", 0xFF2E7D32);
        body.addView(today);
        TextView h = Ui.text(this, "Add to timetable", 24, true);
        h.setAccessibilityHeading(true);
        h.setTypeface(null, android.graphics.Typeface.BOLD);
        body.addView(h);
        subject = new EditText(this);
        subject.setHint("Subject or task");
        subject.setContentDescription("Subject or task");
        subject.setTextSize(22);
        subject.setSingleLine(true);
        body.addView(subject);
        dayBtn = Ui.bigButton(this, "Choose day", "Choose day", 0xFF1E88E5);
        timeBtn = Ui.bigButton(this, "Choose time", "Choose time", 0xFF1E88E5);
        Button add = Ui.bigButton(this, "Add", "Add to timetable", 0xFF4527A0);
        body.addView(dayBtn); body.addView(timeBtn); body.addView(add);
        TextView h2 = Ui.text(this, "Whole timetable", 24, true);
        h2.setAccessibilityHeading(true);
        h2.setTypeface(null, android.graphics.Typeface.BOLD);
        body.addView(h2);
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(listBox);
        today.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int d = Calendar.getInstance().get(Calendar.DAY_OF_WEEK) - 1;
                StringBuilder sb = new StringBuilder("Today, " + DAYS[d] + ": ");
                int n = 0;
                for (int i = 0; i < keys.size(); i++) if (keys.get(i)[0] == d) { sb.append(t12(keys.get(i)[1])).append(", ").append(subj.get(i)).append(". "); n++; }
                status.setText(n == 0 ? "Nothing on your timetable for today, " + DAYS[d] + "." : sb.toString().trim());
            }
        });
        dayBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                new AlertDialog.Builder(TimetableActivity.this).setTitle("Choose day").setItems(DAYS, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface x, int w) {
                        day = w;
                        dayBtn.setText("Day: " + DAYS[w]);
                        dayBtn.setContentDescription(dayBtn.getText());
                        status.setText("Day: " + DAYS[w] + ".");
                    }
                }).show();
            }
        });
        timeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                new TimePickerDialog(TimetableActivity.this, android.R.style.Theme_Holo_Light_Dialog, new TimePickerDialog.OnTimeSetListener() {
                    @Override public void onTimeSet(TimePicker p, int hh, int mm) {
                        minute = hh * 60 + mm;
                        timeBtn.setText("Time: " + t12(minute));
                        timeBtn.setContentDescription(timeBtn.getText());
                        status.setText("Time: " + t12(minute) + ".");
                    }
                }, 9, 0, android.text.format.DateFormat.is24HourFormat(TimetableActivity.this)).show();
            }
        });
        add.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String s = subject.getText().toString().trim();
                if (s.isEmpty()) { status.setText("Type the subject or task first."); subject.requestFocus(); return; }
                if (day < 0) { status.setText("Choose a day first."); return; }
                if (minute < 0) { status.setText("Choose a time first."); return; }
                keys.add(new int[] {day, minute});
                subj.add(s);
                save();
                load();
                status.setText(s + " added on " + DAYS[day] + " at " + t12(minute) + ".");
                subject.setText("");
                draw();
            }
        });
        load();
        draw();
    }

    private void draw() {
        listBox.removeAllViews();
        if (keys.isEmpty()) { listBox.addView(Ui.text(this, "Nothing added yet.", 18, true)); return; }
        int last = -1;
        for (int i = 0; i < keys.size(); i++) {
            final int idx = i;
            if (keys.get(i)[0] != last) {
                last = keys.get(i)[0];
                TextView d = Ui.text(this, DAYS[last], 22, true);
                d.setAccessibilityHeading(true);
                d.setTypeface(null, android.graphics.Typeface.BOLD);
                listBox.addView(d);
            }
            String label = t12(keys.get(i)[1]) + ", " + subj.get(i);
            Button bt = Ui.bigButton(this, label, label + ". Press to delete.", 0xFF455A64);
            bt.setTextSize(18);
            bt.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    new AlertDialog.Builder(TimetableActivity.this).setTitle("Delete this entry?").setMessage(DAYS[keys.get(idx)[0]] + ", " + t12(keys.get(idx)[1]) + ", " + subj.get(idx))
                        .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) { keys.remove(idx); subj.remove(idx); save(); draw(); status.setText("Deleted."); }
                        }).setNegativeButton("Cancel", null).show();
                }
            });
            listBox.addView(bt);
        }
    }
}
