package com.quicksense.reader;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.LifecycleRegistry;

import com.google.common.util.concurrent.ListenableFuture;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Shared base for the back camera screens: permission flow, preview, speech. */
public abstract class CamActivity extends Activity implements LifecycleOwner {
    private static final int REQ_CAMERA = 71;
    private final LifecycleRegistry registry = new LifecycleRegistry(this);
    protected final Handler main = new Handler(Looper.getMainLooper());
    protected ExecutorService exec;
    protected PreviewView preview;
    protected TextToSpeech tts;
    protected boolean ttsReady;
    protected TextView status;
    protected LinearLayout body;
    protected LinearLayout permBox;
    protected LinearLayout camBox;
    private boolean cameraOn;

    @Override
    public Lifecycle getLifecycle() { return registry; }

    protected abstract String screenTitle();
    protected abstract String intro();
    protected abstract String permText();
    /** Add controls under the preview. */
    protected abstract void buildControls(LinearLayout box);
    /** Bind the camera use cases; the preview use case is given. */
    protected abstract void bindUseCases(ProcessCameraProvider p, Preview pv) throws Exception;
    protected void onCameraReady() {}

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE);
        exec = Executors.newSingleThreadExecutor();
        body = Ui.page(this, screenTitle(), intro());
        permBox = new LinearLayout(this);
        permBox.setOrientation(LinearLayout.VERTICAL);
        permBox.addView(Ui.text(this, permText(), 18, true));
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
        camBox.addView(preview, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.round(320 * d)));
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        buildControls(camBox);
        camBox.addView(status);
        body.addView(camBox);
        tts = AppSettings.newTts(this, new TextToSpeech.OnInitListener() {
            @Override
            public void onInit(int st) { ttsReady = st == TextToSpeech.SUCCESS; }
        });
        if (hasPermission()) showCamera(); else showPermission();
    }

    protected boolean hasPermission() {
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
        permBox.addView(Ui.text(this, "The camera is not allowed, so this screen cannot work. You can allow it in the app settings. Press Open app settings, choose Permissions, then Camera.", 18, true));
        Button s = Ui.bigButton(this, "Open app settings", "Open app settings", 0xFF1E88E5);
        permBox.addView(s);
        s.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
            }
        });
    }

    private void startCamera() {
        if (cameraOn) return;
        cameraOn = true;
        final ListenableFuture<ProcessCameraProvider> fut = ProcessCameraProvider.getInstance(this);
        fut.addListener(new Runnable() {
            @Override
            public void run() {
                try {
                    ProcessCameraProvider p = fut.get();
                    Preview pv = new Preview.Builder().build();
                    pv.setSurfaceProvider(preview.getSurfaceProvider());
                    p.unbindAll();
                    bindUseCases(p, pv);
                    onCameraReady();
                } catch (Exception e) {
                    cameraOn = false;
                    status.setText("The camera could not be started.");
                }
            }
        }, ContextCompat.getMainExecutor(this));
    }

    protected void say(String m, boolean flush) {
        status.setText(m);
        if (ttsReady && tts != null) tts.speak(m, flush ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD, null, "cam");
    }

    @Override protected void onStart() { super.onStart(); registry.handleLifecycleEvent(Lifecycle.Event.ON_START); }
    @Override protected void onResume() { super.onResume(); registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME); }
    @Override
    protected void onPause() {
        registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE);
        if (tts != null) tts.stop();
        super.onPause();
    }
    @Override protected void onStop() { registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP); super.onStop(); }
    @Override
    protected void onDestroy() {
        registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY);
        main.removeCallbacksAndMessages(null);
        if (tts != null) { tts.stop(); tts.shutdown(); }
        if (exec != null) exec.shutdown();
        super.onDestroy();
    }
}
