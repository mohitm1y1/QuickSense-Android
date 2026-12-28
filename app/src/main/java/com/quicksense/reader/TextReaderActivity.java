package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/** Text Reader: reads the text in a photo or image on the phone (ML Kit, offline) and opens it in the reader. */
public class TextReaderActivity extends Activity {
    private static final int REQ_PICK = 31;
    private static final int REQ_PHOTO = 32;
    private static final int REQ_CAM = 33;
    private TextView status;
    private File photoFile;
    private int token;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, "Text Reader", "Reads the printed text in a photo or an image, on your phone, with no internet. "
                + "Choose image picks a picture from your phone. Take photo uses the camera. The text opens in the reader, "
                + "where you can listen to it, search it, copy it, share it or add it to your library. Nothing is sent anywhere.");
        Button pick = Ui.bigButton(this, "Choose image", "Choose image", 0xFF1E88E5);
        Button photo = Ui.bigButton(this, "Take photo", "Take photo", 0xFF00897B);
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(pick);
        body.addView(photo);
        body.addView(status);
        pick.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("image/*");
                startActivityForResult(i, REQ_PICK);
            }
        });
        photo.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { takePhoto(); }
        });
        handleIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    /** A picture shared from another app, or opened with this app, is read straight away. */
    private void handleIntent(Intent i) {
        if (i == null) return;
        Uri u = null;
        if (Intent.ACTION_SEND.equals(i.getAction())) u = i.getParcelableExtra(Intent.EXTRA_STREAM);
        else if (Intent.ACTION_VIEW.equals(i.getAction())) u = i.getData();
        if (u == null) return;
        i.setAction(Intent.ACTION_MAIN);
        read(u);
    }

    private void takePhoto() {
        if (android.os.Build.VERSION.SDK_INT >= 23 && checkSelfPermission(android.Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            new AlertDialog.Builder(this).setTitle("Camera permission")
                    .setMessage("Take photo uses the camera to take a picture, which is read on your phone. Nothing is recorded or sent anywhere. Press Allow camera, then choose Allow.")
                    .setPositiveButton("Allow camera", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface d, int w) { requestPermissions(new String[] {android.Manifest.permission.CAMERA}, REQ_CAM); }
                    }).setNegativeButton("Cancel", null).show();
            return;
        }
        launchCamera();
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req != REQ_CAM) return;
        if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) launchCamera();
        else status.setText("The camera is not allowed. You can allow it in the app settings, under Permissions, Camera.");
    }

    private void launchCamera() {
        try {
            File dir = new File(getCacheDir(), "share");
            dir.mkdirs();
            photoFile = new File(dir, "photo-" + System.currentTimeMillis() + ".jpg");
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
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_PICK && res == RESULT_OK && data != null && data.getData() != null) read(data.getData());
        else if (req == REQ_PHOTO) {
            if (res == RESULT_OK && photoFile != null && photoFile.length() > 0)
                read(androidx.core.content.FileProvider.getUriForFile(this, "com.quicksense.reader.fileprovider", photoFile));
            else status.setText("No photo was taken.");
        }
    }

    private Bitmap load(Uri uri) throws Exception {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        InputStream in = getContentResolver().openInputStream(uri);
        BitmapFactory.decodeStream(in, null, o);
        in.close();
        int s = 1;
        while (Math.max(o.outWidth, o.outHeight) / s > 3000) s *= 2;
        o = new BitmapFactory.Options();
        o.inSampleSize = s;
        in = getContentResolver().openInputStream(uri);
        Bitmap bmp = BitmapFactory.decodeStream(in, null, o);
        in.close();
        if (bmp == null) throw new Exception("no image");
        try {
            in = getContentResolver().openInputStream(uri);
            int ori = new android.media.ExifInterface(in).getAttributeInt(
                    android.media.ExifInterface.TAG_ORIENTATION, 1);
            in.close();
            int deg = ori == 6 ? 90 : (ori == 3 ? 180 : (ori == 8 ? 270 : 0));
            if (deg != 0) {
                android.graphics.Matrix m = new android.graphics.Matrix();
                m.postRotate(deg);
                bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
            }
        } catch (Throwable ignored) {
        }
        return bmp;
    }

    private void read(final Uri uri) {
        final int my = ++token;
        status.setText("Reading the text ...");
        new Thread(new Runnable() {
            @Override
            public void run() {
                String text = "";
                File out = null;
                String err = null;
                TextRecognizer rec = null;
                try {
                    Bitmap bmp = load(uri);
                    rec = TextRecognition.getClient(new DevanagariTextRecognizerOptions.Builder().build());
                    Text t = Tasks.await(rec.process(InputImage.fromBitmap(bmp, 0)));
                    text = t.getText().trim();
                    if (!text.isEmpty()) {
                        File dir = new File(getFilesDir(), "open_books");
                        dir.mkdirs();
                        out = new File(dir, "book-text-" + System.currentTimeMillis() + ".txt");
                        FileOutputStream fo = new FileOutputStream(out);
                        fo.write((text + "\n").getBytes("UTF-8"));
                        fo.close();
                    }
                } catch (Throwable e) {
                    err = "The image could not be read.";
                } finally {
                    if (rec != null) try { rec.close(); } catch (Exception ignored) {}
                }
                final File fout = out;
                final String ferr = err;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (my != token || isDestroyed()) return;
                        if (ferr != null) { status.setText(ferr); return; }
                        if (fout == null) { status.setText("No text was found in this image. Try a clearer, closer picture with good light."); return; }
                        status.setText("Text found. Opening it in the reader.");
                        Intent i = new Intent(TextReaderActivity.this, ReaderActivity.class);
                        i.putExtra(ReaderActivity.EXTRA_PATH, fout.getAbsolutePath());
                        i.putExtra(ReaderActivity.EXTRA_NAME, "Text from image.txt");
                        i.putExtra(ReaderActivity.EXTRA_TYPE, "txt");
                        startActivity(i);
                    }
                });
            }
        }).start();
    }
}
