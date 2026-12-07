package com.quicksense.reader;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Change voice: engine first, then that engine's voices, speed, pitch and a Test button. */
public class VoiceActivity extends Activity {
    private LinearLayout body;
    private LinearLayout voiceBox;
    private TextView rateText, pitchText, status, voiceHead;
    private TextToSpeech tts;
    private boolean ttsReady;
    private int session;
    private String defaultEngine = "";
    private final List<Voice> shownVoices = new ArrayList<Voice>();

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        body = Ui.page(this, "Change voice", "Choose engine, voice, speed and pitch");

        TextView engHead = Ui.text(this, "Choose engine", 24, true);
        engHead.setTypeface(null, android.graphics.Typeface.BOLD);
        heading(engHead);
        body.addView(engHead);

        final List<AppSettings.Engine> engines = AppSettings.installedEngines(this);
        // The phone's own default engine name, so it can be marked and selected when nothing was chosen.
        final String saved = AppSettings.engine(this);
        try { defaultEngine = android.provider.Settings.Secure.getString(getContentResolver(), "tts_default_synth"); } catch (Exception ignored) {}
        if (defaultEngine == null) defaultEngine = "";
        final RadioGroup eg = new RadioGroup(this);
        int checked = -1;
        for (int i = 0; i < engines.size(); i++) {
            AppSettings.Engine e = engines.get(i);
            boolean isDefault = e.pkg.equals(defaultEngine);
            RadioButton rb = radio(e.label + (isDefault ? ", phone default" : ""), 300 + i);
            eg.addView(rb);
            if (saved.isEmpty() ? isDefault : e.pkg.equals(saved)) checked = 300 + i;
        }
        if (checked < 0 && !engines.isEmpty()) checked = 300;
        if (engines.isEmpty()) {
            RadioButton rb = radio("Phone default engine", 299);
            eg.addView(rb);
            checked = 299;
        }
        eg.check(checked);
        body.addView(eg);
        eg.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup g, int id) {
                if (id < 300 || id - 300 >= engines.size()) return;
                String pkg = engines.get(id - 300).pkg;
                if (pkg.equals(AppSettings.engine(VoiceActivity.this)) ) return;
                AppSettings.setEngine(VoiceActivity.this, pkg);
                status.setText("Engine changed. Loading its voices ...");
                startTts();
            }
        });
        // Remember the engine that is shown as selected, so settings and voices belong to it.
        if (saved.isEmpty() && checked >= 300 && checked - 300 < engines.size()) {
            AppSettings.setEngine(this, engines.get(checked - 300).pkg);
        }

        voiceHead = Ui.text(this, "Voice", 24, true);
        voiceHead.setTypeface(null, android.graphics.Typeface.BOLD);
        heading(voiceHead);
        voiceHead.setPadding(0, 40, 0, 0);
        body.addView(voiceHead);
        voiceBox = new LinearLayout(this);
        voiceBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(voiceBox);

        TextView sp = Ui.text(this, "Speed and pitch", 24, true);
        sp.setTypeface(null, android.graphics.Typeface.BOLD);
        heading(sp);
        sp.setPadding(0, 40, 0, 0);
        body.addView(sp);
        rateText = Ui.text(this, "", 18, true);
        rateText.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(rateText);
        body.addView(btn("Slower", "Slower. One step down", 0xFF546E7A, new View.OnClickListener() {
            @Override
            public void onClick(View v) { AppSettings.setRate(VoiceActivity.this, AppSettings.rate(VoiceActivity.this) - AppSettings.RATE_STEP); showValues(); }
        }));
        body.addView(btn("Faster", "Faster. One step up", 0xFF546E7A, new View.OnClickListener() {
            @Override
            public void onClick(View v) { AppSettings.setRate(VoiceActivity.this, AppSettings.rate(VoiceActivity.this) + AppSettings.RATE_STEP); showValues(); }
        }));
        pitchText = Ui.text(this, "", 18, true);
        pitchText.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(pitchText);
        body.addView(btn("Lower pitch", "Lower pitch. One step down", 0xFF546E7A, new View.OnClickListener() {
            @Override
            public void onClick(View v) { AppSettings.setPitch(VoiceActivity.this, AppSettings.pitch(VoiceActivity.this) - 0.25f); showValues(); }
        }));
        body.addView(btn("Higher pitch", "Higher pitch. One step up", 0xFF546E7A, new View.OnClickListener() {
            @Override
            public void onClick(View v) { AppSettings.setPitch(VoiceActivity.this, AppSettings.pitch(VoiceActivity.this) + 0.25f); showValues(); }
        }));

        body.addView(btn("Test voice", "Test voice. Hear the chosen engine, voice, speed and pitch", 0xFF2E7D32, new View.OnClickListener() {
            @Override
            public void onClick(View v) { test(); }
        }));
        body.addView(btn("Install more voice data", "Install more voice data. Opens the engine's own installer", 0xFF546E7A, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try { startActivity(new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)); }
                catch (Exception e) { status.setText("This engine has no voice data installer."); }
            }
        }));
        body.addView(btn("Engine's own settings", "Engine's own settings. Opens the phone's text to speech settings", 0xFF546E7A, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try { startActivity(new Intent("com.android.settings.TTS_SETTINGS")); }
                catch (Exception e) { status.setText("The phone's text to speech settings could not be opened."); }
            }
        }));
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        TextView note = Ui.text(this, "Android does not tell apps the engine's speed or pitch limits or its sampling rate, so the same steps are offered for every engine. Speed goes from 0.5x to 3x. Pitch goes from 0.5x to 2x. Some engines ignore pitch or very high speeds.", 16, true);
        body.addView(note);

        showValues();
        startTts();
    }

    private static void heading(TextView t) {
        if (android.os.Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
    }

    private RadioButton radio(String text, int id) {
        RadioButton rb = new RadioButton(this);
        rb.setText(text);
        rb.setTextSize(20);
        rb.setId(id);
        rb.setMinHeight(Math.round(56 * getResources().getDisplayMetrics().density));
        return rb;
    }

    private Button btn(String label, String desc, int color, View.OnClickListener l) {
        Button x = Ui.bigButton(this, label, desc, color);
        x.setOnClickListener(l);
        return x;
    }

    private void showValues() {
        rateText.setText("Speech speed: " + trim(AppSettings.rate(this)) + "x");
        pitchText.setText("Pitch: " + trim(AppSettings.pitch(this)) + "x");
        if (ttsReady) { tts.setSpeechRate(AppSettings.rate(this)); tts.setPitch(AppSettings.pitch(this)); }
    }

    static String trim(float f) {
        String s = String.format(Locale.US, "%.2f", f);
        if (s.endsWith("00")) return s.substring(0, s.length() - 3);
        if (s.endsWith("0")) return s.substring(0, s.length() - 1);
        return s;
    }

    /** Starts the chosen engine, then lists its voices. */
    private void startTts() {
        ttsReady = false;
        final int my = ++session;
        if (tts != null) { try { tts.stop(); tts.shutdown(); } catch (Exception ignored) {} }
        voiceBox.removeAllViews();
        TextView wait = Ui.text(this, "Loading voices ...", 18, true);
        voiceBox.addView(wait);
        tts = AppSettings.newTts(this, new TextToSpeech.OnInitListener() {
            @Override
            public void onInit(final int st) {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (my != session || isDestroyed()) return;
                        ttsReady = st == TextToSpeech.SUCCESS;
                        listVoices();
                    }
                });
            }
        });
    }

    private void listVoices() {
        voiceBox.removeAllViews();
        shownVoices.clear();
        if (!ttsReady) {
            voiceBox.addView(Ui.text(this, "This engine could not start. Choose another engine.", 18, true));
            return;
        }
        showValues();
        java.util.Set<Voice> vs = null;
        try { vs = tts.getVoices(); } catch (Exception ignored) {}
        if (vs != null) {
            for (Voice v : vs) {
                // Voices that need a download and are not installed cannot be spoken.
                if (v.getFeatures() != null && v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) continue;
                shownVoices.add(v);
            }
        }
        Collections.sort(shownVoices, new Comparator<Voice>() {
            @Override
            public int compare(Voice a, Voice b) {
                int c = a.getLocale().getDisplayName().compareToIgnoreCase(b.getLocale().getDisplayName());
                return c != 0 ? c : a.getName().compareToIgnoreCase(b.getName());
            }
        });
        final RadioGroup g = new RadioGroup(this);
        g.addView(radio("Automatic, by the language of the text", 400));
        String cur = AppSettings.voice(this);
        int checked = 400;
        for (int i = 0; i < shownVoices.size(); i++) {
            Voice v = shownVoices.get(i);
            g.addView(radio(describe(v, i + 1), 401 + i));
            if (v.getName().equals(cur)) checked = 401 + i;
        }
        g.check(checked);
        voiceBox.addView(g);
        if (shownVoices.isEmpty()) {
            voiceBox.addView(Ui.text(this, "This engine does not list its voices. It uses the phone language.", 16, true));
        }
        g.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup grp, int id) {
                if (id == 400) {
                    AppSettings.setVoice(VoiceActivity.this, "");
                    status.setText("Voice set to automatic.");
                } else if (id - 401 >= 0 && id - 401 < shownVoices.size()) {
                    Voice v = shownVoices.get(id - 401);
                    AppSettings.setVoice(VoiceActivity.this, v.getName());
                    try { tts.setVoice(v); } catch (Exception ignored) {}
                    status.setText("Voice chosen. Press Test voice to hear it.");
                }
            }
        });
        status.setText(shownVoices.size() + " voices found for this engine.");
    }

    private static String describe(Voice v, int n) {
        StringBuilder sb = new StringBuilder();
        sb.append(v.getLocale().getDisplayName()).append(", ").append(v.getName());
        String q = v.getQuality() >= Voice.QUALITY_VERY_HIGH ? "very high quality"
                : v.getQuality() >= Voice.QUALITY_HIGH ? "high quality"
                : v.getQuality() >= Voice.QUALITY_NORMAL ? "normal quality" : "low quality";
        sb.append(", ").append(q);
        if (v.isNetworkConnectionRequired()) sb.append(", needs internet");
        return sb.toString();
    }

    private void test() {
        if (!ttsReady) { status.setText("The engine is not ready yet. Try again in a moment."); return; }
        tts.setSpeechRate(AppSettings.rate(this));
        tts.setPitch(AppSettings.pitch(this));
        boolean hasVoice = AppSettings.applyVoice(this, tts);
        String text = "This is how Read aloud sounds in QuickSense.";
        if (hasVoice) {
            Voice v = tts.getVoice();
            if (v != null && "hi".equals(v.getLocale().getLanguage())) text = "\u092f\u0939 \u0915\u094d\u0935\u093f\u0915\u0938\u0947\u0902\u0938 \u092e\u0947\u0902 \u092a\u0922\u093c\u0915\u0930 \u0938\u0941\u0928\u093e\u0928\u0947 \u0915\u0940 \u0906\u0935\u093e\u091c\u093c \u0939\u0948\u0964";
        } else {
            tts.setLanguage(Locale.getDefault());
        }
        int r = tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "test");
        status.setText(r == TextToSpeech.SUCCESS ? "Speaking the test sentence." : "The engine could not speak.");
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        session++;
        if (tts != null) { try { tts.stop(); tts.shutdown(); } catch (Exception ignored) {} }
    }
}
