package com.quicksense.reader;

/** Decides which kind of document a picked file is. Returns pdf, docx, txt, epub, pptx, or null. */
public final class DocTypes {
    private DocTypes() {}

    public static String detect(String name, String mime) {
        String n = name == null ? "" : name.toLowerCase();
        if (n.endsWith(".pdf")) return "pdf";
        if (n.endsWith(".docx")) return "docx";
        if (n.endsWith(".txt") || n.endsWith(".text")) return "txt";
        if (n.endsWith(".epub")) return "epub";
        if (n.endsWith(".pptx")) return "pptx";
        if (mime != null) {
            if (mime.equals("application/pdf")) return "pdf";
            if (mime.contains("wordprocessingml")) return "docx";
            if (mime.equals("text/plain")) return "txt";
            if (mime.equals("application/epub+zip")) return "epub";
            if (mime.contains("presentationml.presentation")) return "pptx";
        }
        return null;
    }
}
