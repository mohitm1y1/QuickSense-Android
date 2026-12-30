package com.quicksense.reader;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Offline text analysis (plain Java, so it can be tested on a computer). */
public final class TextStats {
    private TextStats() {}

    public static final class Stats {
        public int words, chars, sentences, paragraphs, unique, devanagari, latin;
        public double avgWordLen;
    }

    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{M}\\p{Nd}]+(?:['\u2019][\\p{L}]+)?");

    private static final Set<String> STOP = new HashSet<String>(java.util.Arrays.asList((
            "the,and,for,are,but,not,you,all,any,can,had,her,was,one,our,out,has,have,his,how,its,may,new,now,old,see,two,who,did,get,let,put,say,she,too,use,"
            + "that,with,this,from,they,will,would,there,their,what,about,which,when,were,been,than,them,then,these,those,into,some,such,only,other,more,also,over,"
            + "your,just,like,very,much,most,many,each,because,while,where,after,before,could,should,being,does,done,shall,upon,here,said,"
            + "\u0914\u0930,\u0915\u093e,\u0915\u0940,\u0915\u0947,\u0915\u094b,\u092e\u0947\u0902,\u0938\u0947,\u092a\u0930,\u0939\u0948,\u0925\u093e,\u0925\u0940,\u0925\u0947,\u0939\u0948\u0902,\u0939\u094b,\u092f\u0939,\u0935\u0939,"
            + "\u0915\u093f,\u092d\u0940,\u0928\u0947,\u0924\u094b,\u0939\u0940,\u0915\u0930,\u090f\u0915,\u0907\u0938,\u0909\u0938,\u0932\u093f\u090f,\u0938\u093e\u0925,\u0935\u0947,\u092f\u0947,\u0928\u0939\u0940\u0902,\u0939\u094b\u0924\u093e,\u0939\u094b\u0924\u0940,\u0915\u0930\u0924\u093e,\u0905\u092a\u0928\u0947,\u0924\u0925\u093e,\u092f\u093e").split(",")));

    public static Stats compute(String text) {
        Stats s = new Stats();
        s.chars = text.length();
        Matcher m = WORD.matcher(text);
        Set<String> uniq = new HashSet<String>();
        long letters = 0;
        while (m.find()) {
            s.words++;
            String w = m.group().toLowerCase();
            uniq.add(w);
            letters += w.length();
        }
        s.unique = uniq.size();
        s.avgWordLen = s.words == 0 ? 0 : (double) letters / s.words;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 0x0900 && c <= 0x097F) s.devanagari++;
            else if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) s.latin++;
        }
        for (String p : text.split("\\n\\s*\\n|\\n")) if (!p.trim().isEmpty()) s.paragraphs++;
        s.sentences = sentences(text).size();
        return s;
    }

    public static List<String> sentences(String text) {
        List<String> out = new ArrayList<String>();
        for (String part : text.replace("\r", "").split("(?<=[.!?\u0964\u0965])\\s+|\\n\\s*\\n")) {
            String t = part.replaceAll("\\s+", " ").trim();
            // A short sentence is still a sentence: "Go!" and "I?" both count in the statistics.
            if (!t.isEmpty() && WORD.matcher(t).find()) out.add(t);
        }
        return out;
    }

    private static Map<String, Integer> freq(String text) {
        Map<String, Integer> f = new HashMap<String, Integer>();
        Matcher m = WORD.matcher(text);
        while (m.find()) {
            String w = m.group().toLowerCase();
            boolean dev = w.charAt(0) >= 0x0900 && w.charAt(0) <= 0x097F;
            if (w.length() < (dev ? 2 : 4) || STOP.contains(w) || w.matches("\\p{Nd}+")) continue;
            Integer c = f.get(w);
            f.put(w, c == null ? 1 : c + 1);
        }
        return f;
    }

    /** Most frequent meaningful words, as "word (count)". */
    public static List<String> keywords(String text, int n) {
        final Map<String, Integer> f = freq(text);
        List<String> ws = new ArrayList<String>(f.keySet());
        Collections.sort(ws, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                int d = f.get(b) - f.get(a);
                return d != 0 ? d : a.compareTo(b);
            }
        });
        List<String> out = new ArrayList<String>();
        for (int i = 0; i < ws.size() && i < n; i++) {
            if (f.get(ws.get(i)) < 2) break;
            out.add(ws.get(i) + " (" + f.get(ws.get(i)) + ")");
        }
        return out;
    }

    /** The n sentences with the most frequent keywords, in document order. */
    public static List<String> keySentences(String text, int n) {
        final Map<String, Integer> f = freq(text);
        List<String> sents = sentences(text);
        final List<Double> score = new ArrayList<Double>();
        List<Integer> idx = new ArrayList<Integer>();
        for (int i = 0; i < sents.size(); i++) {
            String s = sents.get(i);
            double sc = 0;
            int cnt = 0;
            Matcher m = WORD.matcher(s.toLowerCase());
            while (m.find()) {
                cnt++;
                Integer c = f.get(m.group());
                if (c != null && c >= 2) sc += c;
            }
            if (s.length() < 40 || s.length() > 320 || cnt < 6) sc = 0;
            else sc = sc / Math.sqrt(cnt);
            score.add(sc);
            idx.add(i);
        }
        Collections.sort(idx, new Comparator<Integer>() {
            @Override
            public int compare(Integer a, Integer b) { return Double.compare(score.get(b), score.get(a)); }
        });
        List<Integer> pick = new ArrayList<Integer>();
        for (int i = 0; i < idx.size() && pick.size() < n; i++) if (score.get(idx.get(i)) > 0) pick.add(idx.get(i));
        Collections.sort(pick);
        List<String> out = new ArrayList<String>();
        for (int i : pick) out.add(sents.get(i));
        return out;
    }

    /** Matches of query in pages: lines like "Page 3: ...context...". Returns at most max; total in counter[0]. */
    public static List<String> find(List<String> pages, String query, int max, int[] counter) {
        List<String> out = new ArrayList<String>();
        counter[0] = 0;
        String q = query.trim().toLowerCase();
        if (q.isEmpty()) return out;
        for (int p = 0; p < pages.size(); p++) {
            String text = pages.get(p).replaceAll("\\s+", " ");
            String low = text.toLowerCase();
            int from = 0;
            while (true) {
                int i = low.indexOf(q, from);
                if (i < 0) break;
                counter[0]++;
                if (out.size() < max) {
                    int a = Math.max(0, i - 45), b = Math.min(text.length(), i + q.length() + 45);
                    out.add("Page " + (p + 1) + ": " + (a > 0 ? "... " : "") + text.substring(a, b).trim() + (b < text.length() ? " ..." : ""));
                }
                from = i + q.length();
            }
        }
        return out;
    }
}
