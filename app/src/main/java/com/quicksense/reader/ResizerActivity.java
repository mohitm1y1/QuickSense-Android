package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/** Image and PDF Resizer: makes a photo or PDF smaller, down to a size the user picks, for upload limits. Offline. */
public class ResizerActivity extends Activity {
    private static final int REQ_PICK = 61;
    private TextView status, fileLine;
    private Button chooseB, targetB, shrinkB;
    private LinearLayout readyBox;
    private ReadyUi ready;
    private File input;
    private String inType, inName;
    private long targetBytes = 1024L * 1024;
    private boolean busy;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, "Image and PDF Resizer", "Make a photo or a PDF smaller so it fits a website upload limit. "
                + "Choose a file, choose the size you need, then press Shrink. You get a new copy and your original is never changed. Works without internet.");
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        fileLine = Ui.text(this, "No file chosen yet.", 18, true);
        chooseB = Ui.bigButton(this, "Choose file", "Choose a photo or a PDF from your phone", 0xFF1E88E5);
        targetB = Ui.bigButton(this, "", "Target size", 0xFF455A64);
        shrinkB = Ui.bigButton(this, "Shrink", "Shrink the file to the target size", 0xFF2E7D32);
        readyBox = new LinearLayout(this);
        readyBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(chooseB);
        body.addView(fileLine);
        body.addView(targetB);
        body.addView(shrinkB);
        body.addView(status);
        body.addView(readyBox);
        ready = new ReadyUi(this, readyBox, status);
        chooseB.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { choose(); } });
        targetB.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { pickTarget(); } });
        shrinkB.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { start(); } });
        refreshTarget();
    }

    private void refreshTarget() {
        String t = "Target size: " + OpenUtil.size(targetBytes);
        targetB.setText(t);
        targetB.setContentDescription(t + ". Press to change.");
    }

    private void choose() {
        if (busy) return;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[] {"image/*", "application/pdf"});
        try { startActivityForResult(i, REQ_PICK); } catch (Exception e) { status.setText("The phone's file chooser could not be opened."); }
    }

    private void pickTarget() {
        final String[] names = {"100 KB", "200 KB", "500 KB", "1 MB", "2 MB", "5 MB", "Type my own size"};
        final long[] vals = {100L * 1024, 200L * 1024, 500L * 1024, 1024L * 1024, 2048L * 1024, 5120L * 1024, 0};
        new AlertDialog.Builder(this).setTitle("Target size").setItems(names, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                if (vals[w] > 0) { targetBytes = vals[w]; refreshTarget(); status.setText("Target set to " + names[w] + "."); }
                else typeSize();
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private void typeSize() {
        final EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setContentDescription("Size in kilobytes, edit box");
        e.setHint("Size in KB, for example 800");
        new AlertDialog.Builder(this).setTitle("Size in KB (1000 KB is about 1 MB)").setView(e)
                .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        try {
                            long kb = Long.parseLong(e.getText().toString().trim());
                            if (kb < 20) { status.setText("The smallest size you can ask for is 20 KB."); return; }
                            targetBytes = kb * 1024;
                            refreshTarget();
                            status.setText("Target set to " + OpenUtil.size(targetBytes) + ".");
                        } catch (Exception x) { status.setText("That is not a number."); }
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (ready.handle(req, res, data)) return;
        if (req != REQ_PICK || res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri u = data.getData();
        status.setText("Opening the file.");
        busy = true;
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final String name = OpenUtil.displayName(ResizerActivity.this, u);
                    String mime = getContentResolver().getType(u);
                    String ty = (mime != null && mime.startsWith("image/")) ? "image" : ((mime != null && mime.equals("application/pdf")) || name.toLowerCase().endsWith(".pdf")) ? "pdf" : null;
                    if (ty == null && name.toLowerCase().matches(".*\\.(jpg|jpeg|png|webp|bmp|gif|heic)$")) ty = "image";
                    if (ty == null) { post("This file type is not supported. Choose a photo or a PDF."); busy = false; return; }
                    File dir = new File(getCacheDir(), "rs");
                    dir.mkdirs();
                    File[] old = dir.listFiles();
                    if (old != null) for (File f : old) f.delete();
                    File in = new File(dir, "in." + (ty.equals("pdf") ? "pdf" : "img"));
                    InputStream is = getContentResolver().openInputStream(u);
                    if (is == null) throw new Exception("no stream");
                    OpenUtil.copy(is, in, OpenUtil.MAX_COPY);
                    input = in;
                    inType = ty;
                    inName = name;
                    final String line = "File: " + name + ". " + (ty.equals("pdf") ? "PDF" : "Photo") + ", " + OpenUtil.size(in.length()) + ".";
                    runOnUiThread(new Runnable() { @Override public void run() {
                        fileLine.setText(line);
                        readyBox.removeAllViews();
                        status.setText("File chosen. Check the target size, then press Shrink.");
                    } });
                } catch (Exception e) {
                    post("Could not open that file. Please try another one.");
                }
                busy = false;
            }
        }).start();
    }

    private void post(final String s) {
        runOnUiThread(new Runnable() { @Override public void run() { status.setText(s); } });
    }

    private void start() {
        if (busy) return;
        if (input == null || !input.exists()) { status.setText("Choose a file first."); return; }
        busy = true;
        readyBox.removeAllViews();
        status.setText("Shrinking. Please wait.");
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    if ("pdf".equals(inType)) shrinkPdf(); else shrinkImage();
                } catch (OutOfMemoryError e) {
                    post("This file is too big for this phone to shrink.");
                } catch (Throwable e) {
                    post("Could not shrink this file. A PDF that needs a password cannot be shrunk here.");
                }
                busy = false;
            }
        }).start();
    }

    private String baseName() {
        String n = DocMeta.stripExt(inName, "pdf");
        int dot = n.lastIndexOf('.');
        if (dot > 0 && n.length() - dot <= 5) n = n.substring(0, dot);
        return n + " small";
    }

    private void finish(final File out, final String ext, final String msg) {
        final String base = baseName();
        runOnUiThread(new Runnable() { @Override public void run() {
            status.setText(msg);
            ready.show(out, ext, base);
        } });
    }

    private void shrinkPdf() throws Exception {
        long orig = input.length();
        if (orig <= targetBytes) { post("This PDF is already " + OpenUtil.size(orig) + ", under your target. Nothing was changed."); return; }
        int[] dims = {1800, 1400, 1100, 900, 700, 550, 420};
        float[] qs = {0.7f, 0.55f, 0.45f, 0.38f, 0.3f, 0.25f, 0.2f};
        File out = new File(getCacheDir(), "rs/out.pdf");
        File best = new File(getCacheDir(), "rs/best.pdf");
        long bestSize = Long.MAX_VALUE;
        boolean reached = false;
        for (int i = 0; i < dims.length; i++) {
            post("Shrinking PDF. Step " + (i + 1) + " of " + dims.length + ".");
            PdfShrink.run(input, dims[i], qs[i], out);
            long s = out.length();
            if (s < bestSize) { bestSize = s; if (best.exists()) best.delete(); out.renameTo(best); } else out.delete();
            if (bestSize <= targetBytes) { reached = true; break; }
        }
        if (bestSize >= orig) { post("This PDF could not get smaller. It has little that can be shrunk, for example it is mostly text. Your original is unchanged."); return; }
        String msg = "Before " + OpenUtil.size(orig) + ", after " + OpenUtil.size(bestSize) + ". "
                + (reached ? "The target was reached." : "The target was not reached. This is the smallest this tool can make. The PDF may have many pages or little to shrink.");
        finish(best, "pdf", msg);
    }

    private Bitmap decode(int sample) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        return BitmapFactory.decodeFile(input.getAbsolutePath(), o);
    }

    private int orientation() {
        try {
            android.media.ExifInterface ex = new android.media.ExifInterface(input.getAbsolutePath());
            int o = ex.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1);
            return o == 6 ? 90 : o == 3 ? 180 : o == 8 ? 270 : 0;
        } catch (Exception e) { return 0; }
    }

    private void shrinkImage() throws Exception {
        long orig = input.length();
        if (orig <= targetBytes) { post("This photo is already " + OpenUtil.size(orig) + ", under your target. Nothing was changed."); return; }
        BitmapFactory.Options b = new BitmapFactory.Options();
        b.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(input.getAbsolutePath(), b);
        if (b.outWidth <= 0) { post("This picture could not be read."); return; }
        int sample = 1;
        while (Math.max(b.outWidth, b.outHeight) / sample > 3000) sample *= 2;
        Bitmap src = decode(sample);
        if (src == null) { post("This picture could not be read."); return; }
        int rot = orientation();
        if (rot != 0) {
            Matrix m = new Matrix();
            m.postRotate(rot);
            Bitmap r = Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), m, true);
            if (r != src) src.recycle();
            src = r;
        }
        // draw on white so see-through parts do not turn black
        Bitmap flat = Bitmap.createBitmap(src.getWidth(), src.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(flat);
        c.drawColor(0xFFFFFFFF);
        c.drawBitmap(src, 0, 0, null);
        src.recycle();
        float[] scales = {1f, 0.85f, 0.7f, 0.55f, 0.42f, 0.3f, 0.2f, 0.12f};
        int[] qs = {88, 78, 68, 58, 48, 40};
        byte[] best = null;
        boolean reached = false;
        outer:
        for (int si = 0; si < scales.length; si++) {
            Bitmap use = flat;
            if (scales[si] < 1f) use = Bitmap.createScaledBitmap(flat, Math.max(1, Math.round(flat.getWidth() * scales[si])), Math.max(1, Math.round(flat.getHeight() * scales[si])), true);
            post("Shrinking photo. Step " + (si + 1) + " of " + scales.length + ".");
            for (int q : qs) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                use.compress(Bitmap.CompressFormat.JPEG, q, bo);
                byte[] data = bo.toByteArray();
                if (best == null || data.length < best.length) best = data;
                if (data.length <= targetBytes) { best = data; reached = true; break outer; }
            }
            if (use != flat) use.recycle();
        }
        int w = flat.getWidth(), h = flat.getHeight();
        flat.recycle();
        File out = new File(getCacheDir(), "rs/out.jpg");
        FileOutputStream fo = new FileOutputStream(out);
        fo.write(best);
        fo.close();
        String msg = "Before " + OpenUtil.size(orig) + ", after " + OpenUtil.size(out.length()) + ". "
                + (reached ? "The target was reached." : "The target was not reached. This is the smallest this tool makes. Try a larger target.")
                + " The new file is a JPEG, and a smaller picture size may be used.";
        finish(out, "jpg", msg);
    }
}
