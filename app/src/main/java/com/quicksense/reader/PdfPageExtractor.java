package com.quicksense.reader;

import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.text.PDFTextStripper;
import com.tom_roush.pdfbox.text.TextPosition;

import java.io.IOException;
import java.io.StringWriter;
import java.util.List;

/** Extracts one PDF page's text, converting legacy Hindi fonts run by run. */
public final class PdfPageExtractor {

    public static final class Result {
        public String text = "";
        public boolean convertedLegacy;
        public String legacyFont;
        public boolean needsOcr;
    }

    private PdfPageExtractor() {}

    public static Result extract(PDDocument doc, int pageIndex) throws IOException {
        final Result result = new Result();
        PDFTextStripper stripper = new PDFTextStripper() {
            @Override
            protected void writeString(String text, List<TextPosition> textPositions) throws IOException {
                String legacy = null;
                for (TextPosition tp : textPositions) {
                    if (tp.getFont() != null && LegacyFontConverter.isLegacyFontName(tp.getFont().getName())) {
                        legacy = tp.getFont().getName();
                        break;
                    }
                }
                if (legacy != null) {
                    result.convertedLegacy = true;
                    if (result.legacyFont == null) result.legacyFont = legacy;
                    text = LegacyFontConverter.toUnicode(text);
                }
                super.writeString(text, textPositions);
            }
        };
        stripper.setSortByPosition(false);
        stripper.setStartPage(pageIndex + 1);
        stripper.setEndPage(pageIndex + 1);
        StringWriter writer = new StringWriter();
        stripper.writeText(doc, writer);
        String text = writer.toString().replaceAll("[ \\t]+\\n", "\n").trim();

        if (!result.convertedLegacy && !text.isEmpty()
                && LegacyFontConverter.textLooksBroken(text)
                && !LegacyFontConverter.textLooksEnglish(text)) {
            // Fonts were not named as legacy, but the text looks like legacy gibberish:
            // try a whole-page conversion, accepted only if it reads as real Devanagari.
            String converted = LegacyFontConverter.toUnicode(text);
            if (LegacyFontConverter.convertedTextIsGood(converted)) {
                text = converted;
                result.convertedLegacy = true;
            } else {
                result.needsOcr = true;
            }
        }
        if (text.isEmpty()) result.needsOcr = true;
        result.text = text;
        return result;
    }
}
