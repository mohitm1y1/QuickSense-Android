package com.quicksense.reader;

/**
 * Where the reader's cursor is inside a page, and how to move it by paragraph, by sentence and by
 * word. Pure text arithmetic, kept out of the reader so it can be tested on its own.
 *
 * An offset is an index into the page's own text, which is the same text the reader shows and speaks.
 * Every "move" returns a new offset, or -1 when there is nothing further in that direction.
 */
final class TextCursor {
    private TextCursor() {}

    /** The ends of a sentence: the English ones, the Hindi danda, and a line break. */
    private static boolean endsSentence(char c) {
        return c == '.' || c == '!' || c == '?' || c == '\u0964' || c == '\u0965' || c == '\n';
    }

    private static boolean blank(char c) { return c == ' ' || c == '\t' || c == '\n' || c == '\r'; }

    static int length(String t) { return t == null ? 0 : t.length(); }

    /** The start of the sentence that contains this offset. */
    static int sentenceStart(String text, int at) {
        if (text == null || text.isEmpty()) return 0;
        int i = Math.max(0, Math.min(at, text.length() - 1));
        while (i > 0) {
            if (endsSentence(text.charAt(i - 1)) && !insideNumber(text, i - 1)) break;
            i--;
        }
        while (i < text.length() && blank(text.charAt(i))) i++;
        return i;
    }

    /** The next sentence after this offset, or -1 at the end of the page. */
    static int nextSentence(String text, int at) {
        if (text == null) return -1;
        int i = Math.max(0, at);
        while (i < text.length() && (!endsSentence(text.charAt(i)) || insideNumber(text, i))) i++;
        if (i >= text.length()) return -1;
        while (i < text.length() && (endsSentence(text.charAt(i)) || blank(text.charAt(i)))) i++;
        return i < text.length() ? i : -1;
    }

    /** The previous sentence before this offset, or -1 at the start of the page. */
    static int prevSentence(String text, int at) {
        if (text == null) return -1;
        int i = Math.min(at, text.length());
        if (i <= 0) return -1;
        i--;                       // step back off the current sentence
        while (i > 0 && blank(text.charAt(i))) i--;
        while (i > 0 && (!endsSentence(text.charAt(i - 1)) || insideNumber(text, i - 1))) i--;
        while (i < text.length() && blank(text.charAt(i))) i++;
        return i;
    }

    /** The start of the paragraph that contains this offset. A paragraph is a line of the page. */
    static int paragraphStart(String text, int at) {
        if (text == null || text.isEmpty()) return 0;
        int i = Math.max(0, Math.min(at, text.length()));
        while (i > 0 && blank(text.charAt(i - 1))) i--;      // step back off the blank run
        while (i > 0 && text.charAt(i - 1) != '\n') i--;     // step back to the line break
        while (i < text.length() && blank(text.charAt(i))) i++;
        return Math.min(i, text.length());
    }

    /** The next paragraph after this offset, or -1 at the end of the page. */
    static int nextParagraph(String text, int at) {
        if (text == null) return -1;
        int i = Math.max(0, at);
        while (i < text.length() && text.charAt(i) != '\n') i++;
        while (i < text.length() && blank(text.charAt(i))) i++;
        return i < text.length() ? i : -1;
    }

    /** The previous paragraph before this offset, or -1 at the start of the page. */
    static int prevParagraph(String text, int at) {
        if (text == null) return -1;
        int start = paragraphStart(text, at);
        if (start <= 0) return -1;
        int before = paragraphStart(text, start - 1);
        return before < start ? before : -1;
    }

    /** The paragraph text that contains this offset, trimmed. */
    static String paragraphAt(String text, int at) {
        if (text == null || text.isEmpty()) return "";
        int start = paragraphStart(text, at);
        int end = start;
        while (end < text.length() && text.charAt(end) != '\n') end++;
        return text.substring(start, end).trim();
    }

    /** The sentence text that contains this offset, trimmed. */
    static String sentenceAt(String text, int at) {
        if (text == null || text.isEmpty()) return "";
        int start = sentenceStart(text, at);
        int end = start;
        while (end < text.length() && (!endsSentence(text.charAt(end)) || insideNumber(text, end))) end++;
        if (end < text.length() && text.charAt(end) != '\n') end++;
        return text.substring(start, Math.min(end, text.length())).trim();
    }

    /** The word that contains this offset, or an empty string when the cursor is between words. */
    static String wordAt(String text, int at) {
        if (text == null || text.isEmpty()) return "";
        int i = Math.max(0, Math.min(at, text.length() - 1));
        if (!isWordChar(text.charAt(i)) && i > 0 && isWordChar(text.charAt(i - 1))) i--;
        if (!isWordChar(text.charAt(i))) return "";
        int start = i, end = i + 1;
        while (start > 0 && isWordChar(text.charAt(start - 1))) start--;
        while (end < text.length() && isWordChar(text.charAt(end))) end++;
        return text.substring(start, end);
    }

    private static boolean isWordChar(char c) {
        // A Hindi vowel sign or a joined emoji belongs to the word it sits on, so a word never stops
        // in the middle of one.
        if (TextTools.isCombining(c)) return true;
        return Character.isLetterOrDigit(c) || c == '\'' || c == '\u2019' || c == '-';
    }

    /** True when this full stop is part of a number, as in 3.14, and so does not end a sentence. */
    private static boolean insideNumber(String text, int at) {
        if (text == null || at <= 0 || at + 1 >= text.length()) return false;
        char before = text.charAt(at - 1), after = text.charAt(at + 1);
        return text.charAt(at) == '.' && Character.isDigit(before) && Character.isDigit(after);
    }

    /** A word said one letter at a time, for spelling: "m o h i t". */
    static String spelled(String word) {
        if (word == null || word.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < word.length(); i++) {
            if (i > 0) sb.append(' ');
            sb.append(word.charAt(i));
        }
        return sb.toString();
    }

    /** How far through the document this page is, rounded down, from 0 to 100. */
    static int percent(int page, int pageCount) {
        if (pageCount <= 0) return 0;
        int done = Math.max(0, page) + 1;
        int pct = (int) Math.floor(done * 100.0 / pageCount);
        return Math.max(1, Math.min(100, pct));
    }
}
