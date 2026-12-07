package com.quicksense.reader;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Bill Helper: tip and split a bill, or work out a discount. Offline. */
public class BillHelperActivity extends Activity {
    private EditText bill, tip, people, price, off;
    private TextView out;

    private EditText num(String hint, String v) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setContentDescription(hint);
        e.setTextSize(22);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        e.setText(v);
        return e;
    }

    private static double val(EditText e) {
        try { return Double.parseDouble(e.getText().toString().trim()); } catch (Exception x) { return -1; }
    }

    static String money(double d) { return String.format(java.util.Locale.US, "%.2f", d); }

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, "Bill Helper", "Split a bill with a tip, or find a discount.", false, true);
        out = Ui.text(this, "", 24, true);
        out.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(out);
        TextView h1 = Ui.text(this, "Split a bill", 24, true);
        h1.setAccessibilityHeading(true);
        h1.setTypeface(null, android.graphics.Typeface.BOLD);
        body.addView(h1);
        bill = num("Bill amount", "");
        tip = num("Tip percent", "10");
        people = num("Number of people", "1");
        Button split = Ui.bigButton(this, "Split bill", "Split bill", 0xFF2E7D32);
        body.addView(bill); body.addView(tip); body.addView(people); body.addView(split);
        TextView h2 = Ui.text(this, "Discount", 24, true);
        h2.setAccessibilityHeading(true);
        h2.setTypeface(null, android.graphics.Typeface.BOLD);
        body.addView(h2);
        price = num("Price", "");
        off = num("Discount percent", "");
        Button disc = Ui.bigButton(this, "Find price", "Find price after discount", 0xFF1565C0);
        body.addView(price); body.addView(off); body.addView(disc);
        split.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                double a = val(bill), t = val(tip), p = val(people);
                if (a < 0) { out.setText("Type the bill amount first."); bill.requestFocus(); return; }
                if (t < 0) t = 0;
                int n = (int) Math.round(p);
                if (n < 1 || n > 1000) { out.setText("Number of people must be from 1 to 1000."); people.requestFocus(); return; }
                double tipAmt = a * t / 100, total = a + tipAmt;
                out.setText("Tip " + money(tipAmt) + ". Total " + money(total) + ". Each of " + n + (n == 1 ? " person pays " : " people pays ") + money(total / n) + ".");
            }
        });
        disc.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                double a = val(price), d = val(off);
                if (a < 0 || d < 0) { out.setText("Type the price and the discount percent."); return; }
                if (d > 100) { out.setText("Discount cannot be more than 100 percent."); return; }
                double saved = a * d / 100;
                out.setText("You save " + money(saved) + ". Price after discount " + money(a - saved) + ".");
            }
        });
    }
}
