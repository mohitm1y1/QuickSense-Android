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
import android.os.Handler;
import android.os.Looper;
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
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions;

import java.io.InputStream;
import java.util.List;
import java.util.Locale;

/** Describes a picture with AI and reads the description out. Text in the picture and QR codes are read on the phone. */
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
    private OcrReader recognizer;
    private int token;
    private Bitmap shown;
    private LinearLayout aiBox;
    private boolean aiBusy;
    private String aiText = "";
    private String translated = "";
    private Button fromLangBtn, toLangBtn;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, "Image Describer", "Describes a picture with AI and reads it out.");
        // The label is the notice: a screen reader reads it before the picker opens.
        Button pick = Ui.bigButton(this, "Choose a photo to send for AI description", "Choose a photo to send for AI description", 0xFF00897B);
        body.addView(pick);
        Button photo = Ui.bigButton(this, "Take a photo to send for AI description", "Take a photo to send for AI description", 0xFF3949AB);
        body.addView(photo);
        photo.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { takePhoto(); }
        });
        body.addView(Ui.text(this, "The picture is sent over the internet to an AI service, which writes the description. Read text in picture and Read QR code work on your phone and send nothing.", 16, true));
        // The warning is one shared dialog, used by every AI feature, not one per screen.
        AiNotice.ensure(this);
        status = Ui.text(this, "Choose a picture. Its description is read out.", 18, true);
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
        aiBox = new LinearLayout(this);
        aiBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(aiBox);
        actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.VERTICAL);
        actions.setVisibility(View.GONE);
        body.addView(actions);

        Button copy = Ui.bigButton(this, "Copy description", "Copy description", 0xFF1E88E5);
        Button share = Ui.bigButton(this, "Share description", "Share description", 0xFF8E24AA);
        readBtn = Ui.bigButton(this, "Read aloud", "Read aloud", 0xFFF4511E);
        Button translate = Ui.bigButton(this, "Translate description", "Translate description", 0xFF6A1B9A);
        actions.addView(copy);
        actions.addView(share);
        actions.addView(readBtn);
        actions.addView(translate);
        translate.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { translateText(); }
        });
        // The same two languages the Text Translator uses, sitting right here and always visible.
        fromLangBtn = Ui.bigButton(this, "From language", "From language", 0xFF546E7A);
        toLangBtn = Ui.bigButton(this, "To language", "To language", 0xFF546E7A);
        Button swapLang = Ui.bigButton(this, "Swap languages", "Swap languages", 0xFF6A1B9A);
        actions.addView(fromLangBtn);
        actions.addView(toLangBtn);
        actions.addView(swapLang);
        fromLangBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                LangPick.pick(ImageDescriberActivity.this, true, new Runnable() {
                    @Override public void run() { refreshLangButtons(); }
                });
            }
        });
        toLangBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                LangPick.pick(ImageDescriberActivity.this, false, new Runnable() {
                    @Override public void run() { refreshLangButtons(); }
                });
            }
        });
        swapLang.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                LangStore.swapTarget(ImageDescriberActivity.this);
                refreshLangButtons();
            }
        });
        refreshLangButtons();

        recognizer = new OcrReader();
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

    private byte[] jpegBytes;
    private String qrText;

    /** Loads the picture, reads any QR code on the phone, then asks the AI for the description. */
    private void describe(final Uri uri) {
        stopSpeaking();
        final int my = ++token;
        results.removeAllViews();
        aiBox.removeAllViews();
        actions.setVisibility(View.GONE);
        fullText = "";
        aiText = "";
        qrText = null;
        jpegBytes = null;
        status.setText("Looking at the picture ...");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final Bitmap bmp = load(uri);
                    final String qr = QrReader.describe(bmp);
                    final byte[] jpeg = smallJpeg(bmp);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (my != token || isDestroyed()) return;
                            preview.setImageBitmap(bmp);
                            preview.setVisibility(View.VISIBLE);
                            shown = bmp;
                            qrText = qr;
                            jpegBytes = jpeg;
                            aiDescribe();
                        }
                    });
                } catch (Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() { status.setText("Sorry, this picture could not be opened."); }
                    });
                }
            }
        }).start();
    }

    /** The AI description is the answer. Everything else on this screen is a button under it. */
    private void aiDescribe() {
        if (aiBusy || shown == null) return;
        aiBusy = true;
        final int my = token;
        aiBox.removeAllViews();
        results.removeAllViews();
        status.setText("Sending the picture to the AI service ...");
        final TextView think = Ui.text(this, "Sending the picture and thinking ...", 18, true);
        think.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        results.addView(think);
        final byte[] jpeg = jpegBytes != null ? jpegBytes : smallJpeg(shown);
        new Thread(new Runnable() {
            @Override
            public void run() {
                final AiVision.Reply r = AiVision.describe(ImageDescriberActivity.this, jpeg);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (my != token || isDestroyed()) return;
                        aiBusy = false;
                        if (r.text == null) {
                            results.removeAllViews();
                            String reason = r.reason == null || r.reason.isEmpty() ? "The AI service did not answer." : r.reason;
                            TextView t = Ui.text(ImageDescriberActivity.this, "No description. " + reason, 18, true);
                            t.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
                            results.addView(t);
                            t.announceForAccessibility("No description. " + reason);
                            status.setText("The AI description did not come back.");
                            showPictureTools();
                            addRetry(r.retryAfter);
                            return;
                        }
                        aiText = r.text;
                        results.removeAllViews();
                        TextView t = Ui.text(ImageDescriberActivity.this, r.text, 20, true);
                        // No live region: the description must not read itself out. Read aloud does that.
                        t.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
                        results.addView(t);
                        fullText = r.text;
                        actions.setVisibility(View.VISIBLE);
                        status.setText("Description ready.");
                        if (r.left >= 0) {
                            results.addView(Ui.text(ImageDescriberActivity.this, "About " + r.left + " AI picture descriptions left today.", 16, true));
                        }
                        showPictureTools();
                        // It does not read itself out. Read aloud is there, and only a press starts it.
                        status.setText("Description ready. Press Read aloud to hear it.");
                    }
                });
            }
        }).start();
    }

    private void addRetry(int retryAfter) {
        final Button retry = Ui.bigButton(this, "Retry", "Retry the description", 0xFF2E7D32);
        aiBox.addView(retry);
        retry.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!retry.isEnabled()) return;
                aiBox.removeView(retry);
                aiDescribe();
            }
        });
        if (retryAfter > 0) {
            // The relay says how long to wait, and retrying sooner only fails again.
            final int wait = Math.min(retryAfter, 300);
            retry.setEnabled(false);
            retry.setText("Retry in " + wait + " seconds");
            retry.setContentDescription("Retry in " + wait + " seconds");
            retry.postDelayed(new Runnable() {
                @Override public void run() {
                    if (isDestroyed()) return;
                    retry.setEnabled(true);
                    retry.setText("Retry");
                    retry.setContentDescription("Retry the description");
                    retry.announceForAccessibility("Retry is ready");
                }
            }, wait * 1000L);
        }
    }

    /** The two things a person can act on, both worked out on the phone with nothing sent. */
    private void showPictureTools() {
        aiBox.removeAllViews();
        if (shown == null) return;
        Button text = Ui.bigButton(this, "Read text in picture, on this phone", "Read text in picture, on this phone", 0xFF455A64);
        aiBox.addView(text);
        text.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { readText(); }
        });
        if (qrText != null && !qrText.trim().isEmpty()) {
            Button qr = Ui.bigButton(this, "Read QR code, on this phone", "Read QR code, on this phone", 0xFF00695C);
            aiBox.addView(qr);
            qr.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { addAnswer(qrText); }
            });
        }
    }

    private void readText() {
        if (shown == null) return;
        final int my = token;
        final TextView wait = Ui.text(this, "Reading the text in the picture ...", 18, true);
        wait.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        aiBox.addView(wait);
        recognizer.readTextAsync(InputImage.fromBitmap(shown, 0), new OcrReader.Callback() {
            @Override public void onText(Text t) {
                if (my != token || isDestroyed()) return;
                aiBox.removeView(wait);
                if (t == null) { addAnswer("The text in the picture could not be read on this phone."); return; }
                String found = cleanText(t);
                if (found.isEmpty()) addAnswer("Text in the picture: nothing was found.");
                else addAnswer("Text in the picture:\n" + found);
            }
        });
    }

    /** Adds one more answer under the description and speaks it straight away. */
    private void addAnswer(String text) {
        TextView t = Ui.text(this, text, 20, true);
        t.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
        results.addView(t);
        fullText = fullText.isEmpty() ? text : fullText + "\n\n" + text;
        actions.setVisibility(View.VISIBLE);
        status.setText("Added.");
        speak(text);
    }

    /** The description in the language chosen in Settings, under Translation. */
    private void translateText() {
        final String text = aiText != null && !aiText.isEmpty() ? aiText : fullText;
        if (text == null || text.trim().isEmpty()) {
            status.setText("There is no description to translate yet.");
            return;
        }
        final int my = token;
        status.setText("Translating ...");
        new Thread(new Runnable() {
            @Override public void run() {
                final AiText.Reply r = AiText.translate(ImageDescriberActivity.this, text,
                        LangStore.source(ImageDescriberActivity.this), LangStore.target(ImageDescriberActivity.this));
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (my != token || isDestroyed()) return;
                        if (r.text == null || r.text.trim().isEmpty()) {
                            String reason = r.reason == null || r.reason.isEmpty() ? "The translation did not come back." : r.reason;
                            status.setText("No translation. " + reason);
                            return;
                        }
                        translated = r.text;
                        addAnswer("Translation:\n" + r.text);
                    }
                });
            }
        }).start();
    }

    /** The two language buttons, always showing what is chosen. */
    private void refreshLangButtons() {
        if (fromLangBtn == null || toLangBtn == null) return;
        String f = "From: " + LangStore.name(LangStore.source(this));
        String t = "To: " + LangStore.name(LangStore.target(this));
        fromLangBtn.setText(f);
        fromLangBtn.setContentDescription(f + ". Press to change");
        toLangBtn.setText(t);
        toLangBtn.setContentDescription(t + ". Press to change");
        status.setText("Languages: from " + LangStore.name(LangStore.source(this)) + ", to " + LangStore.name(LangStore.target(this)) + ".");
    }

    private void speak(String text) {
        if (!ttsReady || tts == null || text == null || text.trim().isEmpty()) return;
        tts.setLanguage(Locale.getDefault());
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "desc");
        speaking = true;
        readBtn.setText("Stop reading");
        readBtn.setContentDescription("Stop reading");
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

    /**
     * A smaller copy for sending: about 1024 pixels on the long side, so it goes quickly on mobile
     * data, but never below 600 pixels on the short side, because a tiny picture makes the model
     * guess wrong. A picture smaller than that is sent as it is.
     */
    private static byte[] smallJpeg(Bitmap bmp) {
        try {
            Bitmap up = bmp;
            int w = bmp.getWidth(), h = bmp.getHeight();
            int mx = Math.max(w, h), mn = Math.min(w, h);
            float f = mx > 1024 ? 1024f / mx : 1f;
            if (mn * f < 600f) f = Math.min(1f, 600f / mn);
            if (f < 1f) {
                up = Bitmap.createScaledBitmap(bmp, Math.max(1, Math.round(w * f)), Math.max(1, Math.round(h * f)), true);
            }
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            up.compress(Bitmap.CompressFormat.JPEG, 80, bo);
            return bo.toByteArray();
        } catch (Throwable e) {
            return null;
        }
    }

    private void toggleRead() {
        if (speaking) { stopSpeaking(); return; }
        if (fullText.isEmpty()) {
            status.setText("There is no description to read yet.");
            return;
        }
        speak(fullText);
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
        try { recognizer.close(); } catch (Exception ignored) {}
    }
}
