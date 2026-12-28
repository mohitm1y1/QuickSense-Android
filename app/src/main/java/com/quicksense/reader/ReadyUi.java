package com.quicksense.reader;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** The "file is ready" part of a screen: file name, Save to a folder, Add to library, Read it now, Share. */
final class ReadyUi {
    static final int REQ_SAVE = 71;
    private final Activity a;
    private final LinearLayout holder;
    private final TextView status;
    private File made;
    private String ext, base;
    private EditText nameField;

    ReadyUi(Activity a, LinearLayout holder, TextView status) {
        this.a = a;
        this.holder = holder;
        this.status = status;
    }

    private String mime() {
        if ("pdf".equals(ext)) return "application/pdf";
        if ("jpg".equals(ext)) return "image/jpeg";
        return "text/plain";
    }

    private String fileName() {
        String n = nameField == null ? base : nameField.getText().toString().trim().replaceAll("[\\\\/:*?\"<>|]", "_");
        if (n.isEmpty()) n = base;
        return n + "." + ext;
    }

    void show(File file, String extension, String baseName) {
        made = file;
        ext = extension;
        base = baseName;
        holder.removeAllViews();
        TextView h = Ui.text(a, "Your file is ready", 22, true);
        h.setAccessibilityHeading(true);
        holder.addView(h);
        TextView l = Ui.text(a, "File name", 18, true);
        holder.addView(l);
        nameField = new EditText(a);
        nameField.setText(baseName);
        nameField.setInputType(InputType.TYPE_CLASS_TEXT);
        nameField.setSingleLine(true);
        nameField.setContentDescription("File name, edit box");
        holder.addView(nameField);
        add("Save to a folder", "Save to a folder. Choose where the file is saved", 0xFF1E88E5, new View.OnClickListener() {
            @Override public void onClick(View v) { pickSave(); }
        });
        if (!"jpg".equals(ext)) add("Add to library", "Add the new file to your library", 0xFF00897B, new View.OnClickListener() {
            @Override public void onClick(View v) { addToLibrary(); }
        });
        if (!"jpg".equals(ext)) add("Read it now", "Read the new file in the reader", 0xFF8E24AA, new View.OnClickListener() {
            @Override public void onClick(View v) {
                Intent i = new Intent(a, ReaderActivity.class);
                i.putExtra(ReaderActivity.EXTRA_PATH, made.getAbsolutePath());
                i.putExtra(ReaderActivity.EXTRA_NAME, fileName());
                i.putExtra(ReaderActivity.EXTRA_TYPE, ext);
                a.startActivity(i);
            }
        });
        add("Share", "Share the new file", 0xFF546E7A, new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    Uri u = FileProvider.getUriForFile(a, "com.quicksense.reader.fileprovider", made);
                    Intent i = new Intent(Intent.ACTION_SEND);
                    i.setType(mime());
                    i.putExtra(Intent.EXTRA_STREAM, u);
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    a.startActivity(Intent.createChooser(i, "Share " + fileName()));
                } catch (Exception e) { status.setText("Could not share the file."); }
            }
        });
    }

    private void add(String label, String desc, int color, View.OnClickListener l) {
        Button x = Ui.bigButton(a, label, desc, color);
        x.setOnClickListener(l);
        holder.addView(x);
    }

    private void pickSave() {
        if (made == null) return;
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(mime());
        i.putExtra(Intent.EXTRA_TITLE, fileName());
        try { a.startActivityForResult(i, REQ_SAVE); } catch (Exception e) { status.setText("The phone's save screen could not be opened."); }
    }

    /** Call from onActivityResult. Returns true when it was the save screen. */
    boolean handle(int req, int res, Intent data) {
        if (req != REQ_SAVE) return false;
        if (res != Activity.RESULT_OK || data == null || data.getData() == null || made == null) {
            status.setText("Not saved yet. The file is still ready. Press Save to a folder when you want to save it.");
            return true;
        }
        try {
            OutputStream os = a.getContentResolver().openOutputStream(data.getData());
            if (os == null) throw new Exception("no output");
            InputStream in = new FileInputStream(made);
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            in.close();
            os.close();
            status.setText("Saved. The file is in " + where(data.getData()) + ".");
        } catch (Exception e) {
            status.setText("The file could not be saved there. Try another folder. It is still ready.");
        }
        return true;
    }

    private static String where(Uri u) {
        String seg = u.getLastPathSegment();
        if (seg == null) return "the folder you chose";
        seg = Uri.decode(seg);
        int c = seg.indexOf(':');
        String path = c >= 0 ? seg.substring(c + 1) : seg;
        String root = c >= 0 ? seg.substring(0, c) : "";
        int slash = path.lastIndexOf('/');
        String folder = slash >= 0 ? path.substring(0, slash) : "";
        if (root.equals("primary")) root = "phone storage";
        if (folder.isEmpty()) return (root.isEmpty() ? "the folder you chose" : "the main folder of " + root);
        return "the folder " + folder + (root.isEmpty() ? "" : ", in " + root);
    }

    private void addToLibrary() {
        if (made == null) return;
        try {
            File copy = new File(a.getCacheDir(), fileName());
            InputStream in = new FileInputStream(made);
            OpenUtil.copy(in, copy, OpenUtil.MAX_COPY);
            String key = Library.sha1(copy);
            if (Library.findByKey(a, key) != null) { status.setText("Already in your library."); return; }
            Library.add(a, copy, base, ext, key);
            status.setText("Added to your library.");
        } catch (Exception e) {
            status.setText("Could not add to the library.");
        }
    }
}
