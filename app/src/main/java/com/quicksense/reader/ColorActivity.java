package com.quicksense.reader;

import android.media.Image;
import android.os.SystemClock;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.LinearLayout;

import androidx.camera.core.CameraSelector;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;

import java.nio.ByteBuffer;

/** Color Identifier: names the colour at the centre of the camera view. */
public class ColorActivity extends CamActivity {
    private volatile String current = "";
    private volatile String currentFull = "";
    private boolean continuous;
    private String lastSpoken = "";
    private long lastSpeakAt;
    private long lastShown;

    @Override protected String screenTitle() { return "Color Identifier"; }

    @Override
    protected String intro() {
        return "Point the camera at an object. The app names the colour at the centre of the view, such as dark blue or light green, and shows its hex code. "
                + "Press Say color to hear it. Switch on Speak continuously to hear it whenever the colour changes. "
                + "Lighting changes colours, so use steady light. Nothing is sent anywhere.";
    }

    @Override
    protected String permText() {
        return "Camera permission needed. Color Identifier uses the camera to see the colour at the centre. Nothing is recorded or sent anywhere. Press Allow camera, then choose Allow in the phone's question.";
    }

    @Override
    protected void buildControls(LinearLayout box) {
        Button say = Ui.bigButton(this, "Say color", "Say color", 0xFFAD1457);
        box.addView(say);
        CheckBox cont = new CheckBox(this);
        cont.setText("Speak continuously");
        cont.setTextSize(18);
        box.addView(cont);
        say.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (currentFull.isEmpty()) say("No colour yet. Point the camera at an object.", true);
                else say(currentFull, true);
            }
        });
        cont.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean on) {
                continuous = on;
                lastSpoken = "";
                say(on ? "Speaking continuously." : "Continuous speech is off.", true);
            }
        });
    }

    @Override
    protected void bindUseCases(ProcessCameraProvider p, Preview pv) throws Exception {
        ImageAnalysis an = new ImageAnalysis.Builder().setTargetResolution(new android.util.Size(480, 640)).setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build();
        an.setAnalyzer(exec, new ImageAnalysis.Analyzer() {
            @Override
            @ExperimentalGetImage
            public void analyze(ImageProxy proxy) {
                try {
                    Image img = proxy.getImage();
                    if (img != null && img.getFormat() == android.graphics.ImageFormat.YUV_420_888) sample(img);
                } catch (Exception ignored) {
                } finally {
                    proxy.close();
                }
            }
        });
        p.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, pv, an);
        status.setText("Camera is on. Point it at an object.");
    }

    private static int clamp(int v) { return v < 0 ? 0 : (v > 255 ? 255 : v); }

    private long lastSampled;

    private void sample(Image img) {
        long t0 = SystemClock.uptimeMillis();
        if (t0 - lastSampled < 200) return;
        lastSampled = t0;
        int w = img.getWidth(), h = img.getHeight();
        Image.Plane[] pl = img.getPlanes();
        ByteBuffer yb = pl[0].getBuffer(), ub = pl[1].getBuffer(), vb = pl[2].getBuffer();
        int ys = pl[0].getRowStride(), us = pl[1].getRowStride(), vs = pl[2].getRowStride();
        int up = pl[1].getPixelStride(), vp = pl[2].getPixelStride();
        long r = 0, g = 0, b = 0;
        int n = 0;
        int x0 = w * 2 / 5, x1 = w * 3 / 5, y0 = h * 2 / 5, y1 = h * 3 / 5;
        for (int y = y0; y < y1; y += 3) {
            for (int x = x0; x < x1; x += 3) {
                int Y = yb.get(y * ys + x) & 0xFF;
                int U = (ub.get((y / 2) * us + (x / 2) * up) & 0xFF) - 128;
                int V = (vb.get((y / 2) * vs + (x / 2) * vp) & 0xFF) - 128;
                r += clamp((int) (Y + 1.402f * V));
                g += clamp((int) (Y - 0.344f * U - 0.714f * V));
                b += clamp((int) (Y + 1.772f * U));
                n++;
            }
        }
        if (n == 0) return;
        final int R = (int) (r / n), G = (int) (g / n), B = (int) (b / n);
        final String name = ColorNamer.name(R, G, B);
        final String hex = String.format("#%02X%02X%02X", R, G, B);
        current = name;
        currentFull = name + ", " + hex.replace("#", "hex ");
        long now = SystemClock.uptimeMillis();
        if (now - lastShown < 400) return;
        lastShown = now;
        main.post(new Runnable() {
            @Override
            public void run() {
                status.setText(name + ", " + hex);
                if (continuous && ttsReady && !name.equals(lastSpoken) && SystemClock.uptimeMillis() - lastSpeakAt > 1500) {
                    lastSpoken = name;
                    lastSpeakAt = SystemClock.uptimeMillis();
                    tts.speak(name, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "color");
                }
            }
        });
    }
}
