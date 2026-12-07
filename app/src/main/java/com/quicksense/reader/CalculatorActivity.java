package com.quicksense.reader;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.math.BigDecimal;
import java.math.MathContext;

/** Calculator: type a sum such as 12.5 * (3 + 4) and press Calculate. Works offline. */
public class CalculatorActivity extends Activity {
    private EditText in;
    private TextView out;
    private String last = "";

    private LinearLayout textBox, padBox;
    private TextView disp;
    private final StringBuilder expr = new StringBuilder();
    private Button switchBtn;
    private boolean keypad = true;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, "Calculator", "Use the keypad, or switch to text input and type a sum.", false, true);
        out = Ui.text(this, "", 28, true);
        out.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        switchBtn = Ui.bigButton(this, "Switch to text input", "Switch to text input", 0xFF455A64);
        body.addView(switchBtn);
        // Text input mode
        textBox = new LinearLayout(this);
        textBox.setOrientation(LinearLayout.VERTICAL);
        in = new EditText(this);
        in.setHint("Type sum, for example 12 plus 5");
        in.setContentDescription("Sum");
        in.setTextSize(26);
        in.setInputType(InputType.TYPE_CLASS_TEXT);
        textBox.addView(in);
        Button calc = Ui.bigButton(this, "Calculate", "Calculate", 0xFF2E7D32);
        Button clear = Ui.bigButton(this, "Clear", "Clear", 0xFF455A64);
        textBox.addView(calc);
        textBox.addView(clear);
        body.addView(textBox);
        // Keypad mode
        padBox = new LinearLayout(this);
        padBox.setOrientation(LinearLayout.VERTICAL);
        disp = Ui.text(this, "Empty", 34, true);
        disp.setTypeface(null, android.graphics.Typeface.BOLD);
        padBox.addView(disp);
        String[][] rows = {
            {"Clear", "Delete", "Percent", "Divide"},
            {"7", "8", "9", "Multiply"},
            {"4", "5", "6", "Subtract"},
            {"1", "2", "3", "Add"},
            {"0", "Point", "Open", "Close"}};
        for (String[] r : rows) padBox.addView(row(r));
        LinearLayout eq = new LinearLayout(this);
        eq.setOrientation(LinearLayout.VERTICAL);
        Button equals = Ui.bigButton(this, "Equals", "Equals", 0xFF2E7D32);
        equals.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { key("Equals"); } });
        padBox.addView(equals);
        body.addView(padBox);
        body.addView(out);
        Button copy = Ui.bigButton(this, "Copy result", "Copy result", 0xFF1565C0);
        body.addView(copy);
        calc.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { go(in.getText().toString()); } });
        in.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView t, int a, android.view.KeyEvent e) { go(in.getText().toString()); return true; }
        });
        clear.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { in.setText(""); last = ""; out.setText("Cleared."); }
        });
        copy.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (last.isEmpty()) { out.setText("Nothing to copy."); return; }
                ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("result", last));
                out.setText("Copied " + last + ".");
            }
        });
        switchBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { keypad = !keypad; mode(true); }
        });
        mode(false);
    }

    private void mode(boolean say) {
        padBox.setVisibility(keypad ? View.VISIBLE : View.GONE);
        textBox.setVisibility(keypad ? View.GONE : View.VISIBLE);
        String t = keypad ? "Switch to text input" : "Switch to keypad";
        switchBtn.setText(t);
        switchBtn.setContentDescription(t);
        last = "";
        if (say) out.setText(keypad ? "Keypad." : "Text input.");
    }

    private LinearLayout row(String[] names) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        for (final String n : names) {
            boolean op = n.equals("Divide") || n.equals("Multiply") || n.equals("Subtract") || n.equals("Add");
            boolean fn = n.equals("Clear") || n.equals("Delete") || n.equals("Percent") || n.equals("Open") || n.equals("Close") || n.equals("Point");
            Button k = Ui.bigButton(this, n, n, op ? 0xFF6D4C41 : fn ? 0xFF455A64 : 0xFF1565C0);
            k.setTextSize(n.length() > 2 ? 14 : 24);
            k.setMinHeight(Math.round(64 * getResources().getDisplayMetrics().density));
            k.setPadding(2, 0, 2, 0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(3, 6, 3, 2);
            k.setLayoutParams(lp);
            k.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { key(n); } });
            r.addView(k);
        }
        return r;
    }

    private void showExpr() {
        String t = expr.toString().replace("*", "\u00d7").replace("/", "\u00f7");
        disp.setText(t.isEmpty() ? "Empty" : t);
        disp.setContentDescription(expr.length() == 0 ? "Empty" : expr.toString().replace("*", " times ").replace("/", " divided by ").replace("+", " plus ")
                .replace("-", " minus ").replace("(", " open bracket ").replace(")", " close bracket ").replace("%", " percent ").replace(".", " point "));
    }

    private void key(String n) {
        if (n.equals("Clear")) { expr.setLength(0); last = ""; showExpr(); out.setText("Cleared."); return; }
        if (n.equals("Delete")) {
            if (expr.length() > 0) expr.setLength(expr.length() - 1);
            showExpr();
            out.setText(expr.length() == 0 ? "Empty." : "Deleted. " + disp.getContentDescription());
            return;
        }
        if (n.equals("Equals")) {
            if (expr.length() == 0) { out.setText("Type a sum first."); return; }
            if (go(expr.toString()) && !last.isEmpty()) { expr.setLength(0); expr.append(last); showExpr(); }
            return;
        }
        String add;
        switch (n) {
            case "Divide": add = "/"; break;
            case "Multiply": add = "*"; break;
            case "Add": add = "+"; break;
            case "Subtract": add = "-"; break;
            case "Point": add = "."; break;
            case "Percent": add = "%"; break;
            case "Open": add = "("; break;
            case "Close": add = ")"; break;
            default: add = n;
        }
        if (expr.length() > 200) { out.setText("That sum is too long."); return; }
        expr.append(add);
        showExpr();
        out.setText(n);
    }

    private boolean go(String text) {
        try {
            double v = new P(text).run();
            if (Double.isNaN(v) || Double.isInfinite(v)) throw new ArithmeticException();
            String s = new BigDecimal(v, new MathContext(12)).stripTrailingZeros().toPlainString();
            last = s;
            out.setText("Answer: " + s);
            return true;
        } catch (ArithmeticException e) {
            last = "";
            out.setText("That cannot be calculated. Check for dividing by zero.");
        } catch (Exception e) {
            last = "";
            out.setText("I could not understand that sum. Check the brackets and signs.");
        }
        return false;
    }

    /** Small parser: + - * / x ÷ ^ % ( ) and the words plus, minus, times, into, divided by, by, power. */
    private static final class P {
        final String s;
        int i;
        P(String t) {
            String x = " " + t.toLowerCase(java.util.Locale.US).replace("×", "*").replace("÷", "/").replace(",", "") + " ";
            x = x.replace(" divided by ", "/").replace(" multiplied by ", "*").replace(" plus ", "+").replace(" minus ", "-").replace(" times ", "*")
                 .replace(" into ", "*").replace(" over ", "/").replace(" power ", "^").replace(" to the power of ", "^").replace(" mod ", "%%");
            s = x.replace(" ", "").replace("x", "*");
        }
        double run() {
            double v = expr();
            if (i != s.length()) throw new IllegalArgumentException();
            return v;
        }
        double expr() {
            double v = term();
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c == '+') { i++; v += term(); } else if (c == '-') { i++; v -= term(); } else break;
            }
            return v;
        }
        double term() {
            double v = pow();
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c == '*') { i++; v *= pow(); }
                else if (c == '/') { i++; double d = pow(); if (d == 0) throw new ArithmeticException(); v /= d; }
                else if (s.startsWith("%%", i)) { i += 2; double d = pow(); if (d == 0) throw new ArithmeticException(); v %= d; }
                else break;
            }
            return v;
        }
        double pow() {
            double v = unary();
            if (i < s.length() && s.charAt(i) == '^') { i++; return Math.pow(v, pow()); }
            return v;
        }
        double unary() {
            if (i < s.length() && s.charAt(i) == '-') { i++; return -unary(); }
            if (i < s.length() && s.charAt(i) == '+') { i++; return unary(); }
            double v = atom();
            while (i < s.length() && s.charAt(i) == '%' && !s.startsWith("%%", i)) { i++; v /= 100; }
            return v;
        }
        double atom() {
            if (i < s.length() && s.charAt(i) == '(') {
                i++;
                double v = expr();
                if (i >= s.length() || s.charAt(i) != ')') throw new IllegalArgumentException();
                i++;
                return v;
            }
            int st = i;
            while (i < s.length() && (Character.isDigit(s.charAt(i)) || s.charAt(i) == '.')) i++;
            if (st == i) throw new IllegalArgumentException();
            return Double.parseDouble(s.substring(st, i));
        }
    }
}
