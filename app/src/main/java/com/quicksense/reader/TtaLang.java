package com.quicksense.reader;

/** The one place the language of a text is decided. Devanagari means Hindi, anything else English. */
final class TtaLang {
    private TtaLang() {}

    static String of(String text) {
        if (text != null) {
            for (int i = 0; i < text.length(); i++) {
                char ch = text.charAt(i);
                if (ch >= 0x0900 && ch <= 0x097F) return "hi";
            }
        }
        return "en";
    }

    /** The code the relay expects. */
    static String codeFor(String text) { return "hi".equals(of(text)) ? "hi-IN" : "en-IN"; }

    /** True when this voice's language is the language of the text. */
    static boolean matches(String voiceLang, String wanted) {
        if (voiceLang == null || voiceLang.isEmpty() || wanted == null || wanted.isEmpty()) return false;
        String v = voiceLang.toLowerCase(java.util.Locale.US);
        return v.startsWith(wanted.toLowerCase(java.util.Locale.US));
    }
}
