package com.quicksense.reader;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;

import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.core.content.ContextCompat;

import com.google.android.gms.tasks.OnFailureListener;
import com.google.android.gms.tasks.OnSuccessListener;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDPage;
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream;
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle;
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory;
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Scan to PDF: photos of pages become one PDF of pictures, plus a text copy made by text recognition. */
public class DocScanActivity extends CamActivity {
    private ImageCapture capture;
    private OcrReader ocr;
    private final List<File> shots = new ArrayList<File>();
    private final List<String> texts = new ArrayList<String>();
    private Button shoot, make, again;
    private LinearLayout readyBox;
    private ReadyUi ready;
    private boolean busy;
    private File textFile;
    private String textBase;
    private Button textBtn;

    @Override protected String screenTitle() { return "Scan to PDF"; }

    @Override
    protected String intro() {
        return "Point the camera at a page and press Take page. Repeat for each page. Then press Make PDF. You get one PDF made of the page pictures, and a text copy. "
                + "The PDF has pictures only, with no hidden searchable text. Nothing is sent anywhere.";
    }

    @Override
    protected String permText() {
        return "Camera permission needed. Scan to PDF uses the camera to take photos of pages. Nothing is sent anywhere. Press Allow camera, then choose Allow.";
    }

    @Override
    protected void buildControls(LinearLayout box) {
        PDFBoxResourceLoader.init(getApplicationContext());
        ocr = new OcrReader();
        shoot = Ui.bigButton(this, "Take page", "Take page", 0xFF0277BD);
        make = Ui.bigButton(this, "Make PDF", "Make PDF from the pages taken", 0xFF2E7D32);
        again = Ui.bigButton(this, "Start over", "Start over", 0xFF546E7A);
        textBtn = Ui.bigButton(this, "Text copy", "Text copy of the scanned pages", 0xFF6A1B9A);
        textBtn.setVisibility(View.GONE);
        textBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { if (textFile != null) ready.show(textFile, "txt", textBase); } });
        box.addView(shoot); box.addView(make); box.addView(textBtn); box.addView(again);
        readyBox = new LinearLayout(this);
        readyBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(readyBox);
        ready = new ReadyUi(this, readyBox, status);
        shoot.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { take(); } });
        make.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { makePdf(); } });
        again.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (busy) return;
                clear();
                readyBox.removeAllViews();
                status.setText("Cleared. Ready to take the first page.");
            }
        });
    }

    private void clear() {
        for (File f : shots) f.delete();
        shots.clear();
        texts.clear();
    }

    @Override
    protected void bindUseCases(ProcessCameraProvider p, Preview pv) throws Exception {
        capture = new ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).build();
        p.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, pv, capture);
        status.setText("Camera is on. Point it at the page and press Take page.");
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (ready != null) ready.handle(req, res, data);
    }

    private void take() {
        if (busy || capture == null) return;
        if (shots.size() >= 40) { say("That is 40 pages, the most for one PDF. Press Make PDF.", true); return; }
        busy = true;
        status.setText("Taking the photo. Hold still.");
        final File f = new File(getCacheDir(), "dscan" + System.currentTimeMillis() + ".jpg");
        capture.takePicture(new ImageCapture.OutputFileOptions.Builder(f).build(), ContextCompat.getMainExecutor(this),
                new ImageCapture.OnImageSavedCallback() {
                    @Override
                    public void onImageSaved(ImageCapture.OutputFileResults r) {
                        shots.add(f);
                        try {
                            ocr.readTextAsync(InputImage.fromFilePath(DocScanActivity.this, Uri.fromFile(f)), new OcrReader.Callback() {
                                @Override public void onText(Text t) {
                                    busy = false;
                                    if (t == null) { texts.add(""); say("Page " + shots.size() + " taken. Its text could not be read.", true); return; }
                                    texts.add(t.getText() == null ? "" : t.getText().trim());
                                    say("Page " + shots.size() + " taken.", true);
                                }
                            });
                        } catch (Exception e) {
                            busy = false; texts.add("");
                            say("Page " + shots.size() + " taken. Its text could not be read.", true);
                        }
                    }
                    @Override
                    public void onError(ImageCaptureException e) { busy = false; say("The photo could not be taken. Try again.", true); }
                });
    }

    private void makePdf() {
        if (busy) return;
        if (shots.isEmpty()) { say("Take at least one page first.", true); return; }
        busy = true;
        status.setText("Making the PDF. Please wait.");
        final List<File> sh = new ArrayList<File>(shots);
        final List<String> tx = new ArrayList<String>(texts);
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    File dir = new File(getCacheDir(), "dh");
                    dir.mkdirs();
                    File out = new File(dir, "scan.pdf");
                    PDDocument d = new PDDocument();
                    try {
                        for (File f : sh) {
                            BitmapFactory.Options o = new BitmapFactory.Options();
                            o.inSampleSize = 2;
                            Bitmap bm = BitmapFactory.decodeFile(f.getAbsolutePath(), o);
                            if (bm == null) continue;
                            float w = bm.getWidth(), h = bm.getHeight();
                            PDPage page = new PDPage(new PDRectangle(w, h));
                            d.addPage(page);
                            PDImageXObject img = JPEGFactory.createFromImage(d, bm, 0.8f);
                            PDPageContentStream cs = new PDPageContentStream(d, page);
                            cs.drawImage(img, 0, 0, w, h);
                            cs.close();
                            bm.recycle();
                        }
                        d.save(out);
                    } finally { d.close(); }
                    File txt = new File(dir, "scan-text.txt");
                    Writer w = new OutputStreamWriter(new FileOutputStream(txt), "UTF-8");
                    for (int i = 0; i < tx.size(); i++) w.write("Page " + (i + 1) + "\n" + tx.get(i) + "\n\n");
                    w.close();
                    final String base = "Scan " + new SimpleDateFormat("yyyy-MM-dd HH-mm", Locale.US).format(new Date());
                    final File fo = out;
                    runOnUiThread(new Runnable() { @Override public void run() {
                        busy = false;
                        status.setText("PDF ready with " + sh.size() + (sh.size() == 1 ? " page." : " pages.") + " It has pictures only, with no hidden text layer. Press Text copy to save the recognized text instead.");
                        textFile = new File(getCacheDir(), "dh/scan-text.txt"); textBase = base + " text"; textBtn.setVisibility(View.VISIBLE);
                        ready.show(fo, "pdf", base);
                    } });
                } catch (Throwable e) {
                    busy = false;
                    runOnUiThread(new Runnable() { @Override public void run() { status.setText("Could not make the PDF."); } });
                }
            }
        }).start();
    }

    @Override
    protected void onDestroy() {
        clear();
        super.onDestroy();
    }
}
