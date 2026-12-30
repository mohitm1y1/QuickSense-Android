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
    /** The last piece of this page the engine accepted, and where it stopped if it refused the rest. */
    private int lastQueued = -1;
    private int stoppedAt = -1;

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
     * Says one word letter by letter, then the word itself. Reading stops while it does, so a spelling
     * can never turn the page or finish a reading that is no longer happening.
     */
    void spell(String word) {
        if (tts == null || word == null || word.isEmpty()) return;
        stop();
        tts.speak(TextCursor.spelled(word) + ". " + word + ".", TextToSpeech.QUEUE_FLUSH, null, "spell");
        host.onSpeakingChanged();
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
        lastQueued = -1;
        stoppedAt = -1;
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
                // The engine took what it took. The rest of the page is not queued, so the piece that
                // was accepted last is the end of this page, and the place it stopped is kept.
                stoppedAt = i;
                break;
            }
            any = true;
            lastQueued = i;
        }
        if (!any) { speaking = false; return false; }
        speaking = true;
        host.onSpeakingChanged();
        return true;
    }

    /** The engine finished what it was given. A callback from an older session is ignored. */
    private void done(String id) {
        final int mine = session;
        if (id == null || sessionOf(id) != mine) return;
        if (!SpeechIds.isEnd(id, chunks.size(), lastQueued)) return;
        final int stop = stoppedAt;
        main.post(new Runnable() {
            @Override public void run() {
                // The session is checked again here: a new reading may have started between the check
                // above and this runnable running, and this one must not touch it.
                if (mine != session) return;
                speaking = false;
                if (stop >= 0) {
                    // The engine refused part of the page. Say where it stopped and keep that place, so
                    // Play carries on from there instead of turning the page with words unread.
                    readIx = stop;
                    resumeIx = stop;
                    resumePage = host.pageIndex();
                    host.onSpeakingChanged();
                    host.announce("The phone's speech engine stopped partway through page " + (host.pageIndex() + 1)
                            + ". Press Play to carry on from there.");
                    return;
                }
                host.onSpeakingChanged();
                host.onPageSpoken();
            }
        });
    }

    /** The engine could not speak this piece. Nothing advances; the place is kept. */
    private void failed(String id) {
        final int mine = session;
        if (id == null || sessionOf(id) != mine) return;
        final int at = chunkIndexOf(id);
        final int page = host.pageIndex();
        main.post(new Runnable() {
            @Override public void run() {
                if (mine != session) return;
                speaking = false;
                if (at >= 0) readIx = at;
                resumeIx = Math.max(0, readIx);
                resumePage = page;
                host.onSpeakingChanged();
                host.onSpeechFailed(at);
            }
        });
    }

    /** The session an utterance belongs to, or -1 when the id is not one of ours. */
    private static int sessionOf(String id) { return SpeechIds.session(id); }

    /** The piece number inside an utterance id, or -1 when it cannot be read. */
    private int chunkIndexOf(String id) { return SpeechIds.chunk(id, chunks.size()); }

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
