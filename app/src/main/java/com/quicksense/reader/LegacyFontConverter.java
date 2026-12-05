package com.quicksense.reader;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Legacy Devanagari font (Kruti Dev / Walkman-Chanakya style) to Unicode conversion.
 * Ported to Java from QuickSense's quicksense_krutidev.py v1.2.0 (the NVDA add-on's converter).
 * Engine and Kruti Dev 010 table adapted from krutidev.js by Girish Kapale,
 * MIT license: https://github.com/girishkapale/kruti-dev-unicode-converter
 * Works for Hindi and Marathi legacy-encoded text.
 */
public final class LegacyFontConverter {

    private static final String IPRE = "\uE002"; // marker: pre-posed chhoti i glyph
    private static final String REPH = "\uE001"; // marker: post-posed reph glyph
    private static final String HAL = "\u094D";
    private static final String NUK = "\u093C";
    private static final String IMATRA = "\u093F";
    private static final String SIGNS = "ािीुूृॄेैोौॅॉंँ़";
    private static final String DIGITS = "०१२३४५६७८९";
    private static final String LEGACY_DIGITS = "åƒ„…†‡ˆ‰Š‹";

    // (unicode, full glyph, half glyph or null)
    private static final String[][] CONSONANTS = {
        {"क", "d", "D"},
        {"ख", "[k", "["},
        {"ग", "x", "X"},
        {"घ", "?k", "?"},
        {"ङ", "³", null},
        {"च", "p", "P"},
        {"छ", "N", null},
        {"ज", "t", "T"},
        {"झ", ">", "÷"},
        {"ञ", "¥", null},
        {"ट", "V", null},
        {"ठ", "B", null},
        {"ड", "M", null},
        {"ढ", "<", null},
        {"ण", ".k", "."},
        {"त", "r", "R"},
        {"थ", "Fk", "F"},
        {"द", "n", null},
        {"ध", "/k", "/"},
        {"न", "u", "U"},
        {"प", "i", "I"},
        {"फ", "Q", "¶"},
        {"ब", "c", "C"},
        {"भ", "Hk", "H"},
        {"म", "e", "E"},
        {"य", ";", "¸"},
        {"र", "j", null},
        {"ल", "y", "Y"},
        {"ळ", "G", null},
        {"व", "o", "O"},
        {"श", "'k", "'"},
        {"ष", "\"k", "\""},
        {"स", "l", "L"},
        {"ह", "g", "º"},
    };

    // vowels, matras, ligatures, punctuation (legacy -> unicode)
    private static final String[][] FORWARD = {
        {"v", "अ"},
        {"vk", "आ"},
        {"vks", "ओ"},
        {"vkS", "औ"},
        {"v‚", "ऑ"},
        {"vW", "ॲ"},
        {"b", "इ"},
        {"bZ", "ई"},
        {"Ã", "ई"},
        {"b±", "ईं"},
        {"m", "उ"},
        {"Å", "ऊ"},
        {"_", "ऋ"},
        {",", "ए"},
        {",s", "ऐ"},
        {"k", "ा"},
        {"h", "ी"},
        {"q", "ु"},
        {"w", "ू"},
        {"`", "ृ"},
        {"s", "े"},
        {"S", "ै"},
        {"ks", "ो"},
        {"kS", "ौ"},
        {"‚", "ॉ"},
        {"k‚", "ॉ"},
        {"W", "ॅ"},
        {"a", "ं"},
        {"¡", "ँ"},
        {"%", "ः"},
        {"+", "़"},
        {"~", "्"},
        {"z", "्र"},
        {"ª", "्र"},
        {"î", "्य"},
        {"È", "ीं"},
        {"Ê", "ी\uE001"},
        {"±", "\uE001ं"},
        {"Ä", "घ"},
        {"Ò", "भ"},
        {"ô", "क्क"},
        {"ä", "क्त"},
        {"–", "दृ"},
        {"—", "कृ"},
        {"Ñ", "कृ"},
        {"é", "न्न"},
        {"™", "न्न्"},
        {"à", "ह्न"},
        {"Ü", "ह्न"},
        {"á", "ह्य"},
        {"â", "हृ"},
        {"ã", "ह्म"},
        {"ºz", "ह्र"},
        {"í", "द्द"},
        {"Ì", "द्द"},
        {"{", "क्ष्"},
        {"{k", "क्ष"},
        {"=", "त्र"},
        {"«", "त्र्"},
        {"K", "ज्ञ"},
        {"}", "द्व"},
        {"J", "श्र"},
        {"|", "द्य"},
        {")", "द्ध"},
        {"Ø", "क्र"},
        {"Ý", "फ्र"},
        {"Ú", "फ्र"},
        {"æ", "द्र"},
        {"ç", "प्र"},
        {"Á", "प्र"},
        {"#", "रु"},
        {":", "रू"},
        {"Ù", "त्त्"},
        {"Ùk", "त्त"},
        {"ê", "ट्ट"},
        {"Í", "ट्ट"},
        {"ë", "ट्ठ"},
        {"Î", "ट्ठ"},
        {"ì", "ड्ड"},
        {"Ô", "ड्ड"},
        {"ï", "ड्ढ"},
        {"Ï", "ड्ढ"},
        {"è", "ध्"},
        {"èk", "ध"},
        {"Ë", "ध्"},
        {"Ö", "झ्"},
        {"A", "।"},
        {"AA", "॥"},
        {"·", "ऽ"},
        {"•", "ऽ"},
        {"ñ", "॰"},
        {"-", "."},
        {"&", "-"},
        {"]", ","},
        {"@", "/"},
        {"¼", "("},
        {"½", ")"},
        {"¿", "{"},
        {"À", "}"},
        {"¾", "="},
        {"(", ";"},
        {"\\", "?"},
        {"^", "‘"},
        {"*", "’"},
        {"Þ", "“"},
        {"ß", "”"},
    };

    private static final Set<String> VALID_CONJUNCTS = new HashSet<String>(Arrays.asList((
        "क्त क्न क्म क्य क्र क्ल क्व क्ष ख्य ख्र ग्य ग्र घ्न घ्य घ्र ङ्क ङ्ख ङ्ग " +
        "ङ्घ च्च च्छ च्य च्र छ्य छ्र ज्ज ज्झ ज्ञ ज्य ज्र ज्व ञ्च ञ्छ ञ्ज ट्ट ट्य " +
        "ट्र ठ्य ठ्र ड्ड ड्य ड्र ढ्य ढ्र ण्ट ण्ठ ण्ड ण्ढ ण्ण ण्य ण्र त्त त्थ त्न " +
        "त्म त्य त्र त्व त्स थ्य थ्र द्ग द्घ द्द द्ध द्न द्म द्य द्र द्व ध्न ध्म " +
        "ध्य ध्र ध्व न्त न्थ न्द न्ध न्न न्म न्य न्र न्व प्त प्न प्प प्फ प्म प्य " +
        "प्र प्ल फ्ट फ्न फ्म फ्य फ्र ब्ज ब्द ब्ध ब्न ब्म ब्य ब्र ब्ल भ्य भ्र म्न " +
        "म्प म्ब म्भ म्म म्य म्र म्ल य्य य्र ल्क ल्प ल्म ल्य ल्ल ल्व व्न व्म व्य " +
        "व्र व्व श्च श्न श्म श्य श्र श्ल श्व ष्ट ष्ठ ष्ण ष्प ष्म ष्य ष्र ष्व स्क " +
        "स्ख स्ट स्त स्थ स्न स्प स्फ स्म स्य स्र स्व ह्ण ह्न ह्म ह्य ह्र ह्ल ह्व").split(" ")));

    // Walkman-Chanakya (NCERT) variant pairs, checked against a full NCERT chapter:
    // plain Kruti Dev readings of these sequences produce letters Hindi does not have.
    private static final String[][] VARIANT_FORWARD = {
        {"I+kQ", "फ़"},   // फ़रात
        {"I+k", "फ़"},    // with zQ below: अफ़्रीका
        {"IkQ", "फ"},    // गुफाओं
        {"izQ", "फ्र"},   // फ्रांस
        {"zQ", "्र"},    // र after halant before a matra carrier
        {"\u00CF", "स्र"},  // Kruti reads these as ड्ढ, a conjunct Hindi does not use
        {"\u00EF", "स्र"},
    };

    private static final Pattern OSQ_PATTERN = Pattern.compile("o([khw`sqSa\u00A1]*)Q");
    // Walkman-Chanakya types फ with a matra as i + matra + Q (iSQyk = फैला, iQyrs = फलते).
    private static final Pattern IQ_PATTERN = Pattern.compile("i([khw`sqSa\u00A1]*)Q");
    private static final Pattern BAD_CLUSTER_PATTERN = Pattern.compile("([\u0915-\u0939\u0958-\u095F])\u094D([\u0915-\u0939\u0958-\u095F])\u093F");
    private static final Pattern HAL_MATRA_PATTERN = Pattern.compile("([\u0915-\u0939\u0958-\u095F])\u094D([\u093E-\u094C\u0902\u0903])");

    private static final Map<String, String> MAP;
    private static final int MAX_LEN;

    static {
        Map<String, String> mapping = new HashMap<String, String>();
        int maxLen = 1;
        for (String[] c : CONSONANTS) {
            mapping.put(c[1], c[0]);
            maxLen = Math.max(maxLen, c[1].length());
            if (c[2] != null) {
                mapping.put(c[2], c[0] + HAL);
                mapping.put(c[2] + "k", c[0]);
                maxLen = Math.max(maxLen, c[2].length() + 1);
            }
        }
        for (String[] f : FORWARD) {
            mapping.put(f[0], f[1]);
            maxLen = Math.max(maxLen, f[0].length());
        }
        for (String[] f : VARIANT_FORWARD) {
            mapping.put(f[0], f[1]);
            maxLen = Math.max(maxLen, f[0].length());
        }
        mapping.put("f", IPRE);
        mapping.put("Z", REPH);
        for (int i = 0; i < LEGACY_DIGITS.length(); i++) {
            mapping.put(String.valueOf(LEGACY_DIGITS.charAt(i)), String.valueOf(DIGITS.charAt(i)));
        }
        MAP = mapping;
        MAX_LEN = maxLen;
    }

    private LegacyFontConverter() {}

    private static boolean isCons(char c) {
        return (c >= 0x0915 && c <= 0x0939) || (c >= 0x0958 && c <= 0x095F);
    }

    /** Convert Kruti Dev / Chanakya style legacy-encoded text to Unicode. */
    public static String toUnicode(String text) {
        text = OSQ_PATTERN.matcher(text).replaceAll("d$1");
        text = IQ_PATTERN.matcher(text).replaceAll("Q$1");
        StringBuilder out = new StringBuilder(text.length() * 2);
        int pos = 0;
        int end = text.length();
        while (pos < end) {
            String hit = null;
            for (int size = Math.min(MAX_LEN, end - pos); size > 0; size--) {
                String key = text.substring(pos, pos + size);
                if (MAP.containsKey(key)) { hit = key; break; }
            }
            if (hit != null) {
                out.append(MAP.get(hit));
                pos += hit.length();
            } else {
                out.append(text.charAt(pos));
                pos += 1;
            }
        }
        String s = out.toString();
        s = s.replace(HAL + "़", "़" + HAL).replace(HAL + "ा", "").replace("ाॉ", "ॉ");
        // chhoti i matra: typed before the consonant cluster, belongs after it
        while (true) {
            int p = s.indexOf(IPRE);
            if (p == -1) break;
            int j = p + 1;
            if (j < s.length() && isCons(s.charAt(j))) {
                j += 1;
                if (j < s.length() && s.charAt(j) == NUK.charAt(0)) j += 1;
                while (j < s.length() && s.charAt(j) == HAL.charAt(0) && j + 1 < s.length() && isCons(s.charAt(j + 1))) {
                    j += 2;
                    if (j < s.length() && s.charAt(j) == NUK.charAt(0)) j += 1;
                }
                s = s.substring(0, p) + s.substring(p + 1, j) + IMATRA + s.substring(j);
            } else {
                s = s.substring(0, p) + IMATRA + s.substring(p + 1);
            }
        }
        // reph: typed after the syllable, belongs before the consonant cluster
        while (true) {
            int p = s.indexOf(REPH);
            if (p == -1) break;
            int k = p - 1;
            while (k >= 0 && SIGNS.indexOf(s.charAt(k)) >= 0) k -= 1;
            if (k >= 0 && isCons(s.charAt(k))) {
                while (true) {
                    if (k >= 2 && s.charAt(k - 1) == HAL.charAt(0) && isCons(s.charAt(k - 2))) {
                        k -= 2;
                    } else if (k >= 3 && s.charAt(k - 1) == HAL.charAt(0) && s.charAt(k - 2) == NUK.charAt(0) && isCons(s.charAt(k - 3))) {
                        k -= 3;
                    } else {
                        break;
                    }
                }
                s = s.substring(0, k) + "र" + HAL + s.substring(k, p) + s.substring(p + 1);
            } else {
                s = s.substring(0, p) + "र" + HAL + s.substring(p + 1);
            }
        }
        Matcher m = BAD_CLUSTER_PATTERN.matcher(s);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String cluster = m.group(1) + HAL + m.group(2);
            String replacement = VALID_CONJUNCTS.contains(cluster) ? m.group(0) : m.group(1) + IMATRA + m.group(2);
            m.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        m.appendTail(sb);
        s = sb.toString();
        s = HAL_MATRA_PATTERN.matcher(s).replaceAll("$1$2");
        return s;
    }

    private static final String[] LEGACY_FONT_MARKERS = {"kruti", "devlys", "walkman", "chanakya", "shusha", "surekh"};

    /** True when a PDF font name is a legacy Devanagari font. */
    public static boolean isLegacyFontName(String fontName) {
        if (fontName == null) return false;
        String cleaned = fontName.toLowerCase().replaceAll("[^a-z]", "");
        for (String marker : LEGACY_FONT_MARKERS) {
            if (cleaned.contains(marker)) return true;
        }
        return false;
    }

    /** True when extracted text is probably legacy-font gibberish. */
    public static boolean textLooksBroken(String text) {
        String sample = text.trim();
        if (sample.length() > 2000) sample = sample.substring(0, 2000);
        int letters = 0;
        int weird = 0;
        String weirdChars = "~`^_¨°±´µ¶·¸";
        for (int i = 0; i < sample.length(); i++) {
            char c = sample.charAt(i);
            if (Character.isLetter(c)) letters++;
            if ((c >= 0xA1 && c <= 0xBF) || weirdChars.indexOf(c) >= 0) weird++;
        }
        if (letters < 30) return false;
        return weird / (double) letters > 0.03;
    }

    private static final Set<String> ENGLISH_HINT_WORDS = new HashSet<String>(Arrays.asList(
        "the and of to in is it are was were for on with as at by an be been this that these those from or we you they he she not have has had but will would can could chapter page".split(" ")));

    /** True when a page is plainly English, so legacy conversion must not touch it. */
    public static boolean textLooksEnglish(String text) {
        Matcher m = Pattern.compile("[a-zA-Z]{2,}").matcher(text.toLowerCase());
        int hits = 0, count = 0;
        boolean any = false;
        while (m.find() && count < 120) {
            any = true;
            count++;
            if (ENGLISH_HINT_WORDS.contains(m.group())) hits++;
        }
        return any && hits >= 2;
    }

    /** True when converted text is plausible Devanagari, so conversion can be trusted. */
    public static boolean convertedTextIsGood(String text) {
        int letters = 0, devanagari = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isLetter(c)) {
                letters++;
                if (c >= 0x0900 && c <= 0x097F) devanagari++;
            }
        }
        if (letters < 10) return false;
        if (devanagari / (double) letters < 0.6) return false;
        int matras = 0, orphans = 0;
        char previous = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ((c >= 0x093E && c <= 0x094D) || c == 0x0902 || c == 0x0903) {
                matras++;
                if (previous == 0 || !(previous >= 0x0900 && previous <= 0x097F)) orphans++;
            }
            previous = c;
        }
        return matras == 0 || orphans / (double) matras < 0.1;
    }
}
