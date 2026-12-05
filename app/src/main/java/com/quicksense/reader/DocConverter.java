package com.quicksense.reader;

import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDPage;
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream;
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle;
import com.tom_roush.pdfbox.pdmodel.font.PDFont;
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font;
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Writes a list of blocks (headings and paragraphs) as TXT, EPUB, DOCX or PDF. */
public final class DocConverter {
    private DocConverter() {}

    /** level 0 = paragraph, 1 to 3 = heading. */
    public static final class Block {
        public final int level;
        public final String text;
        public Block(int level, String text) { this.level = level; this.text = text; }
    }

    private static final Charset UTF8 = Charset.forName("UTF-8");

    static String esc(String s) {
        StringBuilder b = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '&') b.append("&amp;");
            else if (c == '<') b.append("&lt;");
            else if (c == '>') b.append("&gt;");
            else if (c == '"') b.append("&quot;");
            else if (c < 0x20 && c != '\t' && c != '\n' && c != '\r') continue; // not allowed in XML
            else b.append(c);
        }
        return b.toString();
    }

    // ------------------------------------------------------------ TXT
    public static void writeTxt(List<Block> blocks, File out) throws Exception {
        StringBuilder sb = new StringBuilder();
        for (Block b : blocks) sb.append(b.text).append("\n\n");
        FileOutputStream f = new FileOutputStream(out);
        try { f.write(sb.toString().getBytes(UTF8)); } finally { f.close(); }
    }

    // ------------------------------------------------------------ zip helpers
    private static void put(ZipOutputStream z, String name, String content) throws Exception {
        z.putNextEntry(new ZipEntry(name));
        z.write(content.getBytes(UTF8));
        z.closeEntry();
    }

    // ------------------------------------------------------------ EPUB
    public static void writeEpub(List<Block> blocks, String title, File out) throws Exception {
        // chapters start at each level 1 heading; if there are none, every 40 paragraphs
        List<List<Block>> chapters = new ArrayList<List<Block>>();
        List<String> names = new ArrayList<String>();
        boolean hasH1 = false;
        for (Block b : blocks) if (b.level == 1) { hasH1 = true; break; }
        List<Block> cur = null;
        int count = 0;
        for (Block b : blocks) {
            boolean start = cur == null || (hasH1 ? b.level == 1 : count >= 40);
            if (start) {
                cur = new ArrayList<Block>();
                chapters.add(cur);
                names.add(b.level > 0 ? b.text : "Part " + chapters.size());
                count = 0;
            }
            cur.add(b);
            count++;
        }
        if (chapters.isEmpty()) {
            cur = new ArrayList<Block>();
            cur.add(new Block(0, "(no text)"));
            chapters.add(cur);
            names.add("Document");
        }
        String id = "urn:uuid:" + java.util.UUID.nameUUIDFromBytes((title + blocks.size()).getBytes(UTF8));
        ZipOutputStream z = new ZipOutputStream(new FileOutputStream(out));
        try {
            byte[] mt = "application/epub+zip".getBytes(UTF8);
            ZipEntry e = new ZipEntry("mimetype");
            e.setMethod(ZipEntry.STORED);
            e.setSize(mt.length);
            e.setCompressedSize(mt.length);
            CRC32 crc = new CRC32();
            crc.update(mt);
            e.setCrc(crc.getValue());
            z.putNextEntry(e);
            z.write(mt);
            z.closeEntry();
            put(z, "META-INF/container.xml", "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                    + "<container version=\"1.0\" xmlns=\"urn:oasis:names:tc:opendocument:xmlns:container\"><rootfiles>"
                    + "<rootfile full-path=\"OEBPS/content.opf\" media-type=\"application/oebps-package+xml\"/></rootfiles></container>");
            StringBuilder manifest = new StringBuilder(), spine = new StringBuilder(), nav = new StringBuilder(), ncx = new StringBuilder();
            for (int i = 0; i < chapters.size(); i++) {
                String f = "ch" + (i + 1) + ".xhtml";
                manifest.append("<item id=\"c").append(i + 1).append("\" href=\"").append(f).append("\" media-type=\"application/xhtml+xml\"/>\n");
                spine.append("<itemref idref=\"c").append(i + 1).append("\"/>\n");
                nav.append("<li><a href=\"").append(f).append("\">").append(esc(names.get(i))).append("</a></li>\n");
                ncx.append("<navPoint id=\"n").append(i + 1).append("\" playOrder=\"").append(i + 1).append("\"><navLabel><text>")
                        .append(esc(names.get(i))).append("</text></navLabel><content src=\"").append(f).append("\"/></navPoint>\n");
                StringBuilder h = new StringBuilder();
                h.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<html xmlns=\"http://www.w3.org/1999/xhtml\" xml:lang=\"en\"><head><title>")
                        .append(esc(names.get(i))).append("</title></head><body>\n");
                for (Block b : chapters.get(i)) {
                    if (b.level > 0) h.append("<h").append(Math.min(3, b.level)).append(">").append(esc(b.text)).append("</h").append(Math.min(3, b.level)).append(">\n");
                    else h.append("<p>").append(esc(b.text)).append("</p>\n");
                }
                h.append("</body></html>");
                put(z, "OEBPS/" + f, h.toString());
            }
            put(z, "OEBPS/nav.xhtml", "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<html xmlns=\"http://www.w3.org/1999/xhtml\" xmlns:epub=\"http://www.idpf.org/2007/ops\"><head><title>Contents</title></head><body>"
                    + "<nav epub:type=\"toc\"><h1>Contents</h1><ol>\n" + nav + "</ol></nav></body></html>");
            put(z, "OEBPS/toc.ncx", "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<ncx xmlns=\"http://www.daisy.org/z3986/2005/ncx/\" version=\"2005-1\"><head><meta name=\"dtb:uid\" content=\""
                    + id + "\"/></head><docTitle><text>" + esc(title) + "</text></docTitle><navMap>\n" + ncx + "</navMap></ncx>");
            put(z, "OEBPS/content.opf", "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<package xmlns=\"http://www.idpf.org/2007/opf\" version=\"3.0\" unique-identifier=\"bid\">"
                    + "<metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><dc:identifier id=\"bid\">" + id + "</dc:identifier><dc:title>" + esc(title)
                    + "</dc:title><dc:language>en</dc:language><meta property=\"dcterms:modified\">2026-01-01T00:00:00Z</meta></metadata><manifest>\n"
                    + "<item id=\"nav\" href=\"nav.xhtml\" media-type=\"application/xhtml+xml\" properties=\"nav\"/>\n"
                    + "<item id=\"ncx\" href=\"toc.ncx\" media-type=\"application/x-dtbncx+xml\"/>\n" + manifest
                    + "</manifest><spine toc=\"ncx\">\n" + spine + "</spine></package>");
        } finally {
            z.close();
        }
    }

    // ------------------------------------------------------------ DOCX
    public static void writeDocx(List<Block> blocks, File out) throws Exception {
        ZipOutputStream z = new ZipOutputStream(new FileOutputStream(out));
        try {
            put(z, "[Content_Types].xml", "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
                    + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                    + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                    + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                    + "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>"
                    + "<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/></Types>");
            put(z, "_rels/.rels", "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
                    + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                    + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/></Relationships>");
            put(z, "word/_rels/document.xml.rels", "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
                    + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                    + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/></Relationships>");
            StringBuilder st = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
                    + "<w:styles xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">"
                    + "<w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii=\"Calibri\" w:hAnsi=\"Calibri\" w:cs=\"Mangal\"/><w:sz w:val=\"24\"/><w:szCs w:val=\"24\"/></w:rPr></w:rPrDefault>"
                    + "<w:pPrDefault><w:pPr><w:spacing w:after=\"160\" w:line=\"276\" w:lineRule=\"auto\"/></w:pPr></w:pPrDefault></w:docDefaults>"
                    + "<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/></w:style>");
            int[] sizes = {40, 32, 28};
            for (int i = 1; i <= 3; i++) {
                st.append("<w:style w:type=\"paragraph\" w:styleId=\"Heading").append(i).append("\"><w:name w:val=\"heading ").append(i)
                        .append("\"/><w:basedOn w:val=\"Normal\"/><w:next w:val=\"Normal\"/><w:qFormat/><w:pPr><w:keepNext/><w:spacing w:before=\"240\" w:after=\"120\"/><w:outlineLvl w:val=\"")
                        .append(i - 1).append("\"/></w:pPr><w:rPr><w:b/><w:bCs/><w:sz w:val=\"").append(sizes[i - 1]).append("\"/><w:szCs w:val=\"").append(sizes[i - 1]).append("\"/></w:rPr></w:style>");
            }
            st.append("</w:styles>");
            put(z, "word/styles.xml", st.toString());
            StringBuilder d = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
                    + "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>");
            for (Block b : blocks) {
                d.append("<w:p>");
                if (b.level > 0) d.append("<w:pPr><w:pStyle w:val=\"Heading").append(Math.min(3, b.level)).append("\"/></w:pPr>");
                String[] lines = b.text.split("\n");
                d.append("<w:r>");
                for (int i = 0; i < lines.length; i++) {
                    if (i > 0) d.append("<w:br/>");
                    d.append("<w:t xml:space=\"preserve\">").append(esc(lines[i])).append("</w:t>");
                }
                d.append("</w:r></w:p>");
            }
            d.append("<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1440\" w:right=\"1440\" w:bottom=\"1440\" w:left=\"1440\" w:header=\"720\" w:footer=\"720\" w:gutter=\"0\"/></w:sectPr></w:body></w:document>");
            put(z, "word/document.xml", d.toString());
        } finally {
            z.close();
        }
    }

    // ------------------------------------------------------------ PDF
    /** Returns a note for the user (empty if all fine). */
    public static String writePdf(List<Block> blocks, File out) throws Exception {
        boolean simple = true;
        for (Block b : blocks) {
            for (int i = 0; i < b.text.length() && simple; i++) {
                char c = b.text.charAt(i);
                if (c == '\n' || c == '\t') continue;
                if (c < 32 || (c > 126 && c < 160) || (c > 255 && !winAnsiExtra(c))) simple = false;
            }
            if (!simple) break;
        }
        if (simple) {
            writePdfBox(blocks, out, null);
            return "";
        }
        File font = findFont(blocks);
        if (font != null) {
            try {
                writePdfBox(blocks, out, font);
                return "";
            } catch (Throwable t) {
                // fall through
            }
        }
        writePdfAndroid(blocks, out);
        return "This PDF looks right, but its text may not be selectable or readable by a screen reader, because this phone could not embed a suitable font. Choose Word or EPUB for reading with a screen reader.";
    }

    private static boolean winAnsiExtra(char c) {
        return "\u20ac\u201a\u0192\u201e\u2026\u2020\u2021\u02c6\u2030\u0160\u2039\u0152\u017d\u2018\u2019\u201c\u201d\u2022\u2013\u2014\u02dc\u2122\u0161\u203a\u0153\u017e\u0178".indexOf(c) >= 0;
    }

    private static File findFont(List<Block> blocks) {
        boolean dev = false;
        for (Block b : blocks) {
            for (int i = 0; i < b.text.length(); i++) {
                char c = b.text.charAt(i);
                if (c >= 0x0900 && c <= 0x097F) { dev = true; break; }
            }
            if (dev) break;
        }
        String[] names = dev
                ? new String[] {"NotoSansDevanagari-Regular.ttf", "NotoSansDevanagari-VF.ttf", "NotoSerifDevanagari-Regular.ttf"}
                : new String[] {"Roboto-Regular.ttf", "NotoSans-Regular.ttf", "DroidSans.ttf"};
        for (String n : names) {
            File f = new File("/system/fonts/" + n);
            if (f.exists()) return f;
        }
        return null;
    }

    private static void writePdfBox(List<Block> blocks, File out, File fontFile) throws Exception {
        PDDocument doc = new PDDocument();
        try {
            PDFont body, bold;
            if (fontFile == null) {
                body = PDType1Font.HELVETICA;
                bold = PDType1Font.HELVETICA_BOLD;
            } else {
                body = PDType0Font.load(doc, fontFile);
                bold = body;
            }
            PDRectangle size = PDRectangle.A4;
            float margin = 56, width = size.getWidth() - 2 * margin;
            PDPageContentStream cs = null;
            float y = 0;
            for (Block b : blocks) {
                PDFont f = b.level > 0 ? bold : body;
                float fs = b.level == 1 ? 20 : b.level == 2 ? 16 : b.level == 3 ? 14 : 11.5f;
                float lead = fs * 1.4f;
                List<String> lines = wrap(b.text, f, fs, width);
                y -= (b.level > 0 ? lead * 0.6f : 0);
                for (String line : lines) {
                    if (cs == null || y < margin) {
                        if (cs != null) cs.close();
                        PDPage page = new PDPage(size);
                        doc.addPage(page);
                        cs = new PDPageContentStream(doc, page);
                        y = size.getHeight() - margin;
                    }
                    cs.beginText();
                    cs.setFont(f, fs);
                    cs.newLineAtOffset(margin, y);
                    cs.showText(fontFile == null ? line : line);
                    cs.endText();
                    y -= lead;
                }
                y -= fs * 0.6f;
            }
            if (cs == null) {
                PDPage page = new PDPage(size);
                doc.addPage(page);
                cs = new PDPageContentStream(doc, page);
                cs.beginText();
                cs.setFont(body, 12);
                cs.newLineAtOffset(margin, size.getHeight() - margin);
                cs.showText("(no text)");
                cs.endText();
            }
            cs.close();
            doc.save(out);
        } finally {
            doc.close();
        }
    }

    private static List<String> wrap(String text, PDFont f, float fs, float width) throws Exception {
        List<String> lines = new ArrayList<String>();
        for (String para : text.split("\n")) {
            String[] words = para.split(" ");
            StringBuilder cur = new StringBuilder();
            for (String w : words) {
                if (w.isEmpty()) continue;
                // break very long words
                while (f.getStringWidth(w) / 1000f * fs > width && w.length() > 1) {
                    int cut = w.length() - 1;
                    while (cut > 1 && f.getStringWidth(w.substring(0, cut)) / 1000f * fs > width) cut--;
                    if (cur.length() > 0) { lines.add(cur.toString()); cur.setLength(0); }
                    lines.add(w.substring(0, cut));
                    w = w.substring(cut);
                }
                String t = cur.length() == 0 ? w : cur + " " + w;
                if (f.getStringWidth(t) / 1000f * fs > width && cur.length() > 0) {
                    lines.add(cur.toString());
                    cur.setLength(0);
                    cur.append(w);
                } else {
                    cur.setLength(0);
                    cur.append(t);
                }
            }
            lines.add(cur.toString());
        }
        return lines;
    }

    private static void writePdfAndroid(List<Block> blocks, File out) throws Exception {
        int pw = 595, ph = 842, m = 48;
        PdfDocument pdf = new PdfDocument();
        int pageNo = 1;
        PdfDocument.Page page = pdf.startPage(new PdfDocument.PageInfo.Builder(pw, ph, pageNo).create());
        android.graphics.Canvas canvas = page.getCanvas();
        float y = m;
        for (Block b : blocks) {
            TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            tp.setColor(0xFF000000);
            tp.setTextSize(b.level == 1 ? 20 : b.level > 1 ? 16 : 11.5f);
            if (b.level > 0) tp.setTypeface(Typeface.DEFAULT_BOLD);
            StaticLayout sl = new StaticLayout(b.text, tp, pw - 2 * m, Layout.Alignment.ALIGN_NORMAL, 1.25f, 0, false);
            for (int i = 0; i < sl.getLineCount(); i++) {
                float lh = sl.getLineBottom(i) - sl.getLineTop(i);
                if (y + lh > ph - m) {
                    pdf.finishPage(page);
                    page = pdf.startPage(new PdfDocument.PageInfo.Builder(pw, ph, ++pageNo).create());
                    canvas = page.getCanvas();
                    y = m;
                }
                canvas.save();
                canvas.translate(m, y - sl.getLineTop(i));
                canvas.clipRect(0, sl.getLineTop(i), pw - 2 * m, sl.getLineBottom(i));
                sl.draw(canvas);
                canvas.restore();
                y += lh;
            }
            y += 8;
        }
        pdf.finishPage(page);
        OutputStream os = new FileOutputStream(out);
        try { pdf.writeTo(os); } finally { os.close(); pdf.close(); }
    }
}
