package com.quicksense.reader;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * A PowerPoint deck read as pages, one page per slide.
 *
 * A .pptx is a zip: the order of the slides is in the presentation part, each slide's text is in its
 * own part, and a slide's own sounds are named in that slide's relationship part. Nothing is unpacked
 * in advance: the deck is opened as a zip, one entry is read at a time, and only the current slide's
 * sound is copied out, to a cache file that is deleted when the deck is closed.
 *
 * What this reads is the text of each slide and its sound. Animations, transitions, pictures and
 * video are not rendered; a slide with a video says so in its own text.
 */
final class PptxDoc extends DocumentHandle {
    private static final Pattern SLIDE_ID = Pattern.compile("<p:sldId\\b[^>]*r:id=\"([^\"]+)\"");
    private static final Pattern REL = Pattern.compile("<Relationship\\b[^>]*>");
    private static final Pattern ATTR_ID = Pattern.compile("Id=\"([^\"]+)\"");
    private static final Pattern ATTR_TARGET = Pattern.compile("Target=\"([^\"]+)\"");
    private static final Pattern ATTR_TYPE = Pattern.compile("Type=\"([^\"]+)\"");
    /** The element a slide uses to name its own sound, however PowerPoint wrote the namespace. */
    private static final Pattern AUDIO_LINK =
            Pattern.compile("<(?:[A-Za-z0-9]+:)?audioFile\\b[^>]*(?:r:link|r:embed)=\"([^\"]+)\"");
    private static final String[] AUDIO_EXT = {
            "wav", "mp3", "m4a", "m4b", "aac", "wma", "ogg", "oga", "opus", "flac", "aif", "aiff", "mp2", "amr"};
    private static final Pattern PARA = Pattern.compile("<a:p\\b[^>]*>(.*?)</a:p>", Pattern.DOTALL);
    private static final Pattern RUN = Pattern.compile("<a:t\\b[^>]*>(.*?)</a:t>", Pattern.DOTALL);

    private final File file;
    private final ZipFile zip;
    private final File cache;
    private final String tag;
    private final List<String> slides = new ArrayList<String>();
    /** Slide part name to the media entry that slide plays, when it has one. */
    private final Map<String, String> sounds = new HashMap<String, String>();

    PptxDoc(Context c, File f) throws Exception {
        file = f;
        zip = new ZipFile(f);
        cache = new File(c.getCacheDir(), "pptx");
        if (!cache.exists()) cache.mkdirs();
        tag = Integer.toHexString(f.getAbsolutePath().hashCode());
        readOrder();
        findSounds();
    }

    private void readOrder() throws Exception {
        String pres = readEntry("ppt/presentation.xml", 8 * 1024 * 1024);
        if (pres == null) throw new Exception("This PowerPoint file has no slides in it.");
        Map<String, String> rels = relationships(readEntry("ppt/_rels/presentation.xml.rels", 1024 * 1024));
        Matcher m = SLIDE_ID.matcher(pres);
        while (m.find()) {
            String target = rels.get(m.group(1));
            if (target == null) continue;
            slides.add(partPath("ppt/", target));
        }
        if (slides.isEmpty()) throw new Exception("This PowerPoint file has no slides in it.");
    }

    /**
     * Each slide's own sound. PowerPoint attaches it in more than one way: sometimes the relationship
     * is typed as audio, sometimes as Microsoft's media type, and the audioFile link often sits inside
     * a p:pic whose picture is only a placeholder icon. So the type string is not trusted on its own:
     * a relationship counts as the slide's sound when it points at a part that is audio, by extension
     * or by its first bytes, and a relationship the slide itself names is tried first.
     */
    private void findSounds() {
        for (String slide : slides) {
            String relPath = relsPathFor(slide);
            if (relPath == null) continue;
            String relsXml;
            try { relsXml = readEntry(relPath, 1024 * 1024); } catch (Exception e) { continue; }
            if (relsXml == null) continue;
            String slideXml;
            try { slideXml = readEntry(slide, 8 * 1024 * 1024); } catch (Exception e) { slideXml = null; }

            Map<String, String> targets = relationships(relsXml);
            Map<String, String> types = relationshipTypes(relsXml);

            // 1. The part the slide itself points at with an audioFile element.
            String found = null;
            if (slideXml != null) {
                Matcher m = AUDIO_LINK.matcher(slideXml);
                while (m.find() && found == null) {
                    String target = targets.get(m.group(1));
                    if (target != null && isAudioPart(partPath("ppt/slides/", target))) found = target;
                }
            }
            // 2. A relationship typed as audio.
            if (found == null) {
                for (Map.Entry<String, String> e : targets.entrySet()) {
                    String type = types.get(e.getKey());
                    if (type == null || !type.contains("/audio")) continue;
                    if (isAudioPart(partPath("ppt/slides/", e.getValue()))) { found = e.getValue(); break; }
                }
            }
            // 3. A media relationship that lands on a part which is audio, whatever the type says.
            if (found == null) {
                for (Map.Entry<String, String> e : targets.entrySet()) {
                    String type = types.get(e.getKey());
                    if (type == null || !(type.contains("/media") || type.contains("/audio"))) continue;
                    if (isAudioPart(partPath("ppt/slides/", e.getValue()))) { found = e.getValue(); break; }
                }
            }
            if (found != null) sounds.put(slide, partPath("ppt/slides/", found));
        }
    }

    /** True when a zip entry is a sound file: by its extension, or by the first bytes of the part. */
    private boolean isAudioPart(String entry) {
        if (entry == null) return false;
        String lower = entry.toLowerCase(java.util.Locale.US);
        for (String ext : AUDIO_EXT) {
            if (lower.endsWith("." + ext)) return true;
        }
        return audioHeader(entry);
    }

    /** Reads the start of a part and asks what it is, for media parts named without a useful extension. */
    private boolean audioHeader(String entry) {
        ZipEntry e = zip.getEntry(entry);
        if (e == null) return false;
        InputStream in = null;
        try {
            in = zip.getInputStream(e);
            byte[] h = new byte[16];
            int n = in.read(h);
            if (n < 4) return false;
            String four = new String(h, 0, 4, "ISO-8859-1");
            if (four.equals("RIFF")) return n >= 12 && new String(h, 8, 4, "ISO-8859-1").equals("WAVE");
            if (four.equals("fLaC") || four.equals("OggS")) return true;
            if (four.equals("ID3")) return true;
            if ((h[0] & 0xFF) == 0xFF && (h[1] & 0xE0) == 0xE0) return true;   // mp3 frame sync
            if ((h[0] & 0xFF) == 0x30 && (h[1] & 0xFF) == 0x26
                    && (h[2] & 0xFF) == 0xB2 && (h[3] & 0xFF) == 0x75) return true;   // wma
            if (n >= 12 && four.equals("ftyp")) {
                String brand = new String(h, 8, 4, "ISO-8859-1");
                return brand.startsWith("M4A") || brand.startsWith("M4B");
            }
            return false;
        } catch (Exception e2) {
            return false;
        } finally {
            try { if (in != null) in.close(); } catch (Exception ignored) { }
        }
    }

    /** rId to relationship type, from a relationship part. */
    private static Map<String, String> relationshipTypes(String xml) {
        Map<String, String> out = new HashMap<String, String>();
        if (xml == null) return out;
        Matcher m = REL.matcher(xml);
        while (m.find()) {
            String tag = m.group();
            Matcher id = ATTR_ID.matcher(tag);
            Matcher type = ATTR_TYPE.matcher(tag);
            if (id.find() && type.find()) out.put(id.group(1), type.group(1));
        }
        return out;
    }

    @Override public int pageCount() { return slides.size(); }
    @Override public boolean isPdf() { return false; }

    @Override
    public PageContent load(int page) throws Exception {
        PageContent pc = new PageContent();
        if (page < 0 || page >= slides.size()) return pc;
        String slide = slides.get(page);
        String xml = readEntry(slide, 8 * 1024 * 1024);
        if (xml == null) { pc.plain = "This slide could not be read."; return pc; }

        List<String> paragraphs = new ArrayList<String>();
        Matcher p = PARA.matcher(xml);
        while (p.find()) {
            String inner = p.group(1);
            StringBuilder line = new StringBuilder();
            Matcher r = RUN.matcher(inner);
            while (r.find()) line.append(decode(r.group(1)));
            String text = line.toString().trim();
            if (!text.isEmpty()) paragraphs.add(text);
        }
        if (xml.contains("<a:videoFile") || xml.contains("<p:video")) {
            paragraphs.add("This slide has a video. Videos are not played here.");
        }
        if (paragraphs.isEmpty()) paragraphs.add("This slide has no text.");

        StringBuilder plain = new StringBuilder();
        StringBuilder html = new StringBuilder();
        List<String> items = new ArrayList<String>();
        for (int i = 0; i < paragraphs.size(); i++) {
            String text = paragraphs.get(i);
            if (i == 0) {
                // The first line of a slide is its title, and a screen reader can jump to it.
                html.append("<h2>").append(escape(text)).append("</h2>");
                items.add("<h2>" + escape(text) + "</h2>");
            } else {
                html.append("<p>").append(escape(text)).append("</p>");
                items.add("<p>" + escape(text) + "</p>");
            }
            if (plain.length() > 0) plain.append("\n\n");
            plain.append(text);
        }
        pc.plain = plain.toString();
        pc.html = html.toString();
        pc.readerHtml = html.toString();
        pc.items = items;

        String media = sounds.get(slide);
        if (media != null) {
            File out = soundFile(page, media);
            if (out != null && out.length() > 0) {
                pc.slideSound = true;
                pc.slideSoundFile = out;
            }
        }
        return pc;
    }

    /** Copies this slide's sound out of the deck once, and reuses it after that. */
    private File soundFile(int page, String entry) {
        String lower = entry.toLowerCase(java.util.Locale.US);
        String ext = "bin";
        for (String one : AUDIO_EXT) {
            if (lower.endsWith("." + one)) { ext = one; break; }
        }
        File out = new File(cache, tag + "-" + page + "." + ext);
        if (out.exists() && out.length() > 0) return out;
        try {
            InputStream in = zip.getInputStream(zip.getEntry(entry));
            if (in == null) return null;
            FileOutputStream os = new FileOutputStream(out);
            try {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            } finally { os.close(); in.close(); }
            return out.length() > 0 ? out : null;
        } catch (Exception e) {
            out.delete();
            return null;
        }
    }

    /** The relationship part that belongs to a slide part. */
    private static String relsPathFor(String slide) {
        int slash = slide.lastIndexOf('/');
        if (slash < 0) return null;
        return slide.substring(0, slash) + "/_rels/" + slide.substring(slash + 1) + ".rels";
    }

    /** rId to target, from a relationship part. */
    private static Map<String, String> relationships(String xml) {
        Map<String, String> out = new HashMap<String, String>();
        if (xml == null) return out;
        Matcher m = REL.matcher(xml);
        while (m.find()) {
            String tag = m.group();
            Matcher id = ATTR_ID.matcher(tag);
            Matcher target = ATTR_TARGET.matcher(tag);
            if (id.find() && target.find()) out.put(id.group(1), target.group(1));
        }
        return out;
    }

    /** Turns a relationship target into a zip entry name. */
    private static String partPath(String base, String target) {
        if (target == null) return null;
        if (target.startsWith("/")) return target.substring(1);
        String path = base + target;
        while (path.contains("/../")) {
            int at = path.indexOf("/../");
            int prev = path.lastIndexOf('/', at - 1);
            path = prev < 0 ? path.substring(at + 4) : path.substring(0, prev + 1) + path.substring(at + 4);
        }
        return path;
    }

    private String readEntry(String name, int cap) throws Exception {
        ZipEntry e = zip.getEntry(name);
        if (e == null) return null;
        InputStream in = zip.getInputStream(e);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            int n, total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > cap) break;
                out.write(buf, 0, n);
            }
            return new String(out.toByteArray(), "UTF-8");
        } finally {
            in.close();
        }
    }

    private static String decode(String s) {
        return s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&apos;", "'").replace("&amp;", "&");
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    @Override
    public void close() {
        try { zip.close(); } catch (Exception ignored) { }
        File[] all = cache.listFiles();
        if (all == null) return;
        for (File f : all) if (f.getName().startsWith(tag + "-")) f.delete();
    }
}
