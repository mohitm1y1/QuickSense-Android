package com.quicksense.reader;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.net.Uri;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.gms.tasks.OnFailureListener;
import com.google.android.gms.tasks.OnSuccessListener;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.label.ImageLabel;
import com.google.mlkit.vision.label.ImageLabeler;
import com.google.mlkit.vision.label.ImageLabeling;
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions;

import java.io.InputStream;
import java.util.List;
import java.util.Locale;

/** Describes a picture on the device, with no network and no account: labels, text in the picture, colors. */
public class ImageDescriberActivity extends Activity {
    private static final int REQ_PICK = 7;

    private TextView status;
    private ImageView preview;
    private LinearLayout results;
    private LinearLayout actions;
    private Button readBtn;
    private String fullText = "";
    private TextToSpeech tts;
    private boolean ttsReady, speaking;
    private TextRecognizer recognizer;
    private ImageLabeler labeler;
    private int token;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, "Image Describer", "Describes a picture on your phone. No internet needed.");
        Button pick = Ui.bigButton(this, "Choose image", "Choose image from your phone", 0xFF00897B);
        body.addView(pick);
        Button photo = Ui.bigButton(this, "Take a photo", "Take a photo", 0xFF3949AB);
        body.addView(photo);
        photo.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { takePhoto(); }
        });
        body.addView(Ui.text(this, "Everything happens on your phone. Nothing is sent over the internet.", 16, true));
        status = Ui.text(this, "Choose an image to hear what is in it.", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        preview = new ImageView(this);
        preview.setAdjustViewBounds(true);
        preview.setVisibility(View.GONE);
        preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        body.addView(preview, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 600));
        results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        body.addView(results);
        actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.VERTICAL);
        actions.setVisibility(View.GONE);
        body.addView(actions);

        Button copy = Ui.bigButton(this, "Copy description", "Copy description", 0xFF1E88E5);
        Button share = Ui.bigButton(this, "Share description", "Share description", 0xFF8E24AA);
        readBtn = Ui.bigButton(this, "Read aloud", "Read aloud", 0xFFF4511E);
        actions.addView(copy);
        actions.addView(share);
        actions.addView(readBtn);

        recognizer = TextRecognition.getClient(new DevanagariTextRecognizerOptions.Builder().build());
        labeler = ImageLabeling.getClient(new ImageLabelerOptions.Builder().setConfidenceThreshold(0.6f).build());
        tts = AppSettings.newTts(this, new TextToSpeech.OnInitListener() {
            @Override
            public void onInit(int st) { ttsReady = st == TextToSpeech.SUCCESS; }
        });

        pick.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("image/*");
                startActivityForResult(i, REQ_PICK);
            }
        });
        copy.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("Image description", fullText));
                Toast.makeText(ImageDescriberActivity.this, "Description copied", Toast.LENGTH_SHORT).show();
            }
        });
        share.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent s = new Intent(Intent.ACTION_SEND);
                s.setType("text/plain");
                s.putExtra(Intent.EXTRA_TEXT, fullText);
                startActivity(Intent.createChooser(s, "Share description"));
            }
        });
        readBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { toggleRead(); }
        });

        handleIntent(getIntent());
    }

    private static final int REQ_PHOTO = 8;
    private static final int REQ_CAM_PERM = 9;
    private java.io.File photoFile;

    private void takePhoto() {
        if (android.os.Build.VERSION.SDK_INT >= 23 && checkSelfPermission(android.Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            new android.app.AlertDialog.Builder(this).setTitle("Camera permission")
                    .setMessage("Take a photo uses the camera to take a picture, which is then described on your phone. Nothing is recorded or sent anywhere. Press Allow camera, then choose Allow.")
                    .setPositiveButton("Allow camera", new android.content.DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(android.content.DialogInterface d, int w) {
                            requestPermissions(new String[] {android.Manifest.permission.CAMERA}, REQ_CAM_PERM);
                        }
                    }).setNegativeButton("Cancel", null).show();
            return;
        }
        launchCamera();
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req != REQ_CAM_PERM) return;
        if (res.length > 0 && res[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) launchCamera();
        else status.setText("The camera is not allowed. You can allow it in the app settings, under Permissions, Camera.");
    }

    private void launchCamera() {
        try {
            java.io.File dir = new java.io.File(getCacheDir(), "share");
            dir.mkdirs();
            photoFile = new java.io.File(dir, "photo-" + System.currentTimeMillis() + ".jpg");
            Uri u = androidx.core.content.FileProvider.getUriForFile(this, "com.quicksense.reader.fileprovider", photoFile);
            Intent i = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE);
            i.putExtra(android.provider.MediaStore.EXTRA_OUTPUT, u);
            i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(i, REQ_PHOTO);
        } catch (Exception e) {
            status.setText("The camera could not be opened.");
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    private void handleIntent(Intent i) {
        if (i == null) return;
        Uri uri = null;
        if (Intent.ACTION_SEND.equals(i.getAction())) uri = i.getParcelableExtra(Intent.EXTRA_STREAM);
        else if (Intent.ACTION_VIEW.equals(i.getAction())) uri = i.getData();
        if (uri != null) {
            i.setAction(Intent.ACTION_MAIN);
            describe(uri);
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_PICK && res == RESULT_OK && data != null && data.getData() != null) describe(data.getData());
        if (req == REQ_PHOTO) {
            if (res == RESULT_OK && photoFile != null && photoFile.length() > 0) {
                describe(androidx.core.content.FileProvider.getUriForFile(this, "com.quicksense.reader.fileprovider", photoFile));
            } else status.setText("No photo was taken.");
        }
    }

    private Bitmap load(Uri uri) throws Exception {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        InputStream in = getContentResolver().openInputStream(uri);
        BitmapFactory.decodeStream(in, null, o);
        in.close();
        if (o.outWidth <= 0 || o.outHeight <= 0 || (long) o.outWidth * o.outHeight > 200000000L) throw new Exception("image too large");
        int sample = 1;
        while (Math.max(o.outWidth, o.outHeight) / sample > 2000) sample *= 2;
        o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        in = getContentResolver().openInputStream(uri);
        Bitmap bmp = BitmapFactory.decodeStream(in, null, o);
        in.close();
        if (bmp == null) throw new Exception("not an image");
        int rot = 0;
        try {
            in = getContentResolver().openInputStream(uri);
            int ori = new android.media.ExifInterface(in).getAttributeInt(
                    android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_NORMAL);
            in.close();
            if (ori == android.media.ExifInterface.ORIENTATION_ROTATE_90) rot = 90;
            else if (ori == android.media.ExifInterface.ORIENTATION_ROTATE_180) rot = 180;
            else if (ori == android.media.ExifInterface.ORIENTATION_ROTATE_270) rot = 270;
        } catch (Exception ignored) {
        }
        if (rot != 0) {
            Matrix m = new Matrix();
            m.postRotate(rot);
            bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
        }
        return bmp;
    }

    private static String colorName(int rgb) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        float[] hsv = new float[3];
        android.graphics.Color.RGBToHSV(r, g, b, hsv);
        if (hsv[2] < 0.18f) return "black";
        if (hsv[1] < 0.15f) return hsv[2] > 0.85f ? "white" : (hsv[2] > 0.5f ? "light gray" : "dark gray");
        float h = hsv[0];
        String c;
        if (h < 15 || h >= 345) c = "red";
        else if (h < 40) c = hsv[2] < 0.6f ? "brown" : "orange";
        else if (h < 70) c = "yellow";
        else if (h < 160) c = "green";
        else if (h < 200) c = "cyan";
        else if (h < 260) c = "blue";
        else if (h < 300) c = "purple";
        else c = "pink";
        if (hsv[2] < 0.4f) c = "dark " + c;
        else if (hsv[1] < 0.4f && hsv[2] > 0.7f) c = "light " + c;
        return c;
    }

    private String colors(Bitmap bmp) {
        Bitmap s = Bitmap.createScaledBitmap(bmp, 24, 24, true);
        java.util.Map<String, Integer> count = new java.util.HashMap<String, Integer>();
        for (int x = 0; x < 24; x++) {
            for (int y = 0; y < 24; y++) {
                String n = colorName(s.getPixel(x, y));
                Integer c = count.get(n);
                count.put(n, c == null ? 1 : c + 1);
            }
        }
        String first = null, second = null;
        int f = 0, sc = 0;
        for (java.util.Map.Entry<String, Integer> e : count.entrySet()) {
            if (e.getValue() > f) { second = first; sc = f; first = e.getKey(); f = e.getValue(); }
            else if (e.getValue() > sc) { second = e.getKey(); sc = e.getValue(); }
        }
        s.recycle();
        if (first == null) return "";
        return second != null && sc > 60 ? "Main colors: " + first + " and " + second + "." : "Main color: " + first + ".";
    }

    private void describe(final Uri uri) {
        stopSpeaking();
        final int my = ++token;
        results.removeAllViews();
        actions.setVisibility(View.GONE);
        status.setText("Looking at the image ...");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final Bitmap bmp = load(uri);
                    final String orient = bmp.getWidth() > bmp.getHeight() * 1.1 ? "wide (landscape)"
                            : (bmp.getHeight() > bmp.getWidth() * 1.1 ? "tall (portrait)" : "square");
                    final String col = colors(bmp);
                    final String qr = QrReader.describe(bmp);
                    jpegBytes = null;
                    try {
                        Bitmap up = bmp;
                        int mx = Math.max(bmp.getWidth(), bmp.getHeight());
                        if (mx > 1600) {
                            float f = 1600f / mx;
                            up = Bitmap.createScaledBitmap(bmp, Math.round(bmp.getWidth() * f), Math.round(bmp.getHeight() * f), true);
                        }
                        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                        up.compress(Bitmap.CompressFormat.JPEG, 85, bo);
                        jpegBytes = bo.toByteArray();
                    } catch (Throwable ignored) {
                    }
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (my != token || isDestroyed()) return;
                            preview.setImageBitmap(bmp);
                            preview.setVisibility(View.VISIBLE);
                            qrText = qr;
                            analyze(bmp, my, orient, col);
                        }
                    });
                } catch (Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() { status.setText("Sorry, this image could not be opened."); }
                    });
                }
            }
        }).start();
    }

    private byte[] jpegBytes;
    private String baseText = "";
    private String qrText;
    private String labelsText;
    private String textFound;
    private int pending;
    private boolean labelFailed, textFailed;

    private void analyze(final Bitmap bmp, final int my, final String orient, final String col) {
        labelsText = null;
        textFound = null;
        labelFailed = textFailed = false;
        pending = 2;
        InputImage image = InputImage.fromBitmap(bmp, 0);
        labeler.process(image).addOnSuccessListener(new OnSuccessListener<List<ImageLabel>>() {
            @Override
            public void onSuccess(List<ImageLabel> labels) {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < labels.size() && i < 8; i++) {
                    if (i > 0) sb.append(", ");
                    sb.append(labels.get(i).getText()).append(" ").append(Math.round(labels.get(i).getConfidence() * 100)).append(" percent");
                }
                labelsText = sb.toString();
                done(my, bmp, orient, col);
            }
        }).addOnFailureListener(new OnFailureListener() {
            @Override
            public void onFailure(Exception e) { labelFailed = true; done(my, bmp, orient, col); }
        });
        recognizer.process(image).addOnSuccessListener(new OnSuccessListener<Text>() {
            @Override
            public void onSuccess(Text t) { textFound = cleanText(t); done(my, bmp, orient, col); }
        }).addOnFailureListener(new OnFailureListener() {
            @Override
            public void onFailure(Exception e) { textFailed = true; done(my, bmp, orient, col); }
        });
    }

    /** Keeps only readable lines: Devanagari or Latin, confident, and not just a couple of marks. */
    private static String cleanText(Text t) {
        StringBuilder sb = new StringBuilder();
        for (Text.TextBlock bl : t.getTextBlocks()) {
            for (Text.Line ln : bl.getLines()) {
                String s = ln.getText().trim();
                if (s.isEmpty()) continue;
                if (ln.getConfidence() < 0.5f) continue;
                int good = 0, other = 0;
                for (int i = 0; i < s.length(); i++) {
                    char c = s.charAt(i);
                    if (Character.isDigit(c) && c < 128) good++;
                    else if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) good++;
                    else if (c >= 0x0900 && c <= 0x097F) good++;
                    else if (Character.isLetter(c)) other++;
                }
                if (other > 0 || good < 3) continue;
                sb.append(s).append("\n");
            }
        }
        return sb.toString().trim();
    }

    private void done(int my, Bitmap bmp, String orient, String col) {
        if (--pending > 0 || my != token || isDestroyed()) return;
        results.removeAllViews();
        StringBuilder all = new StringBuilder();
        String size = "Picture: " + orient + ", " + bmp.getWidth() + " by " + bmp.getHeight() + " pixels. " + col;
        addSection(size);
        all.append(size).append("\n\n");
        if (qrText != null) {
            addSection(qrText);
            all.append(qrText).append("\n\n");
        }
        String lab;
        if (labelFailed) lab = "Objects: could not be recognized on this phone.";
        else if (labelsText == null || labelsText.isEmpty()) lab = "Objects: nothing clear was recognized.";
        else lab = "This looks like: " + labelsText + ".";
        addSection(lab);
        all.append(lab).append("\n\n");
        if (textFailed) {
            addSection("Text in the picture: could not be read on this phone.");
            all.append("Text in the picture: could not be read.");
        } else if (textFound == null || textFound.isEmpty()) {
            addSection("Text in the picture: No text found.");
            all.append("Text in the picture: No text found.");
        } else {
            addSection("Text in the picture:");
            all.append("Text in the picture:\n");
            for (String line : textFound.split("\n")) {
                if (line.trim().isEmpty()) continue;
                addSection(line.trim());
                all.append(line.trim()).append("\n");
            }
        }
        fullText = all.toString().trim();
        baseText = fullText;
        actions.setVisibility(View.VISIBLE);
        status.setText("Done. The description is below.");
    }

    private void addSection(String t) {
        TextView v = Ui.text(this, t, 20, true);
        int pad = Math.round(8 * getResources().getDisplayMetrics().density);
        v.setPadding(pad, pad, pad, pad);
        results.addView(v);
    }

    private void toggleRead() {
        if (speaking) { stopSpeaking(); return; }
        if (!ttsReady || fullText.isEmpty()) return;
        tts.setLanguage(Locale.getDefault());
        tts.speak(fullText, TextToSpeech.QUEUE_FLUSH, null, "desc");
        speaking = true;
        readBtn.setText("Stop reading");
        readBtn.setContentDescription("Stop reading");
    }

    private void stopSpeaking() {
        if (tts != null && speaking) tts.stop();
        speaking = false;
        if (readBtn != null) {
            readBtn.setText("Read aloud");
            readBtn.setContentDescription("Read aloud");
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        token++;
        if (tts != null) { tts.stop(); tts.shutdown(); }
        try { recognizer.close(); labeler.close(); } catch (Exception ignored) {}
    }
}
