package com.quicksense.reader;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.media.Image;
import android.media.MediaActionSound;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.camera.core.CameraSelector;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.LifecycleRegistry;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.face.Face;
import com.google.mlkit.vision.face.FaceDetection;
import com.google.mlkit.vision.face.FaceDetector;
import com.google.mlkit.vision.face.FaceDetectorOptions;
import com.google.android.gms.tasks.OnCompleteListener;
import com.google.android.gms.tasks.OnSuccessListener;
import com.google.android.gms.tasks.Task;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Selfie: front camera with on-device face detection and spoken guidance. */
public class SelfieActivity extends Activity implements LifecycleOwner {
    private static final int REQ_CAMERA = 61;
    private static final float TOL_X = 0.12f, TOL_Y = 0.15f;
    private static final float SMILE_MIN = 0.6f;

    private final LifecycleRegistry registry = new LifecycleRegistry(this);
    private final Handler main = new Handler(Looper.getMainLooper());
    private ExecutorService exec;
    private FaceDetector detector;
    private ImageCapture imageCapture;
    private PreviewView preview;
    private TextToSpeech tts;
    private boolean ttsReady;
    private MediaActionSound sound;

    private TextView status;
    private LinearLayout permBox;
    private LinearLayout camBox;
    private LinearLayout doneBox;
    private Button timerBtn;
    private Button shutter;
    private CheckBox autoBox;
    private SharedPreferences prefs;

    private boolean cameraOn;
    private volatile boolean busy; // capturing or showing a finished picture
    private long lastSpeak;
    private String lastDir = "";
    private long lastGood;
    private long centredSince;
    private boolean centredSpoken;
    private boolean smileSpoken;
    private long autoBase;
    private Uri savedUri;
    private String savedWhere = "";

    @Override
    public Lifecycle getLifecycle() { return registry; }

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE);
        prefs = getSharedPreferences("selfie", Context.MODE_PRIVATE);
        exec = Executors.newSingleThreadExecutor();
        sound = new MediaActionSound();
        LinearLayout body = Ui.page(this, "Selfie", "Take a picture of yourself with voice help. The front camera finds your face on the phone, with no internet. "
                + "The app tells you by voice to move left, right, up or down until your face is in the middle, as you would see it in a mirror. "
                + "When your face is in the frame it says so, then says Smile. Press Take picture at any time, or switch on automatic. "
                + "Pictures are saved in your Pictures folder, in a folder named QuickSense Selfie.");
        status = Ui.text(this, "", 18, true);

        permBox = new LinearLayout(this);
        permBox.setOrientation(LinearLayout.VERTICAL);
        permBox.addView(Ui.text(this, "Camera permission needed. Selfie uses the front camera to find your face and take the picture. "
                + "Nothing is recorded or sent anywhere. Press Allow camera, then choose Allow in the phone's question.", 18, true));
        Button allow = Ui.bigButton(this, "Allow camera", "Allow camera", 0xFF2E7D32);
        permBox.addView(allow);
        allow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (Build.VERSION.SDK_INT >= 23) requestPermissions(new String[] {Manifest.permission.CAMERA}, REQ_CAMERA);
            }
        });
        body.addView(permBox);

        camBox = new LinearLayout(this);
        camBox.setOrientation(LinearLayout.VERTICAL);
        preview = new PreviewView(this);
        preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        float d = getResources().getDisplayMetrics().density;
        camBox.addView(preview, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.round(360 * d)));
        autoBox = new CheckBox(this);
        autoBox.setText("Take picture automatically after face is centred");
        autoBox.setTextSize(18);
        autoBox.setChecked(prefs.getBoolean("auto", false));
        camBox.addView(autoBox);
        timerBtn = Ui.bigButton(this, timerLabel(), "Timer", 0xFF546E7A);
        camBox.addView(timerBtn);
        shutter = Ui.bigButton(this, "Take picture", "Take picture", 0xFFC62828);
        camBox.addView(shutter);
        camBox.addView(status);
        body.addView(camBox);

        doneBox = new LinearLayout(this);
        doneBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(doneBox);

        autoBox.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton v, boolean on) {
                prefs.edit().putBoolean("auto", on).apply();
                resetCentred();
                timerBtn.setEnabled(on);
                say(on ? "Automatic picture is on. Timer " + timerSeconds() + " seconds." : "Automatic picture is off.", true);
            }
        });
        timerBtn.setEnabled(autoBox.isChecked());
        timerBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { chooseTimer(); }
        });
        shutter.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { capture(); }
        });

        tts = AppSettings.newTts(this, new TextToSpeech.OnInitListener() {
            @Override
            public void onInit(int st) { ttsReady = st == TextToSpeech.SUCCESS; }
        });

        if (hasPermission()) showCamera(); else showPermission();
    }

    private boolean hasPermission() {
        return Build.VERSION.SDK_INT < 23 || checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    private void showPermission() {
        permBox.setVisibility(View.VISIBLE);
        camBox.setVisibility(View.GONE);
    }

    private void showCamera() {
        permBox.setVisibility(View.GONE);
        camBox.setVisibility(View.VISIBLE);
        startCamera();
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req != REQ_CAMERA) return;
        if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) { showCamera(); return; }
        permBox.removeAllViews();
        permBox.addView(Ui.text(this, "The camera is not allowed, so Selfie cannot work. You can allow it in the app settings. Press Open app settings, choose Permissions, then Camera.", 18, true));
        Button s = Ui.bigButton(this, "Open app settings", "Open app settings", 0xFF1E88E5);
        permBox.addView(s);
        s.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()));
                startActivity(i);
            }
        });
    }

    // ---------------------------------------------------------------- settings

    private int timerSeconds() { return Math.max(3, Math.min(10, prefs.getInt("timer", 5))); }

    private String timerLabel() { return "Timer: " + timerSeconds() + " seconds. Press to change"; }

    private void chooseTimer() {
        String[] items = new String[8];
        for (int i = 0; i < 8; i++) items[i] = (i + 3) + " seconds";
        new AlertDialog.Builder(this).setTitle("Timer").setItems(items, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dlg, int which) {
                prefs.edit().putInt("timer", which + 3).apply();
                timerBtn.setText(timerLabel());
                resetCentred();
                say("Timer " + (which + 3) + " seconds.", true);
            }
        }).setNegativeButton("Cancel", null).show();
    }

    // ---------------------------------------------------------------- camera

    private void startCamera() {
        if (cameraOn) return;
        cameraOn = true;
        detector = FaceDetection.getClient(new FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                .setMinFaceSize(0.15f).build());
        final ListenableFuture<ProcessCameraProvider> fut = ProcessCameraProvider.getInstance(this);
        fut.addListener(new Runnable() {
            @Override
            public void run() {
                try {
                    bind(fut.get());
                } catch (Exception e) {
                    cameraOn = false;
                    status.setText("The camera could not be started.");
                }
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void bind(ProcessCameraProvider provider) {
        Preview pv = new Preview.Builder().build();
        pv.setSurfaceProvider(preview.getSurfaceProvider());
        imageCapture = new ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build();
        ImageAnalysis analysis = new ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build();
        analysis.setAnalyzer(exec, new ImageAnalysis.Analyzer() {
            @Override
            @ExperimentalGetImage
            public void analyze(final ImageProxy proxy) {
                Image img = proxy.getImage();
                if (img == null || busy) { proxy.close(); return; }
                int rot = proxy.getImageInfo().getRotationDegrees();
                final int w = (rot % 180 == 0) ? proxy.getWidth() : proxy.getHeight();
                final int h = (rot % 180 == 0) ? proxy.getHeight() : proxy.getWidth();
                Task<List<Face>> t = detector.process(InputImage.fromMediaImage(img, rot));
                t.addOnSuccessListener(new OnSuccessListener<List<Face>>() {
                    @Override
                    public void onSuccess(List<Face> faces) { handle(faces, w, h); }
                });
                t.addOnCompleteListener(new OnCompleteListener<List<Face>>() {
                    @Override
                    public void onComplete(Task<List<Face>> x) { proxy.close(); }
                });
            }
        });
        try {
            provider.unbindAll();
            provider.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, pv, imageCapture, analysis);
            status.setText("Camera is on. Point the front camera at your face.");
            say("Selfie is ready. Point the front camera at your face.", true);
        } catch (Exception e) {
            cameraOn = false;
            status.setText("This phone's front camera could not be used.");
        }
    }

    // ---------------------------------------------------------------- guidance

    private void say(String m, boolean flush) {
        status.setText(m);
        if (!ttsReady || tts == null) return;
        tts.speak(m, flush ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD, null, "selfie");
        lastSpeak = SystemClock.uptimeMillis();
    }

    private void resetCentred() {
        centredSince = 0;
        centredSpoken = false;
        smileSpoken = false;
        autoBase = 0;
        lastDir = "";
    }

    private void handle(List<Face> faces, int w, int h) {
        if (busy || !hasWindowFocus()) return;
        long now = SystemClock.uptimeMillis();
        if (faces == null || faces.isEmpty()) {
            if (now - lastGood > 700) resetCentred();
            if (now - lastSpeak > 4000) say("No face found. Point the camera at your face.", true);
            return;
        }
        Face f = faces.get(0);
        for (Face x : faces) if (x.getBoundingBox().width() * x.getBoundingBox().height() > f.getBoundingBox().width() * f.getBoundingBox().height()) f = x;
        Rect bb = f.getBoundingBox();
        float cx = bb.centerX() / (float) w;
        float cy = bb.centerY() / (float) h;
        float fw = bb.width() / (float) w;
        // The front camera image is not mirrored but the preview is, so a face at the right of
        // the picture is on the user's left in the mirror view: the user must move right.
        String dir = null;
        if (cx > 0.5f + TOL_X) dir = "Move right";
        else if (cx < 0.5f - TOL_X) dir = "Move left";
        else if (cy > 0.5f + TOL_Y) dir = "Move up";
        else if (cy < 0.5f - TOL_Y) dir = "Move down";
        else if (fw < 0.22f) dir = "Come closer";
        else if (fw > 0.75f) dir = "Move back";
        if (dir != null) {
            if (now - lastGood > 700) {
                resetCentred();
                if (!dir.equals(lastDir) ? now - lastSpeak > 1200 : now - lastSpeak > 2500) {
                    lastDir = dir;
                    say(dir, true);
                }
            }
            return;
        }
        lastGood = now;
        if (centredSince == 0) centredSince = now;
        boolean auto = autoBox.isChecked();
        if (!centredSpoken && now - centredSince >= 600) {
            centredSpoken = true;
            autoBase = now;
            say("Face is in the frame, you can take", true);
            if (!auto) say("Smile", false);
            return;
        }
        if (!auto || !centredSpoken) return;
        long fireAt = autoBase + timerSeconds() * 1000L;
        if (!smileSpoken && now >= fireAt - 1500) {
            smileSpoken = true;
            say("Smile", true);
        }
        if (now >= fireAt) {
            Float sp = f.getSmilingProbability();
            boolean smiling = sp != null && sp >= SMILE_MIN;
            if (smiling || now >= fireAt + 2000) capture();
        }
    }

    // ---------------------------------------------------------------- capture and save

    private void capture() {
        if (imageCapture == null || busy) {
            if (imageCapture == null) say("The camera is not ready yet.", true);
            return;
        }
        busy = true;
        try { sound.play(MediaActionSound.SHUTTER_CLICK); } catch (Exception e) { /* ignore */ }
        final File tmp = new File(getCacheDir(), "selfie-" + System.currentTimeMillis() + ".jpg");
        imageCapture.takePicture(new ImageCapture.OutputFileOptions.Builder(tmp).build(), exec, new ImageCapture.OnImageSavedCallback() {
            @Override
            public void onImageSaved(ImageCapture.OutputFileResults r) {
                String where = null;
                Uri u = null;
                try {
                    String name = "Selfie-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date()) + ".jpg";
                    if (Build.VERSION.SDK_INT >= 29) {
                        ContentValues cv = new ContentValues();
                        cv.put(MediaStore.Images.Media.DISPLAY_NAME, name);
                        cv.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
                        cv.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/QuickSense Selfie");
                        cv.put(MediaStore.Images.Media.IS_PENDING, 1);
                        u = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
                        if (u == null) throw new Exception("insert");
                        copy(tmp, getContentResolver().openOutputStream(u));
                        ContentValues done = new ContentValues();
                        done.put(MediaStore.Images.Media.IS_PENDING, 0);
                        getContentResolver().update(u, done, null, null);
                        where = "Pictures, in the folder QuickSense Selfie";
                    } else {
                        File dir = getExternalFilesDir(Environment.DIRECTORY_PICTURES);
                        if (dir == null) throw new Exception("no dir");
                        dir.mkdirs();
                        File out = new File(dir, name);
                        copy(tmp, new FileOutputStream(out));
                        u = FileProvider.getUriForFile(SelfieActivity.this, "com.quicksense.reader.fileprovider", out);
                        where = "the app's Pictures folder, Android, data, com.quicksense.reader, files, Pictures";
                    }
                } catch (Exception e) {
                    where = null;
                }
                tmp.delete();
                final String fw = where;
                final Uri fu = u;
                main.post(new Runnable() {
                    @Override
                    public void run() { finished(fu, fw); }
                });
            }

            @Override
            public void onError(ImageCaptureException e) {
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        busy = false;
                        resetCentred();
                        say("The picture could not be taken. Try again.", true);
                    }
                });
            }
        });
    }

    private static void copy(File src, OutputStream os) throws Exception {
        if (os == null) throw new Exception("no output");
        InputStream in = new FileInputStream(src);
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
        in.close();
        os.close();
    }

    private void finished(Uri u, String where) {
        doneBox.removeAllViews();
        if (where == null) {
            busy = false;
            resetCentred();
            say("The picture was taken but could not be saved. Try again.", true);
            return;
        }
        savedUri = u;
        savedWhere = where;
        say("Picture taken and saved. It is in " + where + ".", true);
        Button share = Ui.bigButton(this, "Share", "Share the picture", 0xFF1E88E5);
        Button again = Ui.bigButton(this, "Take another", "Take another picture", 0xFF2E7D32);
        doneBox.addView(share);
        doneBox.addView(again);
        share.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    Intent i = new Intent(Intent.ACTION_SEND);
                    i.setType("image/jpeg");
                    i.putExtra(Intent.EXTRA_STREAM, savedUri);
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(i, "Share the picture"));
                } catch (Exception e) {
                    status.setText("Could not share the picture.");
                }
            }
        });
        again.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                doneBox.removeAllViews();
                resetCentred();
                busy = false;
                say("Ready. Point the camera at your face.", true);
            }
        });
    }

    // ---------------------------------------------------------------- lifecycle

    @Override
    protected void onStart() {
        super.onStart();
        registry.handleLifecycleEvent(Lifecycle.Event.ON_START);
    }

    @Override
    protected void onResume() {
        super.onResume();
        registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME);
    }

    @Override
    protected void onPause() {
        registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE);
        if (tts != null) tts.stop();
        super.onPause();
    }

    @Override
    protected void onStop() {
        registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY);
        if (tts != null) { tts.stop(); tts.shutdown(); }
        if (detector != null) detector.close();
        if (exec != null) exec.shutdown();
        if (sound != null) sound.release();
        super.onDestroy();
    }
}
