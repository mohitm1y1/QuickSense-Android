package com.quicksense.reader;

import android.content.Context;

import java.io.File;
import java.util.List;

/**
 * One way of turning text into audio: the phone's own engine today, online services later, and on-phone
 * models later still. Adding one means a new subclass and one line in TtaProviders. The screen itself
 * never needs to change, because everything it shows comes from these methods.
 */
abstract class TtaProvider {
    interface Ready { void onReady(boolean ok, String message); }
    interface Done { void onDone(File file, String error); }

    /** Stable id, used to remember the choice. */
    abstract String id();

    /** What the user hears, for example "Phone voice". */
    abstract String name();

    /** True when the text leaves the phone. */
    abstract boolean online();

    /** True when the service needs the user's own key before it can work. */
    abstract boolean needsKey();

    /** True when it also needs a region, as Microsoft Azure does. */
    boolean needsRegion() { return false; }

    /**
     * When a provider has no voice list and the user types the voice name instead, this is where that
     * name is kept. The settings screen builds a row for it from this alone, so a new provider of that
     * kind needs no change to the screen. Null means the provider needs no typed voice.
     */
    String voiceFieldKey() { return null; }

    /**
     * A screen of its own for choosing the voice, when the plain list is not enough. The offline voice
     * needs two steps: the engine, then that engine's voices with a preview. Null means the plain list.
     */
    Class<?> pickerActivity() { return VoicePickActivity.class; }

    /** Said next to Play preview when a preview costs something, such as a few characters of an allowance. */
    String previewNote() { return ""; }

    /**
     * A sentence of about fifteen words for a preview, in the language of his text. It introduces the
     * voice and says what it is for, so a person can judge it, and it is said naturally aloud.
     */
    String previewSample(String lang, String voice) {
        String name = voice == null || voice.trim().isEmpty() ? "this voice" : voice.trim();
        if ("hi".equals(lang)) {
            return "यह " + name + " की आवाज़ है। मैं आपके टेक्स्ट को आवाज़ में बदल सकती हूँ, सुनिए और अपनी पसंद की आवाज़ चुनिए।";
        }
        return "This is " + name + ". I turn your text into audio, so listen and pick the voice you like best.";
    }

    /** Said plainly when this service has nothing to offer, instead of an empty list. */
    String emptyVoiceMessage() { return name() + " has no voices ready yet. Wait a moment and try again."; }

    /**
     * One plain line the voice chooser shows above the list, for a service with a limit worth saying
     * before he starts. Empty means there is nothing to say.
     */
    String note() { return ""; }

    /** How much text one request can take. The screen splits long text to fit. */
    int maxChunkChars() { return 3000; }

    /** Starts whatever has to start. Called when the screen opens and when settings change. */
    abstract void prepare(Context c, Ready ready);

    abstract boolean ready();

    /** The voices this provider can offer right now, or an empty list with a reason in the screen. */
    abstract List<TtaVoice> voices(Context c);

    /** Writes one part of the text to out. Call back exactly once, with the file or with a plain reason. */
    abstract void synthesize(Context c, String voiceId, float rate, float pitch, String text, File out, Done done);

    /** Stops the part being written now. Finished parts belong to the caller. */
    abstract void stop();

    abstract void shutdown();

    String describe() { return name() + (online() ? ", online" : ", offline"); }
}
