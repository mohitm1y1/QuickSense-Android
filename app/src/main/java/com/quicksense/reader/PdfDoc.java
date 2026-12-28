package com.quicksense.reader;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;
import android.util.Log;

import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.rendering.PDFRenderer;

import java.io.File;

public class PdfDoc extends DocumentHandle {
    private final PDDocument doc;
    private final PdfRenderer renderer;
    private final Object rendererLock = new Object();
    private final int pages;
    private final File unlockedCopy;

    public PdfDoc(File file) throws Exception {
        this(file, null, null);
    }

    /**
     * Opens a PDF. A locked PDF needs its password. The system page renderer cannot open a locked
     * file, so its pages are drawn from a temporary unlocked copy, which is deleted when the book closes.
     * Each step reports its own failure, so a wrong password is never confused with a later problem.
     */
    public PdfDoc(File file, String password, File workDir) throws Exception {
        PDDocument d = PDDocument.load(file, password == null ? "" : password);
        File copy = null;
        try {
            File renderFile = file;
            if (d.isEncrypted()) {
                if (workDir == null) throw new Exception("This PDF is locked with a password.");
                cleanOldCopies(workDir);
                copy = new File(workDir, "unlocked-" + System.nanoTime() + ".pdf");
                d.setAllSecurityToBeRemoved(true);
                try {
                    d.save(copy);
                } catch (Throwable e) {
                    throw new Exception("The unlocked copy could not be written (" + brief(e) + ").");
                }
                if (!copy.exists() || copy.length() == 0) throw new Exception("The unlocked copy was empty.");
                try {
                    PDDocument check = PDDocument.load(copy);
                    int n = check.getNumberOfPages();
                    check.close();
                    if (n != d.getNumberOfPages()) {
                        throw new Exception("The unlocked copy had " + n + " pages instead of " + d.getNumberOfPages() + ".");
                    }
                } catch (Throwable e) {
                    throw new Exception("The unlocked copy could not be read back (" + brief(e) + ").");
                }
                renderFile = copy;
            }
            PdfRenderer r;
            try {
                r = new PdfRenderer(ParcelFileDescriptor.open(renderFile, ParcelFileDescriptor.MODE_READ_ONLY));
            } catch (Throwable e) {
                throw new Exception("The page renderer could not open it (" + brief(e) + ").");
            }
            doc = d;
            renderer = r;
            unlockedCopy = copy;
            pages = d.getNumberOfPages();
        } catch (Exception e) {
            try { d.close(); } catch (Exception ignored) {}
            if (copy != null) { try { copy.delete(); } catch (Exception ignored) {} }
            throw e;
        }
    }

    /** One short line for the screen: the class and its message. */
    private static String brief(Throwable e) {
        String m = e.getMessage();
        String c = e.getClass().getSimpleName();
        if (m == null || m.trim().isEmpty()) return c;
        if (m.length() > 120) m = m.substring(0, 120);
        return c + ": " + m;
    }

    /** Leftover unlocked copies from a crash or a killed process are removed. */
    private static void cleanOldCopies(File dir) {
        try {
            File[] list = dir.listFiles();
            if (list == null) return;
            long old = System.currentTimeMillis() - 3600000L;
            for (File f : list) {
                if (f.getName().startsWith("unlocked-") && f.getName().endsWith(".pdf") && f.lastModified() < old) {
                    try { f.delete(); } catch (Exception ignored) {}
                }
            }
        } catch (Exception ignored) {}
    }

    @Override public int pageCount() { return pages; }
    @Override public boolean isPdf() { return true; }

    @Override
    public PageContent load(int page) throws Exception {
        PageContent pc = new PageContent();
        PdfPageExtractor.Result r = PdfPageExtractor.extract(doc, page);
        pc.plain = r.text;
        pc.convertedLegacy = r.convertedLegacy;
        pc.needsOcr = r.needsOcr;
        return pc;
    }

    @Override
    public Bitmap render(int page, int widthPx) throws Exception {
        Bitmap drawn = renderWithSystem(page, widthPx);
        if (drawn != null && !looksBlank(drawn)) return drawn;
        if (drawn != null) drawn.recycle();
        Bitmap other = renderWithPdfBox(page, widthPx);
        if (other != null) return other;
        // Nothing could draw this page: a white sheet is better than a crash.
        Bitmap empty = Bitmap.createBitmap(Math.max(1, widthPx), Math.max(1, widthPx), Bitmap.Config.ARGB_8888);
        empty.eraseColor(Color.WHITE);
        return empty;
    }

    private Bitmap renderWithSystem(int page, int widthPx) throws Exception {
        synchronized (rendererLock) {
            PdfRenderer.Page p = renderer.openPage(page);
            try {
                float scale = widthPx / (float) p.getWidth();
                int h = Math.max(1, Math.round(p.getHeight() * scale));
                Bitmap bmp = Bitmap.createBitmap(widthPx, h, Bitmap.Config.ARGB_8888);
                bmp.eraseColor(Color.WHITE);
                p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                return bmp;
            } finally {
                p.close();
            }
        }
    }

    /**
     * True when the page came out with almost nothing on it. A scanned page that renders blank is no
     * use to the text reader, and saying "no text" about a blank picture is a lie: the picture is the
     * problem, not the text.
     */
    public static boolean looksBlank(Bitmap b) {
        if (b == null || b.getWidth() <= 0 || b.getHeight() <= 0) return true;
        int w = b.getWidth(), h = b.getHeight();
        int stepX = Math.max(1, w / 120), stepY = Math.max(1, h / 120);
        int ink = 0, seen = 0;
        for (int y = 0; y < h; y += stepY) {
            for (int x = 0; x < w; x += stepX) {
                int px = b.getPixel(x, y);
                if (Color.red(px) + Color.green(px) + Color.blue(px) < 3 * 200) ink++;
                seen++;
            }
        }
        return seen == 0 || ink * 2000 < seen;
    }

    /**
     * Draws a page with Android's own renderer, and with PDFBox when that comes back empty or fails.
     * A scan in a format the system renderer cannot decode (JBIG2, for one) often draws with the
     * other one, so the second try is not a formality.
     */
    public Bitmap renderAny(int page, int widthPx, boolean forOcr) {
        Bitmap first = null;
        try { first = forOcr ? renderForOcr(page) : renderWithSystem(page, widthPx); } catch (Throwable e) { first = null; }
        if (first != null && !looksBlank(first)) return first;
        if (first != null) first.recycle();
        Log.e("QuickSense", "page " + (page + 1) + " came out blank or failed; trying PDFBox");
        Bitmap second = renderWithPdfBox(page, forOcr ? 2200 : widthPx);
        if (second != null && !looksBlank(second)) return second;
        if (second != null) second.recycle();
        return null;
    }

    /** The other renderer's drawing of a page, for when the first one drew something unreadable. */
    public Bitmap renderOther(int page, int widthPx, boolean forOcr) {
        Bitmap b = renderWithPdfBox(page, forOcr ? 2200 : widthPx);
        if (b != null && !looksBlank(b)) return b;
        if (b != null) b.recycle();
        return null;
    }

    /** The second renderer. It decodes some scans the system one cannot, and the other way round. */
    private Bitmap renderWithPdfBox(int page, int widthPx) {
        synchronized (rendererLock) {
            try {
                float wPt = doc.getPage(page).getCropBox().getWidth();
                if (wPt <= 0) wPt = 595f;
                float scale = Math.max(0.4f, widthPx / wPt);
                return new PDFRenderer(doc).renderImage(page, scale);
            } catch (Throwable e) {
                Log.e("QuickSense", "PDFBox page render failed: " + e.getClass().getSimpleName());
                return null;
            }
        }
    }

    public Bitmap renderForOcr(int page) throws Exception {
        synchronized (rendererLock) {
            PdfRenderer.Page p = renderer.openPage(page);
            try {
                // Scans need more than screen resolution before the text reader can make out the letters.
                int pw = Math.max(1, p.getWidth()), ph = Math.max(1, p.getHeight());
                int scale = Math.max(2, (int) Math.ceil(2000f / pw));
                while (scale > 2 && (long) (pw * scale) * (ph * scale) > 20000000L) scale--;
                Bitmap bmp = Bitmap.createBitmap(pw * scale, ph * scale, Bitmap.Config.ARGB_8888);
                bmp.eraseColor(Color.WHITE);
                p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT);
                return bmp;
            } finally {
                p.close();
            }
        }
    }

    @Override
    public void close() {
        synchronized (rendererLock) {
            try { renderer.close(); } catch (Exception ignored) {}
        }
        try { doc.close(); } catch (Exception ignored) {}
        if (unlockedCopy != null) { try { unlockedCopy.delete(); } catch (Exception ignored) {} }
    }
}
