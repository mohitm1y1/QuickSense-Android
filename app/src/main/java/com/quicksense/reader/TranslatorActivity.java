package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.gms.tasks.OnFailureListener;
import com.google.android.gms.tasks.OnSuccessListener;
import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.nl.languageid.LanguageIdentification;
import com.google.mlkit.nl.languageid.LanguageIdentifier;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;

import java.util.Locale;

/** Text Translator: on-device translation with ML Kit. Language models download once, then work offline. */
public class TranslatorActivity extends Activity {
    private static final String[][] LANGS = {
            {"en", "English"}, {"hi", "Hindi"}, {"ja", "Japanese"}, {"bn", "Bengali"}, {"gu", "Gujarati"}, {"kn", "Kannada"},
            {"mr", "Marathi"}, {"ta", "Tamil"}, {"te", "Telugu"}, {"ur", "Urdu"}, {"es", "Spanish"}, {"fr", "French"},
            {"de", "German"}, {"pt", "Portuguese"}, {"it", "Italian"}, {"ru", "Russian"}, {"ar", "Arabic"},
            {"zh", "Chinese"}, {"ko", "Korean"}, {"id", "Indonesian"}, {"tr", "Turkish"}};

    private final Handler main = new Handler(Looper.getMainLooper());
    private EditText input;
    private Button fromBtn;
    private Button toBtn;
    private Button go;
    private TextView status;
    private TextView result;
    private LinearLayout actions;
    private SharedPreferences prefs;
    private String from; // "auto" or a code
    private String to;
    private String resultText = "";
    private String resultLang = "en";
    private Translator translator;
    private TextToSpeech tts;
    private boolean ttsReady;
    private Button speakBtn;
    private boolean speaking;
    private int spokenOffset;
    private int baseOffset;
    private boolean busy;
    private int detectToken;
    private final Runnable detectRun = new Runnable() {
        @Override public void run() { detectNow(); }
    };

    private void scheduleDetect() {
        main.removeCallbacks(detectRun);
        if (!"auto".equals(from)) return;
        if (input.getText().toString().trim().length() < 3) return;
        main.postDelayed(detectRun, 700);
    }

    private void detectNow() {
        if (busy || !"auto".equals(from)) return;
        final String text = input.getText().toString().trim();
        if (text.length() < 3) return;
        final int my = ++detectToken;
        final LanguageIdentifier id = LanguageIdentification.getClient();
        id.identifyLanguage(text).addOnSuccessListener(new OnSuccessListener<String>() {
            @Override
            public void onSuccess(String code) {
                id.close();
                if (my != detectToken || busy) return;
                String c = code == null ? "und" : code;
                int dash = c.indexOf('-');
                if (dash > 0) c = c.substring(0, dash);
                boolean ok = false;
                for (String[] l : LANGS) if (l[0].equals(c)) ok = true;
                status.setText(ok ? "Detected " + name(c) + "." : "The language is not recognised yet.");
            }
        }).addOnFailureListener(new OnFailureListener() {
            @Override public void onFailure(Exception e) { id.close(); }
        });
    }
    private long startedAt;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        prefs = getSharedPreferences("translator", Context.MODE_PRIVATE);
        from = prefs.getString("from", "auto");
        to = prefs.getString("to", "hi");
        LinearLayout body = Ui.page(this, "Text Translator", "Translate text between languages on your phone. "
                + "Enter the text, choose the From language or leave it on Auto-detect, choose the To language, then press Translate. "
                + "The result is read out, and you can copy it or hear it spoken. "
                + "Each language is downloaded once, about 30 MB, and needs internet that one time. After that translation works offline.");
        body.addView(Ui.text(this, "Enter text", 18, true));
        input = new EditText(this);
        input.setContentDescription("Enter text");
        input.setMinLines(4);
        input.setGravity(android.view.Gravity.TOP);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout inRow = new LinearLayout(this);
        inRow.setOrientation(LinearLayout.HORIZONTAL);
        inRow.addView(input);
        Button clear = Ui.bigButton(this, "Clear", "Clear text", 0xFF757575);
        clear.setTextSize(18);
        clear.setMinHeight(0);
        clear.setMinimumHeight(0);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.setMargins(8, 0, 0, 0);
        clear.setLayoutParams(clp);
        inRow.addView(clear);
        body.addView(inRow);
        clear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                detectToken++;
                input.setText("");
                result.setText("");
                resultText = "";
                actions.setVisibility(View.GONE);
                status.setText("Cleared.");
                input.requestFocus();
            }
        });
        input.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b2, int d) {}
            @Override public void onTextChanged(CharSequence c, int a, int b2, int d) {}
            @Override
            public void afterTextChanged(android.text.Editable e) { scheduleDetect(); }
        });
        fromBtn = Ui.bigButton(this, fromLabel(), "From language", 0xFF546E7A);
        toBtn = Ui.bigButton(this, toLabel(), "To language", 0xFF546E7A);
        fromBtn.setTextSize(18);
        toBtn.setTextSize(18);
        body.addView(fromBtn);
        body.addView(toBtn);
        go = Ui.bigButton(this, "Translate", "Translate", 0xFF2E7D32);
        body.addView(go);
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        result = Ui.text(this, "", 20, true);
        body.addView(result);
        actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.VERTICAL);
        actions.setVisibility(View.GONE);
        Button copy = Ui.bigButton(this, "Copy", "Copy the translation", 0xFF1E88E5);
        Button speak = Ui.bigButton(this, "Speak", "Speak the translation", 0xFFF4511E);
        speakBtn = speak;
        Button shareBtn = Ui.bigButton(this, "Share", "Share the translation", 0xFF8E24AA);
        actions.addView(copy);
        actions.addView(shareBtn);
        actions.addView(speak);
        shareBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_SEND);
                i.setType("text/plain");
                i.putExtra(android.content.Intent.EXTRA_TEXT, resultText);
                startActivity(android.content.Intent.createChooser(i, "Share translation"));
            }
        });
        body.addView(actions);

        tts = AppSettings.newTts(this, new TextToSpeech.OnInitListener() {
            @Override
            public void onInit(int st) {
                ttsReady = st == TextToSpeech.SUCCESS;
                if (ttsReady) tts.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener() {
                    @Override public void onStart(String id) {}
                    @Override public void onError(String id) { main.post(new Runnable() { public void run() { setSpeaking(false); } }); }
                    @Override
                    public void onRangeStart(String id, int start, int end, int frame) { spokenOffset = baseOffset + start; }
                    @Override
                    public void onDone(String id) {
                        main.post(new Runnable() { public void run() { spokenOffset = 0; setSpeaking(false); } });
                    }
                });
            }
        });
        fromBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { choose(true); }
        });
        toBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { choose(false); }
        });
        go.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { translate(); }
        });
        copy.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("Translation", resultText));
                status.setText("Translation copied.");
            }
        });
        speak.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { speak(); }
        });
    }

    private static String name(String code) {
        for (String[] l : LANGS) if (l[0].equals(code)) return l[1];
        return code;
    }

    private String fromLabel() { return "From language: " + ("auto".equals(from) ? "Auto-detect" : name(from)) + ". Press to change"; }

    private String toLabel() { return "To language: " + name(to) + ". Press to change"; }

    private void choose(final boolean isFrom) {
        int off = isFrom ? 1 : 0;
        String[] names = new String[LANGS.length + off];
        int cur = 0;
        if (isFrom) names[0] = "Auto-detect";
        for (int i = 0; i < LANGS.length; i++) {
            names[i + off] = LANGS[i][1];
            if (LANGS[i][0].equals(isFrom ? from : to)) cur = i + off;
        }
        final int fo = off;
        new AlertDialog.Builder(this).setTitle(isFrom ? "From language" : "To language").setSingleChoiceItems(names, cur, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dlg, int which) {
                String code = (isFrom && which == 0) ? "auto" : LANGS[which - fo][0];
                if (isFrom) { from = code; prefs.edit().putString("from", from).apply(); fromBtn.setText(fromLabel()); }
                else { to = code; prefs.edit().putString("to", to).apply(); toBtn.setText(toLabel()); }
                dlg.dismiss();
                status.setText((isFrom ? "From " : "To ") + name(code.equals("auto") ? "auto" : code).replace("auto", "Auto-detect") + ".");
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private void translate() {
        if (busy) { status.setText("Please wait, still working."); return; }
        final String text = input.getText().toString().trim();
        if (text.isEmpty()) { status.setText("Enter some text first."); input.requestFocus(); return; }
        busy = true;
        actions.setVisibility(View.GONE);
        result.setText("");
        if ("auto".equals(from)) {
            status.setText("Finding the language ...");
            final LanguageIdentifier id = LanguageIdentification.getClient();
            id.identifyLanguage(text).addOnSuccessListener(new OnSuccessListener<String>() {
                @Override
                public void onSuccess(String code) {
                    id.close();
                    String c = code == null ? "und" : code;
                    int dash = c.indexOf('-');
                    if (dash > 0) c = c.substring(0, dash);
                    boolean ok = false;
                    for (String[] l : LANGS) if (l[0].equals(c)) ok = true;
                    if (!ok) {
                        busy = false;
                        status.setText("The language could not be recognised, or it is not supported. Choose the From language yourself.");
                        return;
                    }
                    status.setText("Detected " + name(c) + ".");
                    run(text, c);
                }
            }).addOnFailureListener(new OnFailureListener() {
                @Override
                public void onFailure(Exception e) {
                    id.close();
                    busy = false;
                    status.setText("The language could not be recognised. Choose the From language yourself.");
                }
            });
        } else {
            run(text, from);
        }
    }

    private void run(final String text, final String src) {
        if (src.equals(to)) {
            busy = false;
            resultText = text; spokenOffset = 0; if (speaking) { tts.stop(); setSpeaking(false); }
            resultLang = to;
            result.setText(text);
            result.setContentDescription("Text in " + name(to) + ". " + text);
            actions.setVisibility(View.VISIBLE);
            status.setText("The text is already in " + name(to) + ", so it is shown as it is.");
            return;
        }
        if (translator != null) translator.close();
        translator = Translation.getClient(new TranslatorOptions.Builder().setSourceLanguage(src).setTargetLanguage(to).build());
        startedAt = System.currentTimeMillis();
        status.setText("Preparing " + name(src) + " to " + name(to) + ". A language that is new on this phone downloads once, about 30 MB. Please wait.");
        final Runnable tick = new Runnable() {
            @Override
            public void run() {
                if (!busy) return;
                long s = (System.currentTimeMillis() - startedAt) / 1000;
                status.setText("Still downloading the language, " + s + " seconds so far. Please wait.");
                main.postDelayed(this, 8000);
            }
        };
        main.postDelayed(tick, 8000);
        translator.downloadModelIfNeeded(new DownloadConditions.Builder().build()).addOnSuccessListener(new OnSuccessListener<Void>() {
            @Override
            public void onSuccess(Void v) {
                status.setText("Language ready. Translating ...");
                translator.translate(text).addOnSuccessListener(new OnSuccessListener<String>() {
                    @Override
                    public void onSuccess(String out) {
                        busy = false;
                        main.removeCallbacks(tick);
                        resultText = out; spokenOffset = 0; if (speaking) { tts.stop(); setSpeaking(false); }
                        resultLang = to;
                        result.setText(out);
                        result.setContentDescription("Translation to " + name(to) + ". " + out);
                        actions.setVisibility(View.VISIBLE);
                        status.setText("Translation to " + name(to) + ": " + out);
                    }
                }).addOnFailureListener(new OnFailureListener() {
                    @Override
                    public void onFailure(Exception e) {
                        busy = false;
                        main.removeCallbacks(tick);
                        status.setText("The text could not be translated.");
                    }
                });
            }
        }).addOnFailureListener(new OnFailureListener() {
            @Override
            public void onFailure(Exception e) {
                busy = false;
                main.removeCallbacks(tick);
                status.setText("The language could not be downloaded. Check your internet and try again.");
            }
        });
    }

    private void setSpeaking(boolean on) {
        speaking = on;
        String t = on ? "Pause translation" : "Speak";
        speakBtn.setText(t);
        speakBtn.setContentDescription(on ? "Pause translation" : "Speak the translation");
    }

    private void speak() {
        if (speaking) {
            tts.stop();
            setSpeaking(false);
            status.setText("Paused. Press Speak to continue.");
            return;
        }
        if (!ttsReady) { status.setText("Speech is not ready yet."); return; }
        int r = tts.setLanguage(Locale.forLanguageTag(resultLang));
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            status.setText("This phone has no " + name(resultLang) + " voice. Install one in the text to speech settings.");
            return;
        }
        if (spokenOffset <= 0 || spokenOffset >= resultText.length()) spokenOffset = 0;
        baseOffset = spokenOffset;
        setSpeaking(true);
        status.setText("");
        tts.speak(resultText.substring(baseOffset), TextToSpeech.QUEUE_FLUSH, null, "translation");
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        busy = false;
        main.removeCallbacksAndMessages(null);
        if (translator != null) translator.close();
        if (tts != null) { tts.stop(); tts.shutdown(); }
    }
}
