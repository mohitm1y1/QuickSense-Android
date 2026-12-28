package com.quicksense.reader;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The phone's own voice, chosen in up to three steps: the engine on this phone, then the language,
 * then the voice. Every voice can be heard before it is chosen.
 *
 * The language step exists because an engine can report several hundred voices. Drawing all of them
 * at once is what used to lock the phone, and a list of a few languages is a far better way through
 * than page after page. An engine with twenty voices or fewer skips the language step entirely.
 *
 * The voices are read off the main thread, because asking another app for its voices can take
 * seconds. A find box is there as a second way in, for a language that still holds many voices.
 */
public class PhoneVoicePickerActivity extends Activity {
    // A sentence long enough to judge the voice by. The phone speaks it, so it costs nothing.
    private static final String HINDI_SAMPLE = "यह इस फ़ोन की आवाज़ है। मैं आपके टेक्स्ट को आवाज़ में बदल सकती हूँ, सुनिए और अपनी पसंद की आवाज़ चुनिए।";
    private static final String ENGLISH_SAMPLE = "This is the voice on your phone. I turn your text into audio, so listen and pick the voice you like best.";

    /** Above this many voices, the language is asked for first. */
    private static final int LANGUAGE_STEP_ABOVE = 20;

    private LinearLayout body;
    private TextView status;
    private String enginePkg = "";
    private String engineLabel = "";
    /** One engine at a time: a second tap while the first is starting would open two lists. */
    private boolean busy;
    private TextToSpeech preview;
    private boolean previewReady;
    private List<Voice> voices = new ArrayList<Voice>();
    private String wanted = "en";
    /** True when this engine was big enough to need the language step. */
    private boolean languagesShown;
    /** The language now being shown, or null for all voices. */
    private String shownLocale;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        String l = getIntent() == null ? null : getIntent().getStringExtra("lang");
        if (l != null && !l.isEmpty()) wanted = l;
        body = Ui.page(this, "Choose your speech engine", "Pick the speech engine on this phone, then its language and its voice. Every voice can be heard before you choose it.");
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        showEngines();
    }

    /** Every app on the phone that handles text to speech, with its own label. */
    private List<String[]> engines() {
        List<String[]> out = new ArrayList<String[]>();
        String def = "";
        // The phone's current engine, as Android stores it. Reading the setting avoids building a
        // throwaway TextToSpeech just to ask which one is the default.
        try {
            String d = android.provider.Settings.Secure.getString(getContentResolver(), "tts_default_synth");
            if (d != null) def = d;
        } catch (Throwable ignored) { }
        try {
            Intent i = new Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE);
            List<ResolveInfo> list = getPackageManager().queryIntentServices(i, 0);
            if (list != null) {
                for (ResolveInfo ri : list) {
                    if (ri == null || ri.serviceInfo == null) continue;
                    String pkg = ri.serviceInfo.packageName;
                    CharSequence lab = null;
                    try { lab = ri.loadLabel(getPackageManager()); } catch (Throwable ignored) { }
                    String label = lab == null || lab.toString().trim().isEmpty() ? pkg : lab.toString().trim();
                    out.add(new String[] {pkg, label, pkg.equals(def) ? "1" : "0"});
                }
            }
        } catch (Throwable ignored) { }
        return out;
    }

    private void showEngines() {
        busy = false;
        languagesShown = false;
        shownLocale = null;
        stopPreview();
        closePreview();
        body.removeAllViews();
        TextView title = Ui.text(this, "Step 1. Choose your speech engine.", 20, true);
        title.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(title);
        body.addView(status);
        status.setText("Engines on this phone:");
        List<String[]> list = engines();
        String cur = TtaStore.engine(this);
        if (list.isEmpty()) {
            body.addView(Ui.text(this, "No speech engine was found on this phone. The phone's own reading voice may still work, but no engine is installed.", 18, true));
        }
        for (final String[] e : list) {
            boolean isDefault = "1".equals(e[2]);
            boolean isCurrent = e[0].equals(cur) || (cur.isEmpty() && isDefault);
            String label = e[1] + (isCurrent ? ", current" : "") + (isDefault ? ", phone default" : "");
            Button btn = Ui.bigButton(this, label, label, isCurrent ? 0xFF2E7D32 : 0xFF3949AB);
            body.addView(btn);
            btn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openEngine(e[0], e[1]); }
            });
        }
        Button back = Ui.bigButton(this, "Back", "Back", 0xFF546E7A);
        body.addView(back);
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
    }

    private void openEngine(String pkg, String label) {
        if (busy) return;
        busy = true;
        enginePkg = pkg;
        engineLabel = label;
        languagesShown = false;
        shownLocale = null;
        voices.clear();
        body.removeAllViews();
        TextView title = Ui.text(this, "Getting the voices from " + label + ".", 20, true);
        title.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(title);
        body.addView(status);
        status.setText("Getting the voices ...");
        final TextView waiting = Ui.text(this, "Getting the voices from " + label + " ...", 18, true);
        waiting.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(waiting);

        closePreview();
        // If the engine never answers, say so instead of leaving the screen waiting for ever.
        final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        final Runnable giveUp = new Runnable() {
            @Override public void run() {
                if (isDestroyed() || !busy) return;
                busy = false;
                closePreview();
                status.setText("This engine did not answer. Go back and choose another engine, or use the phone's own reading voice.");
                status.announceForAccessibility("This engine did not answer.");
            }
        };
        h.postDelayed(giveUp, 12000);
        preview = new TextToSpeech(getApplicationContext(), new TextToSpeech.OnInitListener() {
            @Override public void onInit(int st) {
                previewReady = st == TextToSpeech.SUCCESS;
                final boolean ok = previewReady;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (!ok) status.setText("This engine did not start, so a preview cannot be played from it.");
                        loadVoices(waiting);
                    }
                });
            }
        }, pkg);
    }

    /** Reads this engine's voices off the main thread, then decides whether to ask for a language. */
    private void loadVoices(final View waiting) {
        new Thread(new Runnable() {
            @Override public void run() {
                final List<Voice> got = new ArrayList<Voice>();
                try {
                    java.util.Set<Voice> vs = preview == null ? null : preview.getVoices();
                    if (vs != null) got.addAll(vs);
                } catch (Throwable ignored) { }
                try {
                    Collections.sort(got, new Comparator<Voice>() {
                        @Override public int compare(Voice a, Voice b) {
                            boolean ma = matches(a), mb = matches(b);
                            if (ma != mb) return ma ? -1 : 1;
                            int r = rank(a) - rank(b);
                            if (r != 0) return r;
                            return String.valueOf(a.getName()).compareToIgnoreCase(String.valueOf(b.getName()));
                        }
                    });
                } catch (Throwable ignored) { }
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isDestroyed() || !busy) return;
                        voices.clear();
                        voices.addAll(got);
                        busy = false;
                        body.removeView(waiting);
                        if (voices.isEmpty()) {
                            status.setText("This engine reports no voices.");
                            body.addView(Ui.text(PhoneVoicePickerActivity.this, engineLabel + " reports no voices on this phone. You can go back and choose another engine, or let the phone use its own default voice.", 18, true));
                            body.addView(backButton("Back to the engines", false));
                            return;
                        }
                        // A small engine needs no language step: the voices are the whole list.
                        if (voices.size() <= LANGUAGE_STEP_ABOVE) showVoices(null);
                        else showLanguages();
                    }
                });
            }
        }).start();
    }

    /** The languages this engine actually has, with how many voices each one holds. */
    private void showLanguages() {
        languagesShown = true;
        body.removeAllViews();
        TextView title = Ui.text(this, "Step 2. Choose a language.", 20, true);
        title.setAccessibilityHeading(true);
        title.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(title);
        body.addView(status);

        final Map<String, Integer> counts = new LinkedHashMap<String, Integer>();
        for (Voice v : voices) {
            String code = v.getLocale() == null ? "" : v.getLocale().toString();
            Integer was = counts.get(code);
            counts.put(code, was == null ? 1 : was + 1);
        }
        status.setText(voices.size() + " voices in " + engineLabel + ", in " + counts.size() + (counts.size() == 1 ? " language." : " languages."));
        for (final String code : counts.keySet()) {
            int n = counts.get(code);
            String name = languageName(code);
            Button b = Ui.bigButton(this, name + ", " + n + (n == 1 ? " voice" : " voices"),
                    name + ", " + n + (n == 1 ? " voice" : " voices"), 0xFF3949AB);
            body.addView(b);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { showVoices(code); }
            });
        }
        body.addView(backButton("Back to the engines", false));
    }

    /** The voices of one language, or every voice when the engine was small. */
    private void showVoices(final String localeCode) {
        shownLocale = localeCode;
        body.removeAllViews();
        String where = localeCode == null ? engineLabel : languageName(localeCode) + " voices in " + engineLabel;
        TextView title = Ui.text(this, (languagesShown ? "Step 3. " : "Step 2. ") + where + ".", 20, true);
        title.setAccessibilityHeading(true);
        title.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(title);
        body.addView(status);

        // A second way in: a language can still hold many voices, so a name can be typed instead.
        final EditText find = new EditText(this);
        find.setHint("Find a voice by name");
        find.setContentDescription("Find a voice by name");
        find.setTextSize(20);
        find.setSingleLine(true);
        body.addView(find);
        Button search = Ui.bigButton(this, "Find voices", "Find voices", 0xFF546E7A);
        body.addView(search);

        final LinearLayout listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(listBox);

        final String chosen = TtaStore.engineVoice(this, enginePkg);
        final Runnable draw = new Runnable() {
            @Override public void run() {
                listBox.removeAllViews();
                String f = find.getText() == null ? "" : find.getText().toString().trim().toLowerCase(Locale.US);
                int shown = 0;
                for (final Voice v : voices) {
                    if (localeCode != null) {
                        String code = v.getLocale() == null ? "" : v.getLocale().toString();
                        if (!localeCode.equals(code)) continue;
                    }
                    if (!f.isEmpty()) {
                        String name = v.getName() == null ? "" : v.getName().toLowerCase(Locale.US);
                        String loc = v.getLocale() == null ? "" : v.getLocale().toString().toLowerCase(Locale.US);
                        if (!name.contains(f) && !loc.contains(f)) continue;
                    }
                    shown++;
                    String label = v.getName() + note(v) + (matches(v) ? ", matches your text" : "") + (v.getName().equals(chosen) ? ", chosen" : "");
                    listBox.addView(Ui.text(PhoneVoicePickerActivity.this, label, 18, true));
                    Button play = Ui.bigButton(PhoneVoicePickerActivity.this, "Play preview of " + v.getName(), "Play preview of " + v.getName(), 0xFF00897B);
                    listBox.addView(play);
                    play.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View x) { playPreview(v); }
                    });
                    Button pick = Ui.bigButton(PhoneVoicePickerActivity.this, "Select voice " + v.getName(), "Select voice " + v.getName(), 0xFF2E7D32);
                    listBox.addView(pick);
                    pick.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View x) { choose(v); }
                    });
                }
                if (shown == 0) {
                    listBox.addView(Ui.text(PhoneVoicePickerActivity.this, "No voice here matches that. Change what you typed and press Find voices again.", 18, true));
                }
            }
        };
        search.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { draw.run(); }
        });
        draw.run();
        int n = 0;
        for (Voice v : voices) {
            if (localeCode == null) { n++; continue; }
            String code = v.getLocale() == null ? "" : v.getLocale().toString();
            if (localeCode.equals(code)) n++;
        }
        status.setText(n + (n == 1 ? " voice" : " voices") + ". Each one has Play preview, then Select voice.");
        body.addView(backButton(languagesShown ? "Back to the languages" : "Back to the engines", languagesShown));
    }

    private Button backButton(String unusedLabel, final boolean toLanguages) {
        Button back = Ui.bigButton(this, "Back", "Back", 0xFF546E7A);
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (toLanguages && languagesShown) showLanguages();
                else showEngines();
            }
        });
        return back;
    }

    private String languageName(String code) {
        if (code == null || code.isEmpty()) return "No language given";
        try {
            Locale l = Locale.forLanguageTag(code.replace('_', '-'));
            String name = l.getDisplayName();
            if (name != null && !name.trim().isEmpty()) return name;
        } catch (Throwable ignored) { }
        return code;
    }

    /** 0 for a voice ready to use offline, 1 for one that needs the internet, 2 for one not downloaded. */
    private static int rank(Voice v) {
        if (notDownloaded(v)) return 2;
        return v.isNetworkConnectionRequired() ? 1 : 0;
    }

    private static boolean notDownloaded(Voice v) {
        try {
            java.util.Set<String> f = v.getFeatures();
            return f != null && f.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED);
        } catch (Throwable e) {
            return false;
        }
    }

    private boolean matches(Voice v) {
        try { return TtaLang.matches(v.getLocale() == null ? "" : v.getLocale().getLanguage(), wanted); }
        catch (Throwable e) { return false; }
    }

    private static String note(Voice v) {
        if (notDownloaded(v)) return ", needs its data downloaded";
        if (v.isNetworkConnectionRequired()) return ", needs the internet";
        return ", works offline";
    }

    private void playPreview(final Voice v) {
        if (preview == null || !previewReady) {
            status.setText("The engine is not ready yet. Wait a moment and press Play preview again.");
            return;
        }
        try {
            preview.stop();
            preview.setSpeechRate(1.0f);
            preview.setPitch(1.0f);
            preview.setLanguage(v.getLocale());
            preview.setVoice(v);
            String sample = v.getLocale() != null && "hi".equals(v.getLocale().getLanguage()) ? HINDI_SAMPLE : ENGLISH_SAMPLE;
            preview.speak(sample, TextToSpeech.QUEUE_FLUSH, null, "preview");
            status.setText("Playing " + v.getName() + ".");
        } catch (Throwable e) {
            status.setText("This voice could not be played on this phone.");
        }
    }

    private void choose(Voice v) {
        TtaStore.setEngine(this, enginePkg);
        TtaStore.setEngineVoice(this, enginePkg, v.getName());
        stopPreview();
        closePreview();
        setResult(RESULT_OK, new Intent());
        finish();
    }

    private void stopPreview() {
        if (preview != null) {
            try { preview.stop(); } catch (Throwable ignored) { }
        }
    }

    private void closePreview() {
        if (preview != null) {
            try { preview.stop(); } catch (Throwable ignored) { }
            try { preview.shutdown(); } catch (Throwable ignored) { }
            preview = null;
        }
        previewReady = false;
    }

    @Override
    protected void onPause() {
        super.onPause();
        stopPreview();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        closePreview();
    }
}
