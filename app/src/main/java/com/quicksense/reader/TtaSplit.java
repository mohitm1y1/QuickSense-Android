package com.quicksense.reader;

import java.util.ArrayList;
import java.util.List;

/** Cuts a long text into parts that one request can handle, without breaking sentences when it can help it. */
final class TtaSplit {
    private TtaSplit() {}

    static List<String> split(String text, int maxChars) {
        List<String> out = new ArrayList<String>();
        if (text == null) return out;
        String clean = text.replace("\r\n", "\n").replace('\r', '\n').trim();
        if (clean.isEmpty()) return out;
        if (maxChars < 200) maxChars = 200;

        // Paragraphs first, because a break between paragraphs is the least noticeable.
        String[] paras = clean.split("\n\\s*\n");
        StringBuilder cur = new StringBuilder();
        for (String para : paras) {
            String p = para.trim();
            if (p.isEmpty()) continue;
            if (p.length() > maxChars) {
                if (cur.length() > 0) { out.add(cur.toString().trim()); cur.setLength(0); }
                for (String piece : bySentences(p, maxChars)) out.add(piece);
                continue;
            }
            if (cur.length() > 0 && cur.length() + 2 + p.length() > maxChars) {
                out.add(cur.toString().trim());
                cur.setLength(0);
            }
            if (cur.length() > 0) cur.append("\n\n");
            cur.append(p);
        }
        if (cur.length() > 0) out.add(cur.toString().trim());
        return out;
    }

    /** Sentences, then words, so a part never starts or ends in the middle of a word if it can be avoided. */
    private static List<String> bySentences(String para, int maxChars) {
        List<String> out = new ArrayList<String>();
        StringBuilder cur = new StringBuilder();
        int start = 0;
        for (int i = 0; i < para.length(); i++) {
            char ch = para.charAt(i);
            boolean end = (ch == '.' || ch == '!' || ch == '?' || ch == '\u0964' || ch == '\u0965');
            boolean room = i + 1 < para.length() && Character.isWhitespace(para.charAt(i + 1));
            if (!end || !room) continue;
            String sentence = para.substring(start, i + 1).trim();
            start = i + 1;
            if (sentence.isEmpty()) continue;
            if (sentence.length() > maxChars) {
                if (cur.length() > 0) { out.add(cur.toString().trim()); cur.setLength(0); }
                for (String hard : byWords(sentence, maxChars)) out.add(hard);
                continue;
            }
            if (cur.length() > 0 && cur.length() + 1 + sentence.length() > maxChars) {
                out.add(cur.toString().trim());
                cur.setLength(0);
            }
            if (cur.length() > 0) cur.append(' ');
            cur.append(sentence);
        }
        String rest = para.substring(Math.min(start, para.length())).trim();
        if (!rest.isEmpty()) {
            if (rest.length() > maxChars) {
                if (cur.length() > 0) { out.add(cur.toString().trim()); cur.setLength(0); }
                for (String hard : byWords(rest, maxChars)) out.add(hard);
            } else {
                if (cur.length() > 0 && cur.length() + 1 + rest.length() > maxChars) {
                    out.add(cur.toString().trim());
                    cur.setLength(0);
                }
                if (cur.length() > 0) cur.append(' ');
                cur.append(rest);
            }
        }
        if (cur.length() > 0) out.add(cur.toString().trim());
        return out;
    }

    /** Last resort for a single very long sentence: cut on spaces, then anywhere. */
    private static List<String> byWords(String sentence, int maxChars) {
        List<String> out = new ArrayList<String>();
        String s = sentence.trim();
        while (s.length() > maxChars) {
            int cut = s.lastIndexOf(' ', maxChars);
            if (cut < maxChars / 2) cut = maxChars;
            cut = TextTools.safeCut(s, cut);
            out.add(s.substring(0, cut).trim());
            s = s.substring(cut).trim();
        }
        if (!s.isEmpty()) out.add(s);
        return out;
    }
}
