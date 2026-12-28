package com.quicksense.reader;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.RandomAccessFile;
import java.util.Locale;

/**
 * A throwaway test, not a feature: writes ten seconds of speech to a file with the phone's own TTS
 * engine and reports exactly what came back, so we know whether Text to Audio can work on this phone.
 */
public class TtsFileTestActivity extends Activity {
    private static final String TEXT = "This is a test of QuickSense writing speech to a file. "
            + "One, two, three, four, five, six, seven, eight, nine, ten.";

    private TextView status, report;
    private Button run, play;
    private TextToSpeech tts;
    private boolean ready;
    private File out;
    private MediaPlayer player;
    private boolean playing;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private int token;
    private long startedAt;
    private boolean answered;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, "Voice to file test",
                "A test, not a feature. It writes ten seconds of speech to a file with your own speech engine, "
                        + "then says what came back: the format, the length, and whether it can be played. Nothing is sent anywhere.");
        report = Ui.text(this, "", 18, true);
        report.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(report);
        run = Ui.bigButton(this, "Write the test file", "Write ten seconds of speech to a file and report what came back", 0xFF2E7D32);
        body.addView(run);
        play = Ui.bigButton(this, "Play the file", "Play the file that was written", 0xFF00897B);
        play.setEnabled(false);
        body.addView(play);
        Button copy = Ui.bigButton(this, "Copy the report", "Copy the report so it can be pasted back", 0xFF1E88E5);
        body.addView(copy);
        status = Ui.text(this, "Getting the speech engine ready ...", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);

        run.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { runTest(); }
        });
        play.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { togglePlay(); }
        });
        copy.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("Voice to file test", report.getText().toString()));
                Toast.makeText(TtsFileTestActivity.this, "Report copied", Toast.LENGTH_SHORT).show();
            }
        });

        tts = AppSettings.newTts(this, new TextToSpeech.OnInitListener() {
            @Override public void onInit(int st) {
                ready = st == TextToSpeech.SUCCESS;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        status.setText(ready ? "Ready. Press Write the test file." : "The speech engine did not start.");
                        run.setEnabled(ready);
                        showEngineInfo();
                    }
                });
            }
        });
        run.setEnabled(false);
    }

    /** The engine and voice that will be used, and whether the voice looks downloaded. */
    private void showEngineInfo() {
        StringBuilder sb = new StringBuilder();
        sb.append("Engine: ").append(AppSettings.engine(this).isEmpty() ? "phone default" : AppSettings.engine(this)).append("\n");
        String vn = AppSettings.voice(this);
        sb.append("Voice: ").append(vn.isEmpty() ? "according to the text" : vn).append("\n");
        sb.append("Rate: ").append(Math.round(AppSettings.rate(this) * 100)).append(" percent, pitch: ")
          .append(Math.round(AppSettings.pitch(this) * 100)).append(" percent\n");
        try {
            java.util.Set<Voice> vs = tts.getVoices();
            if (vs != null) {
                int total = 0, installed = 0;
                for (Voice v : vs) {
                    total++;
                    java.util.Set<String> f = v.getFeatures();
                    boolean notInstalled = f != null && f.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED);
                    if (!notInstalled) installed++;
                    if (vn != null && !vn.isEmpty() && vn.equals(v.getName())) {
                        sb.append("Selected voice features: ").append(f == null ? "none" : f.toString()).append("\n");
                    }
                }
                sb.append("Voices on this engine: ").append(total).append(", downloaded: ").append(installed).append("\n");
            }
        } catch (Throwable e) {
            sb.append("Could not read the voice list.\n");
        }
        report.setText(sb.toString().trim());
    }

    private void runTest() {
        if (!ready) { status.setText("The speech engine is not ready."); return; }
        final int my = ++token;
        answered = false;
        startedAt = android.os.SystemClock.uptimeMillis();
        play.setEnabled(false);
        stopPlayer();
        status.setText("Writing the file. This takes a few seconds.");
        report.setText("Writing ...");
        try {
            File dir = getCacheDir();
            out = new File(dir, "tts-test.wav");
            if (out.exists()) out.delete();
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) { }
                @Override public void onDone(String id) {
                    answered = true;
                    ui.post(new Runnable() {
                        @Override public void run() { if (my == token) finishTest(null); }
                    });
                }
                @Override public void onError(String id) {
                    answered = true;
                    ui.post(new Runnable() {
                        @Override public void run() { if (my == token) finishTest("The engine reported an error for this text."); }
                    });
                }
                @Override public void onError(String id, int code) {
                    answered = true;
                    final int c = code;
                    ui.post(new Runnable() {
                        @Override public void run() { if (my == token) finishTest("The engine reported error code " + c + "."); }
                    });
                }
            });
            ParcelFileDescriptor pfd = ParcelFileDescriptor.open(out,
                    ParcelFileDescriptor.MODE_WRITE_ONLY | ParcelFileDescriptor.MODE_CREATE | ParcelFileDescriptor.MODE_TRUNCATE);
            int code = tts.synthesizeToFile(TEXT, null, pfd, "qstest");
            try { pfd.close(); } catch (Exception ignored) { }
            if (code != TextToSpeech.SUCCESS) {
                finishTest("The engine would not start writing, code " + code + ".");
                return;
            }
            // If the engine never calls back, say so rather than waiting forever.
            ui.postDelayed(new Runnable() {
                @Override public void run() {
                    if (my == token && !answered) finishTest("The engine never said it had finished. Nothing came back.");
                }
            }, 45000);
        } catch (Throwable e) {
            finishTest("Could not start writing: " + e.getClass().getSimpleName() + ".");
        }
    }

    private void finishTest(String problem) {
        long ms = android.os.SystemClock.uptimeMillis() - startedAt;
        StringBuilder sb = new StringBuilder();
        if (problem != null) sb.append(problem).append("\n");
        if (out == null || !out.exists()) {
            sb.append("No file was written at all.\n");
            report.setText(sb.toString().trim());
            status.setText("No file was written.");
            return;
        }
        long size = out.length();
        sb.append("File size: ").append(size).append(" bytes\n");
        sb.append("Time taken: ").append(ms / 1000).append(" seconds\n");
        sb.append("First bytes: ").append(magic(out)).append("\n");
        String mime = "", extra = "";
        int rate = 0, channels = 0;
        long durationMs = 0;
        MediaExtractor ex = new MediaExtractor();
        try {
            ex.setDataSource(out.getAbsolutePath());
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String m = f.getString(MediaFormat.KEY_MIME);
                if (m != null && m.startsWith("audio/")) {
                    mime = m;
                    if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    if (f.containsKey(MediaFormat.KEY_DURATION)) durationMs = f.getLong(MediaFormat.KEY_DURATION) / 1000L;
                    break;
                }
            }
        } catch (Throwable e) {
            extra = "MediaExtractor could not read it (" + e.getClass().getSimpleName() + "). ";
        } finally {
            try { ex.release(); } catch (Throwable ignored) { }
        }
        sb.append("Android says: ").append(mime.isEmpty() ? "not a format it recognises" : mime).append("\n");
        if (rate > 0) sb.append("Sample rate: ").append(rate).append(" hertz, channels: ").append(channels).append("\n");
        if (durationMs > 0) sb.append("Length: ").append(durationMs / 1000).append(" seconds\n");
        if (!extra.isEmpty()) sb.append(extra).append("\n");
        try {
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            r.setDataSource(out.getAbsolutePath());
            String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (d != null) sb.append("Second opinion on length: ").append(Long.parseLong(d) / 1000).append(" seconds\n");
            r.release();
        } catch (Throwable ignored) { }
        if (mime.isEmpty() && size > 1000) {
            // Headerless sound is still useful: say what it would be as a WAV.
            int guessRate = rate > 0 ? rate : 22050;
            sb.append("It looks like raw sound without a header. At ").append(guessRate)
              .append(" hertz, mono, 16 bit, that is about ")
              .append((long) (size / 2.0 / guessRate)).append(" seconds of speech.\n");
        }
        boolean usable = !mime.isEmpty() || size > 1000;
        sb.append(usable ? "Result: usable.\n" : "Result: not usable.\n");
        report.setText(sb.toString().trim());
        status.setText(usable ? "Done. The file can be played." : "Done, but the file does not look usable.");
        play.setEnabled(usable);
    }

    private static String magic(File f) {
        try {
            RandomAccessFile r = new RandomAccessFile(f, "r");
            byte[] b = new byte[16];
            int n = r.read(b);
            r.close();
            StringBuilder sb = new StringBuilder();
            StringBuilder ascii = new StringBuilder();
            for (int i = 0; i < Math.max(0, n); i++) {
                sb.append(String.format(Locale.US, "%02X ", b[i] & 0xFF));
                char c = (char) (b[i] & 0xFF);
                ascii.append(c >= 32 && c < 127 ? c : '.');
            }
            return sb.toString().trim() + "  (" + ascii + ")";
        } catch (Throwable e) {
            return "unreadable";
        }
    }

    private void togglePlay() {
        if (player != null && playing) {
            player.pause();
            playing = false;
            play.setText("Play the file");
            play.setContentDescription("Play the file that was written");
            status.setText("Paused.");
            return;
        }
        if (player != null && !playing) {
            player.start();
            playing = true;
            play.setText("Pause");
            play.setContentDescription("Pause the file");
            status.setText("Playing.");
            return;
        }
        try {
            player = new MediaPlayer();
            player.setDataSource(out.getAbsolutePath());
            player.prepare();
            player.start();
            playing = true;
            play.setText("Pause");
            play.setContentDescription("Pause the file");
            status.setText("Playing the file.");
            player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(MediaPlayer mp) { stopPlayer(); status.setText("Finished playing."); }
            });
        } catch (Throwable e) {
            status.setText("Android could not play this file, which means it is not a format it can read.");
            play.setEnabled(false);
        }
    }

    private void stopPlayer() {
        if (player != null) {
            try { player.stop(); } catch (Throwable ignored) { }
            try { player.release(); } catch (Throwable ignored) { }
            player = null;
        }
        playing = false;
        play.setText("Play the file");
        play.setContentDescription("Play the file that was written");
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        token++;
        stopPlayer();
        if (tts != null) { try { tts.shutdown(); } catch (Throwable ignored) { } }
        if (out != null) out.delete();
    }
}
