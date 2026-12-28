package com.quicksense.reader;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Updates: checks the public GitHub release page, downloads the new APK, checks it and opens the installer. */
public class UpdateActivity extends Activity {
    static final String API = "https://api.github.com/repos/mohitm1y1/QuickSense-Android/releases/latest";
    private final Handler main = new Handler(Looper.getMainLooper());
    private TextView status, notes;
    private Button install, again;
    private String apkUrl = "", hash = "", newVersion = "";
    private long apkSize;
    private android.widget.ProgressBar bar;
    private TextView progressText;

    static String mb(long b) { return String.format(java.util.Locale.US, "%.1f MB", b / 1048576.0); }
    private volatile boolean busy;

    /** Result of one check. */
    static final class Info {
        String version = "", url = "", hash = "", notes = "";
        boolean newer, hashFromAsset;
        long size;
    }

    static boolean enabled(Context c) { return c.getSharedPreferences("update", MODE_PRIVATE).getBoolean("auto", false); }
    static void setEnabled(Context c, boolean v) { c.getSharedPreferences("update", MODE_PRIVATE).edit().putBoolean("auto", v).apply(); }

    static String installedVersion(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; } catch (Exception e) { return "0"; }
    }

    /** True when a is a higher version than b, comparing the numbers in each. */
    static boolean newer(String a, String b) {
        String[] x = a.replaceAll("[^0-9.]", "").split("\\.");
        String[] y = b.replaceAll("[^0-9.]", "").split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = 0, q = 0;
            try { p = i < x.length && !x[i].isEmpty() ? Integer.parseInt(x[i]) : 0; } catch (Exception ignored) {}
            try { q = i < y.length && !y[i].isEmpty() ? Integer.parseInt(y[i]) : 0; } catch (Exception ignored) {}
            if (p != q) return p > q;
        }
        return false;
    }

    /** One small request to GitHub. Sends no user data. Call off the main thread. */
    static Info check(Context c) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(API).openConnection();
        h.setConnectTimeout(10000);
        h.setReadTimeout(15000);
        h.setRequestProperty("Accept", "application/vnd.github+json");
        h.setRequestProperty("User-Agent", "QuickSenseReader");
        if (h.getResponseCode() != 200) throw new Exception("code " + h.getResponseCode());
        InputStream in = h.getInputStream();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0 && bo.size() < 2000000) bo.write(buf, 0, n);
        in.close();
        JSONObject o = new JSONObject(new String(bo.toByteArray(), "UTF-8"));
        Info i = new Info();
        i.version = o.optString("tag_name", "").replaceFirst("^[vV]", "");
        i.notes = o.optString("body", "");
        JSONArray a = o.optJSONArray("assets");
        if (a != null) for (int k = 0; k < a.length(); k++) {
            JSONObject as = a.getJSONObject(k);
            if (as.optString("name", "").toLowerCase().endsWith(".apk")) {
                i.url = as.optString("browser_download_url", "");
                i.size = as.optLong("size", 0);
                // The asset's own digest is authoritative: it cannot be confused with any other number.
                i.hash = assetDigest(as);
                i.hashFromAsset = !i.hash.isEmpty();
                break;
            }
        }
        // Only when the release carries no digest: read the notes, strictly.
        if (i.hash.isEmpty()) i.hash = hashFromNotes(i.notes);
        i.newer = !i.version.isEmpty() && newer(i.version, installedVersion(c));
        return i;
    }

    /** The digest GitHub gives for the APK asset itself, as 64 hex characters, or empty. */
    static String assetDigest(JSONObject asset) {
        String d = asset.optString("digest", "");
        if (d == null) return "";
        d = d.trim().toLowerCase(java.util.Locale.ROOT);
        if (!d.startsWith("sha256:")) return "";
        String hex = d.substring(7).trim();
        return isSha256(hex) ? hex : "";
    }

    /** True when the text is exactly 64 hex characters. */
    static boolean isSha256(String s) {
        if (s == null || s.length() != 64) return false;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            boolean hex = (ch >= '0' && ch <= '9') || (ch >= 'a' && ch <= 'f') || (ch >= 'A' && ch <= 'F');
            if (!hex) return false;
        }
        return true;
    }

    /**
     * Reads a checksum from the release notes, only from a line that starts with SHA-256 and holds
     * nothing but the 64 hex characters after it. A line that mentions a certificate or a signing key
     * is skipped, so a signing fingerprint can never be mistaken for the file's checksum.
     */
    static String hashFromNotes(String body) {
        if (body == null) return "";
        for (String line : body.split("\n")) {
            // GitHub can store CRLF, so a carriage return is removed before the line is judged.
            String s = line.replace("\r", "").trim();
            if (s.isEmpty()) continue;
            String low = s.toLowerCase(java.util.Locale.ROOT);
            if (low.contains("cert") || low.contains("fingerprint") || low.contains("signing key")) continue;
            s = s.replaceAll("^[-*+>#\\s]+", "").replaceAll("^[*_`]+", "");
            low = s.toLowerCase(java.util.Locale.ROOT);
            int skip = low.startsWith("sha-256") ? 7 : low.startsWith("sha256") ? 6 : -1;
            if (skip < 0) continue;
            String rest = s.substring(skip).replaceAll("^[\\s:*_`=\\-]+", "").replaceAll("[\\s*_`.,;]+$", "");
            if (isSha256(rest)) return rest.toLowerCase(java.util.Locale.ROOT);
        }
        return "";
    }

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, "Updates", "Check if a newer QuickSense is available. This is the one feature that uses the internet only to ask GitHub for the latest version. "
                + "No names, files or other data from your phone are sent. The new app is downloaded only when you press the button, "
                + "checked against its published SHA-256 code and your app's signing key, and then Android's installer opens for you to confirm.");
        body.addView(Ui.text(this, "Installed version: " + installedVersion(this), 18, true));
        status = Ui.text(this, "Checking for updates.", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        notes = Ui.text(this, "", 16, true);
        body.addView(notes);
        bar = new android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setVisibility(View.GONE);
        bar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        body.addView(bar, new LinearLayout.LayoutParams(-1, Math.round(24 * getResources().getDisplayMetrics().density)));
        progressText = Ui.text(this, "", 18, true);
        progressText.setVisibility(View.GONE);
        body.addView(progressText);
        install = Ui.bigButton(this, "Download and install", "Download and install", 0xFF2E7D32);
        install.setVisibility(View.GONE);
        again = Ui.bigButton(this, "Check again", "Check again", 0xFF1E88E5);
        body.addView(install);
        body.addView(again);
        install.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { download(); } });
        again.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { runCheck(); } });
        runCheck();
    }

    private void runCheck() {
        if (busy) return;
        busy = true;
        install.setVisibility(View.GONE);
        notes.setText("");
        status.setText("Checking for updates.");
        new Thread(new Runnable() {
            @Override public void run() {
                String msg;
                Info info = null;
                try { info = check(UpdateActivity.this); msg = null; } catch (Exception e) { msg = "The update check failed. Check your internet and try again."; }
                final Info fi = info;
                final String fm = msg;
                main.post(new Runnable() {
                    @Override public void run() {
                        busy = false;
                        if (isDestroyed()) return;
                        if (fm != null) { status.setText(fm); return; }
                        getSharedPreferences("update", MODE_PRIVATE).edit().putLong("last", System.currentTimeMillis())
                                .putString("latest", fi.newer ? fi.version : "").apply();
                        if (!fi.newer) { status.setText("You have the latest version, " + installedVersion(UpdateActivity.this) + "."); return; }
                        newVersion = fi.version; apkUrl = fi.url; hash = fi.hash; apkSize = fi.size;
                        String n = fi.notes.length() > 1500 ? fi.notes.substring(0, 1500) : fi.notes;
                        notes.setText(n.isEmpty() ? "" : "What is new: " + n);
                        if (apkUrl.isEmpty()) {
                            status.setText("Version " + fi.version + " is available, but its release does not have an APK file, so it cannot be installed from here.");
                            return;
                        }
                        status.setText("Update available. Version " + fi.version + (apkSize > 0 ? ". Update size " + mb(apkSize) : "") + ". Press Download and install.");
                        install.setVisibility(View.VISIBLE);
                    }
                });
            }
        }).start();
    }

    private void say(final String s) {
        main.post(new Runnable() { @Override public void run() { if (!isDestroyed()) status.setText(s); } });
    }

    private void download() {
        if (busy) return;
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            status.setText("Android needs your permission to install apps from QuickSense. A settings screen will open. Turn on Allow from this source, then come back and press Download and install again.");
            startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
            return;
        }
        if (!apkUrl.startsWith("https://github.com/")) { status.setText("The update link is not from GitHub, so it was not used."); return; }
        busy = true;
        install.setVisibility(View.GONE);
        status.setText("Downloading. 0 percent." + (apkSize > 0 ? " Total " + mb(apkSize) + "." : ""));
        bar.setProgress(0);
        bar.setVisibility(View.VISIBLE);
        progressText.setText("0 percent. 0.0 MB of " + (apkSize > 0 ? mb(apkSize) : "unknown size"));
        progressText.setVisibility(View.VISIBLE);
        final String url = apkUrl, want = hash;
        new Thread(new Runnable() {
            @Override public void run() {
                File dir = new File(getCacheDir(), "share");
                dir.mkdirs();
                File f = new File(dir, "QuickSense-update.apk");
                try {
                    HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
                    h.setConnectTimeout(15000);
                    h.setReadTimeout(30000);
                    h.setRequestProperty("User-Agent", "QuickSenseReader");
                    if (h.getResponseCode() != 200) throw new Exception("code");
                    long total = h.getContentLengthLong();
                    if (total <= 0) total = apkSize;
                    final long tot = total;
                    InputStream in = h.getInputStream();
                    FileOutputStream fo = new FileOutputStream(f);
                    MessageDigest md = MessageDigest.getInstance("SHA-256");
                    byte[] buf = new byte[65536];
                    int n, last = -1;
                    long got = 0, lastUi = 0;
                    while ((n = in.read(buf)) > 0) {
                        fo.write(buf, 0, n);
                        md.update(buf, 0, n);
                        got += n;
                        if (got > 300L * 1024 * 1024) throw new Exception("big");
                        if (tot > 0) {
                            final int p = (int) Math.min(100, got * 100 / tot);
                            long now = System.currentTimeMillis();
                            if (now - lastUi > 250 || p == 100) {
                                lastUi = now;
                                final String line = p + " percent. " + mb(got) + " of " + mb(tot);
                                main.post(new Runnable() { @Override public void run() { if (!isDestroyed()) { bar.setProgress(p); progressText.setText(line); } } });
                            }
                            if (p / 10 != last / 10 || last < 0) { last = p; say("Downloading. " + p + " percent. " + mb(got) + " of " + mb(tot) + "."); }
                        }
                    }
                    fo.close();
                    in.close();
                    StringBuilder sb = new StringBuilder();
                    for (byte x : md.digest()) sb.append(String.format("%02x", x));
                    String actual = sb.toString();
                    // The signing key is the real identity check, so it runs first, before any checksum.
                    if (!sameSigner(f)) { f.delete(); fail("The downloaded app is not signed with the same key as your QuickSense, so it was deleted and not installed."); return; }
                    if (want.isEmpty()) { askInstallAnyway(); return; }
                    if (!actual.equals(want)) { f.delete(); fail("The downloaded file does not match the published SHA-256 code, so it was deleted and not installed."); return; }
                    main.post(new Runnable() {
                        @Override public void run() {
                            busy = false;
                            status.setText("Downloaded and checked. Android's installer will open now. Confirm there to update.");
                            openInstaller();
                        }
                    });
                } catch (Exception e) {
                    f.delete();
                    fail("The download failed. Check your internet and press Check again.");
                }
            }
        }).start();
    }

    /**
     * No checksum could be read from the release. The file is signed with the same key, so it is
     * offered instead of being deleted without a word.
     */
    private void askInstallAnyway() {
        main.post(new Runnable() { @Override public void run() {
            busy = false;
            if (isDestroyed()) return;
            status.setText("The update was downloaded and is signed with the same key as your QuickSense, but its release does not publish a SHA-256 code, so the file could not be checked. Install it anyway, or cancel.");
            new android.app.AlertDialog.Builder(UpdateActivity.this)
                    .setTitle("Checksum not found")
                    .setMessage("This release does not publish a SHA-256 code for the file, so the download could not be checked. It is signed with the same key as your QuickSense.")
                    .setPositiveButton("Install anyway", new android.content.DialogInterface.OnClickListener() {
                        @Override public void onClick(android.content.DialogInterface d, int w) { openInstaller(); }
                    })
                    .setNegativeButton("Cancel", new android.content.DialogInterface.OnClickListener() {
                        @Override public void onClick(android.content.DialogInterface d, int w) {
                            new File(new File(getCacheDir(), "share"), "QuickSense-update.apk").delete();
                            status.setText("The update was not installed, and the downloaded file was deleted.");
                        }
                    })
                    .show();
        } });
    }

    private void fail(final String m) {
        main.post(new Runnable() { @Override public void run() { busy = false; if (!isDestroyed()) { status.setText(m); again.requestFocus(); } } });
    }

    private boolean sameSigner(File apk) {
        try {
            PackageManager pm = getPackageManager();
            PackageInfo mine, theirs;
            if (Build.VERSION.SDK_INT >= 28) {
                mine = pm.getPackageInfo(getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
                theirs = pm.getPackageArchiveInfo(apk.getAbsolutePath(), PackageManager.GET_SIGNING_CERTIFICATES);
                if (theirs == null || !getPackageName().equals(theirs.packageName)) return false;
                Signature[] a = mine.signingInfo.getApkContentsSigners();
                Signature[] b = theirs.signingInfo.getApkContentsSigners();
                return a.length > 0 && b.length > 0 && sha(a[0]).equals(sha(b[0]));
            }
            mine = pm.getPackageInfo(getPackageName(), PackageManager.GET_SIGNATURES);
            theirs = pm.getPackageArchiveInfo(apk.getAbsolutePath(), PackageManager.GET_SIGNATURES);
            if (theirs == null || !getPackageName().equals(theirs.packageName)) return false;
            return mine.signatures.length > 0 && theirs.signatures != null && theirs.signatures.length > 0 && sha(mine.signatures[0]).equals(sha(theirs.signatures[0]));
        } catch (Exception e) {
            return false;
        }
    }

    private static String sha(Signature s) throws Exception {
        byte[] d = MessageDigest.getInstance("SHA-256").digest(s.toByteArray());
        StringBuilder sb = new StringBuilder();
        for (byte x : d) sb.append(String.format("%02x", x));
        return sb.toString();
    }

    private void openInstaller() {
        try {
            File f = new File(new File(getCacheDir(), "share"), "QuickSense-update.apk");
            Uri u = FileProvider.getUriForFile(this, "com.quicksense.reader.fileprovider", f);
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(u, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(i);
        } catch (Exception e) {
            status.setText("The installer could not be opened.");
        }
    }
}
