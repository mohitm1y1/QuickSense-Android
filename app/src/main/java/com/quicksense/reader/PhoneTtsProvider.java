package com.quicksense.reader;

import android.content.Context;
import android.speech.tts.Voice;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * The phone's own speech engine: offline, no account, no key.
 *
 * One engine is kept for the life of the app, not for the life of the screen, so turning the phone or
 * reopening the screen does not kill a part that is being written. A change of speed, pitch or voice
 * is handed to the same engine and takes effect between parts.
 */
final class PhoneTtsProvider extends TtaProvider {
    private PhoneVoiceEngine engine;
    private boolean busy;

    @Override String id() { return TtaStore.PROVIDER_PHONE; }

    @Override String name() { return "Phone voice"; }

    @Override boolean online() { return false; }

    @Override boolean needsKey() { return false; }

    /** Small enough that each part finishes quickly and a stall is spotted soon. */
    @Override int maxChunkChars() { return 1200; }

    /** Two steps: the speech engine on this phone, then its voices, each with a preview. */
    @Override Class<?> pickerActivity() { return PhoneVoicePickerActivity.class; }

    @Override void prepare(final Context c, final Ready ready) {
        final String pkg = TtaStore.engine(c);
        final String voice = TtaStore.engineVoice(c, pkg);
        final float rate = TtaStore.rate(c);
        final float pitch = TtaStore.pitch(c);
        if (engine != null && engine.ready()) {
            // The engine is already alive: just take the new settings, never destroy a running job.
            engine.update(rate, pitch, voice);
            String bad = engine.problem();
            ready.onReady(bad == null, bad);
            return;
        }
        if (engine != null) engine.shutdown();
        engine = new PhoneVoiceEngine(c, pkg, rate, pitch, voice, new PhoneVoiceEngine.Ready() {
            @Override public void onReady(boolean ok, String message) { ready.onReady(ok, message); }
        });
    }

    @Override boolean ready() { return engine != null && engine.ready(); }

    @Override List<TtaVoice> voices(Context c) {
        List<TtaVoice> out = new ArrayList<TtaVoice>();
        if (engine == null) return out;
        List<Voice> vs = engine.voices();
        if (vs == null) return out;
        for (Voice v : vs) {
            boolean offline = !v.isNetworkConnectionRequired();
            String lang = v.getLocale() == null ? "" : v.getLocale().getLanguage();
            out.add(new TtaVoice(v.getName(), v.getLocale().getDisplayName() + ", " + v.getName(), offline, lang));
        }
        return out;
    }

    @Override void synthesize(Context c, String voiceId, float rate, float pitch, String text, File out, Done done) {
        if (engine == null) { done.onDone(null, "The phone's speech engine is not ready."); return; }
        busy = true;
        engine.synthesize(text, out, new PhoneVoiceEngine.Done() {
            @Override public void onDone(File file, String error) {
                busy = false;
                done.onDone(file, error);
            }
        });
    }

    @Override void stop() { if (engine != null) engine.stop(); }

    @Override void shutdown() {
        // A part being written is never thrown away because a screen closed.
        if (busy) return;
        if (engine != null) { engine.shutdown(); engine = null; }
    }
}
