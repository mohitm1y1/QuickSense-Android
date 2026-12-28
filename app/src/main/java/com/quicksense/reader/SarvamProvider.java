package com.quicksense.reader;

/** Sarvam AI, through the relay. No key on the phone, and its voices come from the relay. */
final class SarvamProvider extends RelayTtsProvider {
    @Override String id() { return TtaStore.PROVIDER_SARVAM; }
    @Override String name() { return "Sarvam AI"; }
    @Override String relayProvider() { return "sarvam"; }
    @Override String builtInDefault() { return "priya"; }

    @Override String describe() { return "Sarvam AI, online, through the relay"; }

    /** Sarvam's own licence allows exported audio in a distributed app, so its samples ship with it. */
    @Override String previewNote() { return "Every voice here ships with a sample built into the app, so a preview costs nothing and sends nothing."; }

    /** Sarvam names its languages with a region: hi-IN, en-IN and so on. */
    @Override String relayLanguage(String lang) {
        if (lang == null || lang.isEmpty()) return "hi-IN";
        if (lang.indexOf('-') > 0) return lang;
        return "hi".equals(lang) || "en".equals(lang) ? lang + "-IN" : lang;
    }
}
