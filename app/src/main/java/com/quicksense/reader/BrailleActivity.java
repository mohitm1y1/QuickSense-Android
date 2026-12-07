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

/** Braille: type text to get English Grade 1 Braille characters and the dots of each one. Offline. */
public class BrailleActivity extends Activity {
    // Dot numbers 1 to 6 for a to z.
    private static final String[] LET = {"1", "12", "14", "145", "15", "124", "1245", "125", "24", "245", "13", "123", "134", "1345", "135", "1234", "12345", "1235", "234", "2345", "136", "1236", "2456", "1346", "13456", "1356"};
    private static final String[] DIG = {"245", "1", "12", "14", "145", "15", "124", "1245", "125", "24"}; // 0 to 9 after the number sign
    private EditText in;
    private TextView out;
    private String last = "";

    private static char cell(String dots) {
        int v = 0;
        for (char c : dots.toCharArray()) v |= 1 << (c - '1');
        return (char) (0x2800 + v);
    }

    private static String punct(char c) {
        switch (c) {
            case ',': return "2"; case ';': return "23"; case ':': return "25"; case '.': return "256"; case '!': return "235";
            case '?': return "236"; case '\'': return "3"; case '-': return "36"; case '(': case ')': return "2356"; case '"': return "236";
            default: return null;
        }
    }

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, "Braille", "Type text, then press Braille or Dots.", false, true);
        in = new EditText(this);
        in.setHint("Type text");
        in.setContentDescription("Text");
        in.setTextSize(22);
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        body.addView(in);
        Button br = Ui.bigButton(this, "Braille", "Show Braille characters", 0xFF2E7D32);
        Button dots = Ui.bigButton(this, "Dots", "Say the dots of each letter", 0xFF1565C0);
        Button copy = Ui.bigButton(this, "Copy Braille", "Copy Braille", 0xFF455A64);
        out = Ui.text(this, "", 26, true);
        out.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(br); body.addView(dots); body.addView(copy); body.addView(out);
        br.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { run(false); } });
        dots.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { run(true); } });
        copy.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (last.isEmpty()) { out.setText("Press Braille first."); return; }
                ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("braille", last));
                out.setText("Braille copied.");
            }
        });
    }

    private void run(boolean speakDots) {
        String t = in.getText().toString();
        if (t.trim().isEmpty()) { out.setText("Type some text first."); return; }
        if (t.length() > 500) t = t.substring(0, 500);
        StringBuilder br = new StringBuilder(), dd = new StringBuilder();
        boolean num = false;
        int skipped = 0;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c == ' ' || c == '\n') { br.append(c == '\n' ? '\n' : ' '); dd.append(c == ' ' ? "space. " : ""); num = false; continue; }
            String d = null, name = String.valueOf(c);
            if (Character.isDigit(c) && c <= '9') {
                if (!num) { br.append(cell("3456")); dd.append("number sign, dots 3 4 5 6. "); num = true; }
                d = DIG[c - '0'];
            } else if (Character.isLetter(c) && Character.toLowerCase(c) >= 'a' && Character.toLowerCase(c) <= 'z') {
                num = false;
                if (Character.isUpperCase(c)) { br.append(cell("6")); dd.append("capital sign, dot 6. "); }
                d = LET[Character.toLowerCase(c) - 'a'];
            } else {
                num = false;
                d = punct(c);
            }
            if (d == null) { skipped++; continue; }
            br.append(cell(d));
            StringBuilder ds = new StringBuilder();
            for (char x : d.toCharArray()) ds.append(ds.length() > 0 ? " " : "").append(x);
            dd.append(name).append(", dot").append(d.length() > 1 ? "s " : " ").append(ds).append(". ");
        }
        last = br.toString();
        String tail = skipped > 0 ? " " + skipped + " characters could not be changed." : "";
        out.setText(speakDots ? dd.toString().trim() + tail : last + tail);
    }
}
