package com.quicksense.reader;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;

import com.tom_roush.pdfbox.pdmodel.PDDocument;

import java.io.File;

public class PdfDoc extends DocumentHandle {
    private final PDDocument doc;
    private final PdfRenderer renderer;
    private final Object rendererLock = new Object();
    private final int pages;

    public PdfDoc(File file) throws Exception {
        PDDocument d = PDDocument.load(file);
        PdfRenderer r = null;
        try {
            r = new PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY));
        } catch (Exception e) {
            d.close();
            throw e;
        }
        doc = d;
        renderer = r;
        pages = d.getNumberOfPages();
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

    public Bitmap renderForOcr(int page) throws Exception {
        synchronized (rendererLock) {
            PdfRenderer.Page p = renderer.openPage(page);
            try {
                int scale = 2;
                Bitmap bmp = Bitmap.createBitmap(p.getWidth() * scale, p.getHeight() * scale, Bitmap.Config.ARGB_8888);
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
    }
}
