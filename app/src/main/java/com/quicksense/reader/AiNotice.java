package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * One warning for every AI feature, shown before the feature is used. It says in words that the
 * picture or the text goes over the internet. The tick box stops it coming back; left unticked, it
 * comes back every time.
 */
final class AiNotice {
    private static final String PREF = "ai_notice";
    private static final String KEY = "dont_show";

    private static final String TEXT =
            "This feature uses a free AI service over the internet. The picture or the text you give it is sent to that service, "
            + "and comes back as a description, an answer or speech. If that service is busy, the same thing is sent to another free AI service instead, so it can pass through more than one of them. "
            + "Do not send private photos or private documents.\n\n"
            + "Reading text in a picture, reading a QR code, and the phone's own voice all work on your phone and send nothing.";

    private AiNotice() {}

    /** Shows the warning unless the person ticked that they do not want it again. */
    static void ensure(final Activity a) {
        if (a == null || a.isFinishing()) return;
        final SharedPreferences p = a.getSharedPreferences(PREF, Activity.MODE_PRIVATE);
        if (p.getBoolean(KEY, false)) return;

        float d = a.getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(20 * d);
        box.setPadding(pad, pad, pad, pad);
        TextView t = Ui.text(a, TEXT, 18, true);
        box.addView(t);
        final CheckBox tick = new CheckBox(a);
        tick.setText("Don't show this again");
        tick.setContentDescription("Don't show this again");
        tick.setTextSize(20);
        tick.setMinHeight(Math.round(56 * d));
        box.addView(tick);

        AlertDialog.Builder b = new AlertDialog.Builder(a);
        b.setTitle("Before you use an AI feature");
        b.setView(box);
        b.setPositiveButton("OK", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface dlg, int w) {
                if (tick.isChecked()) p.edit().putBoolean(KEY, true).apply();
            }
        });
        // Closing it any other way keeps it coming back, because it was not accepted with the tick.
        b.show();
    }
}
