package com.quicksense.reader;

import android.Manifest;
import android.app.Activity;
import android.content.ContentUris;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Folders and files of audio or video on the phone. */
public class MediaBrowseActivity extends Activity {
    private static final int REQ = 111;
    private boolean video;
    private LinearLayout body, listBox;
    private TextView status;
    private final Map<String, List<String[]>> folders = new LinkedHashMap<String, List<String[]>>(); // folder -> {uri, name}
    private String openFolder = null;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        video = getIntent().getBooleanExtra("video", false);
        body = Ui.page(this, video ? "Videos" : "Audios", "Open a folder, then open a file to play it. Files are found by the phone's media library, so new files may need a moment to appear.");
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(listBox);
        if (allowed()) load(); else askPerm();
    }

    private String perm() {
        if (Build.VERSION.SDK_INT >= 33) return video ? Manifest.permission.READ_MEDIA_VIDEO : Manifest.permission.READ_MEDIA_AUDIO;
        return Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    private boolean allowed() { return Build.VERSION.SDK_INT < 23 || checkSelfPermission(perm()) == PackageManager.PERMISSION_GRANTED; }

    private void askPerm() {
        listBox.removeAllViews();
        listBox.addView(Ui.text(this, "Permission needed. My Player needs to see your " + (video ? "video" : "audio") + " files to list your folders. Nothing is sent anywhere. Press Allow, then choose Allow in the phone's question.", 18, true));
        Button a = Ui.bigButton(this, "Allow media access", "Allow media access", 0xFF2E7D32);
        listBox.addView(a);
        a.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (Build.VERSION.SDK_INT >= 23) requestPermissions(new String[] {perm()}, REQ); }
        });
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req != REQ) return;
        if (allowed()) { load(); return; }
        listBox.removeAllViews();
        listBox.addView(Ui.text(this, "Access was not allowed, so folders cannot be listed. Press Open app settings, choose Permissions, then allow it. You can still open a file from another app with My Player.", 18, true));
        Button s = Ui.bigButton(this, "Open app settings", "Open app settings", 0xFF1E88E5);
        listBox.addView(s);
        s.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); }
        });
    }

    private void load() {
        status.setText("Looking for files.");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final Map<String, List<String[]>> m = new LinkedHashMap<String, List<String[]>>();
                try {
                    Uri base = video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI : MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
                    Cursor c = getContentResolver().query(base, new String[] {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.DATA},
                            null, null, MediaStore.MediaColumns.DATA + " COLLATE NOCASE");
                    if (c != null) {
                        while (c.moveToNext()) {
                            long id = c.getLong(0);
                            String name = c.getString(1);
                            String data = c.getString(2);
                            String folder = "Unknown folder";
                            if (data != null) { File p = new File(data).getParentFile(); if (p != null) folder = p.getName().isEmpty() ? "Storage" : p.getName(); }
                            List<String[]> l = m.get(folder);
                            if (l == null) { l = new ArrayList<String[]>(); m.put(folder, l); }
                            l.add(new String[] {ContentUris.withAppendedId(base, id).toString(), name == null ? "File" : name});
                        }
                        c.close();
                    }
                } catch (Throwable e) { /* shown as empty */ }
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isDestroyed()) return;
                        folders.clear();
                        folders.putAll(m);
                        showFolders();
                    }
                });
            }
        }).start();
    }

    private void showFolders() {
        openFolder = null;
        listBox.removeAllViews();
        if (folders.isEmpty()) { status.setText("No " + (video ? "video" : "audio") + " files were found."); return; }
        status.setText(folders.size() + (folders.size() == 1 ? " folder." : " folders."));
        for (final String f : folders.keySet()) {
            int n = folders.get(f).size();
            String label = f + ", " + n + (n == 1 ? " file" : " files");
            Button bt = Ui.bigButton(this, label, label, video ? 0xFF3949AB : 0xFF00897B);
            bt.setTextSize(20);
            listBox.addView(bt);
            bt.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { showFiles(f); } });
        }
    }

    private void showFiles(final String folder) {
        openFolder = folder;
        listBox.removeAllViews();
        final List<String[]> files = folders.get(folder);
        status.setText("Folder " + folder + ", " + files.size() + " files. Press Back to return to the folders.");
        for (int i = 0; i < files.size(); i++) {
            final int ix = i;
            Button bt = Ui.bigButton(this, files.get(i)[1], files.get(i)[1], 0xFF455A64);
            bt.setTextSize(18);
            listBox.addView(bt);
            bt.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    String[] uris = new String[files.size()], names = new String[files.size()];
                    for (int k = 0; k < files.size(); k++) { uris[k] = files.get(k)[0]; names[k] = files.get(k)[1]; }
                    startActivity(new Intent(MediaBrowseActivity.this, PlayerActivity.class).putExtra("uris", uris).putExtra("names", names)
                            .putExtra("index", ix).putExtra("video", video));
                }
            });
        }
    }

    @Override
    public void onBackPressed() {
        if (openFolder != null) { showFolders(); return; }
        super.onBackPressed();
    }
}
