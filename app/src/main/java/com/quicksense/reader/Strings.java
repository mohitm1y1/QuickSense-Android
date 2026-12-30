package com.quicksense.reader;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashMap;
import java.util.Map;

/**
 * The app's own language, and the Hindi words for the strings it knows.
 *
 * This is the first step of moving the interface into a language, not the whole of it: the shared
 * screen helpers (titles, buttons, headings) and the screens added in this build ask here for their
 * words, so those turn over to Hindi the moment the language is chosen. A string that is not in the
 * table is shown as it is, in English, rather than replaced with a guess.
 *
 * The choice is stored in its own preference group, "ui_lang", which travels in a backup with the
 * settings part.
 */
final class Strings {
    static final String SYSTEM = "system";
    static final String EN = "en";
    static final String HI = "hi";

    static final String[] CODES = {SYSTEM, EN, HI};
    static final String[] NAMES = {"System default", "English", "Hindi"};

    private static final Map<String, String> HI_WORDS = new HashMap<String, String>();
    private static final Map<String, String> EN_WORDS = new HashMap<String, String>();

    private Strings() {}

    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("ui_lang", Context.MODE_PRIVATE); }

    static String chosen(Context c) { return sp(c).getString("code", SYSTEM); }

    static void set(Context c, String code) {
        sp(c).edit().putString("code", code == null ? SYSTEM : code).apply();
    }

    static String nameFor(String code) {
        for (int i = 0; i < CODES.length; i++) if (CODES[i].equals(code)) return NAMES[i];
        return NAMES[0];
    }

    /** The language in use: the phone's own when the choice is System default. */
    static String language(Context c) {
        String code = chosen(c);
        if (HI.equals(code) || EN.equals(code)) return code;
        try {
            String l = java.util.Locale.getDefault().getLanguage();
            return HI.equals(l) ? HI : EN;
        } catch (Throwable t) {
            return EN;
        }
    }

    static boolean isHindi(Context c) { return HI.equals(language(c)); }

    /** The words for this string in the app's language, or the string itself when it has none. */
    static String t(Context c, String english) {
        if (english == null || english.isEmpty()) return english;
        if (!isHindi(c)) return english;
        String hi = HI_WORDS.get(english);
        return hi == null ? english : hi;
    }

    /** A number and a word that has to agree with it: 1 day, 2 days, in either language. */
    static String plural(Context c, int n, String one, String many) {
        return n + " " + t(c, n == 1 ? one : many);
    }

    private static void put(String en, String hi) {
        HI_WORDS.put(en, hi);
        EN_WORDS.put(hi, en);
    }

    static {
        // The words every screen shares.
        put("Back", "पीछे");
        put("Close", "बंद करें");
        put("Cancel", "रद्द करें");
        put("OK", "ठीक है");
        put("Save", "सहेजें");
        put("Delete", "हटाएँ");
        put("Remove", "हटाएँ");
        put("Yes", "हाँ");
        put("No", "नहीं");
        put("Done", "हो गया");
        put("More options", "और विकल्प");
        put("Navigate up", "ऊपर जाएँ");
        put("Search", "खोजें");
        put("Copy", "कॉपी करें");
        put("Share", "साझा करें");
        put("Help", "सहायता");
        put("Settings", "सेटिंग");
        put("Language", "भाषा");
        put("App language", "ऐप की भाषा");
        put("System default", "फ़ोन की भाषा");
        put("English", "अंग्रेज़ी");
        put("Hindi", "हिंदी");
        put("Read aloud", "पढ़कर सुनाएँ");
        put("Stop", "रोकें");
        put("Play", "चलाएँ");
        put("Pause", "रोकें");
        put("Next", "अगला");
        put("Previous", "पिछला");
        put("Next page", "अगला पृष्ठ");
        put("Previous page", "पिछला पृष्ठ");
        put("Page", "पृष्ठ");
        put("of", "में से");
        put("Nothing here yet.", "अभी यहाँ कुछ नहीं है।");

        // The ways in, from the home screen.
        put("Document Reader", "दस्तावेज़ पाठक");
        put("Text Reader", "टेक्स्ट पाठक");
        put("Text Tools", "टेक्स्ट औज़ार");
        put("Document Analyzer", "दस्तावेज़ विश्लेषक");
        put("Document Converter", "दस्तावेज़ परिवर्तक");
        put("Document Creator", "दस्तावेज़ निर्माता");
        put("PDF Tools", "PDF औज़ार");
        put("Link Saver", "लिंक सेवर");
        put("Notepad", "नोटपैड");
        put("Password Saver", "पासवर्ड सेवर");
        put("Study Hub", "अध्ययन केंद्र");
        put("Text Translator", "टेक्स्ट अनुवादक");
        put("Selfie", "सेल्फ़ी");
        put("Unit Converter", "इकाई परिवर्तक");
        put("Scanner", "स्कैनर");
        put("Color Identifier", "रंग पहचान");
        put("QR Codes", "QR कोड");
        put("Voice Recorder", "आवाज़ रिकॉर्डर");
        put("My Player", "मेरा प्लेयर");
        put("Reminders", "याद दिलाने वाले");
        put("Clock", "घड़ी");
        put("Calculator", "कैलकुलेटर");
        put("Date Calculator", "तारीख़ कैलकुलेटर");
        put("Status", "स्थिति");
        put("Checklists", "सूचियाँ");
        put("Timetable", "समय-सारिणी");
        put("Bill Helper", "बिल सहायक");
        put("Braille", "ब्रेल");
        put("Image and PDF Resizer", "तस्वीर और PDF का आकार बदलने वाला");
        put("Doc Helper", "दस्तावेज़ सहायक");
        put("Audio Editor", "ऑडियो एडिटर");
        put("AI Image Describer", "AI तस्वीर वर्णन");
        put("Text to Audio", "टेक्स्ट से ऑडियो");

        // This build's new screens.
        put("Study Mode", "अध्ययन मोड");
        put("Reading History", "पढ़ने का इतिहास");
        put("Recycle Bin", "रीसायकल बिन");
        put("Storage", "संग्रहण");
        put("Diagnostic Report", "जाँच रिपोर्ट");
        put("Highlight", "हाइलाइट");
        put("Highlights", "हाइलाइट");
        put("Notes", "नोट");
        put("Note", "नोट");
        put("Questions", "प्रश्न");
        put("Question", "प्रश्न");
        put("Answer", "उत्तर");
        put("Revision list", "दोहराने की सूची");
        put("Revision lists", "दोहराने की सूचियाँ");
        put("Export study notes", "अध्ययन नोट निर्यात करें");
        put("Read my revision list", "मेरी दोहराने की सूची पढ़ें");
        put("Restore", "वापस लाएँ");
        put("Empty the bin", "बिन खाली करें");
        put("Delete for good", "हमेशा के लिए हटाएँ");
        put("Keep for", "रखें");
        put("day", "दिन");
        put("days", "दिन");
        put("Never", "कभी नहीं");
        put("Free space", "खाली जगह");
        put("Total space", "कुल जगह");
        put("Clear", "साफ़ करें");
        put("Copy diagnostic information", "जाँच की जानकारी कॉपी करें");
        put("Continue reading", "पढ़ना जारी रखें");
        put("Where am I", "मैं कहाँ हूँ");
        put("Navigate inside the page", "पृष्ठ के अंदर जाएँ");
        put("Next sentence", "अगला वाक्य");
        put("Previous sentence", "पिछला वाक्य");
        put("Next paragraph", "अगला पैराग्राफ़");
        put("Previous paragraph", "पिछला पैराग्राफ़");
        put("Next heading", "अगला शीर्षक");
        put("Previous heading", "पिछला शीर्षक");
        put("Spell this word", "इस शब्द की वर्तनी सुनें");
        put("Save to study", "अध्ययन में सहेजें");
        put("Highlight this paragraph", "इस पैराग्राफ़ को हाइलाइट करें");
        put("Save this paragraph as a note", "इस पैराग्राफ़ को नोट के रूप में सहेजें");
        put("Make a question from this paragraph", "इस पैराग्राफ़ से प्रश्न बनाएँ");
        put("Open", "खोलें");
    }
}
