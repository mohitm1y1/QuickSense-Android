package com.quicksense.reader;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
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
import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeWriter;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** QR Code Scanner and Generator. Everything happens on the phone. Nothing is stored or uploaded. */
public class QrActivity extends Activity implements LifecycleOwner {
    private static final int REQ_CAMERA = 81, REQ_IMAGE = 82, REQ_SAVE = 83;
    private final LifecycleRegistry registry = new LifecycleRegistry(this);
    private final Handler main = new Handler(Looper.getMainLooper());
    private ExecutorService exec;

    private LinearLayout scanPanel, genPanel;
    private Button scanTab, genTab;
    // scanner
    private TextView scanStatus, resultText;
    private LinearLayout permBox, camBox, resultActions;
    private PreviewView preview;
    private Button pauseBtn, torchBtn, openLinkBtn, wifiBtn;
    private Camera camera;
    private boolean cameraOn, scanning = true, torch;
    private String lastRaw = "";
    private long lastTry;
    /** Set when a link was sent to the browser, so coming back starts scanning again on its own. */
    private boolean scanOnReturn;
    private Button retryBtn;
    // generator
    private TextView genStatus;
    private int genType; // 0 text, 1 link, 2 wifi
    private int security; // 0 WPA, 1 WEP, 2 none
    private EditText textBox, linkBox, ssidBox, passBox;
    private LinearLayout textGroup, linkGroup, wifiGroup;
    private Button secBtn;
    private ImageView qrView;
    private LinearLayout genActions;
    private Bitmap qrBitmap;
    private String qrContent = "";
    private static final String[] SEC = {"WPA or WPA2", "WEP", "No password"};

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE);
        exec = Executors.newSingleThreadExecutor();
        float d = getResources().getDisplayMetrics().density;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        scanPanel = buildScanner();
        genPanel = buildGenerator();
        root.addView(scanPanel, new LinearLayout.LayoutParams(-1, 0, 1f));
        root.addView(genPanel, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setPadding(Math.round(12 * d), Math.round(4 * d), Math.round(12 * d), 0);
        scanTab = Ui.bigButton(this, "Scanner", "Scanner tab", 0xFF1565C0);
        genTab = Ui.bigButton(this, "Generator", "Generator tab", 0xFF546E7A);
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, -2, 1f);
        l1.setMargins(Math.round(4 * d), 0, Math.round(4 * d), 0);
        scanTab.setLayoutParams(l1);
        genTab.setLayoutParams(l1);
        tabs.addView(scanTab);
        tabs.addView(genTab);
        root.addView(tabs);
        root.addView(Ui.bar(this, true));
        setContentView(root);
        scanTab.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { showTab(0); } });
        genTab.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { showTab(1); } });
        showTab(0);
            handleIncoming(getIntent());
}

    private void showTab(int t) {
        scanPanel.setVisibility(t == 0 ? View.VISIBLE : View.GONE);
        genPanel.setVisibility(t == 1 ? View.VISIBLE : View.GONE);
        scanTab.setSelected(t == 0);
        scanTab.setContentDescription(t == 0 ? "Scanner tab, selected" : "Scanner tab, not selected");
        genTab.setContentDescription(t == 1 ? "Generator tab, selected" : "Generator tab, not selected");
        ((android.graphics.drawable.GradientDrawable) scanTab.getBackground()).setColor(t == 0 ? 0xFF1565C0 : 0xFF78909C);
        ((android.graphics.drawable.GradientDrawable) genTab.getBackground()).setColor(t == 1 ? 0xFF1565C0 : 0xFF78909C);
        if (t == 0) {
            if (hasCamPermission()) startCamera(); else showPermission();
            scanStatus.setText(scanStatus.getText());
        } else {
            genStatus.setText("Generator. Choose Text, Link or Wi-Fi, fill in the boxes, then press Create code.");
            if (camera != null) setTorch(false);
        }
    }

    // ---------------------------------------------------------------- scanner

    private LinearLayout buildScanner() {
        ScrollView sv = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        body.setPadding(pad, pad, pad, pad);
        TextView h = Ui.text(this, "QR Code Scanner", 30, true);
        h.setTypeface(null, android.graphics.Typeface.BOLD);
        h.setAccessibilityHeading(true);
        body.addView(h);
        body.addView(Ui.text(this, "Point the camera at a QR code, or choose a picture that has one. "
                + "The result is shown first. Nothing is opened, paid or saved by itself. Everything is read on your phone and nothing is uploaded.", 17, true));
        scanStatus = Ui.text(this, "Starting the camera.", 18, true);
        scanStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(scanStatus);
        permBox = new LinearLayout(this);
        permBox.setOrientation(LinearLayout.VERTICAL);
        permBox.addView(Ui.text(this, "To scan with the camera, allow camera access. You can still choose a picture without it.", 18, true));
        Button allow = Ui.bigButton(this, "Allow camera", "Allow camera", 0xFF2E7D32);
        permBox.addView(allow);
        allow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (Build.VERSION.SDK_INT >= 23) requestPermissions(new String[] {Manifest.permission.CAMERA}, REQ_CAMERA); }
        });
        body.addView(permBox);
        camBox = new LinearLayout(this);
        camBox.setOrientation(LinearLayout.VERTICAL);
        preview = new PreviewView(this);
        preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        float d = getResources().getDisplayMetrics().density;
        camBox.addView(preview, new LinearLayout.LayoutParams(-1, Math.round(280 * d)));
        pauseBtn = Ui.bigButton(this, "Pause", "Pause scanning", 0xFF546E7A);
        torchBtn = Ui.bigButton(this, "Torch", "Torch, off", 0xFFF9A825);
        camBox.addView(pauseBtn);
        camBox.addView(torchBtn);
        retryBtn = Ui.bigButton(this, "Try again", "Try again", 0xFF2E7D32);
        retryBtn.setVisibility(View.GONE);
        camBox.addView(retryBtn);
        body.addView(camBox);
        Button pick = Ui.bigButton(this, "Choose image", "Choose image", 0xFF00897B);
        body.addView(pick);
        TextView rh = Ui.text(this, "Result", 22, true);
        rh.setTypeface(null, android.graphics.Typeface.BOLD);
        rh.setAccessibilityHeading(true);
        body.addView(rh);
        resultText = Ui.text(this, "No code scanned yet.", 18, true);
        body.addView(resultText);
        resultActions = new LinearLayout(this);
        resultActions.setOrientation(LinearLayout.VERTICAL);
        resultActions.setVisibility(View.GONE);
        Button copy = Ui.bigButton(this, "Copy result", "Copy result", 0xFF1E88E5);
        Button share = Ui.bigButton(this, "Share result", "Share result", 0xFF8E24AA);
        openLinkBtn = Ui.bigButton(this, "Open link", "Open link in your browser", 0xFF6D4C41);
        wifiBtn = Ui.bigButton(this, "Open Wi-Fi settings", "Open Wi-Fi settings", 0xFF00838F);
        Button again = Ui.bigButton(this, "Scan again", "Scan again", 0xFF2E7D32);
        resultActions.addView(copy);
        resultActions.addView(share);
        resultActions.addView(openLinkBtn);
        resultActions.addView(wifiBtn);
        resultActions.addView(again);
        body.addView(resultActions);
        sv.addView(body);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(sv, new LinearLayout.LayoutParams(-1, -1));

        pauseBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                scanning = !scanning;
                pauseBtn.setText(scanning ? "Pause" : "Resume");
                pauseBtn.setContentDescription(scanning ? "Pause scanning" : "Resume scanning");
                scanStatus.setText(scanning ? "Scanning. Point the camera at a code." : "Scanning paused.");
            }
        });
        retryBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                retryBtn.setVisibility(View.GONE);
                cameraOn = false;
                startCamera();
            }
        });
        torchBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (camera == null || !camera.getCameraInfo().hasFlashUnit()) { scanStatus.setText("This phone has no torch for the camera."); return; }
                setTorch(!torch);
            }
        });
        pick.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("image/*");
                try { startActivityForResult(i, REQ_IMAGE); } catch (Exception e) { scanStatus.setText("No picture chooser is available."); }
            }
        });
        copy.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("QR", lastRaw));
                scanStatus.setText("Copied.");
            }
        });
        share.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType("text/plain");
                i.putExtra(Intent.EXTRA_TEXT, lastRaw);
                startActivity(Intent.createChooser(i, "Share result"));
            }
        });
        openLinkBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (openKind.isEmpty()) return;
                handOver(openKind, openUri);
            }
        });
        wifiBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS)); }
        });
        again.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                lastRaw = "";
                resultText.setText("No code scanned yet.");
                resultActions.setVisibility(View.GONE);
                scanning = true;
                pauseBtn.setText("Pause");
                pauseBtn.setContentDescription("Pause scanning");
                scanStatus.setText("Scanning. Point the camera at a code.");
            }
        });
        return wrap;
    }

    private boolean hasCamPermission() {
        return Build.VERSION.SDK_INT < 23 || checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    private void showPermission() {
        permBox.setVisibility(View.VISIBLE);
        camBox.setVisibility(View.GONE);
        scanStatus.setText("Camera permission is needed to scan with the camera.");
    }

    private void setTorch(boolean on) {
        torch = on;
        if (camera != null) camera.getCameraControl().enableTorch(on);
        torchBtn.setContentDescription(on ? "Torch, on" : "Torch, off");
        torchBtn.setText(on ? "Torch on" : "Torch");
        scanStatus.setText(on ? "Torch is on." : "Torch is off.");
    }

    private void startCamera() {
        permBox.setVisibility(View.GONE);
        camBox.setVisibility(View.VISIBLE);
        if (cameraOn) return;
        cameraOn = true;
        scanStatus.setText("Starting the camera.");
        final ListenableFuture<ProcessCameraProvider> fut = ProcessCameraProvider.getInstance(this);
        fut.addListener(new Runnable() {
            @Override public void run() {
                try {
                    ProcessCameraProvider p = fut.get();
                    Preview pv = new Preview.Builder().build();
                    pv.setSurfaceProvider(preview.getSurfaceProvider());
                    ImageAnalysis ia = new ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build();
                    ia.setAnalyzer(exec, new ImageAnalysis.Analyzer() {
                        @Override public void analyze(ImageProxy img) { analyzeFrame(img); }
                    });
                    p.unbindAll();
                    camera = p.bindToLifecycle(QrActivity.this, CameraSelector.DEFAULT_BACK_CAMERA, pv, ia);
                    retryBtn.setVisibility(View.GONE);
                    scanStatus.setText("Camera on. Scanning. Point it at a code.");
                } catch (Exception e) {
                    cameraOn = false;
                    retryBtn.setVisibility(View.VISIBLE);
                    scanStatus.setText("The camera could not be started. Press Try again, or choose a picture instead.");
                }
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void analyzeFrame(ImageProxy img) {
        try {
            long now = System.currentTimeMillis();
            if (!scanning || now - lastTry < 250) return;
            lastTry = now;
            ImageProxy.PlaneProxy pl = img.getPlanes()[0];
            ByteBuffer buf = pl.getBuffer();
            int w = img.getWidth(), h = img.getHeight(), rs = pl.getRowStride();
            byte[] data = new byte[buf.remaining()];
            buf.get(data);
            PlanarYUVLuminanceSource src = new PlanarYUVLuminanceSource(data, rs, h, 0, 0, w, h, false);
            MultiFormatReader r = new MultiFormatReader();
            Result res = null;
            try { res = r.decodeWithState(new BinaryBitmap(new HybridBinarizer(src))); } catch (Exception ignored) {}
            if (res == null) try { res = new MultiFormatReader().decodeWithState(new BinaryBitmap(new HybridBinarizer(src.invert()))); } catch (Exception ignored) {}
            if (res != null && res.getText() != null) {
                final String t = res.getText();
                scanning = false;
                main.post(new Runnable() { @Override public void run() { showResult(t); } });
            }
        } catch (Throwable ignored) {
        } finally {
            img.close();
        }
    }

    private static String unesc(String s) {
        return s.replace("\\;", ";").replace("\\,", ",").replace("\\:", ":").replace("\\\\", "\\");
    }

    private static String wifiField(String raw, String key) {
        String body = raw.substring(5);
        int i = 0;
        while (i < body.length()) {
            int c = body.indexOf(':', i);
            if (c < 0) break;
            String k = body.substring(i, c);
            StringBuilder v = new StringBuilder();
            int j = c + 1;
            while (j < body.length() && body.charAt(j) != ';') {
                if (body.charAt(j) == '\\' && j + 1 < body.length()) { v.append(body.charAt(j + 1)); j += 2; }
                else { v.append(body.charAt(j)); j++; }
            }
            if (k.equals(key)) return v.toString();
            i = j + 1;
        }
        return "";
    }

    /**
     * What a scanned code is, and where it should go. The phone's own chooser picks the app, so a
     * payment code offers payment apps and a web address offers browsers, instead of everything
     * being forced into one browser.
     */
    private static final String[] SAFE_SCHEMES = {"http", "https", "upi", "tel", "sms", "smsto", "mailto", "geo"};
    /** Empty while the result is a text, a Wi-Fi code or something no app can take. */
    private String openKind = "", openUri = "";

    private void showResult(String raw) {
        lastRaw = raw;
        String low = raw.trim().toLowerCase();
        String scheme = schemeOf(raw.trim());
        boolean wifi = raw.startsWith("WIFI:");
        boolean link = "http".equals(scheme) || "https".equals(scheme);
        boolean upi = "upi".equals(scheme);
        String phone = wifi || link || upi ? null : phoneFrom(raw);
        boolean other = !wifi && !link && !upi && phone == null && safeScheme(scheme);
        String shown;
        if (wifi) {
            String ssid = wifiField(raw, "S"), type = wifiField(raw, "T"), pw = wifiField(raw, "P");
            shown = "Wi-Fi network. Name: " + (ssid.isEmpty() ? "none" : ssid) + ". Security: " + (type.isEmpty() || type.equalsIgnoreCase("nopass") ? "no password" : type)
                    + ". " + (pw.isEmpty() ? "" : "Password: " + pw + ". ") + "The password is only shown here and is not saved. Press Open Wi-Fi settings to connect yourself.";
        } else if (link) {
            shown = "Web link: " + raw.trim() + ". Not opened yet.";
        } else if (upi) {
            shown = QrReaderDescribe(raw);
        } else if (phone != null) {
            shown = "Phone number: " + phone + ". Not dialled yet.";
        } else if (other) {
            shown = "This code asks to open: " + raw.trim() + ". Not opened yet.";
        } else {
            shown = "Text: " + raw;
        }

        openKind = "";
        openUri = "";
        if (link) { openKind = "link"; openUri = raw.trim(); }
        else if (upi) { openKind = "upi"; openUri = raw.trim(); }
        else if (phone != null) { openKind = "phone"; openUri = phone; }
        else if (other) { openKind = "other"; openUri = raw.trim(); }

        if ("link".equals(openKind)) { openLinkBtn.setText("Open link"); openLinkBtn.setContentDescription("Open link"); }
        else if ("upi".equals(openKind)) { openLinkBtn.setText("Pay with an app"); openLinkBtn.setContentDescription("Pay with an app"); }
        else if ("phone".equals(openKind)) { openLinkBtn.setText("Dial"); openLinkBtn.setContentDescription("Dial"); }
        else if ("other".equals(openKind)) { openLinkBtn.setText("Open with an app"); openLinkBtn.setContentDescription("Open with an app"); }

        resultText.setText(shown);
        resultActions.setVisibility(View.VISIBLE);
        openLinkBtn.setVisibility(openKind.isEmpty() ? View.GONE : View.VISIBLE);
        wifiBtn.setVisibility(wifi ? View.VISIBLE : View.GONE);
        scanStatus.setText("Code found. " + shown);
        resultText.requestFocus();
        resultText.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED);
        if (!openKind.isEmpty()) askToOpen();
    }

    private static String schemeOf(String raw) {
        int c = raw.indexOf(':');
        if (c <= 0) return "";
        String s = raw.substring(0, c).toLowerCase(java.util.Locale.US);
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            boolean ok = (ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9') || ch == '+' || ch == '-' || ch == '.';
            if (!ok) return "";
        }
        return s;
    }

    private static boolean safeScheme(String scheme) {
        for (String one : SAFE_SCHEMES) if (one.equals(scheme)) return true;
        return false;
    }

    /** A code that is only a phone number: digits with an optional plus, spaces, dashes or brackets. */
    private static String phoneFrom(String raw) {
        String t = raw.trim();
        if (t.toLowerCase(java.util.Locale.US).startsWith("tel:")) t = t.substring(4).trim();
        int digits = 0;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c >= '0' && c <= '9') digits++;
            else if (c != '+' && c != '-' && c != ' ' && c != '(' && c != ')') return null;
        }
        return digits >= 6 ? t : null;
    }

    /** The site part of a link, for the question. A whole tracking address read aloud is no use. */
    private static String siteName(String link) {
        try {
            String host = Uri.parse(link).getHost();
            if (host == null || host.isEmpty()) return "this address";
            return host.startsWith("www.") ? host.substring(4) : host;
        } catch (Exception e) {
            return "this address";
        }
    }

    /**
     * One short question before the code leaves the app, because a code can point anywhere. It comes
     * after the result has been announced, so the result is heard first and not cut off.
     */
    private void askToOpen() {
        final String kind = openKind, uri = openUri;
        if (kind.isEmpty()) return;
        String title, question;
        if ("upi".equals(kind)) {
            title = "Choose a payment app?";
            question = "UPI payment code. " + upiSummary(uri) + " Choose a payment app? Nothing is paid until you confirm there.";
        } else if ("phone".equals(kind)) {
            title = "Dial this number?";
            question = "Phone number: " + uri + ". Choose an app to dial it?";
        } else if ("other".equals(kind)) {
            title = "Open with an app?";
            question = "This code asks to open " + uri + ". Choose an app?";
        } else {
            title = "Open link?";
            question = "This code points to " + siteName(uri) + ". Choose an app to open it?";
        }
        final String t = title, q = question;
        main.postDelayed(new Runnable() {
            @Override public void run() {
                if (isFinishing() || isDestroyed()) return;
                // He may have pressed Scan again in the moment before this opened: the code is gone then.
                if (!uri.equals(openUri) || !kind.equals(openKind)) return;
                new android.app.AlertDialog.Builder(QrActivity.this)
                        .setTitle(t)
                        .setMessage(q)
                        .setPositiveButton("Open", new android.content.DialogInterface.OnClickListener() {
                            @Override public void onClick(android.content.DialogInterface d, int w) { handOver(kind, uri); }
                        })
                        .setNegativeButton("Not now", new android.content.DialogInterface.OnClickListener() {
                            @Override public void onClick(android.content.DialogInterface d, int w) {
                                scanStatus.setText("Not opened. It stays on the screen, and the button still works.");
                            }
                        })
                        .show();
            }
        }, 700);
    }

    /** The payee and amount of a UPI code, in words, for the question. */
    private String upiSummary(String uri) {
        try {
            Uri u = Uri.parse(uri);
            String pn = u.getQueryParameter("pn"), pa = u.getQueryParameter("pa"), am = u.getQueryParameter("am");
            StringBuilder sb = new StringBuilder();
            sb.append(pn == null || pn.isEmpty() ? (pa == null || pa.isEmpty() ? "" : "Payee id " + pa + ".") : "Payee: " + pn + ".");
            if (am != null && !am.isEmpty()) sb.append(" Amount: rupees ").append(am).append(".");
            return sb.length() == 0 ? "" : sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    /**
     * Hands the code to the phone's own chooser, so he picks the app: payment apps for a UPI code,
     * browsers for a link, the dialler for a number. Nothing is opened by QuickSense itself.
     */
    private void handOver(String kind, String uri) {
        Intent target;
        String chooserTitle;
        if ("phone".equals(kind)) {
            target = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + uri));
            chooserTitle = "Call with";
        } else {
            target = new Intent(Intent.ACTION_VIEW, Uri.parse(uri));
            chooserTitle = "upi".equals(kind) ? "Pay with" : "link".equals(kind) ? "Open link with" : "Open with";
        }
        if (getPackageManager().queryIntentActivities(target, 0).isEmpty()) {
            scanStatus.setText("No app on this phone can open that.");
            return;
        }
        try {
            scanOnReturn = true;
            startActivity(Intent.createChooser(target, chooserTitle));
            scanStatus.setText("Choose the app to use.");
        } catch (Exception e) {
            scanOnReturn = false;
            scanStatus.setText("No app on this phone can open that.");
        }
    }

    private String QrReaderDescribe(String t) {
        Uri u = Uri.parse(t);
        StringBuilder sb = new StringBuilder("UPI payment code. ");
        String pn = u.getQueryParameter("pn"), pa = u.getQueryParameter("pa"), am = u.getQueryParameter("am");
        if (pn != null && !pn.isEmpty()) sb.append("Payee name: ").append(pn).append(". ");
        if (pa != null && !pa.isEmpty()) sb.append("UPI ID: ").append(pa).append(". ");
        if (am != null && !am.isEmpty()) sb.append("Amount: ").append(am).append(". ");
        sb.append("Nothing has been paid. Press Pay with an app to choose one.");
        return sb.toString();
    }

    // ---------------------------------------------------------------- generator

    private LinearLayout buildGenerator() {
        ScrollView sv = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        body.setPadding(pad, pad, pad, pad);
        TextView h = Ui.text(this, "QR Code Generator", 30, true);
        h.setTypeface(null, android.graphics.Typeface.BOLD);
        h.setAccessibilityHeading(true);
        body.addView(h);
        body.addView(Ui.text(this, "Make a QR code from text, a web link or Wi-Fi details. It is made on your phone. Nothing is stored or uploaded, and Wi-Fi passwords are never saved.", 17, true));
        genStatus = Ui.text(this, "", 18, true);
        genStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(genStatus);
        LinearLayout types = new LinearLayout(this);
        types.setOrientation(LinearLayout.VERTICAL);
        Button bt = Ui.bigButton(this, "Text", "Text", 0xFF1E88E5);
        Button bl = Ui.bigButton(this, "Link", "Link", 0xFF00897B);
        Button bw = Ui.bigButton(this, "Wi-Fi", "Wi-Fi", 0xFF8E24AA);
        types.addView(bt);
        types.addView(bl);
        types.addView(bw);
        body.addView(types);
        textGroup = group(body);
        textBox = box(textGroup, "Text", "Text, edit box", true);
        linkGroup = group(body);
        linkBox = box(linkGroup, "Web link", "Web link, edit box", false);
        linkBox.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        wifiGroup = group(body);
        ssidBox = box(wifiGroup, "Network name", "Network name, edit box", false);
        passBox = box(wifiGroup, "Password", "Wi-Fi password, edit box. It is not saved.", false);
        passBox.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        secBtn = Ui.bigButton(this, "Security: " + SEC[0], "Security. Now: " + SEC[0], 0xFF546E7A);
        wifiGroup.addView(secBtn);
        Button create = Ui.bigButton(this, "Create code", "Create code", 0xFF2E7D32);
        body.addView(create);
        qrView = new ImageView(this);
        qrView.setAdjustViewBounds(true);
        qrView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        body.addView(qrView, new LinearLayout.LayoutParams(-1, -2));
        genActions = new LinearLayout(this);
        genActions.setOrientation(LinearLayout.VERTICAL);
        genActions.setVisibility(View.GONE);
        Button copy = Ui.bigButton(this, "Copy content", "Copy content", 0xFF1E88E5);
        Button share = Ui.bigButton(this, "Share image", "Share image", 0xFF8E24AA);
        Button save = Ui.bigButton(this, "Save image", "Save image", 0xFF00838F);
        genActions.addView(copy);
        genActions.addView(share);
        genActions.addView(save);
        body.addView(genActions);
        sv.addView(body);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(sv, new LinearLayout.LayoutParams(-1, -1));
        setType(0);
        bt.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { setType(0); } });
        bl.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { setType(1); } });
        bw.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { setType(2); } });
        secBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                security = (security + 1) % 3;
                secBtn.setText("Security: " + SEC[security]);
                secBtn.setContentDescription("Security. Now: " + SEC[security]);
                genStatus.setText("Security: " + SEC[security] + ".");
            }
        });
        create.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { create(); } });
        copy.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("QR", qrContent));
                genStatus.setText("Copied.");
            }
        });
        share.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { shareImage(); } });
        save.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("image/png");
                i.putExtra(Intent.EXTRA_TITLE, "QR code.png");
                try { startActivityForResult(i, REQ_SAVE); } catch (Exception e) { genStatus.setText("No save screen is available."); }
            }
        });
        return wrap;
    }

    private LinearLayout group(LinearLayout body) {
        LinearLayout g = new LinearLayout(this);
        g.setOrientation(LinearLayout.VERTICAL);
        body.addView(g);
        return g;
    }

    private EditText box(LinearLayout g, String hint, String desc, boolean multi) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setContentDescription(desc);
        e.setTextSize(18);
        if (multi) { e.setMinLines(3); e.setGravity(android.view.Gravity.TOP); e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE); }
        else e.setSingleLine(true);
        g.addView(e);
        return e;
    }

    private void setType(int t) {
        genType = t;
        textGroup.setVisibility(t == 0 ? View.VISIBLE : View.GONE);
        linkGroup.setVisibility(t == 1 ? View.VISIBLE : View.GONE);
        wifiGroup.setVisibility(t == 2 ? View.VISIBLE : View.GONE);
        genStatus.setText((t == 0 ? "Text" : t == 1 ? "Link" : "Wi-Fi") + " selected.");
    }

    private static String wesc(String s) {
        return s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace(":", "\\:").replace("\"", "\\\"");
    }

    private void create() {
        String c;
        if (genType == 0) c = textBox.getText().toString();
        else if (genType == 1) {
            c = linkBox.getText().toString().trim();
            if (!c.isEmpty() && !c.contains("://")) c = "https://" + c;
        } else {
            String ssid = ssidBox.getText().toString();
            if (ssid.isEmpty()) { genStatus.setText("Type the network name first."); return; }
            String t = security == 0 ? "WPA" : security == 1 ? "WEP" : "nopass";
            c = "WIFI:T:" + t + ";S:" + wesc(ssid) + ";" + (security == 2 ? "" : "P:" + wesc(passBox.getText().toString()) + ";") + ";";
        }
        if (c.trim().isEmpty()) { genStatus.setText("Type something first."); return; }
        try {
            BitMatrix m = new QRCodeWriter().encode(c, BarcodeFormat.QR_CODE, 700, 700, java.util.Collections.singletonMap(com.google.zxing.EncodeHintType.MARGIN, 2));
            Bitmap bmp = Bitmap.createBitmap(m.getWidth(), m.getHeight(), Bitmap.Config.ARGB_8888);
            for (int x = 0; x < m.getWidth(); x++) for (int y = 0; y < m.getHeight(); y++) bmp.setPixel(x, y, m.get(x, y) ? Color.BLACK : Color.WHITE);
            qrBitmap = bmp;
            qrContent = c;
            qrView.setImageBitmap(bmp);
            genActions.setVisibility(View.VISIBLE);
            genStatus.setText("Code created. Use Copy content, Share image or Save image below.");
            genActions.requestFocus();
        } catch (Exception e) {
            genStatus.setText("That is too long for a QR code. Shorten it and try again.");
        }
    }

    private void shareImage() {
        if (qrBitmap == null) return;
        try {
            File dir = new File(getCacheDir(), "share");
            dir.mkdirs();
            File f = new File(dir, "qr-code.png");
            FileOutputStream fo = new FileOutputStream(f);
            qrBitmap.compress(Bitmap.CompressFormat.PNG, 100, fo);
            fo.close();
            Uri u = FileProvider.getUriForFile(this, "com.quicksense.reader.fileprovider", f);
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("image/png");
            i.putExtra(Intent.EXTRA_STREAM, u);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, "Share image"));
        } catch (Exception e) {
            genStatus.setText("The image could not be shared.");
        }
    }

    // ---------------------------------------------------------------- results and lifecycle

    /** Reads a picture for a code: from the picker, or from another app that shared or opened one. */
    private void readImage(final Uri u) {
        if (u == null) return;
        scanStatus.setText("Reading the picture.");
        exec.execute(new Runnable() {
            @Override public void run() {
                String raw = null;
                try {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    InputStream in = getContentResolver().openInputStream(u);
                    BitmapFactory.decodeStream(in, null, o);
                    in.close();
                    int ss = 1;
                    while (o.outWidth / ss > 2400 || o.outHeight / ss > 2400) ss *= 2;
                    o = new BitmapFactory.Options();
                    o.inSampleSize = ss;
                    in = getContentResolver().openInputStream(u);
                    Bitmap bmp = BitmapFactory.decodeStream(in, null, o);
                    in.close();
                    if (bmp != null) raw = QrReader.rawText(bmp);
                } catch (Throwable ignored) {}
                final String r = raw;
                main.post(new Runnable() {
                    @Override public void run() {
                        if (r == null) scanStatus.setText("No code was found in that picture.");
                        else { scanning = false; showResult(r); }
                    }
                });
            }
        });
    }

    /** A picture shared from another app, or opened with this app, is read for a code straight away. */
    private void handleIncoming(Intent in) {
        if (in == null) return;
        Uri u = null;
        if (Intent.ACTION_SEND.equals(in.getAction())) u = in.getParcelableExtra(Intent.EXTRA_STREAM);
        else if (Intent.ACTION_VIEW.equals(in.getAction())) u = in.getData();
        if (u == null) return;
        in.setAction(Intent.ACTION_MAIN);
        readImage(u);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        if (req == REQ_IMAGE) {
            readImage(data.getData());
        } else if (req == REQ_SAVE && qrBitmap != null) {
            try {
                java.io.OutputStream o = getContentResolver().openOutputStream(data.getData());
                qrBitmap.compress(Bitmap.CompressFormat.PNG, 100, o);
                o.close();
                genStatus.setText("Image saved.");
            } catch (Exception e) {
                genStatus.setText("The image could not be saved.");
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req != REQ_CAMERA) return;
        if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) { startCamera(); return; }
        permBox.removeAllViews();
        permBox.addView(Ui.text(this, "The camera is not allowed, so camera scanning cannot work. You can still choose a picture. To allow the camera, press Open app settings, choose Permissions, then Camera.", 18, true));
        Button s = Ui.bigButton(this, "Open app settings", "Open app settings", 0xFF1E88E5);
        permBox.addView(s);
        s.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); }
        });
        scanStatus.setText("Camera permission was not given.");
    }

    @Override public Lifecycle getLifecycle() { return registry; }
    @Override protected void onStart() { super.onStart(); registry.handleLifecycleEvent(Lifecycle.Event.ON_START); }
    @Override
    protected void onResume() {
        super.onResume();
        registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME);
        // Back from the browser after opening a link: clear the old result and look again, with no press.
        if (scanOnReturn) {
            scanOnReturn = false;
            lastRaw = "";
            resultText.setText("No code scanned yet.");
            resultActions.setVisibility(View.GONE);
            scanning = true;
            pauseBtn.setText("Pause");
            pauseBtn.setContentDescription("Pause scanning");
            if (camBox.getVisibility() == View.VISIBLE) scanStatus.setText("Scanning. Point the camera at a code.");
        }
    }
    @Override protected void onPause() { registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE); super.onPause(); }
    @Override protected void onStop() { registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP); super.onStop(); }
    @Override
    protected void onDestroy() {
        registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY);
        main.removeCallbacksAndMessages(null);
        if (exec != null) exec.shutdown();
        super.onDestroy();
    }
}
