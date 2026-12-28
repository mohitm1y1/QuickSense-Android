package com.quicksense.reader;

import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions;
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions;

/**
 * Reads a picture with both text models and keeps the better reading, so nobody has to say which
 * language a page is in. One model covers Hindi and English, the other Japanese; the reading with
 * more letters wins, and when both find about the same, the more confident one wins.
 */
final class OcrReader {

    interface Callback { void onText(Text text); }

    private final TextRecognizer hindiEnglish;
    private final TextRecognizer japanese;
    private final Handler main = new Handler(Looper.getMainLooper());

    OcrReader() {
        hindiEnglish = TextRecognition.getClient(new DevanagariTextRecognizerOptions.Builder().build());
        japanese = TextRecognition.getClient(new JapaneseTextRecognizerOptions.Builder().build());
    }

    /** Both readings, kept whole so callers can still use lines and confidence. Null when neither model answered. */
    Text readText(InputImage img) {
        Text a = null, b = null;
        try { a = Tasks.await(hindiEnglish.process(img)); } catch (Throwable ignored) {}
        try { b = Tasks.await(japanese.process(img)); } catch (Throwable ignored) {}
        if (a == null && b == null) return null;
        return better(a, b) ? a : b;
    }

    /** Blocking, so call it from a worker thread. */
    Text readText(Bitmap bmp) { return readText(InputImage.fromBitmap(bmp, 0)); }

    /** Reads off the main thread and hands the better reading back on the main thread. */
    void readTextAsync(final InputImage img, final Callback cb) {
        new Thread(new Runnable() {
            @Override public void run() {
                final Text t = readText(img);
                main.post(new Runnable() {
                    @Override public void run() { cb.onText(t); }
                });
            }
        }, "ocr-read").start();
    }

    void close() {
        try { hindiEnglish.close(); } catch (Throwable ignored) {}
        try { japanese.close(); } catch (Throwable ignored) {}
    }

    /** More letters wins. About the same means the higher average line confidence wins. */
    private static boolean better(Text a, Text b) {
        if (a == null) return false;
        if (b == null) return true;
        double la = letters(a), lb = letters(b);
        if (la > lb * 1.02) return true;
        if (lb > la * 1.02) return false;
        return confidence(a) >= confidence(b);
    }

    private static double letters(Text t) {
        double n = 0;
        for (Text.TextBlock bl : t.getTextBlocks()) {
            for (Text.Line ln : bl.getLines()) n += ln.getText().trim().length();
        }
        return n;
    }

    private static double confidence(Text t) {
        double sum = 0;
        int n = 0;
        for (Text.TextBlock bl : t.getTextBlocks()) {
            for (Text.Line ln : bl.getLines()) {
                Float f = ln.getConfidence();
                if (f != null) { sum += f; n++; }
            }
        }
        return n == 0 ? 0 : sum / n;
    }
}
