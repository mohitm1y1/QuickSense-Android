package com.quicksense.reader;

import android.graphics.Bitmap;

/** One opened document. All methods except close() run on the background worker thread. */
public abstract class DocumentHandle {

    public static final class PageContent {
        public String plain = "";        // text for Reader view and reading aloud
        public String html;              // formatted text for Document view (null for PDF)
        public java.util.List<String> items;  // Document view items (html), one per paragraph or line
        public String readerHtml;        // formatted text for Reader view (null for PDF)
        public boolean convertedLegacy;
        public boolean needsOcr;
        /** A slide with its own sound: it plays instead of the page turn sound. */
        public boolean slideSound;
        /** Where that sound was copied to, or null. */
        public java.io.File slideSoundFile;
    }

    public abstract int pageCount();
    public abstract PageContent load(int page) throws Exception;
    public boolean isPdf() { return false; }
    /** Rendered page picture, PDF only. */
    public Bitmap render(int page, int widthPx) throws Exception { return null; }
    public abstract void close();
}
