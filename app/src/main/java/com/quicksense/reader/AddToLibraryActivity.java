package com.quicksense.reader;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;

public class AddToLibraryActivity extends Activity {
    private TextView status;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        final String path = getIntent().getStringExtra(ReaderActivity.EXTRA_PATH);
        final String name = getIntent().getStringExtra(ReaderActivity.EXTRA_NAME);
        final String ext = getIntent().getStringExtra(ReaderActivity.EXTRA_TYPE);
        final String key = getIntent().getStringExtra("key");
        float d = getResources().getDisplayMetrics().density;
        int pad = Math.round(20 * d);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        TextView head = new TextView(this);
        head.setText("Add to library");
        head.setTextSize(26);
        head.setFocusable(true);
        root.addView(head);

        TextView extLabel = new TextView(this);
        extLabel.setText("File type: ." + ext);
        extLabel.setTextSize(20);
        extLabel.setFocusable(true);
        extLabel.setPadding(0, pad / 2, 0, pad / 2);
        root.addView(extLabel);

        TextView titleLabel = new TextView(this);
        titleLabel.setText("Book title");
        titleLabel.setTextSize(18);
        root.addView(titleLabel);

        String t = DocMeta.stripExt(name == null ? "Book" : name, ext);
        if (t.trim().isEmpty()) t = "Book";
        final EditText title = new EditText(this);
        title.setText(t);
        title.setTextSize(20);
        title.setInputType(InputType.TYPE_CLASS_TEXT);
        title.setContentDescription("Book title, editable");
        title.setSelectAllOnFocus(true);
        root.addView(title);

        final Button add = new Button(this);
        add.setText("Add to library");
        add.setTextSize(20);
        add.setMinHeight(Math.round(64 * d));
        root.addView(add);

        status = new TextView(this);
        status.setTextSize(18);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setPadding(0, pad, 0, 0);
        root.addView(status);

        setContentView(root);
        Ui.attachBar(this);

        add.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final String tt = Library.cleanTitle(title.getText().toString().trim().isEmpty() ? "" : title.getText().toString());
                if (title.getText().toString().trim().isEmpty()) {
                    status.setText("Please type a book title.");
                    return;
                }
                add.setEnabled(false);
                status.setText("Adding ...");
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        String msg;
                        try {
                            String k = key;
                            File src = new File(path);
                            if (k == null || k.isEmpty()) k = Library.sha1(src);
                            Library.Book existing = Library.findByKey(AddToLibraryActivity.this, k);
                            if (existing != null) {
                                msg = "This book is already in your library as " + existing.title + ".";
                            } else {
                                Library.add(AddToLibraryActivity.this, src, tt, ext, k);
                                msg = tt + " was added to your library.";
                            }
                        } catch (Exception e) {
                            msg = "Sorry, the book could not be added.";
                        }
                        final String m = msg;
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                android.widget.Toast.makeText(AddToLibraryActivity.this, m, android.widget.Toast.LENGTH_LONG).show();
                                finish();
                            }
                        });
                    }
                }).start();
            }
        });
    }
}
