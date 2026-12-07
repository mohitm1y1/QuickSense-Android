package com.quicksense.reader;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.OutputStream;
import java.util.List;

/** Topic Reader: one topic page, split into pages, with Previous Page and Next Page. */
public class TopicActivity extends Activity {
    private static final int REQ_EXPORT = 81;
    private String lang;
    private String title;
    private String fullText = "";
    private List<String> pages;
    private int page;
    private TextView pageStatus;
    private TextView pageText;
    private TextView status;
    private Button prev;
    private Button next;
    private Button export;
    private TextView heading;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        lang = getIntent().getStringExtra("lang");
        title = getIntent().getStringExtra("title");
        if (lang == null || title == null) { finish(); return; }
        LinearLayout body = Ui.page(this, "Topic Reader", "Read the topic one page at a time. Use Previous Page and Next Page. Export saves the full topic as a text file.");
        heading = Ui.text(this, title, 24, true);
        heading.setTypeface(null, android.graphics.Typeface.BOLD);
        heading.setAccessibilityHeading(true);
        body.addView(heading);
        pageStatus = Ui.text(this, "Loading ...", 18, true);
        pageStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(pageStatus);
        pageText = Ui.text(this, "", 18, true);
        body.addView(pageText);
        prev = Ui.bigButton(this, "Previous Page", "Previous Page", 0xFF1E88E5);
        next = Ui.bigButton(this, "Next Page", "Next Page", 0xFF1E88E5);
        export = Ui.bigButton(this, "Export full topic", "Export the full topic as a text file", 0xFF8E24AA);
        body.addView(prev);
        body.addView(next);
        body.addView(export);
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        TextView attr = Ui.text(this, attribution(), 16, true);
        body.addView(attr);
        prev.setEnabled(false);
        next.setEnabled(false);
        export.setEnabled(false);
        prev.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { show(page - 1); }
        });
        next.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { show(page + 1); }
        });
        export.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("text/plain");
                i.putExtra(Intent.EXTRA_TITLE, title.replaceAll("[\\\\/:*?\"<>|]", "_") + ".txt");
                try { startActivityForResult(i, REQ_EXPORT); } catch (Exception e) { status.setText("The phone's save screen could not be opened."); }
            }
        });
        new Thread(new Runnable() {
            @Override
            public void run() {
                String[] r = null;
                try { r = WikiApi.fetchTopic(lang, title); } catch (Exception e) { r = null; }
                final String[] fr = r;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isDestroyed()) return;
                        if (fr == null) { pageStatus.setText("This topic could not be loaded. Check your internet and try again."); return; }
                        title = fr[0];
                        heading.setText(title);
                        fullText = fr[1];
                        pages = WikiApi.paginate(fullText);
                        export.setEnabled(true);
                        show(0);
                    }
                });
            }
        }).start();
    }

    private String attribution() {
        return "Source: Wikipedia, " + WikiApi.pageUrl(lang, title) + ". The text is available under the Creative Commons Attribution-ShareAlike 4.0 licence (CC BY-SA 4.0). "
                + "Text can be shared under the same licence with credit to Wikipedia and its contributors.";
    }

    private void show(int p) {
        if (pages == null || pages.isEmpty() || p < 0 || p >= pages.size()) return;
        page = p;
        pageText.setText(pages.get(p));
        pageStatus.setText("Page " + (p + 1) + " of " + pages.size());
        prev.setEnabled(p > 0);
        next.setEnabled(p < pages.size() - 1);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_EXPORT) return;
        if (res != RESULT_OK || data == null || data.getData() == null) { status.setText("Not exported."); return; }
        Uri u = data.getData();
        try {
            OutputStream os = getContentResolver().openOutputStream(u);
            if (os == null) throw new Exception("no output");
            String head = title + "\n\nSource: Wikipedia, " + WikiApi.pageUrl(lang, title)
                    + "\nLicence: Creative Commons Attribution-ShareAlike 4.0 (CC BY-SA 4.0), https://creativecommons.org/licenses/by-sa/4.0/\n\n";
            os.write((head + fullText).getBytes("UTF-8"));
            os.close();
            status.setText("Exported. The file is in " + where(u) + ".");
        } catch (Exception e) {
            status.setText("The topic could not be exported there. Try another folder.");
        }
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
}
