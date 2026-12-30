package com.quicksense.reader;

import java.util.ArrayList;
import java.util.List;

/** Plain Java text helpers (no Android classes, so they can be unit tested on a computer). */
public final class TextTools {
    private TextTools() {}

    public static String escapeHtml(String s) {
        StringBuilder b = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&': b.append("&amp;"); break;
                case '<': b.append("&lt;"); break;
                case '>': b.append("&gt;"); break;
                default: b.append(c);
            }
        }
        return b.toString();
    }

    /** Rough plain-text length of an HTML block, used only for page sizing. */
    public static int plainLength(String html) {
        int n = 0;
        boolean inTag = false;
        for (int i = 0; i < html.length(); i++) {
            char c = html.charAt(i);
            if (c == '<') inTag = true;
            else if (c == '>') inTag = false;
            else if (!inTag) n++;
        }
        return n;
    }

    /** Split HTML blocks into pages of about targetChars plain characters. Never splits inside a block. */
    public static List<String> paginate(List<String> blocks, int targetChars) {
        List<String> pages = new ArrayList<String>();
        StringBuilder cur = new StringBuilder();
        int curLen = 0;
        for (String block : blocks) {
            if (block.equals("<!--pagebreak-->")) {
                if (curLen > 0) { pages.add(cur.toString()); cur.setLength(0); curLen = 0; }
                continue;
            }
            int len = plainLength(block);
            if (curLen > 0 && curLen + len > targetChars) {
                pages.add(cur.toString());
                cur.setLength(0);
                curLen = 0;
            }
            cur.append(block);
            curLen += len;
        }
        if (curLen > 0 || pages.isEmpty()) pages.add(cur.toString());
        return pages;
    }

    /** Break one very long paragraph into pieces at sentence ends or spaces. */
    public static List<String> splitLong(String text, int max) {
        List<String> out = new ArrayList<String>();
        String rest = text;
        while (rest.length() > max) {
            int cut = -1;
            for (int i = max; i > max / 2; i--) {
                char c = rest.charAt(i - 1);
                if (c == '.' || c == '\u0964' || c == '?' || c == '!') { cut = i; break; }
            }
            if (cut < 0) {
                for (int i = max; i > max / 2; i--) {
                    if (Character.isWhitespace(rest.charAt(i - 1))) { cut = i; break; }
                }
            }
            if (cut < 0) cut = max;
            cut = safeCut(rest, cut);
            out.add(rest.substring(0, cut).trim());
            rest = rest.substring(cut).trim();
        }
        if (!rest.isEmpty()) out.add(rest);
        return out;
    }

    /**
     * Moves a cut back so it never lands inside a character: an emoji is two Java characters, and a
     * Devanagari vowel sign belongs to the letter before it. Half of either is not text any more.
     */
    static int safeCut(String s, int at) {
        int cut = Math.max(1, Math.min(at, s.length()));
        if (cut < s.length() && Character.isLowSurrogate(s.charAt(cut)) && Character.isHighSurrogate(s.charAt(cut - 1))) cut--;
        while (cut > 1 && cut < s.length() && isCombining(s.charAt(cut))) cut--;
        return Math.max(1, cut);
    }

    /** A mark that sits on the character before it, such as a Hindi vowel sign. */
    static boolean isCombining(char c) {
        int t = Character.getType(c);
        return t == Character.NON_SPACING_MARK || t == Character.COMBINING_SPACING_MARK
                || t == Character.ENCLOSING_MARK || c == '\u200d' || c == '\u200c';
    }

    private static boolean endsSentence(String line) {
        if (line.isEmpty()) return true;
        char c = line.charAt(line.length() - 1);
        return c == '.' || c == '\u0964' || c == '\u0965' || c == '?' || c == '!' || c == ':' || c == ';';
    }

    /**
     * Reading-column text for PDF pages: lines that were only broken by the page width are joined
     * with spaces, while a line that ends a sentence keeps its line break.
     */
    public static String reflow(String text) {
        String[] lines = text.replace("\r", "").split("\n");
        StringBuilder out = new StringBuilder();
        String prev = null;
        for (String raw : lines) {
            String line = raw.trim().replaceAll("[ \\t]+", " ");
            if (line.isEmpty()) {
                if (prev != null && !out.toString().endsWith("\n\n")) out.append("\n\n");
                prev = null;
                continue;
            }
            if (prev == null) {
                out.append(line);
            } else if (endsSentence(prev)) {
                out.append("\n").append(line);
            } else {
                out.append(" ").append(line);
            }
            prev = line;
        }
        return out.toString().trim();
    }

    /**
     * Reader view of a plain text paragraph block: lines that were only wrapped at the margin are
     * joined, while a line that ends a sentence keeps its break.
     */
    public static String reflowHtmlBlock(String html) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?s)<p>(.*?)</p>").matcher(html);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String[] lines = m.group(1).split("<br>");
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < lines.length; i++) {
                String line = lines[i].replace('\u00A0', ' ').trim();
                if (i > 0) {
                    String prev = lines[i - 1].replace(";", "").trim();
                    out.append(endsSentence(prev) ? "<br>" : " ");
                }
                out.append(line);
            }
            m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement("<p>" + out + "</p>"));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /**
     * Document view items: one HTML fragment per paragraph and per line break, so a screen reader can
     * move line by line. Keeps the paragraph tag (heading level, alignment). Blank lines are dropped.
     */
    public static List<String> splitItems(String html) {
        List<String> out = new ArrayList<String>();
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(?s)<(p|h[1-6]|blockquote|div)\\b([^>]*)>(.*?)</\\1>").matcher(html);
        int last = 0;
        while (m.find()) {
            addLoose(out, html.substring(last, m.start()));
            String tag = m.group(1);
            String attrs = m.group(2);
            for (String line : m.group(3).split("(?i)<br\\s*/?>")) {
                if (plainLength(line.replace("&#160;", "").replace("&nbsp;", "")
                        .replace('\u00A0', ' ')) == 0 || line.replaceAll("<[^>]*>", "")
                        .replace("&#160;", "").replace("&nbsp;", "").replace('\u00A0', ' ').trim().isEmpty()) continue;
                out.add("<" + tag + attrs + ">" + line + "</" + tag + ">");
            }
            last = m.end();
        }
        addLoose(out, html.substring(last));
        return out;
    }

    private static void addLoose(List<String> out, String frag) {
        String t = frag.replaceAll("<[^>]*>", "").replace("&#160;", "").trim();
        if (!t.isEmpty()) out.add("<p>" + frag + "</p>");
    }

    /** Plain text lines (PDF and OCR text) for Document view, empty lines dropped. */
    public static List<String> plainLines(String text) {
        List<String> out = new ArrayList<String>();
        for (String l : text.replace("\r", "").split("\n")) {
            String t = l.trim();
            if (!t.isEmpty()) out.add(t);
        }
        return out;
    }
}
