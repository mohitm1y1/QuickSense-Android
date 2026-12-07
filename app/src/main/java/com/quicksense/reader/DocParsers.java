package com.quicksense.reader;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.net.URLDecoder;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

/** Turns TXT, DOCX and EPUB files into lists of HTML blocks. Plain Java so it can be tested on a computer. */
public final class DocParsers {
    private DocParsers() {}

    public static final int PAGE_CHARS = 1800;

    // ---------------------------------------------------------------- TXT

    public static String decodeText(byte[] data) {
        if (data.length >= 3 && (data[0] & 0xFF) == 0xEF && (data[1] & 0xFF) == 0xBB && (data[2] & 0xFF) == 0xBF) {
            return new String(data, 3, data.length - 3, Charset.forName("UTF-8"));
        }
        if (data.length >= 2 && (data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xFE) {
            return new String(data, 2, data.length - 2, Charset.forName("UTF-16LE"));
        }
        if (data.length >= 2 && (data[0] & 0xFF) == 0xFE && (data[1] & 0xFF) == 0xFF) {
            return new String(data, 2, data.length - 2, Charset.forName("UTF-16BE"));
        }
        try {
            return Charset.forName("UTF-8").newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(data)).toString();
        } catch (CharacterCodingException e) {
            return new String(data, Charset.forName("windows-1252"));
        }
    }

    /** Keeps the file's own line breaks, blank lines and indentation. One block per paragraph. */
    public static List<String> txtBlocks(byte[] data) {
        String text = decodeText(data).replace("\r\n", "\n").replace('\r', '\n').replace("\t", "    ");
        if (LegacyFontConverter.textLooksBroken(text) && !LegacyFontConverter.textLooksEnglish(text)) {
            String converted = LegacyFontConverter.toUnicode(text);
            if (LegacyFontConverter.convertedTextIsGood(converted)) text = converted;
        }
        List<String> blocks = new ArrayList<String>();
        StringBuilder cur = new StringBuilder();
        int blank = 0;
        boolean inPara = false;
        for (String line : text.split("\n", -1)) {
            if (line.trim().isEmpty()) {
                if (inPara) { blocks.add("<p>" + cur + "</p>"); cur.setLength(0); inPara = false; blank = 0; }
                blank++;
                if (blank > 1) blocks.add("<p>&#160;</p>"); // keep extra blank lines
                continue;
            }
            blank = 0;
            for (String piece : TextTools.splitLong(line.replaceAll("\\s+$", ""), 1500)) {
                if (inPara) cur.append("<br>");
                cur.append(TextTools.escapeHtml(indentToNbsp(piece)));
                inPara = true;
            }
        }
        if (inPara) blocks.add("<p>" + cur + "</p>");
        return blocks;
    }

    private static String indentToNbsp(String line) {
        int n = 0;
        while (n < line.length() && line.charAt(n) == ' ') n++;
        if (n == 0) return line;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n; i++) b.append('\u00A0');
        return b + line.substring(n);
    }

    // ---------------------------------------------------------------- shared zip/xml helpers

    /** Limits against zip bombs: one part, all parts together, and number of parts. */
    private static final long MAX_ENTRY = 40L * 1024 * 1024, MAX_TOTAL = 200L * 1024 * 1024;
    private static final int MAX_ENTRIES = 20000;
    private static final ThreadLocal<long[]> TOTAL = new ThreadLocal<long[]>() {
        @Override protected long[] initialValue() { return new long[1]; }
    };

    private static void startZip(ZipFile zip) throws Exception {
        TOTAL.get()[0] = 0;
        if (zip.size() > MAX_ENTRIES) throw new Exception("This document has too many parts.");
    }

    private static byte[] readEntry(ZipFile zip, String name) throws Exception {
        ZipEntry e = zip.getEntry(name);
        if (e == null) return null;
        if (e.getSize() > MAX_ENTRY) throw new Exception("This document has a part that is too large.");
        InputStream in = zip.getInputStream(e);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[32768];
            int n;
            long[] total = TOTAL.get();
            long mine = 0;
            while ((n = in.read(buf)) > 0) {
                mine += n;
                total[0] += n;
                if (mine > MAX_ENTRY || total[0] > MAX_TOTAL) throw new Exception("This document is too large to open safely.");
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        } finally {
            in.close();
        }
    }

    private static Document parseXml(byte[] data) throws Exception {
        // Documents with a DOCTYPE or entity declaration are refused (Android's parser may ignore the feature flag below).
        String head = new String(data, 0, Math.min(data.length, 8192), Charset.forName("ISO-8859-1")).toUpperCase(Locale.ROOT);
        if (head.contains("<!DOCTYPE") || head.contains("<!ENTITY")) throw new Exception("Unsafe XML: DOCTYPE is not allowed.");
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(false);
        try { f.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false); } catch (Exception ignored) {}
        try { f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true); } catch (Exception ignored) {}
        DocumentBuilder b = f.newDocumentBuilder();
        return b.parse(new ByteArrayInputStream(data));
    }

    // ---------------------------------------------------------------- DOCX

    private static final class Sty {
        String name = "", basedOn;
        Boolean bold, italic, underline, strike;
        String jc;
        int outline = -1;
    }

    private static Element child(Element parent, String tag) {
        if (parent == null) return null;
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element && tag.equals(n.getNodeName())) return (Element) n;
        }
        return null;
    }

    /** null = not set, otherwise on/off. */
    private static Boolean flag(Element rPr, String tag) {
        Element e = child(rPr, tag);
        if (e == null) return null;
        String v = e.getAttribute("w:val");
        return !(v.equals("0") || v.equals("false") || v.equals("none"));
    }

    private static Map<String, Sty> readStyles(ZipFile zip) {
        Map<String, Sty> map = new HashMap<String, Sty>();
        try {
            byte[] data = readEntry(zip, "word/styles.xml");
            if (data == null) return map;
            NodeList list = parseXml(data).getElementsByTagName("w:style");
            for (int i = 0; i < list.getLength(); i++) {
                Element e = (Element) list.item(i);
                Sty s = new Sty();
                Element nm = child(e, "w:name");
                if (nm != null) s.name = nm.getAttribute("w:val").toLowerCase();
                Element bo = child(e, "w:basedOn");
                if (bo != null) s.basedOn = bo.getAttribute("w:val");
                Element rPr = child(e, "w:rPr");
                s.bold = flag(rPr, "w:b");
                s.italic = flag(rPr, "w:i");
                s.underline = flag(rPr, "w:u");
                s.strike = flag(rPr, "w:strike");
                Element pPr = child(e, "w:pPr");
                Element jc = child(pPr, "w:jc");
                if (jc != null) s.jc = jc.getAttribute("w:val");
                Element ol = child(pPr, "w:outlineLvl");
                if (ol != null) try { s.outline = Integer.parseInt(ol.getAttribute("w:val")); } catch (Exception ignored) {}
                map.put(e.getAttribute("w:styleId"), s);
            }
        } catch (Exception ignored) {
        }
        return map;
    }

    private static Boolean styleFlag(Map<String, Sty> styles, String id, int which) {
        for (int guard = 0; id != null && guard < 12; guard++) {
            Sty s = styles.get(id);
            if (s == null) return null;
            Boolean v = which == 0 ? s.bold : which == 1 ? s.italic : which == 2 ? s.underline : s.strike;
            if (v != null) return v;
            id = s.basedOn;
        }
        return null;
    }

    private static String styleJc(Map<String, Sty> styles, String id) {
        for (int guard = 0; id != null && guard < 12; guard++) {
            Sty s = styles.get(id);
            if (s == null) return null;
            if (s.jc != null) return s.jc;
            id = s.basedOn;
        }
        return null;
    }

    private static int headingLevel(Map<String, Sty> styles, String id) {
        for (int guard = 0; id != null && guard < 12; guard++) {
            Sty s = styles.get(id);
            String low = id.toLowerCase();
            String nm = s == null ? low : s.name;
            if (nm.equals("title") || low.equals("title")) return 1;
            if (nm.startsWith("heading") || low.startsWith("heading")) {
                String d = (nm.startsWith("heading") ? nm : low).replaceAll("[^0-9]", "");
                int level = 2;
                try { if (!d.isEmpty()) level = Integer.parseInt(d); } catch (Exception ignored) {}
                return Math.min(6, Math.max(1, level));
            }
            if (s == null) return 0;
            if (s.outline >= 0 && s.outline < 6) return s.outline + 1;
            id = s.basedOn;
        }
        return 0;
    }

    /** numId -> (ilvl -> numFmt) */
    private static Map<String, Map<Integer, String>> readNumbering(ZipFile zip) {
        Map<String, Map<Integer, String>> result = new HashMap<String, Map<Integer, String>>();
        try {
            byte[] data = readEntry(zip, "word/numbering.xml");
            if (data == null) return result;
            Document d = parseXml(data);
            Map<String, Map<Integer, String>> abs = new HashMap<String, Map<Integer, String>>();
            NodeList an = d.getElementsByTagName("w:abstractNum");
            for (int i = 0; i < an.getLength(); i++) {
                Element a = (Element) an.item(i);
                Map<Integer, String> lv = new HashMap<Integer, String>();
                NodeList lvls = a.getElementsByTagName("w:lvl");
                for (int j = 0; j < lvls.getLength(); j++) {
                    Element l = (Element) lvls.item(j);
                    Element f = child(l, "w:numFmt");
                    int il = 0;
                    try { il = Integer.parseInt(l.getAttribute("w:ilvl")); } catch (Exception ignored) {}
                    lv.put(il, f == null ? "decimal" : f.getAttribute("w:val"));
                }
                abs.put(a.getAttribute("w:abstractNumId"), lv);
            }
            NodeList nums = d.getElementsByTagName("w:num");
            for (int i = 0; i < nums.getLength(); i++) {
                Element n = (Element) nums.item(i);
                Element ref = child(n, "w:abstractNumId");
                if (ref != null && abs.containsKey(ref.getAttribute("w:val"))) {
                    result.put(n.getAttribute("w:numId"), abs.get(ref.getAttribute("w:val")));
                }
            }
        } catch (Exception ignored) {
        }
        return result;
    }

    private static String roman(int n) {
        int[] v = {1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1};
        String[] s = {"m", "cm", "d", "cd", "c", "xc", "l", "xl", "x", "ix", "v", "iv", "i"};
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < v.length; i++) while (n >= v[i]) { b.append(s[i]); n -= v[i]; }
        return b.toString();
    }

    private static String marker(String fmt, int n) {
        if (fmt.equals("bullet") || fmt.equals("none")) return "\u2022";
        if (fmt.equals("lowerLetter")) return (char) ('a' + (n - 1) % 26) + ".";
        if (fmt.equals("upperLetter")) return (char) ('A' + (n - 1) % 26) + ".";
        if (fmt.equals("lowerRoman")) return roman(n) + ".";
        if (fmt.equals("upperRoman")) return roman(n).toUpperCase() + ".";
        return n + ".";
    }

    private static final class Docx {
        Map<String, Sty> styles;
        Map<String, Map<Integer, String>> numbering;
        Map<String, int[]> counters = new HashMap<String, int[]>();
        List<String> blocks = new ArrayList<String>();
    }

    private static void collectRuns(Element parent, List<Element> out) {
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (!(n instanceof Element)) continue;
            String name = n.getNodeName();
            if (name.equals("w:r")) out.add((Element) n);
            else if (!name.equals("w:pPr") && !name.equals("w:del") && !name.equals("w:moveFrom")) collectRuns((Element) n, out);
        }
    }

    private static String altText(Element run) {
        NodeList d = run.getElementsByTagName("wp:docPr");
        String alt = "";
        if (d.getLength() > 0) {
            Element e = (Element) d.item(0);
            alt = e.getAttribute("descr");
            if (alt.isEmpty()) alt = e.getAttribute("title");
        }
        return alt.isEmpty() ? "[Image]" : "[Image: " + alt + "]";
    }

    /** Returns inline html of a paragraph. hasPageBreak[0] is set when a page break run is found. */
    private static String inlineHtml(Docx ctx, Element p, String pStyleId, boolean headingPara, boolean[] hasPageBreak) {
        StringBuilder body = new StringBuilder();
        List<Element> runs = new ArrayList<Element>();
        collectRuns(p, runs);
        for (Element run : runs) {
            Element rPr = child(run, "w:rPr");
            String rStyle = null;
            Element rs = child(rPr, "w:rStyle");
            if (rs != null) rStyle = rs.getAttribute("w:val");
            Boolean bold = flag(rPr, "w:b");
            Boolean italic = flag(rPr, "w:i");
            Boolean under = flag(rPr, "w:u");
            Boolean strike = flag(rPr, "w:strike");
            if (bold == null) bold = styleFlag(ctx.styles, rStyle, 0);
            if (italic == null) italic = styleFlag(ctx.styles, rStyle, 1);
            if (under == null) under = styleFlag(ctx.styles, rStyle, 2);
            if (strike == null) strike = styleFlag(ctx.styles, rStyle, 3);
            if (bold == null) bold = styleFlag(ctx.styles, pStyleId, 0);
            if (italic == null) italic = styleFlag(ctx.styles, pStyleId, 1);
            if (under == null) under = styleFlag(ctx.styles, pStyleId, 2);
            if (strike == null) strike = styleFlag(ctx.styles, pStyleId, 3);
            boolean legacy = false;
            Element fonts = child(rPr, "w:rFonts");
            if (fonts != null) {
                legacy = LegacyFontConverter.isLegacyFontName(fonts.getAttribute("w:ascii"))
                        || LegacyFontConverter.isLegacyFontName(fonts.getAttribute("w:hAnsi"))
                        || LegacyFontConverter.isLegacyFontName(fonts.getAttribute("w:cs"));
            }
            StringBuilder html = new StringBuilder();
            StringBuilder text = new StringBuilder();
            for (Node n = run.getFirstChild(); n != null; n = n.getNextSibling()) {
                String name = n.getNodeName();
                if (name.equals("w:t")) text.append(n.getTextContent());
                else if (name.equals("w:tab")) text.append("    ");
                else if (name.equals("w:noBreakHyphen")) text.append('-');
                else if (name.equals("w:br") || name.equals("w:cr")) {
                    String type = n instanceof Element ? ((Element) n).getAttribute("w:type") : "";
                    if (type.equals("page")) { if (hasPageBreak != null) hasPageBreak[0] = true; }
                    else text.append('\n');
                } else if (name.equals("w:drawing") || name.equals("w:pict")) {
                    flushText(html, text, legacy);
                    html.append(TextTools.escapeHtml(altText(run)));
                }
            }
            flushText(html, text, legacy);
            String out = html.toString();
            if (out.isEmpty()) continue;
            if (Boolean.TRUE.equals(bold) && !headingPara) out = "<b>" + out + "</b>";
            if (Boolean.TRUE.equals(italic)) out = "<i>" + out + "</i>";
            if (Boolean.TRUE.equals(under)) out = "<u>" + out + "</u>";
            if (Boolean.TRUE.equals(strike)) out = "<s>" + out + "</s>";
            body.append(out);
        }
        return body.toString();
    }

    private static void flushText(StringBuilder html, StringBuilder text, boolean legacy) {
        if (text.length() == 0) return;
        String t = text.toString();
        if (legacy) t = LegacyFontConverter.toUnicode(t);
        html.append(TextTools.escapeHtml(t).replace("\n", "<br>"));
        text.setLength(0);
    }

    private static String alignStyle(String jc) {
        if (jc == null) return "";
        if (jc.equals("center")) return " style=\"text-align:center;\"";
        if (jc.equals("right") || jc.equals("end")) return " style=\"text-align:end;\"";
        return "";
    }

    private static void paragraph(Docx ctx, Element p) {
        Element pPr = child(p, "w:pPr");
        String pStyleId = null;
        Element ps = child(pPr, "w:pStyle");
        if (ps != null) pStyleId = ps.getAttribute("w:val");
        int level = headingLevel(ctx.styles, pStyleId);
        Element ol = child(pPr, "w:outlineLvl");
        if (level == 0 && ol != null) {
            try { level = Math.min(6, Integer.parseInt(ol.getAttribute("w:val")) + 1); } catch (Exception ignored) {}
        }
        String jc = null;
        Element jcE = child(pPr, "w:jc");
        if (jcE != null) jc = jcE.getAttribute("w:val"); else jc = styleJc(ctx.styles, pStyleId);
        if (child(pPr, "w:pageBreakBefore") != null) ctx.blocks.add("<!--pagebreak-->");
        String prefix = "";
        Element numPr = child(pPr, "w:numPr");
        if (numPr != null) {
            Element nid = child(numPr, "w:numId");
            Element lv = child(numPr, "w:ilvl");
            String numId = nid == null ? "0" : nid.getAttribute("w:val");
            int il = 0;
            try { if (lv != null) il = Integer.parseInt(lv.getAttribute("w:val")); } catch (Exception ignored) {}
            if (!numId.equals("0")) {
                Map<Integer, String> fmts = ctx.numbering.get(numId);
                String fmt = fmts == null || fmts.get(il) == null ? "bullet" : fmts.get(il);
                int[] cnt = ctx.counters.get(numId);
                if (cnt == null) { cnt = new int[10]; ctx.counters.put(numId, cnt); }
                il = Math.min(9, il);
                cnt[il]++;
                for (int k = il + 1; k < 10; k++) cnt[k] = 0;
                StringBuilder pre = new StringBuilder();
                for (int k = 0; k < il; k++) pre.append("&#160;&#160;&#160;&#160;");
                pre.append(marker(fmt, cnt[il])).append("&#160;");
                prefix = pre.toString();
            }
        }
        boolean[] pageBreak = new boolean[1];
        String content = inlineHtml(ctx, p, pStyleId, level > 0, pageBreak);
        if (!content.replace("<br>", "").trim().isEmpty()) {
            String tag = level > 0 ? "h" + level : "p";
            ctx.blocks.add("<" + tag + alignStyle(jc) + ">" + prefix + content + "</" + tag + ">");
        }
        if (pageBreak[0]) ctx.blocks.add("<!--pagebreak-->");
    }

    private static void table(Docx ctx, Element tbl) {
        for (Node r = tbl.getFirstChild(); r != null; r = r.getNextSibling()) {
            if (!(r instanceof Element) || !r.getNodeName().equals("w:tr")) continue;
            StringBuilder row = new StringBuilder();
            for (Node c = r.getFirstChild(); c != null; c = c.getNextSibling()) {
                if (!(c instanceof Element) || !c.getNodeName().equals("w:tc")) continue;
                StringBuilder cell = new StringBuilder();
                for (Node pn = c.getFirstChild(); pn != null; pn = pn.getNextSibling()) {
                    if (pn instanceof Element && pn.getNodeName().equals("w:p")) {
                        Element pe = (Element) pn;
                        Element pPr = child(pe, "w:pPr");
                        Element ps = child(pPr, "w:pStyle");
                        String t = inlineHtml(ctx, pe, ps == null ? null : ps.getAttribute("w:val"), false, null);
                        if (!t.replace("<br>", "").trim().isEmpty()) {
                            if (cell.length() > 0) cell.append(' ');
                            cell.append(t);
                        }
                    }
                }
                if (row.length() > 0) row.append(" | ");
                row.append(cell);
            }
            if (row.toString().replace("|", "").trim().length() > 0) ctx.blocks.add("<p>" + row + "</p>");
        }
    }

    private static void walk(Docx ctx, Element container) {
        for (Node n = container.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (!(n instanceof Element)) continue;
            String name = n.getNodeName();
            if (name.equals("w:p")) paragraph(ctx, (Element) n);
            else if (name.equals("w:tbl")) table(ctx, (Element) n);
            else if (name.equals("w:sdt")) {
                Element content = child((Element) n, "w:sdtContent");
                if (content != null) walk(ctx, content);
            } else if (name.equals("w:customXml") || name.equals("w:ins")) walk(ctx, (Element) n);
        }
    }

    public static List<String> docxBlocks(File file) throws Exception {
        ZipFile zip = new ZipFile(file);
        try {
            startZip(zip);
            byte[] xml = readEntry(zip, "word/document.xml");
            if (xml == null) throw new Exception("Not a Word document");
            Docx ctx = new Docx();
            ctx.styles = readStyles(zip);
            ctx.numbering = readNumbering(zip);
            Document dom = parseXml(xml);
            NodeList bodies = dom.getElementsByTagName("w:body");
            if (bodies.getLength() > 0) walk(ctx, (Element) bodies.item(0));
            return ctx.blocks;
        } finally {
            zip.close();
        }
    }

    // ---------------------------------------------------------------- EPUB

    private static String resolve(String baseDir, String href) throws Exception {
        String h = href;
        int hash = h.indexOf('#');
        if (hash >= 0) h = h.substring(0, hash);
        try { h = URLDecoder.decode(h.replace("+", "%2B"), "UTF-8"); } catch (Exception ignored) {}
        String full = (baseDir.isEmpty() ? "" : baseDir + "/") + h;
        List<String> parts = new ArrayList<String>();
        for (String seg : full.split("/")) {
            if (seg.equals("..")) { if (!parts.isEmpty()) parts.remove(parts.size() - 1); }
            else if (!seg.equals(".") && !seg.isEmpty()) parts.add(seg);
        }
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) { if (i > 0) b.append('/'); b.append(parts.get(i)); }
        return b.toString();
    }

    /** Formatting that a CSS rule or inline style asks for. */
    static final class Fmt {
        boolean bold, italic, underline, strike;
        String align;
        void merge(Fmt o) {
            if (o == null) return;
            bold |= o.bold; italic |= o.italic; underline |= o.underline; strike |= o.strike;
            if (o.align != null) align = o.align;
        }
    }

    static Fmt parseDecl(String decl) {
        Fmt f = new Fmt();
        for (String d : decl.split(";")) {
            int c = d.indexOf(':');
            if (c < 0) continue;
            String k = d.substring(0, c).trim().toLowerCase();
            String v = d.substring(c + 1).trim().toLowerCase().replace("!important", "").trim();
            if (k.equals("font-style") && (v.equals("italic") || v.equals("oblique"))) f.italic = true;
            else if (k.equals("font-weight") && (v.equals("bold") || v.equals("bolder") || v.matches("[6-9]00"))) f.bold = true;
            else if (k.equals("text-decoration") || k.equals("text-decoration-line")) {
                if (v.contains("underline")) f.underline = true;
                if (v.contains("line-through")) f.strike = true;
            } else if (k.equals("text-align")) {
                if (v.equals("center")) f.align = "center";
                else if (v.equals("right") || v.equals("end")) f.align = "end";
            }
        }
        return f;
    }

    static Map<String, Fmt> parseCss(String css) {
        Map<String, Fmt> rules = new HashMap<String, Fmt>();
        css = css.replaceAll("(?s)/\\*.*?\\*/", "");
        Matcher m = Pattern.compile("([^{}]+)\\{([^}]*)\\}").matcher(css);
        while (m.find()) {
            Fmt f = parseDecl(m.group(2));
            if (!f.bold && !f.italic && !f.underline && !f.strike && f.align == null) continue;
            for (String sel : m.group(1).split(",")) {
                String s = sel.trim().toLowerCase();
                if (s.isEmpty() || s.contains(" ") || s.contains(">") || s.contains(":") || s.contains("#")) continue;
                if (!rules.containsKey(s)) rules.put(s, new Fmt());
                rules.get(s).merge(f);
            }
        }
        return rules;
    }

    private static final Pattern TAG = Pattern.compile("<(/?)([a-zA-Z][a-zA-Z0-9:]*)([^>]*)>");
    private static final Pattern ATTR_CLASS = Pattern.compile("(?is)\\bclass\\s*=\\s*[\"']([^\"']*)[\"']");
    private static final Pattern ATTR_STYLE = Pattern.compile("(?is)\\bstyle\\s*=\\s*[\"']([^\"']*)[\"']");
    private static final Pattern ATTR_ALIGN = Pattern.compile("(?is)\\balign\\s*=\\s*[\"']?(\\w+)");
    private static final Pattern ATTR_START = Pattern.compile("(?is)\\bstart\\s*=\\s*[\"']?(\\d+)");
    private static final java.util.Set<String> BLOCKS = new HashSet<String>(Arrays.asList(
            "p", "h1", "h2", "h3", "h4", "h5", "h6", "div", "blockquote", "pre", "dt", "dd", "figcaption", "caption"));
    private static final java.util.Set<String> DROP = new HashSet<String>(Arrays.asList(
            "html", "body", "section", "article", "header", "footer", "nav", "aside", "main", "figure", "table",
            "tbody", "thead", "tfoot", "colgroup", "col", "dl", "center", "font", "sup", "sub", "small", "big", "abbr", "a", "span", "label"));

    private static final class Open {
        String name;
        String close;
        boolean list;
        Open(String n, String c, boolean l) { name = n; close = c; list = l; }
    }

    private static String indent(int depth) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < depth; i++) b.append("&#160;&#160;&#160;&#160;");
        return b.toString();
    }

    private static Fmt lookup(Map<String, Fmt> css, String tag, String attrs) {
        Fmt f = new Fmt();
        f.merge(css.get(tag));
        Matcher c = ATTR_CLASS.matcher(attrs);
        if (c.find()) {
            for (String cls : c.group(1).trim().toLowerCase().split("\\s+")) {
                f.merge(css.get("." + cls));
                f.merge(css.get(tag + "." + cls));
            }
        }
        Matcher s = ATTR_STYLE.matcher(attrs);
        if (s.find()) f.merge(parseDecl(s.group(1)));
        Matcher a = ATTR_ALIGN.matcher(attrs);
        if (a.find()) {
            String v = a.group(1).toLowerCase();
            if (v.equals("center")) f.align = "center";
            else if (v.equals("right")) f.align = "end";
        }
        return f;
    }

    /** Rewrites messy XHTML into the small set of tags Android can show, applying CSS and keeping lists. */
    static String normalizeHtml(String body, Map<String, Fmt> css) {
        StringBuilder out = new StringBuilder(body.length());
        List<Open> stack = new ArrayList<Open>();
        List<int[]> lists = new ArrayList<int[]>(); // counter, or {-1} for bullets
        Matcher m = TAG.matcher(body);
        int last = 0;
        while (m.find()) {
            out.append(body, last, m.start());
            last = m.end();
            boolean closing = m.group(1).equals("/");
            String name = m.group(2).toLowerCase();
            String attrs = m.group(3);
            if (name.contains(":")) name = name.substring(name.indexOf(':') + 1);
            if (closing) {
                int idx = -1;
                for (int i = stack.size() - 1; i >= 0; i--) if (stack.get(i).name.equals(name)) { idx = i; break; }
                if (idx < 0) continue;
                for (int i = stack.size() - 1; i >= idx; i--) {
                    Open o = stack.remove(i);
                    out.append(o.close);
                    if (o.list && !lists.isEmpty()) lists.remove(lists.size() - 1);
                }
                continue;
            }
            boolean selfClose = attrs.trim().endsWith("/");
            if (name.equals("br")) { out.append("<br>"); continue; }
            if (name.equals("hr")) { out.append("<br>"); continue; }
            if (name.equals("img") || name.equals("meta") || name.equals("link") || name.equals("input")) continue;
            if (name.equals("ol") || name.equals("ul") || name.equals("li") || name.equals("p") || name.equals("div")
                    || name.equals("blockquote") || name.equals("tr")
                    || (name.length() == 2 && name.charAt(0) == 'h' && Character.isDigit(name.charAt(1)))) {
                // a list item's paragraph must end before a nested list or block starts
                for (int i = stack.size() - 1; i >= 0; i--) {
                    Open o = stack.get(i);
                    if (o.name.equals("li")) {
                        if (!o.close.isEmpty()) { out.append(o.close); o.close = ""; }
                        break;
                    }
                    if (BLOCKS.contains(o.name) || o.list) break;
                }
            }
            Fmt f = lookup(css, name, attrs);
            StringBuilder open = new StringBuilder();
            StringBuilder close = new StringBuilder();
            String tagOut = name;
            boolean isList = false;
            boolean pushed = true;
            if (name.equals("ol") || name.equals("ul")) {
                int start = 1;
                Matcher sm = ATTR_START.matcher(attrs);
                if (sm.find()) try { start = Integer.parseInt(sm.group(1)); } catch (Exception ignored) {}
                lists.add(name.equals("ol") ? new int[] {start - 1} : new int[] {-1});
                isList = true;
            } else if (name.equals("li")) {
                int depth = Math.max(0, lists.size() - 1);
                String mark = "\u2022";
                if (!lists.isEmpty() && lists.get(lists.size() - 1)[0] >= 0) mark = (++lists.get(lists.size() - 1)[0]) + ".";
                open.append("<p>").append(indent(depth)).append(mark).append("&#160;");
                close.append("</p>");
            } else if (name.equals("tr")) {
                open.append("<p>");
                close.append("</p>");
            } else if (name.equals("td") || name.equals("th")) {
                close.append(" | ");
            } else if (BLOCKS.contains(name)) {
                if (name.equals("dt") || name.equals("dd") || name.equals("figcaption") || name.equals("caption") || name.equals("pre")) tagOut = "p";
                open.append("<").append(tagOut);
                if (f.align != null) open.append(" style=\"text-align:").append(f.align).append(";\"");
                open.append(">");
                close.append("</").append(tagOut).append(">");
            } else if (name.equals("b") || name.equals("strong")) {
                f.bold = true;
            } else if (name.equals("i") || name.equals("em") || name.equals("cite") || name.equals("dfn") || name.equals("var")) {
                f.italic = true;
            } else if (name.equals("u") || name.equals("ins")) {
                f.underline = true;
            } else if (name.equals("s") || name.equals("strike") || name.equals("del")) {
                f.strike = true;
            } else if (!DROP.contains(name)) {
                pushed = true; // unknown tag: drop but keep balance
            }
            boolean headingTag = name.length() == 2 && name.charAt(0) == 'h' && Character.isDigit(name.charAt(1));
            StringBuilder inner = new StringBuilder();
            StringBuilder innerClose = new StringBuilder();
            if (f.bold && !headingTag) { inner.append("<b>"); innerClose.insert(0, "</b>"); }
            if (f.italic) { inner.append("<i>"); innerClose.insert(0, "</i>"); }
            if (f.underline) { inner.append("<u>"); innerClose.insert(0, "</u>"); }
            if (f.strike) { inner.append("<s>"); innerClose.insert(0, "</s>"); }
            out.append(open).append(inner);
            if (selfClose) {
                out.append(innerClose).append(close);
                if (isList && !lists.isEmpty()) lists.remove(lists.size() - 1);
            } else {
                stack.add(new Open(name, innerClose.toString() + close, isList));
            }
        }
        out.append(body, last, body.length());
        for (int i = stack.size() - 1; i >= 0; i--) out.append(stack.get(i).close);
        return out.toString();
    }

    private static final Pattern BODY = Pattern.compile("(?is)<body[^>]*>(.*)</body>");
    private static final Pattern SPLIT_AFTER = Pattern.compile("(?i)</(p|h[1-6]|blockquote|div)\\s*>");

    static List<String> htmlToBlocks(String xhtml, Map<String, Fmt> css) {
        String body = xhtml;
        Matcher m = BODY.matcher(xhtml);
        if (m.find()) body = m.group(1);
        body = body.replaceAll("(?is)<(script|style|svg|head)[^>]*>.*?</\\1\\s*>", "");
        body = body.replaceAll("(?is)<!--.*?-->", "");
        body = normalizeHtml(body, css);
        body = body.replaceAll("\\s*\\|\\s*</p>", "</p>");
        List<String> blocks = new ArrayList<String>();
        Matcher s = SPLIT_AFTER.matcher(body);
        int last = 0;
        while (s.find()) {
            addBlock(blocks, body.substring(last, s.end()));
            last = s.end();
        }
        addBlock(blocks, body.substring(last));
        return blocks;
    }

    private static void addBlock(List<String> blocks, String html) {
        String t = html.trim();
        if (t.isEmpty()) return;
        String plain = t.replaceAll("(?s)<[^>]*>", "").replace("&nbsp;", " ").replace("&#160;", " ").trim();
        if (plain.isEmpty()) return;
        blocks.add(t.startsWith("<") ? t : "<p>" + t + "</p>");
    }

    /** EPUB 3 package files often start with a plain DOCTYPE html. Remove only that simple form (no [ ] declarations, so entities stay refused). */
    static byte[] stripSimpleDoctype(byte[] data) {
        try {
            int n = Math.min(data.length, 8192);
            String head = new String(data, 0, n, Charset.forName("ISO-8859-1"));
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)<!DOCTYPE[^>\\[]*>").matcher(head);
            if (!m.find()) return data;
            if (head.toUpperCase(Locale.ROOT).contains("<!ENTITY")) return data;
            byte[] out = new byte[data.length - (m.end() - m.start())];
            System.arraycopy(data, 0, out, 0, m.start());
            System.arraycopy(data, m.end(), out, m.start(), data.length - m.end());
            return out;
        } catch (Exception e) { return data; }
    }

    public static List<String> epubBlocks(File file) throws Exception {
        ZipFile zip = new ZipFile(file);
        try {
            startZip(zip);
            byte[] container = readEntry(zip, "META-INF/container.xml");
            if (container == null) throw new Exception("Not an EPUB");
            Document cd = parseXml(stripSimpleDoctype(container));
            NodeList roots = cd.getElementsByTagName("rootfile");
            if (roots.getLength() == 0) throw new Exception("EPUB has no package file");
            String opfPath = ((Element) roots.item(0)).getAttribute("full-path");
            byte[] opfBytes = readEntry(zip, opfPath);
            if (opfBytes == null) throw new Exception("EPUB package file missing");
            Document opf = parseXml(stripSimpleDoctype(opfBytes));
            String baseDir = opfPath.contains("/") ? opfPath.substring(0, opfPath.lastIndexOf('/')) : "";
            Map<String, String> manifest = new HashMap<String, String>();
            Map<String, Fmt> css = new HashMap<String, Fmt>();
            NodeList items = opf.getElementsByTagName("item");
            for (int i = 0; i < items.getLength(); i++) {
                Element it = (Element) items.item(i);
                String href = it.getAttribute("href");
                manifest.put(it.getAttribute("id"), href);
                if (it.getAttribute("media-type").equals("text/css") || href.toLowerCase().endsWith(".css")) {
                    try {
                        byte[] data = readEntry(zip, resolve(baseDir, href));
                        if (data != null) {
                            for (Map.Entry<String, Fmt> e : parseCss(new String(data, Charset.forName("UTF-8"))).entrySet()) {
                                if (!css.containsKey(e.getKey())) css.put(e.getKey(), new Fmt());
                                css.get(e.getKey()).merge(e.getValue());
                            }
                        }
                    } catch (Exception ignored) {}
                }
            }
            NodeList spine = opf.getElementsByTagName("itemref");
            List<String> blocks = new ArrayList<String>();
            for (int i = 0; i < spine.getLength(); i++) {
                String href = manifest.get(((Element) spine.item(i)).getAttribute("idref"));
                if (href == null) continue;
                byte[] data = readEntry(zip, resolve(baseDir, href));
                if (data == null) continue;
                List<String> chapter = htmlToBlocks(new String(data, Charset.forName("UTF-8")), css);
                if (!chapter.isEmpty()) {
                    blocks.addAll(chapter);
                    blocks.add("<!--pagebreak-->"); // each chapter starts a new page
                }
            }
            return blocks;
        } finally {
            zip.close();
        }
    }
}
