package com.quicksense.reader;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The phone's own speech engine, writing one part of the text to a file at a time. Offline, no
 * account, no key. The engine decides the file format, so what comes out is checked later.
 *
 * Three things here matter more than they look:
 * - The file handle stays open until the engine says it has finished. Closing it as soon as the
 *   request is made leaves the engine with nothing to write into, and some engines then go quiet
 *   without ever reporting anything.
 * - The wait is a stall watch, not a total timer. It restarts whenever the engine says it started
 *   or reports progress through the text, so a long part that is still working is never declared
 *   dead. There is still an absolute ceiling so nothing waits forever.
 * - The language is set from the text before speaking, because a Hindi part handed to an English
 *   voice can come back empty.
 */
final class PhoneVoiceEngine {
    interface Ready { void onReady(boolean ok, String message); }
    interface Done { void onDone(File file, String error); }

    /** No word at all this soon after the request means the request was dropped. */
    private static final long NO_START_MS = 30000;
    /** Once it has started, this long with no progress means it has stopped working. */
    private static final long NO_PROGRESS_MS = 90000;
    /** However well it is going, no single part may take longer than this. */
    private static final long CEILING_MS = 600000;
    private static final long TICK_MS = 5000;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private float rate, pitch;
    private String voiceName;
    private TextToSpeech tts;
    private boolean ready;
    private String currentId;
    private Done currentDone;
    private File currentOut;
    private ParcelFileDescriptor currentFd;
    private long submittedAt, lastProgress;
    private boolean started;
    private int seq;

    PhoneVoiceEngine(Context c, String enginePkg, float rate, float pitch, String voiceName, final Ready cb) {
        this.rate = rate;
        this.pitch = pitch;
        this.voiceName = voiceName == null ? "" : voiceName;
        String pkg = enginePkg == null ? "" : enginePkg;
        TextToSpeech.OnInitListener init = new TextToSpeech.OnInitListener() {
            @Override public void onInit(int st) {
                ready = st == TextToSpeech.SUCCESS;
                if (ready) apply();
                final boolean ok = ready;
                ui.post(new Runnable() {
                    @Override public void run() {
                        if (!ok) { cb.onReady(false, "The phone's speech engine did not start."); return; }
                        String bad = problem();
                        // A voice that is not on this phone is said plainly, before he starts.
                        cb.onReady(bad == null, bad);
                    }
                });
            }
        };
        try {
            // The chosen engine by name. Built here, not through the reader's helper, so the reader's
            // own voice setting can never be applied to a Text to Audio job.
            tts = pkg.isEmpty() ? new TextToSpeech(c.getApplicationContext(), init)
                    : new TextToSpeech(c.getApplicationContext(), init, pkg);
        } catch (Throwable e) {
            tts = null;
            ready = false;
            ui.post(new Runnable() {
                @Override public void run() { cb.onReady(false, "That speech engine could not be started on this phone."); }
            });
        }
    }

    /**
     * A plain sentence when the chosen voice cannot be used, so the screen can say it before he
     * starts instead of quietly speaking in a different voice. Null when there is nothing wrong.
     */
    String problem() {
        if (!ready || tts == null) return "The phone's speech engine is not ready.";
        if (voiceName.isEmpty()) return null;
        try {
            java.util.Set<Voice> vs = tts.getVoices();
            if (vs == null) return null;
            for (Voice v : vs) {
                if (!voiceName.equals(v.getName())) continue;
                java.util.Set<String> f = v.getFeatures();
                if (f != null && f.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) {
                    return "The voice you chose, " + voiceName + ", is not downloaded on this phone yet. "
                            + "Choose another voice, or download it in the phone's text to speech settings.";
                }
                return null;
            }
            return "The voice you chose, " + voiceName + ", is not on this phone any more. Choose another voice in Choose voice.";
        } catch (Throwable e) {
            return null;
        }
    }

    /** New speed, pitch or voice. Applied at once when nothing is being written, and between parts otherwise. */
    void update(float rate, float pitch, String voiceName) {
        this.rate = rate;
        this.pitch = pitch;
        this.voiceName = voiceName == null ? "" : voiceName;
        if (currentDone == null) apply();
    }

    private void apply() {
        if (!ready || tts == null) return;
        try { tts.setSpeechRate(rate); } catch (Throwable ignored) { }
        try { tts.setPitch(pitch); } catch (Throwable ignored) { }
        if (voiceName.isEmpty()) return;
        try {
            java.util.Set<Voice> vs = tts.getVoices();
            if (vs == null) return;
            for (Voice v : vs) {
                if (voiceName.equals(v.getName())) { tts.setVoice(v); return; }
            }
        } catch (Throwable ignored) { }
    }

    boolean ready() { return ready; }

    /** The voices this engine has, or null when it cannot say. */
    List<Voice> voices() {
        try {
            java.util.Set<Voice> vs = tts == null ? null : tts.getVoices();
            return vs == null ? null : new ArrayList<Voice>(vs);
        } catch (Throwable e) {
            return null;
        }
    }

    /** The language the text is written in, so a Hindi part is not handed to an English voice. */
    private static Locale languageFor(String text) {
        // One rule for the whole app: TtaLang decides the language of a text.
        return "hi".equals(TtaLang.of(text)) ? new Locale("hi", "IN") : Locale.getDefault();
    }

    void synthesize(final String text, final File out, final Done done) {
        if (!ready || tts == null) { done.onDone(null, "The phone's speech engine is not ready."); return; }
        String bad = problem();
        if (bad != null) { done.onDone(null, bad); return; }
        cancelCurrent();
        final String id = "tta" + (++seq);
        currentId = id;
        currentDone = done;
        currentOut = out;
        try {
            // Anything still queued from an earlier part is dropped before this one starts.
            try { tts.stop(); } catch (Throwable ignored) { }
            if (!voiceName.isEmpty()) apply();
            else {
                try { tts.setLanguage(languageFor(text)); } catch (Throwable ignored) { }
            }
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String u) { progress(u, true); }
                @Override public void onDone(String u) { finish(u, null); }
                @Override public void onError(String u) { finish(u, "The phone's voice could not speak this part."); }
                @Override public void onError(String u, int code) { finish(u, "The phone's voice stopped with error " + code + "."); }
                @Override public void onStop(String u, boolean interrupted) { finish(u, "The phone's voice was stopped before it finished this part."); }
                @Override public void onRangeStart(String u, int start, int end, int frame) { progress(u, false); }
            });
            if (out.exists()) out.delete();
            File dir = out.getParentFile();
            if (dir != null && !dir.exists()) dir.mkdirs();
            currentFd = ParcelFileDescriptor.open(out,
                    ParcelFileDescriptor.MODE_WRITE_ONLY | ParcelFileDescriptor.MODE_CREATE | ParcelFileDescriptor.MODE_TRUNCATE);
            int code = tts.synthesizeToFile(text, null, currentFd, id);
            if (code != TextToSpeech.SUCCESS) {
                finish(id, "The phone's voice would not start writing, code " + code + ".");
                return;
            }
            submittedAt = SystemClock.uptimeMillis();
            lastProgress = submittedAt;
            started = false;
            ui.postDelayed(new Runnable() {
                @Override public void run() { tick(id); }
            }, TICK_MS);
        } catch (Throwable e) {
            finish(id, "Could not start writing: " + e.getClass().getSimpleName() + ".");
        }
    }

    /** The engine said it started, or reported progress through the text. Either way it is alive. */
    private void progress(String id, boolean start) {
        synchronized (this) {
            if (currentId == null || !currentId.equals(id)) return;
            if (start) started = true;
            lastProgress = SystemClock.uptimeMillis();
        }
    }

    /** The stall watch. Runs while a part is in flight and decides when the engine has given up. */
    private void tick(String id) {
        String error = null;
        synchronized (this) {
            if (currentId == null || !currentId.equals(id)) return;
            long now = SystemClock.uptimeMillis();
            long idle = now - lastProgress;
            boolean dead = (started ? idle > NO_PROGRESS_MS : idle > NO_START_MS) || (now - submittedAt > CEILING_MS);
            if (!dead) {
                final String keep = id;
                ui.postDelayed(new Runnable() {
                    @Override public void run() { tick(keep); }
                }, TICK_MS);
                return;
            }
            // It may simply have finished without saying so. Real sound in the file counts as done.
            if (currentOut != null && currentOut.exists() && currentOut.length() > 2000) {
                error = null;
            } else {
                error = started
                        ? "The phone's voice stopped part way through this part."
                        : "The phone's voice never started this part.";
            }
        }
        finish(id, error);
    }

    /** Ends the part: closes the file, stops the watch, and reports once. */
    private void finish(String id, String error) {
        final Done d;
        final File out;
        synchronized (this) {
            if (currentDone == null || currentId == null || !currentId.equals(id)) return;
            d = currentDone;
            out = currentOut;
            currentDone = null;
            currentId = null;
            currentOut = null;
            started = false;
            if (currentFd != null) { try { currentFd.close(); } catch (Throwable ignored) { } currentFd = null; }
            if (error != null && out != null && out.exists()) out.delete();
        }
        final String err = error;
        ui.post(new Runnable() {
            @Override public void run() { d.onDone(err == null ? out : null, err); }
        });
    }

    /** Stops the part being written now. Parts already finished are kept by the caller. */
    void stop() {
        if (tts != null) {
            try { tts.stop(); } catch (Throwable ignored) { }
        }
        cancelCurrent();
    }

    private synchronized void cancelCurrent() {
        currentDone = null;
        currentId = null;
        currentOut = null;
        started = false;
        if (currentFd != null) { try { currentFd.close(); } catch (Throwable ignored) { } currentFd = null; }
    }

    void shutdown() {
        cancelCurrent();
        if (tts != null) {
            try { tts.stop(); } catch (Throwable ignored) { }
            try { tts.shutdown(); } catch (Throwable ignored) { }
            tts = null;
        }
        ready = false;
    }
}
