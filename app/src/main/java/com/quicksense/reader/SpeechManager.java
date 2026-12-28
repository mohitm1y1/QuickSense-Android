package com.quicksense.reader;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Reading aloud: the speech engine, the pieces of the page, and where in the page the voice is.
 *
 * It owns the engine and the position and nothing else. It never turns a page and never decides what
 * to say; it reports to its host, which owns the reading session and the screen. That keeps the
 * speech rules in one place, which is where the failures used to hide.
 */
final class SpeechManager {
    interface Host {
        /** Said to the person, in words that state what actually happened. */
        void announce(String message);
        /** The text of the page as it will be read. */
        String pageText();
        /** The page being read, counted from zero. */
        int pageIndex();
        /** The whole page has been spoken to the end. */
        void onPageSpoken();
        /** The engine refused or failed on this piece. Nothing advances. */
        void onSpeechFailed(int chunk);
        /** Speaking started or stopped, so the screen can show it. */
        void onSpeakingChanged();
    }

    private final Host host;
    private final Handler main = new Handler(Looper.getMainLooper());
    private TextToSpeech tts;
    private boolean ready;
    private String sig = "";
    private boolean speaking;
    private List<String> chunks = new ArrayList<String>();
    /**
     * Every reading session has a number, and every utterance carries it. A callback that arrives from
     * an older session is ignored, so a late one from page 10 can never move or finish page 11.
     */
    private int session;
    private int readIx;
    private int resumeIx = -1, resumePage = -1;

    SpeechManager(Host host) { this.host = host; }

    boolean isReady() { return ready; }
    boolean isSpeaking() { return speaking; }
    int readIndex() { return readIx; }
    /** The engine, voice, speed and pitch this engine was built for. */
    String signature() { return sig; }

    void setResume(int index, int page) { resumeIx = index; resumePage = page; }
    void clearResume() { resumeIx = -1; resumePage = -1; }

    void setup(Context c) {
        ready = false;
        sig = AppSettings.ttsSignature(c);
        tts = AppSettings.newTts(c, new TextToSpeech.OnInitListener() {
            @Override
            public void onInit(int status) {
                ready = status == TextToSpeech.SUCCESS;
                if (ready) {
                    tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                        @Override
                        public void onStart(String id) {
                            if (id == null || sessionOf(id) != session) return;
                            readIx = chunkIndexOf(id);
                        }
                        @Override public void onError(String id) { failed(id); }
                        @Override public void onDone(String id) { done(id); }
                    });
                }
            }
        });
    }

    /** Rebuilds the engine when the engine, voice, speed or pitch changed. */
    void refreshIfChanged(Context c) {
        if (tts == null || sig.equals(AppSettings.ttsSignature(c))) return;
        stop();
        try { tts.stop(); tts.shutdown(); } catch (Exception ignored) { }
        setup(c);
    }

    void shutdown() {
        if (tts == null) return;
        try { tts.stop(); } catch (Exception ignored) { }
        try { tts.shutdown(); } catch (Exception ignored) { }
    }

    void stop() {
        if (tts != null && speaking) tts.stop();
        speaking = false;
        // Anything the engine still has queued now belongs to a session nobody is listening to.
        session++;
    }

    /**
     * Starts reading the page, or stops it when it is already reading. True when it is now reading or
     * has just stopped; false when it could not start, with the reason already said out loud.
     */
    boolean toggle(Context c) {
        if (!ready) {
            host.announce("Reading aloud is not available on this phone yet.");
            return false;
        }
        if (speaking) {
            stop();
            return true;
        }
        String text = host.pageText();
        if (text == null || text.isEmpty()) {
            host.announce("There is no text on this page to read.");
            return false;
        }
        boolean deva = mostlyDevanagari(text);
        boolean useVoice = false;
        if (AppSettings.applyVoice(c, tts)) {
            // The chosen voice is used, unless the page is Hindi and the voice is not.
            Voice cv = tts.getVoice();
            String lang = cv == null ? "" : cv.getLocale().getLanguage();
            useVoice = !deva || lang.equals("hi") || lang.equals("mr") || lang.equals("ne");
        }
        if (!useVoice) {
            Locale loc = deva ? new Locale("hi", "IN") : Locale.getDefault();
            int r = tts.setLanguage(loc);
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts.setLanguage(Locale.getDefault());
            }
        }
        int max = Math.max(500, Math.min(3500, TextToSpeech.getMaxSpeechInputLength() - 100));
        List<String> list = new ArrayList<String>();
        list.add("Page " + (host.pageIndex() + 1) + ".");
        for (String para : text.split("\n+")) {
            if (para.trim().isEmpty()) continue;
            list.addAll(TextTools.splitLong(para.trim(), max));
        }
        chunks = list;
        final int mine = ++session;
        int startIx = (resumePage == host.pageIndex() && resumeIx > 0 && resumeIx < list.size()) ? resumeIx : 0;
        resumeIx = -1; resumePage = -1;
        readIx = startIx;
        // Every request is checked. A refusal means the engine is not going to speak, so it is said
        // now rather than leaving him waiting for a voice that never comes.
        boolean any = false;
        for (int i = startIx; i < list.size(); i++) {
            String id = "s" + mine + "-p" + host.pageIndex() + (i == list.size() - 1 ? "-last" : "-" + i);
            int r = tts.speak(list.get(i), i == startIx ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD, null, id);
            if (r != TextToSpeech.SUCCESS) {
                if (!any) {
                    speaking = false;
                    readIx = i;
                    resumeIx = i;
                    resumePage = host.pageIndex();
                    host.onSpeakingChanged();
                    host.announce("The phone's speech engine refused to read page " + (host.pageIndex() + 1)
                            + ". Press Play to try again, or choose another voice.");
                    return false;
                }
                // Later pieces failing means the queue is full; what is already queued still plays.
                break;
            }
            any = true;
        }
        if (!any) { speaking = false; return false; }
        speaking = true;
        host.onSpeakingChanged();
        return true;
    }

    /** The engine finished the page. A callback from an older session is ignored. */
    private void done(String id) {
        if (id == null || !id.endsWith("-last") || sessionOf(id) != session) return;
        main.post(new Runnable() {
            @Override public void run() {
                speaking = false;
                host.onSpeakingChanged();
                host.onPageSpoken();
            }
        });
    }

    /** The engine could not speak this piece. Nothing advances; the place is kept. */
    private void failed(String id) {
        if (sessionOf(id) != session) return;
        final int at = chunkIndexOf(id);
        main.post(new Runnable() {
            @Override public void run() {
                speaking = false;
                if (at >= 0) readIx = at;
                resumeIx = Math.max(0, readIx);
                resumePage = host.pageIndex();
                host.onSpeakingChanged();
                host.onSpeechFailed(at);
            }
        });
    }

    /** The session an utterance belongs to, or -1 when the id is not one of ours. */
    private static int sessionOf(String id) {
        if (id == null || !id.startsWith("s")) return -1;
        int dash = id.indexOf('-');
        if (dash <= 1) return -1;
        try { return Integer.parseInt(id.substring(1, dash)); } catch (Exception e) { return -1; }
    }

    /** The piece number inside an utterance id, or -1 when it cannot be read. */
    private int chunkIndexOf(String id) {
        if (id == null) return -1;
        if (id.endsWith("-last")) return Math.max(0, chunks.size() - 1);
        try { return Integer.parseInt(id.substring(id.lastIndexOf('-') + 1)); } catch (Exception e) { return -1; }
    }

    private static boolean mostlyDevanagari(String t) {
        int letters = 0, dev = 0;
        for (int i = 0; i < t.length() && letters < 400; i++) {
            char c = t.charAt(i);
            if (Character.isLetter(c)) {
                letters++;
                if (c >= 0x0900 && c <= 0x097F) dev++;
            }
        }
        return letters > 0 && dev * 2 > letters;
    }
}
