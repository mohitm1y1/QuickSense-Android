package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Change voice: Choose TTS engine, Choose language, speech rate and pitch in percent, and a Test button. */
public class VoiceActivity extends Activity {
    private TextView engineText, langText, rateText, pitchText, status;
    private TextToSpeech tts;
    private boolean ttsReady;
    private int session;
    private String defaultEngine = "";
    private final List<Voice> voices = new ArrayList<Voice>();
    private List<AppSettings.Engine> engines;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, "Change voice", "Engine, language, speech rate and pitch");

        // First item on the screen: Navigate up, back to the reader and its More options.
        body.addView(btn("Navigate up", "Navigate up. Back to the reader", 0xFF546E7A, new View.OnClickListener() {
            @Override
            public void onClick(View v) { finish(); }
        }));

        engines = AppSettings.installedEngines(this);
        try { defaultEngine = android.provider.Settings.Secure.getString(getContentResolver(), "tts_default_synth"); } catch (Exception ignored) {}
        if (defaultEngine == null) defaultEngine = "";
        if (AppSettings.engine(this).isEmpty() && !defaultEngine.isEmpty()) AppSettings.setEngine(this, defaultEngine);

        engineText = Ui.text(this, "", 18, true);
        body.addView(engineText);
        body.addView(btn("Choose TTS engine", "Choose TTS engine. Shows the installed engines", 0xFF1E88E5, new View.OnClickListener() {
            @Override
            public void onClick(View v) { chooseEngine(); }
        }));

        langText = Ui.text(this, "", 18, true);
        body.addView(langText);
        body.addView(btn("Choose language", "Choose language. Shows the languages and voices of this engine", 0xFF1E88E5, new View.OnClickListener() {
            @Override
            public void onClick(View v) { chooseLanguage(); }
        }));

        rateText = Ui.text(this, "", 20, true);
        rateText.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(rateText);
        body.addView(btn("Decrease speech rate", "Decrease speech rate by 5 percent", 0xFF546E7A, new View.OnClickListener() {
            @Override
            public void onClick(View v) { AppSettings.setRate(VoiceActivity.this, AppSettings.rate(VoiceActivity.this) - AppSettings.RATE_FINE); showValues(); }
        }));
        body.addView(btn("Increase speech rate", "Increase speech rate by 5 percent", 0xFF546E7A, new View.OnClickListener() {
            @Override
            public void onClick(View v) { AppSettings.setRate(VoiceActivity.this, AppSettings.rate(VoiceActivity.this) + AppSettings.RATE_FINE); showValues(); }
        }));

        pitchText = Ui.text(this, "", 20, true);
        pitchText.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(pitchText);
        body.addView(btn("Decrease pitch", "Decrease pitch by 5 percent", 0xFF546E7A, new View.OnClickListener() {
            @Override
            public void onClick(View v) { AppSettings.setPitch(VoiceActivity.this, AppSettings.pitch(VoiceActivity.this) - AppSettings.RATE_FINE); showValues(); }
        }));
        body.addView(btn("Increase pitch", "Increase pitch by 5 percent", 0xFF546E7A, new View.OnClickListener() {
            @Override
            public void onClick(View v) { AppSettings.setPitch(VoiceActivity.this, AppSettings.pitch(VoiceActivity.this) + AppSettings.RATE_FINE); showValues(); }
        }));

        body.addView(btn("Test", "Test. Hear the chosen engine, language, speech rate and pitch", 0xFF2E7D32, new View.OnClickListener() {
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
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        body.addView(Ui.text(this, "Speech rate goes from 50% to 600% and pitch from 50% to 200%, in steps of 5%. 100% is normal. Android does not tell apps an engine's own limits or its sampling rate, so the same range is used for every engine.", 16, true));

        // A test screen, not a feature: writes speech to a file and reports what came back.
        body.addView(btn("Test writing speech to a file", "Test writing ten seconds of speech to a file", 0xFF6A1B9A, new View.OnClickListener() {
            @Override
            public void onClick(View v) { startActivity(new android.content.Intent(VoiceActivity.this, TtsFileTestActivity.class)); }
        }));

        showValues();
        showLabels();
        startTts();
    }

    private Button btn(String label, String desc, int color, View.OnClickListener l) {
        Button x = Ui.bigButton(this, label, desc, color);
        x.setOnClickListener(l);
        return x;
    }

    private String engineLabel() {
        String cur = AppSettings.engine(this);
        for (AppSettings.Engine e : engines) if (e.pkg.equals(cur)) return e.label + (e.pkg.equals(defaultEngine) ? " (phone default)" : "");
        return "Phone default";
    }

    private void showLabels() {
        engineText.setText("TTS engine: " + engineLabel());
        String v = AppSettings.voice(this);
        langText.setText("Language: " + (v.isEmpty() ? "According to text (auto detect)" : labelFor(v)));
    }

    private String labelFor(String name) {
        for (Voice x : voices) if (x.getName().equals(name)) return x.getLocale().getDisplayName() + ", " + x.getName();
        return name;
    }

    private void showValues() {
        rateText.setText("Speech rate: " + AppSettings.percent(AppSettings.rate(this)));
        pitchText.setText("Pitch: " + AppSettings.percent(AppSettings.pitch(this)));
        if (ttsReady) { tts.setSpeechRate(AppSettings.rate(this)); tts.setPitch(AppSettings.pitch(this)); }
    }

    private void chooseEngine() {
        if (engines.isEmpty()) { status.setText("No engines were found. The phone default is used."); return; }
        String[] names = new String[engines.size()];
        int checked = 0;
        String cur = AppSettings.engine(this);
        for (int i = 0; i < names.length; i++) {
            AppSettings.Engine e = engines.get(i);
            names[i] = e.label + (e.pkg.equals(defaultEngine) ? ", phone default" : "");
            if (e.pkg.equals(cur)) checked = i;
        }
        new AlertDialog.Builder(this).setTitle("Choose TTS engine")
                .setSingleChoiceItems(names, checked, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        d.dismiss();
                        String pkg = engines.get(which).pkg;
                        if (pkg.equals(AppSettings.engine(VoiceActivity.this))) return;
                        AppSettings.setEngine(VoiceActivity.this, pkg);
                        showLabels();
                        status.setText("Engine changed to " + engines.get(which).label + ". Loading its languages.");
                        startTts();
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void chooseLanguage() {
        if (!ttsReady) { status.setText("The engine is still loading. Try again in a moment."); return; }
        final String[] names = new String[voices.size() + 1];
        names[0] = "According to text (auto detect)";
        String cur = AppSettings.voice(this);
        int checked = 0;
        for (int i = 0; i < voices.size(); i++) {
            names[i + 1] = describe(voices.get(i));
            if (voices.get(i).getName().equals(cur)) checked = i + 1;
        }
        new AlertDialog.Builder(this).setTitle("Choose language")
                .setSingleChoiceItems(names, checked, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        d.dismiss();
                        if (which == 0) {
                            AppSettings.setVoice(VoiceActivity.this, "");
                            status.setText("Language set to according to text.");
                        } else {
                            Voice v = voices.get(which - 1);
                            AppSettings.setVoice(VoiceActivity.this, v.getName());
                            try { tts.setVoice(v); } catch (Exception ignored) {}
                            status.setText("Language set to " + v.getLocale().getDisplayName() + ". Press Test to hear it.");
                        }
                        showLabels();
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    /** Starts the chosen engine, then reads its voices. */
    private void startTts() {
        ttsReady = false;
        final int my = ++session;
        if (tts != null) { try { tts.stop(); tts.shutdown(); } catch (Exception ignored) {} }
        tts = AppSettings.newTts(this, new TextToSpeech.OnInitListener() {
            @Override
            public void onInit(final int st) {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (my != session || isDestroyed()) return;
                        ttsReady = st == TextToSpeech.SUCCESS;
                        loadVoices();
                    }
                });
            }
        });
    }

    private void loadVoices() {
        voices.clear();
        if (!ttsReady) { status.setText("This engine could not start. Choose another engine."); return; }
        showValues();
        java.util.Set<Voice> vs = null;
        try { vs = tts.getVoices(); } catch (Exception ignored) {}
        if (vs != null) {
            for (Voice v : vs) {
                if (v.getFeatures() != null && v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) continue;
                voices.add(v);
            }
        }
        Collections.sort(voices, new Comparator<Voice>() {
            @Override
            public int compare(Voice a, Voice b) {
                int c = a.getLocale().getDisplayName().compareToIgnoreCase(b.getLocale().getDisplayName());
                return c != 0 ? c : a.getName().compareToIgnoreCase(b.getName());
            }
        });
        // A saved voice that this engine does not have is dropped.
        String cur = AppSettings.voice(this);
        boolean found = cur.isEmpty();
        for (Voice v : voices) if (v.getName().equals(cur)) found = true;
        if (!found) AppSettings.setVoice(this, "");
        showLabels();
        status.setText(voices.size() + " voices found for this engine.");
    }

    private static String describe(Voice v) {
        StringBuilder sb = new StringBuilder();
        sb.append(v.getLocale().getDisplayName()).append(", ").append(v.getName());
        sb.append(", ").append(v.getQuality() >= Voice.QUALITY_VERY_HIGH ? "very high quality"
                : v.getQuality() >= Voice.QUALITY_HIGH ? "high quality"
                : v.getQuality() >= Voice.QUALITY_NORMAL ? "normal quality" : "low quality");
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
