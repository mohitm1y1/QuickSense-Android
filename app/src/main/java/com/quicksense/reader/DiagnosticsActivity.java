package com.quicksense.reader;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * A short report about the app and the phone, made to be pasted into a message when something goes
 * wrong. It carries no documents, no notes, no addresses, no saved passwords and no keys: only the
 * version, the phone, the space, the speech engine, the language and the kinds of recent failures.
 */
public class DiagnosticsActivity extends Activity {
    private TextView status;
    private TextView report;
    private String text = "";

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, Strings.t(this, "Diagnostic Report"),
                "A short report you can copy and send. It never includes your documents, notes, addresses, saved passwords or keys.",
                true, true);
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);

        report = Ui.text(this, "", 18, true);
        body.addView(report);

        Button copy = Ui.bigButton(this, Strings.t(this, "Copy diagnostic information"), "Copy the report to the clipboard", 0xFF1565C0);
        Button clear = Ui.bigButton(this, "Clear the failure list", "Clear the list of recent failures", 0xFFC62828);
        body.addView(copy);
        body.addView(clear);
        copy.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { copyReport(); }
        });
        clear.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                ErrorLog.clear(DiagnosticsActivity.this);
                build();
                say("The failure list is cleared.");
            }
        });
        build();
    }

    private void say(String msg) {
        status.setText(msg);
        status.announceForAccessibility(msg);
    }

    private void build() {
        StringBuilder sb = new StringBuilder();
        sb.append("QuickSense diagnostic report\n");
        sb.append("Version: ").append(versionName()).append("\n");
        sb.append("Build number: ").append(buildNumber()).append("\n");
        sb.append("Android: ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
        sb.append("Phone: ").append(Build.MANUFACTURER).append(" ").append(Build.MODEL).append("\n");
        long free = Storage.free(this), total = Storage.total(this);
        sb.append("Free storage: ").append(free < 0 ? "unknown" : Storage.sizeText(free)).append("\n");
        sb.append("Total storage: ").append(total < 0 ? "unknown" : Storage.sizeText(total)).append("\n");
        String engine = AppSettings.engine(this);
        sb.append("Speech engine: ").append(engine == null || engine.isEmpty() ? "the phone's own default" : engine).append("\n");
        sb.append("App language: ").append(Strings.nameFor(Strings.chosen(this)))
                .append(" (in use: ").append(Strings.language(this).equals(Strings.HI) ? "Hindi" : "English").append(")\n");
        sb.append("Library books: ").append(Library.list(this).size()).append("\n");
        sb.append("Recent failures: ").append(ErrorLog.words(this)).append("\n");
        text = sb.toString();
        report.setText(text);
        say("Report ready. " + (Library.list(this).size()) + " books, " + Storage.sizeText(free) + " free.");
    }

    private String versionName() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (Throwable t) { return "unknown"; }
    }

    private int buildNumber() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionCode; }
        catch (Throwable t) { return -1; }
    }

    private void copyReport() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("QuickSense diagnostic report", text));
            say("Report copied. Paste it into a message.");
        } catch (Throwable t) {
            say("The report could not be copied on this phone.");
        }
    }
}
