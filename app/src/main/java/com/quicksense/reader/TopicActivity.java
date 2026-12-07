package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import java.util.ArrayList;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.OutputStream;
import java.util.List;

/** Topic Reader: one topic page, split into pages, with Previous Page and Next Page. */
public class TopicActivity extends Activity {
    private static final int REQ_EXPORT = 81;
    private String lang;
    private String title;
    private String fullText = "";
    private List<String> pages;
    private int page;
    private TextView pageStatus;
    private TextView pageText;
    private TextView status;
    private Button prev;
    private Button next;
    private Button export;
    private TextView heading;
    private Button read;
    private TextToSpeech tts;
    private boolean ttsReady;
    private boolean reading;
    private List<String> chunks = new ArrayList<String>();
    private int chunkIx;
    private int readToken;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean sleepOn;
    private long sleepEndAt;
    private final Runnable sleepEnd = new Runnable() { @Override public void run() { sleepFinished("Sleep timer ended. Reading stopped."); } };
    private final Runnable sleepOneMinute = new Runnable() { @Override public void run() { if (sleepOn) say("One minute left on the sleep timer."); } };

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        lang = getIntent().getStringExtra("lang");
        title = getIntent().getStringExtra("title");
        if (lang == null || title == null) { finish(); return; }
        LinearLayout body = Ui.page(this, "Topic Reader", "Read the topic one page at a time. Swipe two fingers left or right, or use Previous Page and Next Page, to change page. Listen opens a screen that reads aloud and turns pages by itself, with Speed, Sleep timer and Change voices. Jump to page jumps to a page. Export saves the full topic as a text file.");
        heading = Ui.text(this, title, 24, true);
        heading.setTypeface(null, android.graphics.Typeface.BOLD);
        heading.setAccessibilityHeading(true);
        body.addView(heading);
        pageStatus = Ui.text(this, "Loading ...", 18, true);
        pageStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(pageStatus);
        pageText = Ui.text(this, "", 18, true);
        SwipeFrameLayout swipe = new SwipeFrameLayout(this, null);
        swipe.setMinimumHeight(Math.round(240 * getResources().getDisplayMetrics().density));
        swipe.addView(pageText);
        swipe.setPageListener(new SwipeFrameLayout.PageListener() {
            @Override
            public void onPage(boolean nx) { stopReading(); show(page + (nx ? 1 : -1)); }
        });
        pageText.setAccessibilityDelegate(swipe.pageDelegate);
        body.addView(swipe);
        prev = Ui.bigButton(this, "Previous Page", "Previous Page", 0xFF1E88E5);
        next = Ui.bigButton(this, "Next Page", "Next Page", 0xFF1E88E5);
        export = Ui.bigButton(this, "Export full topic", "Export the full topic as a text file", 0xFF8E24AA);
        read = Ui.bigButton(this, "Listen", "Listen", 0xFFF4511E);
        Button jump = Ui.bigButton(this, "Jump to page", "Jump to page", 0xFF1E88E5);
        body.addView(prev);
        body.addView(next);
        body.addView(read);
        body.addView(jump);
        body.addView(export);
        ttsSig = AppSettings.ttsSignature(this);
        tts = AppSettings.newTts(this, new TextToSpeech.OnInitListener() {
            @Override
            public void onInit(int st) {
                ttsReady = st == TextToSpeech.SUCCESS;
                if (ttsReady) tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) {}
                    @Override public void onError(String id) {}
                    @Override
                    public void onDone(final String id) {
                        h.post(new Runnable() { @Override public void run() { chunkDone(id); } });
                    }
                });
            }
        });
        read.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { openListen(); }
        });
        jump.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { showJump(); }
        });
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        TextView attr = Ui.text(this, attribution(), 16, true);
        body.addView(attr);
        prev.setEnabled(false);
        next.setEnabled(false);
        export.setEnabled(false);
        prev.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { stopReading(); show(page - 1); }
        });
        next.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { stopReading(); show(page + 1); }
        });
        export.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("text/plain");
                i.putExtra(Intent.EXTRA_TITLE, title.replaceAll("[\\\\/:*?\"<>|]", "_") + ".txt");
                try { startActivityForResult(i, REQ_EXPORT); } catch (Exception e) { status.setText("The phone's save screen could not be opened."); }
            }
        });
        new Thread(new Runnable() {
            @Override
            public void run() {
                String[] r = null;
                try { r = WikiApi.fetchTopic(lang, title); } catch (Exception e) { r = null; }
                final String[] fr = r;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isDestroyed()) return;
                        if (fr == null) { pageStatus.setText("This topic could not be loaded. Check your internet and try again."); return; }
                        title = fr[0];
                        heading.setText(title);
                        fullText = fr[1];
                        pages = WikiApi.paginate(fullText);
                        export.setEnabled(true);
                        show(0);
                    }
                });
            }
        }).start();
    }

    private ListenUi listen;
    private boolean listenOn;
    private View mainView;
    private int resumeChunk = -1, resumePage = -1;
    private String ttsSig = "";

    private void say(String m) {
        status.setText(m);
        if (listenOn && listen != null) listen.status.setText(m);
    }

    private void refreshListen() {
        if (!listenOn || listen == null || pages == null) return;
        listen.setPages(page, pages.size());
        listen.setPlaying(reading);
        listen.setSpeedLabel(this);
    }

    private void openListen() {
        if (pages == null || pages.isEmpty()) { say("The topic is still loading."); return; }
        mainView = findViewById(android.R.id.content) == null ? null : ((android.view.ViewGroup) findViewById(android.R.id.content)).getChildAt(0);
        listenOn = true;
        listen = new ListenUi(this, "Listen reads this topic aloud and turns the pages by itself. Play and Pause control it. "
                + "Previous page and Next page change page. Sleep timer, Speed and Change voices are above. Press Back to return to the page.", new ListenUi.Host() {
            @Override
            public void onPlayPause() {
                if (reading) { resumeChunk = chunkIx; resumePage = page; stopReading(); say("Paused"); }
                else { startReading(); say("Playing"); }
                refreshListen();
            }
            @Override public void onPrev() { turn(-1); }
            @Override public void onNext() { turn(1); }
            @Override
            public void onSleep() {
                if (sleepOn) showSleepStatus();
                else SleepDialog.show(TopicActivity.this, new SleepDialog.OnChosen() {
                    @Override public void minutes(int m) { startSleep(m); }
                }, new Runnable() { public void run() { say("The minimum is 1 minute."); } },
                   new Runnable() { public void run() { say("The maximum is 30 minutes."); } });
            }
            @Override
            public void onSpeed() {
                ListenUi.pickSpeed(TopicActivity.this, new Runnable() {
                    @Override
                    public void run() {
                        boolean was = reading;
                        if (was) { resumeChunk = chunkIx; resumePage = page; }
                        stopReading();
                        rebuildTts();
                        listen.setSpeedLabel(TopicActivity.this);
                        say("Speed " + ListenUi.speedName(AppSettings.rate(TopicActivity.this)));
                        if (was) restartWhenReady(0);
                    }
                });
            }
            @Override public void onVoices() { startActivity(new Intent(TopicActivity.this, VoiceActivity.class)); }
        });
        setContentView(listen.view);
        refreshListen();
        startReading();
    }

    private void closeListen() {
        listenOn = false;
        stopReading();
        resumeChunk = -1;
        if (mainView != null) setContentView(mainView);
        say("Page " + (page + 1) + " of " + pages.size());
    }

    private void turn(int d) {
        int n = page + d;
        if (pages == null || n < 0 || n >= pages.size()) return;
        boolean was = reading;
        resumeChunk = -1;
        stopReading();
        show(n);
        if (was) startReading();
    }

    private void restartWhenReady(final int tries) {
        h.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!listenOn || reading) return;
                if (ttsReady) startReading(); else if (tries < 10) restartWhenReady(tries + 1);
            }
        }, 500);
    }

    private void rebuildTts() {
        if (tts != null) tts.shutdown();
        ttsReady = false;
        tts = AppSettings.newTts(this, new TextToSpeech.OnInitListener() {
            @Override
            public void onInit(int st) {
                ttsReady = st == TextToSpeech.SUCCESS;
                if (ttsReady) tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) {}
                    @Override public void onError(String id) {}
                    @Override
                    public void onDone(final String id) {
                        h.post(new Runnable() { @Override public void run() { chunkDone(id); } });
                    }
                });
            }
        });
        ttsSig = AppSettings.ttsSignature(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (tts != null && !ttsSig.isEmpty() && !ttsSig.equals(AppSettings.ttsSignature(this))) {
            boolean was = reading;
            if (was) { resumeChunk = chunkIx; resumePage = page; }
            stopReading();
            rebuildTts();
            if (was) restartWhenReady(0);
        }
    }

    @Override
    public void onBackPressed() {
        if (listenOn) { closeListen(); return; }
        super.onBackPressed();
    }

    // ---- read aloud
    private void startReading() {
        if (pages == null || pages.isEmpty()) { say("The topic is still loading."); return; }
        if (!ttsReady) { say("Speech is not ready yet."); return; }
        reading = true;
        speakPage();
    }

    private void speakPage() {
        chunks = TextTools.splitLong(pages.get(page), 3000);
        chunkIx = (resumePage == page && resumeChunk > 0 && resumeChunk < chunks.size()) ? resumeChunk : 0;
        resumeChunk = -1; resumePage = -1;
        refreshListen();
        readToken++;
        speakChunk();
    }

    private void speakChunk() {
        if (!reading) return;
        if (chunkIx >= chunks.size()) return;
        tts.speak(chunks.get(chunkIx), TextToSpeech.QUEUE_FLUSH, null, readToken + ":" + chunkIx);
    }

    private void chunkDone(String id) {
        if (!reading || id == null || !id.startsWith(readToken + ":")) return;
        chunkIx++;
        if (chunkIx < chunks.size()) { speakChunk(); return; }
        if (sleepOn && SystemClock.uptimeMillis() >= sleepEndAt) { sleepFinished("Sleep timer ended. Reading stopped."); return; }
        if (page + 1 >= pages.size()) {
            stopReading();
            if (sleepOn) sleepFinished("End of the topic. Sleep timer stopped."); else say("End of the topic.");
            refreshListen();
            return;
        }
        show(page + 1);
        speakPage();
    }

    private void stopReading() {
        reading = false;
        readToken++;
        if (tts != null) tts.stop();
        refreshListen();
    }

    // ---- jump
    private void showJump() {
        if (pages == null || pages.isEmpty()) { say("The topic is still loading."); return; }
        final int count = pages.size();
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setHint("Page number");
        input.setContentDescription("Page number, from 1 to " + count);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        FrameLayout box = new FrameLayout(this);
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(input);
        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Jump to page")
                .setMessage("Enter a page number from 1 to " + count + ". You are on page " + (page + 1) + ".")
                .setView(box)
                .setPositiveButton("Go", null)
                .setNegativeButton("Cancel", null)
                .create();
        dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        dialog.show();
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int n = -1;
                try { n = Integer.parseInt(input.getText().toString().trim()); } catch (NumberFormatException ignored) {}
                if (n < 1 || n > count) {
                    input.setError("Enter a number from 1 to " + count);
                    say("Please enter a page number from 1 to " + count + ".");
                    return;
                }
                dialog.dismiss();
                boolean was = reading;
                stopReading();
                show(n - 1);
                if (was) startReading();
            }
        });
    }

    // ---- speed
    private void showSpeed() {
        final List<Float> values = new ArrayList<Float>();
        List<String> labels = new ArrayList<String>();
        float[] quick = {1.0f, 1.5f, 2.0f};
        for (float q : quick) { values.add(q); labels.add("Quick: " + AppSettings.percent(q)); }
        for (float v = AppSettings.RATE_MIN; v <= AppSettings.RATE_MAX + 0.001f; v += AppSettings.RATE_STEP) {
            values.add(v);
            labels.add(AppSettings.percent(v));
        }
        float cur = AppSettings.rate(this);
        int checked = -1;
        for (int i = 3; i < values.size(); i++) if (Math.abs(values.get(i) - cur) < 0.01f) checked = i;
        new AlertDialog.Builder(this)
                .setTitle("Speed, now " + AppSettings.percent(cur))
                .setSingleChoiceItems(labels.toArray(new String[0]), checked, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        d.dismiss();
                        AppSettings.setRate(TopicActivity.this, values.get(which));
                        boolean was = reading;
                        stopReading();
                        if (tts != null) tts.shutdown();
                        ttsReady = false;
                        tts = AppSettings.newTts(TopicActivity.this, new TextToSpeech.OnInitListener() {
                            @Override
                            public void onInit(int st) {
                                ttsReady = st == TextToSpeech.SUCCESS;
                                if (ttsReady) tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                                    @Override public void onStart(String id) {}
                                    @Override public void onError(String id) {}
                                    @Override
                                    public void onDone(final String id) {
                                        h.post(new Runnable() { @Override public void run() { chunkDone(id); } });
                                    }
                                });
                            }
                        });
                        say("Speed " + AppSettings.percent(AppSettings.rate(TopicActivity.this)) + (was ? ". Press Read aloud to continue." : "."));
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ---- sleep timer
    private String sleepLeftText() {
        long left = Math.max(0, sleepEndAt - SystemClock.uptimeMillis());
        long sec = (left + 999) / 1000;
        long m = sec / 60;
        long r = sec % 60;
        StringBuilder b = new StringBuilder();
        if (m > 0) b.append(m).append(m == 1 ? " minute" : " minutes");
        if (m > 0 && r > 0) b.append(" ");
        if (r > 0 || m == 0) b.append(r).append(r == 1 ? " second" : " seconds");
        return b.toString();
    }

    private void startSleep(int minutes) {
        h.removeCallbacks(sleepEnd);
        h.removeCallbacks(sleepOneMinute);
        sleepOn = true;
        sleepEndAt = SystemClock.uptimeMillis() + minutes * 60000L;
        h.postDelayed(sleepEnd, minutes * 60000L);
        if (minutes > 1) h.postDelayed(sleepOneMinute, (minutes - 1) * 60000L);
        say("Sleep timer started for " + SleepDialog.minutesText(minutes) + ". Reading aloud starts now and will stop when the time ends.");
        if (!reading) startReading();
    }

    private void showSleepStatus() {
        new AlertDialog.Builder(this).setTitle("Sleep timer")
                .setMessage(sleepLeftText() + " left. Reading stops when the time ends.")
                .setPositiveButton("Cancel timer", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        h.removeCallbacks(sleepEnd);
                        h.removeCallbacks(sleepOneMinute);
                        sleepOn = false;
                        say("Sleep timer cancelled. Reading goes on until you stop it.");
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void sleepFinished(String msg) {
        h.removeCallbacks(sleepEnd);
        h.removeCallbacks(sleepOneMinute);
        sleepOn = false;
        stopReading();
        say(msg);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        h.removeCallbacksAndMessages(null);
        reading = false;
        if (tts != null) { tts.stop(); tts.shutdown(); }
    }

    private String attribution() {
        return "Source: Wikipedia, " + WikiApi.pageUrl(lang, title) + ". The text is available under the Creative Commons Attribution-ShareAlike 4.0 licence (CC BY-SA 4.0). "
                + "Text can be shared under the same licence with credit to Wikipedia and its contributors.";
    }

    private void show(int p) {
        if (pages == null || pages.isEmpty() || p < 0 || p >= pages.size()) return;
        page = p;
        pageText.setText(pages.get(p));
        pageStatus.setText("Page " + (p + 1) + " of " + pages.size());
        prev.setEnabled(p > 0);
        next.setEnabled(p < pages.size() - 1);
        refreshListen();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_EXPORT) return;
        if (res != RESULT_OK || data == null || data.getData() == null) { status.setText("Not exported."); return; }
        Uri u = data.getData();
        try {
            OutputStream os = getContentResolver().openOutputStream(u);
            if (os == null) throw new Exception("no output");
            String head = title + "\n\nSource: Wikipedia, " + WikiApi.pageUrl(lang, title)
                    + "\nLicence: Creative Commons Attribution-ShareAlike 4.0 (CC BY-SA 4.0), https://creativecommons.org/licenses/by-sa/4.0/\n\n";
            os.write((head + fullText).getBytes("UTF-8"));
            os.close();
            status.setText("Exported. The file is in " + where(u) + ".");
        } catch (Exception e) {
            status.setText("The topic could not be exported there. Try another folder.");
        }
    }

    private static String where(Uri u) {
        String seg = u.getLastPathSegment();
        if (seg == null) return "the folder you chose";
        seg = Uri.decode(seg);
        int c = seg.indexOf(':');
        String path = c >= 0 ? seg.substring(c + 1) : seg;
        String root = c >= 0 ? seg.substring(0, c) : "";
        int slash = path.lastIndexOf('/');
        String folder = slash >= 0 ? path.substring(0, slash) : "";
        if (root.equals("primary")) root = "phone storage";
        if (folder.isEmpty()) return (root.isEmpty() ? "the folder you chose" : "the main folder of " + root);
        return "the folder " + folder + (root.isEmpty() ? "" : ", in " + root);
    }
}
