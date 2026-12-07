package com.quicksense.reader;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.net.Uri;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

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

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Scanner: photo of a page, text read on the phone, read aloud, saved to the library. */
public class ScannerActivity extends CamActivity {
    private ImageCapture capture;
    private TextRecognizer ocr;
    private final List<String> pages = new ArrayList<String>();
    private TextView result;
    private LinearLayout actions;
    private Button shoot;
    private Button readBtn;
    private boolean busy;
    private boolean reading;

    @Override protected String screenTitle() { return "Scanner"; }

    @Override
    protected String intro() {
        return "Point the camera at printed text and press Scan page. The text is read on the phone, with no internet, then read aloud. "
                + "Press Scan page again to add another page. Save to library keeps all pages as a text file in your library.";
    }

    @Override
    protected String permText() {
        return "Camera permission needed. Scanner uses the camera to take a photo of the page and read its text. Nothing is sent anywhere. Press Allow camera, then choose Allow in the phone's question.";
    }

    @Override
    protected void buildControls(LinearLayout box) {
        ocr = TextRecognition.getClient(new DevanagariTextRecognizerOptions.Builder().build());
        shoot = Ui.bigButton(this, "Scan page", "Scan page", 0xFF0277BD);
        box.addView(shoot);
        result = Ui.text(this, "", 20, true);
        box.addView(result);
        actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.VERTICAL);
        actions.setVisibility(View.GONE);
        readBtn = Ui.bigButton(this, "Read aloud", "Read aloud", 0xFFF4511E);
        Button copy = Ui.bigButton(this, "Copy", "Copy", 0xFF1E88E5);
        Button save = Ui.bigButton(this, "Save to library", "Save to library", 0xFF2E7D32);
        Button again = Ui.bigButton(this, "Start over", "Start over", 0xFF546E7A);
        actions.addView(readBtn);
        actions.addView(copy);
        actions.addView(save);
        actions.addView(again);
        box.addView(actions);
        shoot.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { scan(); }
        });
        readBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (reading) stopRead(); else readAll(); }
        });
        copy.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("Scan", all()));
                status.setText("Text copied.");
            }
        });
        save.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { save(); }
        });
        again.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stopRead();
                pages.clear();
                result.setText("");
                actions.setVisibility(View.GONE);
                status.setText("Cleared. Ready to scan.");
            }
        });
    }

    @Override
    protected void bindUseCases(ProcessCameraProvider p, Preview pv) throws Exception {
        capture = new ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).build();
        p.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, pv, capture);
        status.setText("Camera is on. Point it at the page and press Scan page.");
    }

    private String all() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < pages.size(); i++) {
            if (pages.size() > 1) b.append("Page ").append(i + 1).append("\n");
            b.append(pages.get(i)).append("\n\n");
        }
        return b.toString().trim();
    }

    private void scan() {
        if (busy || capture == null) return;
        busy = true;
        stopRead();
        status.setText("Taking the photo. Hold still.");
        final File f = new File(getCacheDir(), "scan.jpg");
        capture.takePicture(new ImageCapture.OutputFileOptions.Builder(f).build(), ContextCompat.getMainExecutor(this),
                new ImageCapture.OnImageSavedCallback() {
                    @Override
                    public void onImageSaved(ImageCapture.OutputFileResults r) {
                        status.setText("Reading the text.");
                        try {
                            InputImage img = InputImage.fromFilePath(ScannerActivity.this, Uri.fromFile(f));
                            ocr.process(img).addOnSuccessListener(new OnSuccessListener<Text>() {
                                @Override
                                public void onSuccess(Text t) {
                                    busy = false;
                                    String s = t.getText() == null ? "" : t.getText().trim();
                                    f.delete();
                                    if (s.isEmpty()) { say("No text found. Move closer, add light and try again.", true); return; }
                                    pages.add(s);
                                    result.setText(all());
                                    actions.setVisibility(View.VISIBLE);
                                    status.setText("Page " + pages.size() + " scanned.");
                                    speakText("Page " + pages.size() + " scanned. " + s);
                                }
                            }).addOnFailureListener(new OnFailureListener() {
                                @Override
                                public void onFailure(Exception e) { busy = false; say("The text could not be read. Try again.", true); }
                            });
                        } catch (Exception e) {
                            busy = false;
                            say("The photo could not be read. Try again.", true);
                        }
                    }

                    @Override
                    public void onError(ImageCaptureException e) { busy = false; say("The photo could not be taken. Try again.", true); }
                });
    }

    private void speakText(String t) {
        if (!ttsReady) return;
        reading = true;
        readBtn.setText("Stop reading");
        readBtn.setContentDescription("Stop reading");
        List<String> parts = TextTools.splitLong(t, 3000);
        for (int i = 0; i < parts.size(); i++) tts.speak(parts.get(i), i == 0 ? android.speech.tts.TextToSpeech.QUEUE_FLUSH : android.speech.tts.TextToSpeech.QUEUE_ADD, null, "scan" + i);
    }

    private void readAll() {
        if (pages.isEmpty()) return;
        speakText(all());
    }

    private void stopRead() {
        reading = false;
        if (tts != null) tts.stop();
        if (readBtn != null) { readBtn.setText("Read aloud"); readBtn.setContentDescription("Read aloud"); }
    }

    private void save() {
        if (pages.isEmpty()) return;
        try {
            String title = "Scan " + new SimpleDateFormat("yyyy-MM-dd HH-mm", Locale.US).format(new Date());
            File f = new File(getCacheDir(), "scan_save.txt");
            List<DocConverter.Block> bl = new ArrayList<DocConverter.Block>();
            bl.add(new DocConverter.Block(0, all()));
            DocConverter.writeTxt(bl, f);
            String key = Library.sha1(f);
            if (Library.findByKey(this, key) != null) { status.setText("Already in your library."); f.delete(); return; }
            Library.add(this, f, title, "txt", key);
            f.delete();
            status.setText("Saved to your library as " + title + ".");
        } catch (Exception e) {
            status.setText("It could not be saved.");
        }
    }

    @Override
    protected void onDestroy() {
        if (ocr != null) ocr.close();
        super.onDestroy();
    }
}
