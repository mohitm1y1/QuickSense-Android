package com.quicksense.reader;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Calendar;
import java.util.Locale;

/** Date Calculator: days between two dates, or add or subtract days from a date. Offline. */
public class DateCalculatorActivity extends Activity {
    private final Calendar a = Calendar.getInstance(), c2 = Calendar.getInstance();
    private Button fromBtn, toBtn;
    private EditText days;
    private TextView out;

    static String nice(Calendar c) {
        return String.format(Locale.US, "%tA, %<te %<tB %<tY", c);
    }

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, "Date Calculator", "Find days between two dates, or add days to a date.", false, true);
        fromBtn = Ui.bigButton(this, "", "", 0xFF1565C0);
        toBtn = Ui.bigButton(this, "", "", 0xFF00897B);
        body.addView(fromBtn);
        body.addView(toBtn);
        refresh();
        Button between = Ui.bigButton(this, "Days between", "Days between", 0xFF2E7D32);
        days = new EditText(this);
        days.setHint("Number of days");
        days.setContentDescription("Number of days");
        days.setTextSize(24);
        days.setInputType(InputType.TYPE_CLASS_NUMBER);
        Button add = Ui.bigButton(this, "Add days", "Add days to first date", 0xFF6D4C41);
        Button sub = Ui.bigButton(this, "Subtract days", "Subtract days from first date", 0xFFC62828);
        out = Ui.text(this, "", 22, true);
        out.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(between);
        body.addView(days);
        body.addView(add);
        body.addView(sub);
        body.addView(out);
        fromBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { pick(a); } });
        toBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { pick(c2); } });
        between.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { between(); } });
        add.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { shift(1); } });
        sub.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { shift(-1); } });
    }

    private void refresh() {
        fromBtn.setText("First date\n" + nice(a));
        fromBtn.setContentDescription("First date, " + nice(a) + ". Press to change.");
        toBtn.setText("Second date\n" + nice(c2));
        toBtn.setContentDescription("Second date, " + nice(c2) + ". Press to change.");
    }

    private void pick(final Calendar c) {
        new DatePickerDialog(this, new DatePickerDialog.OnDateSetListener() {
            @Override public void onDateSet(DatePicker p, int y, int m, int d) { c.set(y, m, d); refresh(); out.setText(""); }
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void between() {
        Calendar x = (Calendar) a.clone(), y = (Calendar) c2.clone();
        boolean rev = x.after(y);
        if (rev) { Calendar t = x; x = y; y = t; }
        long total = Math.round((new java.util.GregorianCalendar(y.get(Calendar.YEAR), y.get(Calendar.MONTH), y.get(Calendar.DAY_OF_MONTH)).getTimeInMillis()
                - new java.util.GregorianCalendar(x.get(Calendar.YEAR), x.get(Calendar.MONTH), x.get(Calendar.DAY_OF_MONTH)).getTimeInMillis()) / 86400000.0);
        int yrs = 0, mos = 0;
        Calendar t = (Calendar) x.clone();
        while (true) { Calendar n = (Calendar) t.clone(); n.add(Calendar.YEAR, 1); if (n.after(y)) break; t = n; yrs++; }
        while (true) { Calendar n = (Calendar) t.clone(); n.add(Calendar.MONTH, 1); if (n.after(y)) break; t = n; mos++; }
        long d = Math.round((new java.util.GregorianCalendar(y.get(Calendar.YEAR), y.get(Calendar.MONTH), y.get(Calendar.DAY_OF_MONTH)).getTimeInMillis()
                - new java.util.GregorianCalendar(t.get(Calendar.YEAR), t.get(Calendar.MONTH), t.get(Calendar.DAY_OF_MONTH)).getTimeInMillis()) / 86400000.0);
        out.setText(total + (total == 1 ? " day" : " days") + " between the two dates, which is " + yrs + (yrs == 1 ? " year, " : " years, ") + mos
                + (mos == 1 ? " month and " : " months and ") + d + (d == 1 ? " day." : " days.") + " That is " + (total / 7) + " weeks and " + (total % 7) + " days.");
    }

    private void shift(int sign) {
        String s = days.getText().toString().trim();
        if (s.isEmpty() || s.length() > 6) { out.setText("Type the number of days first."); return; }
        Calendar r = (Calendar) a.clone();
        r.add(Calendar.DAY_OF_YEAR, sign * Integer.parseInt(s));
        out.setText(s + " days " + (sign > 0 ? "after " : "before ") + nice(a) + " is " + nice(r) + ".");
    }
}
