package com.quicksense.reader;

import android.graphics.Bitmap;
import android.net.Uri;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.LuminanceSource;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.GlobalHistogramBinarizer;
import com.google.zxing.common.HybridBinarizer;

import java.util.EnumMap;
import java.util.Map;

/** Reads QR codes and barcodes in a picture on the device, and says what they hold. Opens and pays nothing. */
final class QrReader {
    private QrReader() {}

    private static Result tryDecode(Bitmap bmp) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        int[] px = new int[w * h];
        bmp.getPixels(px, 0, w, 0, 0, w, h);
        LuminanceSource src = new RGBLuminanceSource(w, h, px);
        Map<DecodeHintType, Object> hints = new EnumMap<DecodeHintType, Object>(DecodeHintType.class);
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        MultiFormatReader reader = new MultiFormatReader();
        reader.setHints(hints);
        LuminanceSource[] sources = {src, src.invert()};
        for (LuminanceSource s : sources) {
            try { return reader.decodeWithState(new BinaryBitmap(new HybridBinarizer(s))); } catch (Exception ignored) {}
            try { return reader.decodeWithState(new BinaryBitmap(new GlobalHistogramBinarizer(s))); } catch (Exception ignored) {}
        }
        return null;
    }

    /** The raw text of the first code in the picture, or null. */
    static String rawText(Bitmap bmp) {
        Result r = null;
        try {
            r = tryDecode(bmp);
            if (r == null) {
                int max = Math.max(bmp.getWidth(), bmp.getHeight());
                float[] scales = max > 1200 ? new float[] {0.5f, 0.3f} : new float[] {2f};
                for (float sc : scales) {
                    if (r != null) break;
                    Bitmap s = Bitmap.createScaledBitmap(bmp, Math.max(50, Math.round(bmp.getWidth() * sc)),
                            Math.max(50, Math.round(bmp.getHeight() * sc)), true);
                    r = tryDecode(s);
                    s.recycle();
                }
            }
        } catch (Throwable ignored) {
        }
        return r == null || r.getText() == null ? null : r.getText();
    }

    /** A sentence describing the code, or null when there is none. */
    static String describe(Bitmap bmp) {
        Result r = null;
        try {
            r = tryDecode(bmp);
            if (r == null) {
                int max = Math.max(bmp.getWidth(), bmp.getHeight());
                float[] scales = max > 1200 ? new float[] {0.5f, 0.3f} : new float[] {2f};
                for (float sc : scales) {
                    if (r != null) break;
                    Bitmap s = Bitmap.createScaledBitmap(bmp, Math.max(50, Math.round(bmp.getWidth() * sc)),
                            Math.max(50, Math.round(bmp.getHeight() * sc)), true);
                    r = tryDecode(s);
                    s.recycle();
                }
            }
        } catch (Throwable ignored) {
        }
        if (r == null) return null;
        String t = r.getText() == null ? "" : r.getText().trim();
        boolean qr = r.getBarcodeFormat() == BarcodeFormat.QR_CODE;
        String kind = qr ? "QR code" : "Barcode (" + r.getBarcodeFormat().toString().replace('_', ' ').toLowerCase() + ")";
        if (t.toLowerCase().startsWith("upi://")) {
            Uri u = Uri.parse(t);
            StringBuilder sb = new StringBuilder("UPI payment QR code found. ");
            String pn = u.getQueryParameter("pn");
            String pa = u.getQueryParameter("pa");
            String am = u.getQueryParameter("am");
            String tn = u.getQueryParameter("tn");
            if (pn != null && !pn.isEmpty()) sb.append("Payee name: ").append(pn).append(". ");
            if (pa != null && !pa.isEmpty()) sb.append("UPI ID: ").append(pa).append(". ");
            if (am != null && !am.isEmpty()) sb.append("Amount: ").append(am).append(" rupees. ");
            if (tn != null && !tn.isEmpty()) sb.append("Note: ").append(tn).append(". ");
            sb.append("Nothing was opened or paid.");
            return sb.toString();
        }
        if (t.toLowerCase().startsWith("http://") || t.toLowerCase().startsWith("https://")) {
            return kind + " found. It holds a web link: " + t + ". The link was not opened.";
        }
        return kind + " found: " + t;
    }
}
