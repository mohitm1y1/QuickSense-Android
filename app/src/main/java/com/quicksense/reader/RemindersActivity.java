package com.quicksense.reader;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.TimePicker;

import java.text.DateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

/** Reminders: a title and a time, announced by notification and by voice. */
public class RemindersActivity extends Activity {
    private static final int REQ_NOTIF = 91;
    private LinearLayout listBox;
    private TextView status;
    private EditText title;
    private final Calendar when = Calendar.getInstance();
    private boolean dateSet, timeSet;
    private Button dateBtn, timeBtn;
    private LinearLayout permBox;
    private Button soundBtn;
    private TextView formTitle;
    private Button repeatBtn;
    private int repeat;
    /** 0 while making a new reminder, otherwise the id of the reminder being changed. */
    private int editingId;
    private static final String[] REPEAT_NAMES = {"Does not repeat", "Every day", "Every week"};
    private static final int REQ_SOUND = 92;

    private String soundName() {
        String u = getSharedPreferences("reminder_sound", MODE_PRIVATE).getString("uri", "");
        if (u.isEmpty()) return "Default notification sound";
        try {
            android.media.Ringtone r = android.media.RingtoneManager.getRingtone(this, Uri.parse(u));
            String n = r == null ? null : r.getTitle(this);
            return n == null || n.isEmpty() ? "Chosen sound" : n;
        } catch (Exception e) { return "Chosen sound"; }
    }

    private void refreshSound() {
        soundBtn.setText("Sound: " + soundName());
        soundBtn.setContentDescription("Choose sound. Now: " + soundName());
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_SOUND || res != RESULT_OK || data == null) return;
        Uri u = data.getParcelableExtra(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
        getSharedPreferences("reminder_sound", MODE_PRIVATE).edit().putString("uri", u == null ? "" : u.toString()).apply();
        ReminderReceiver.ensureChannel(this);
        refreshSound();
        status.setText("Reminder sound: " + soundName() + ".");
    }

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, "Reminders", "Type what to be reminded of, choose the date and the time, choose the sound if you want another one, choose Repeat for every day or every week, then press OK. "
                + "At that time the phone shows a notification with the chosen sound and the app says the reminder aloud. Press a saved reminder to change it, or press Delete beside it to remove it. "
                + "Cancel leaves without saving. Reminders are kept after the phone restarts. If notifications are blocked, allow them in the app settings.");
        permBox = new LinearLayout(this);
        permBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(permBox);
        title = new EditText(this);
        title.setHint("Reminder title");
        title.setContentDescription("Reminder title");
        title.setTextSize(20);
        title.setMinHeight(Math.round(56 * getResources().getDisplayMetrics().density));
        body.addView(title);
        dateBtn = Ui.bigButton(this, "Choose date", "Choose date", 0xFF1E88E5);
        timeBtn = Ui.bigButton(this, "Choose time", "Choose time", 0xFF1E88E5);
        soundBtn = Ui.bigButton(this, "Choose sound", "Choose sound", 0xFF00897B);
        repeatBtn = Ui.bigButton(this, "Repeat: Does not repeat", "Repeat. Now: Does not repeat", 0xFF6D4C41);
        Button ok = Ui.bigButton(this, "OK", "OK", 0xFF2E7D32);
        Button cancel = Ui.bigButton(this, "Cancel", "Cancel", 0xFF455A64);
        formTitle = Ui.text(this, "New reminder", 20, true);
        formTitle.setAccessibilityHeading(true);
        formTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        body.addView(formTitle);
        body.addView(dateBtn);
        body.addView(timeBtn);
        body.addView(soundBtn);
        body.addView(repeatBtn);
        body.addView(ok);
        body.addView(cancel);
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        TextView h = Ui.text(this, "Your reminders", 24, true);
        h.setAccessibilityHeading(true);
        h.setTypeface(null, android.graphics.Typeface.BOLD);
        body.addView(h);
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(listBox);
        dateBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Calendar c = Calendar.getInstance();
                new DatePickerDialog(RemindersActivity.this, new DatePickerDialog.OnDateSetListener() {
                    @Override
                    public void onDateSet(DatePicker p, int y, int m, int d) {
                        when.set(Calendar.YEAR, y); when.set(Calendar.MONTH, m); when.set(Calendar.DAY_OF_MONTH, d);
                        dateSet = true;
                        dateBtn.setText("Date: " + DateFormat.getDateInstance(DateFormat.FULL).format(when.getTime()));
                        dateBtn.setContentDescription(dateBtn.getText());
                    }
                }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
            }
        });
        timeBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Calendar c = Calendar.getInstance();
                new TimePickerDialog(RemindersActivity.this, android.R.style.Theme_Holo_Light_Dialog, new TimePickerDialog.OnTimeSetListener() {
                    @Override
                    public void onTimeSet(TimePicker p, int hh, int mm) {
                        when.set(Calendar.HOUR_OF_DAY, hh); when.set(Calendar.MINUTE, mm); when.set(Calendar.SECOND, 0); when.set(Calendar.MILLISECOND, 0);
                        timeSet = true;
                        timeBtn.setText("Time: " + DateFormat.getTimeInstance(DateFormat.SHORT).format(when.getTime()));
                        timeBtn.setContentDescription(timeBtn.getText());
                    }
                }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), android.text.format.DateFormat.is24HourFormat(RemindersActivity.this)).show();
            }
        });
        soundBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(android.media.RingtoneManager.ACTION_RINGTONE_PICKER);
                i.putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TYPE, android.media.RingtoneManager.TYPE_NOTIFICATION | android.media.RingtoneManager.TYPE_ALARM);
                i.putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true);
                i.putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false);
                i.putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TITLE, "Reminder sound");
                i.putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, ReminderReceiver.soundUri(RemindersActivity.this));
                startActivityForResult(i, REQ_SOUND);
            }
        });
        repeatBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                repeat = (repeat + 1) % 3;
                repeatBtn.setText("Repeat: " + REPEAT_NAMES[repeat]);
                repeatBtn.setContentDescription("Repeat. Now: " + REPEAT_NAMES[repeat]);
                status.setText(REPEAT_NAMES[repeat] + ".");
            }
        });
        ok.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { saveReminder(); }
        });
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { cancelEdit(); }
        });
        ReminderReceiver.ensureChannel(this);
        askNotifications();
        refreshSound();
        refreshList();
    }

    private boolean notifAllowed() {
        return Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
    }

    private void askNotifications() {
        permBox.removeAllViews();
        if (notifAllowed()) return;
        permBox.addView(Ui.text(this, "Notification permission needed. Reminders show a notification with sound when they are due. Press Allow notifications, then choose Allow in the phone's question.", 18, true));
        Button a = Ui.bigButton(this, "Allow notifications", "Allow notifications", 0xFF2E7D32);
        permBox.addView(a);
        a.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF); }
        });
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req != REQ_NOTIF) return;
        permBox.removeAllViews();
        if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) { status.setText("Notifications allowed."); return; }
        permBox.addView(Ui.text(this, "Notifications are not allowed, so reminders will not show or speak. Press Open app settings, choose Notifications, then turn them on.", 18, true));
        Button s = Ui.bigButton(this, "Open app settings", "Open app settings", 0xFF1E88E5);
        permBox.addView(s);
        s.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (permBox != null && notifAllowed() && permBox.getChildCount() > 0) permBox.removeAllViews();
        refreshList();
    }

    /** OK: saves a new reminder, or saves the changes to the one being edited. */
    private void saveReminder() {
        String t = title.getText().toString().trim();
        if (t.isEmpty()) { status.setText("Type a title first."); title.requestFocus(); return; }
        if (!dateSet || !timeSet) { status.setText("Choose the date and the time first."); return; }
        long ms = when.getTimeInMillis();
        if (ms <= System.currentTimeMillis() + 5000) { status.setText("That time has passed. Choose a time in the future."); return; }
        String when2 = DateFormat.getDateTimeInstance(DateFormat.FULL, DateFormat.SHORT).format(new Date(ms))
                + (repeat > 0 ? ", " + REPEAT_NAMES[repeat].toLowerCase() : "");
        String what;
        if (editingId > 0) {
            ReminderStore.update(this, editingId, t, ms, repeat);
            what = "Reminder saved for " + when2 + ".";
        } else {
            ReminderStore.add(this, t, ms, repeat);
            what = "Reminder added for " + when2 + ".";
        }
        String note = ReminderStore.exactAllowed(this) ? ""
                : " The phone does not allow exact alarms for this app, so it may be a few minutes late. Allow alarms in the app settings for exact timing.";
        status.setText(what + note);
        clearForm();
        refreshList();
    }

    /** Cancel: leaves the form without saving anything. */
    private void cancelEdit() {
        boolean hadSomething = editingId > 0 || !title.getText().toString().trim().isEmpty() || dateSet || timeSet;
        clearForm();
        status.setText(hadSomething ? "Cancelled. Nothing was saved." : "Nothing to cancel.");
    }

    /** Puts the form back to making a new reminder. */
    private void clearForm() {
        editingId = 0;
        title.setText("");
        dateSet = false; timeSet = false; repeat = 0;
        repeatBtn.setText("Repeat: Does not repeat"); repeatBtn.setContentDescription("Repeat. Now: Does not repeat");
        dateBtn.setText("Choose date"); dateBtn.setContentDescription("Choose date");
        timeBtn.setText("Choose time"); timeBtn.setContentDescription("Choose time");
        formTitle.setText("New reminder");
    }

    /** Pressing a saved reminder loads it into the form so it can be changed. */
    private void editReminder(ReminderStore.Item it) {
        editingId = it.id;
        title.setText(it.title);
        when.setTimeInMillis(it.time);
        dateSet = true; timeSet = true;
        repeat = it.repeat;
        dateBtn.setText("Date: " + DateFormat.getDateInstance(DateFormat.FULL).format(new Date(it.time)));
        dateBtn.setContentDescription(dateBtn.getText());
        timeBtn.setText("Time: " + DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(it.time)));
        timeBtn.setContentDescription(timeBtn.getText());
        repeatBtn.setText("Repeat: " + REPEAT_NAMES[repeat]);
        repeatBtn.setContentDescription("Repeat. Now: " + REPEAT_NAMES[repeat]);
        formTitle.setText("Editing: " + it.title);
        status.setText("Editing " + it.title + ". Change what you want, then press OK.");
        title.requestFocus();
    }

    private void refreshList() {
        listBox.removeAllViews();
        List<ReminderStore.Item> items = ReminderStore.list(this);
        if (items.isEmpty()) { listBox.addView(Ui.text(this, "No reminders yet.", 18, true)); return; }
        long now = System.currentTimeMillis();
        for (final ReminderStore.Item it : items) {
            String label = it.title + ", " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(it.time)) + (it.repeat > 0 ? ", " + REPEAT_NAMES[it.repeat].toLowerCase() : "") + (it.time < now && it.repeat == 0 ? ", past" : "");
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            Button open = Ui.bigButton(this, label, label + ". Press to change", it.time < now && it.repeat == 0 ? 0xFF757575 : 0xFF4527A0);
            open.setTextSize(18);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            open.setLayoutParams(lp);
            Button del = Ui.bigButton(this, "Delete", "Delete", 0xFFC62828);
            del.setTextSize(18);
            row.addView(open);
            row.addView(del);
            listBox.addView(row);
            open.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { editReminder(it); }
            });
            del.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    new AlertDialog.Builder(RemindersActivity.this).setTitle("Delete reminder").setMessage(it.title)
                            .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface d, int w) {
                                    ReminderStore.remove(RemindersActivity.this, it.id);
                                    if (editingId == it.id) clearForm();
                                    status.setText("Reminder deleted.");
                                    refreshList();
                                }
                            }).setNegativeButton("Cancel", null).show();
                }
            });
        }
    }
}
