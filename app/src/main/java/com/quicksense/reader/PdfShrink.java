package com.quicksense.reader;

import android.graphics.Bitmap;

import com.tom_roush.pdfbox.cos.COSName;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation;
import com.tom_roush.pdfbox.pdmodel.PDResources;
import com.tom_roush.pdfbox.pdmodel.graphics.PDXObject;
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory;
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject;

import java.io.File;
import java.util.IdentityHashMap;
import java.util.Map;

/** Shrinks the pictures inside a PDF to the given size and quality, and writes a new copy. */
final class PdfShrink {
    private PdfShrink() {}

    /** Returns how many pictures were shrunk. The source file is never changed. */
    static int run(File src, int maxDim, float q, File out) throws Exception {
        PDDocument d = PDDocument.load(src);
        try {
            d.setAllSecurityToBeRemoved(true);
            Map<Object, PDImageXObject> replaced = new IdentityHashMap<Object, PDImageXObject>();
            int n = d.getNumberOfPages();
            int shrunk = 0;
            for (int i = 0; i < n; i++) {
                PDResources res = d.getPage(i).getResources();
                if (res == null) continue;
                for (COSName name : res.getXObjectNames()) {
                    try {
                        PDXObject x = res.getXObject(name);
                        if (!(x instanceof PDImageXObject)) continue;
                        PDImageXObject img = (PDImageXObject) x;
                        Object key = img.getCOSObject();
                        if (replaced.containsKey(key)) {
                            PDImageXObject r = replaced.get(key);
                            if (r != null) res.put(name, r);
                            continue;
                        }
                        replaced.put(key, null);
                        if (img.isStencil() || img.getSoftMask() != null || img.getWidth() * (long) img.getHeight() < 20000) continue;
                        long before = img.getCOSObject().getLength();
                        Bitmap bmp = img.getImage();
                        if (bmp == null) continue;
                        int w = bmp.getWidth();
                        int h = bmp.getHeight();
                        if (Math.max(w, h) > maxDim) {
                            float s = maxDim / (float) Math.max(w, h);
                            Bitmap sc = Bitmap.createScaledBitmap(bmp, Math.max(1, Math.round(w * s)), Math.max(1, Math.round(h * s)), true);
                            bmp.recycle();
                            bmp = sc;
                        }
                        PDImageXObject ni = JPEGFactory.createFromImage(d, bmp, q);
                        bmp.recycle();
                        long after = ni.getCOSObject().getLength();
                        if (after > 0 && after < before * 0.95) {
                            res.put(name, ni);
                            replaced.put(key, ni);
                            shrunk++;
                        }
                    } catch (Throwable e) {
                        // leave this picture as it is
                    }
                }
            }
            PDDocumentInformation old = d.getDocumentInformation();
            PDDocumentInformation clean = new PDDocumentInformation();
            if (old != null && old.getTitle() != null) clean.setTitle(old.getTitle());
            d.setDocumentInformation(clean);
            try { d.getDocumentCatalog().setMetadata(null); } catch (Throwable e) { /* ignore */ }
            d.save(out);
            return shrunk;
        } finally {
            d.close();
        }
    }
}
