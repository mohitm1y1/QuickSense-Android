package com.quicksense.reader;

/** One voice a provider offers, as the screen shows it. */
final class TtaVoice {
    final String id;
    final String label;
    final boolean offline;
    /** The language this voice speaks, such as "hi", or empty when the service does not say. */
    final String lang;

    TtaVoice(String id, String label, boolean offline) {
        this(id, label, offline, "");
    }

    TtaVoice(String id, String label, boolean offline, String lang) {
        this.id = id == null ? "" : id;
        this.label = label == null ? "" : label;
        this.offline = offline;
        this.lang = lang == null ? "" : lang;
    }

    String describe() { return label + (offline ? ", works offline" : ", needs network"); }
}
