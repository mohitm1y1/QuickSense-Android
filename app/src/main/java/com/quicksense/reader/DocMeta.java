package com.quicksense.reader;

import com.tom_roush.pdfbox.pdmodel.PDDocument;

import java.io.File;
import java.io.InputStream;
import java.util.Enumeration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Display name helpers: decoding odd names, spotting useless names, and the document's own title. */
public final class DocMeta {
    private DocMeta() {}

    public static String decode(String name) {
        if (name == null) return null;
        String n = name;
        if (n.contains("%")) {
            try { n = java.net.URLDecoder.decode(n.replace("+", "%2B"), "UTF-8"); } catch (Exception ignored) {}
        }
        int slash = Math.max(n.lastIndexOf('/'), n.lastIndexOf('\\'));
        if (slash >= 0) n = n.substring(slash + 1);
        return n.trim();
    }

    /** Removes the document extension from the end of a name, and keeps removing it while another one is left (so a name like a.txt.epub becomes a). */
    public static String stripExt(String name, String ext) {
        if (name == null) return "";
        String cur = name;
        for (int guard = 0; guard < 6; guard++) {
            String low = cur.toLowerCase();
            String next = cur;
            if (ext != null && low.endsWith("." + ext) && cur.length() > ext.length() + 1) next = cur.substring(0, cur.length() - ext.length() - 1);
            else {
                int dot = cur.lastIndexOf('.');
                if (dot > 0 && cur.length() - dot <= 6) {
                    String e = low.substring(dot + 1);
                    if (e.equals("pdf") || e.equals("docx") || e.equals("epub") || e.equals("txt") || e.equals("doc") || e.equals("rtf")) next = cur.substring(0, dot);
                }
            }
            if (next.equals(cur)) break;
            cur = next;
        }
        return cur;
    }

    /** True for names that carry no real title: only digits, hex, dashes and underscores, or provider ids. */
    public static boolean junk(String base) {
        if (base == null) return true;
        String b = base.trim();
        if (b.isEmpty()) return true;
        if (b.matches("(?i)(msf|raw|document|primary|image|video|audio):?\\d*")) return true;
        if (b.matches("[\\p{N}_\\-\\s.]*")) return true;
        if (b.matches("(?i)[0-9a-f_\\-]{16,}")) return true;
        return false;
    }

    private static String clean(String t) {
        if (t == null) return null;
        t = t.replaceAll("<[^>]*>", "").replace("&amp;", "&").replace("&#160;", " ").trim();
        if (t.isEmpty() || t.length() > 150) return null;
        if (t.toLowerCase().matches("untitled.*|microsoft word.*|document\\d*")) return null;
        return t;
    }

    /** The document's own title from its metadata, or null. */
    public static String metaTitle(File f, String type) {
        try {
            if ("pdf".equals(type)) {
                PDDocument d = PDDocument.load(f);
                try {
                    return clean(d.getDocumentInformation().getTitle());
                } finally {
                    d.close();
                }
            }
            if ("docx".equals(type)) {
                String x = zipText(f, "docProps/core.xml");
                if (x != null) {
                    Matcher m = Pattern.compile("(?s)<dc:title[^>]*>(.*?)</dc:title>").matcher(x);
                    if (m.find()) return clean(m.group(1));
                }
            }
            if ("epub".equals(type)) {
                ZipFile z = new ZipFile(f);
                try {
                    Enumeration<? extends ZipEntry> en = z.entries();
                    while (en.hasMoreElements()) {
                        ZipEntry e = en.nextElement();
                        if (e.getName().toLowerCase().endsWith(".opf")) {
                            String x = readAll(z.getInputStream(e));
                            Matcher m = Pattern.compile("(?s)<dc:title[^>]*>(.*?)</dc:title>").matcher(x);
                            if (m.find()) return clean(m.group(1));
                        }
                    }
                } finally {
                    z.close();
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** A readable name for a file whose own name is only an id: the document title, else its first line of text (docx, txt, epub), else null. */
    public static String betterTitle(File f, String type) {
        String t = metaTitle(f, type);
        if (t != null) return t;
        try {
            String line = null;
            if ("docx".equals(type)) {
                String x = zipText(f, "word/document.xml");
                if (x != null) {
                    Matcher pm = Pattern.compile("(?s)<w:p[ >].*?</w:p>").matcher(x);
                    int guard = 0;
                    while (pm.find() && guard++ < 60) {
                        StringBuilder sb = new StringBuilder();
                        Matcher tm = Pattern.compile("(?s)<w:t[^>]*>(.*?)</w:t>").matcher(pm.group());
                        while (tm.find()) sb.append(tm.group(1));
                        String c = sb.toString().replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").trim();
                        if (!c.isEmpty()) { line = c; break; }
                    }
                }
            } else if ("txt".equals(type)) {
                java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(new java.io.FileInputStream(f), "UTF-8"));
                try {
                    String l;
                    int guard = 0;
                    while ((l = r.readLine()) != null && guard++ < 40) { l = l.trim(); if (!l.isEmpty()) { line = l; break; } }
                } finally { r.close(); }
            }
            if (line != null) {
                line = line.replaceAll("\\s+", " ").trim();
                if (line.length() > 70) line = line.substring(0, 70).trim();
                line = line.replaceAll("[\\\\/:*?\"<>|]", " ").trim();
                if (!line.isEmpty()) return line;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** Keeps the app's file name unless it is only an id; then uses the document's own title and the real extension. */
    public static String realName(String name, File copy, String type) {
        String base = stripExt(name, type);
        if (!junk(base)) return name;
        String t = betterTitle(copy, type);
        return t != null ? t + "." + type : name;
    }

    private static String zipText(File f, String entry) throws Exception {
        ZipFile z = new ZipFile(f);
        try {
            ZipEntry e = z.getEntry(entry);
            return e == null ? null : readAll(z.getInputStream(e));
        } finally {
            z.close();
        }
    }

    private static String readAll(InputStream in) throws Exception {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        byte[] b = new byte[8192];
        int n;
        while ((n = in.read(b)) > 0) o.write(b, 0, n);
        in.close();
        return o.toString("UTF-8");
    }

    /** {created, modified} from the document's own metadata, or "Not available". */
    public static String[] dates(File f, String type) {
        String c = "Not available", m = "Not available";
        try {
            if ("pdf".equals(type)) {
                PDDocument d = PDDocument.load(f);
                try {
                    java.util.Calendar a = d.getDocumentInformation().getCreationDate();
                    java.util.Calendar b = d.getDocumentInformation().getModificationDate();
                    if (a != null) c = fmt(a.getTime());
                    if (b != null) m = fmt(b.getTime());
                } finally {
                    d.close();
                }
            } else if ("docx".equals(type)) {
                ZipFile z = new ZipFile(f);
                try {
                    ZipEntry e = z.getEntry("docProps/core.xml");
                    if (e != null && e.getSize() < 1000000) {
                        String x = new String(readBytes(z.getInputStream(e)), "UTF-8");
                        String a = tag(x, "dcterms:created"), b = tag(x, "dcterms:modified");
                        if (a != null) c = iso(a);
                        if (b != null) m = iso(b);
                    }
                } finally {
                    z.close();
                }
            } else if ("epub".equals(type)) {
                ZipFile z = new ZipFile(f);
                try {
                    ZipEntry ce = z.getEntry("META-INF/container.xml");
                    if (ce != null) {
                        String cx = new String(readBytes(z.getInputStream(ce)), "UTF-8");
                        Matcher mm = Pattern.compile("full-path=\"([^\"]+)\"").matcher(cx);
                        if (mm.find()) {
                            ZipEntry oe = z.getEntry(mm.group(1));
                            if (oe != null && oe.getSize() < 2000000) {
                                String ox = new String(readBytes(z.getInputStream(oe)), "UTF-8");
                                String a = tag(ox, "dc:date");
                                if (a != null) c = iso(a);
                            }
                        }
                    }
                } finally {
                    z.close();
                }
            }
        } catch (Throwable ignored) {
        }
        return new String[] {c, m};
    }

    private static byte[] readBytes(InputStream in) throws Exception {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        try { while ((n = in.read(buf)) > 0) o.write(buf, 0, n); } finally { in.close(); }
        return o.toByteArray();
    }

    private static String tag(String xml, String name) {
        Matcher m = Pattern.compile("<" + Pattern.quote(name) + "[^>]*>([^<]+)</" + Pattern.quote(name) + ">").matcher(xml);
        return m.find() ? m.group(1).trim() : null;
    }

    private static String fmt(java.util.Date d) {
        return java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(d);
    }

    private static String iso(String s) {
        String[] pats = {"yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd"};
        for (String p : pats) {
            try {
                java.text.SimpleDateFormat f = new java.text.SimpleDateFormat(p, java.util.Locale.US);
                if (p.endsWith("'Z'")) f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
                return fmt(f.parse(s));
            } catch (Exception ignored) {
            }
        }
        return s;
    }
}
