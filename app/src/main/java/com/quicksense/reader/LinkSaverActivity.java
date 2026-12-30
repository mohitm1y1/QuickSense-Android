package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Link Saver: keeps titled web links on the phone. */
public class LinkSaverActivity extends Activity {
    private EditText titleField;
    private EditText linkField;
    private TextView status;
    private LinearLayout listBox;
    private final List<String[]> links = new ArrayList<String[]>();

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, "Link Saver", "Keep web links with a title. Enter a title and the complete link, then choose Save. "
                + "You can keep any number of links, open a saved link in a suitable app, and delete links. "
                + "Opening a link needs internet and an app that handles links. Example: save a course page as Accessibility course.");
        TextView t1 = Ui.text(this, "Title", 18, true);
        body.addView(t1);
        titleField = new EditText(this);
        titleField.setHint("Title, for example Accessibility course");
        titleField.setContentDescription("Title");
        titleField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        titleField.setSingleLine(true);
        body.addView(titleField);
        TextView t2 = Ui.text(this, "Complete link", 18, true);
        body.addView(t2);
        linkField = new EditText(this);
        linkField.setHint("Complete link, starting with https://");
        linkField.setContentDescription("Complete link");
        linkField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        linkField.setSingleLine(true);
        body.addView(linkField);
        Button save = Ui.bigButton(this, "Save", "Save the link", 0xFF2E7D32);
        body.addView(save);
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        TextView head = Ui.text(this, "Saved links", 22, true);
        head.setTypeface(null, android.graphics.Typeface.BOLD);
        head.setAccessibilityHeading(true);
        body.addView(head);
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(listBox);
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { saveNew(); }
        });
        load();
        render();
    }

    private SharedPreferences prefs() { return getSharedPreferences("links", Context.MODE_PRIVATE); }

    private void load() {
        links.clear();
        try {
            JSONArray a = new JSONArray(prefs().getString("items", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                links.add(new String[] {o.getString("t"), o.getString("u")});
            }
        } catch (Exception e) {
            // start with an empty list
        }
    }

    private void persist() {
        try {
            JSONArray a = new JSONArray();
            for (String[] l : links) a.put(new JSONObject().put("t", l[0]).put("u", l[1]));
            prefs().edit().putString("items", a.toString()).apply();
        } catch (Exception e) {
            status.setText("The links could not be stored.");
        }
    }

    private void saveNew() {
        String t = titleField.getText().toString().trim();
        String u = linkField.getText().toString().trim();
        if (t.isEmpty()) { status.setText("Enter a title first."); titleField.requestFocus(); return; }
        if (u.isEmpty()) { status.setText("Enter the complete link first."); linkField.requestFocus(); return; }
        if (!u.contains("://") && !u.startsWith("mailto:") && !u.startsWith("tel:")) u = "https://" + u;
        Uri uri = Uri.parse(u);
        String sc = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
        if (!(sc.equals("http") || sc.equals("https") || sc.equals("mailto") || sc.equals("tel"))) {
            status.setText("This link type is not supported. Use a link that starts with http or https.");
            return;
        }
        links.add(0, new String[] {t, u});
        persist();
        titleField.setText("");
        linkField.setText("");
        render();
        status.setText("Saved " + t + ". You have " + links.size() + (links.size() == 1 ? " saved link." : " saved links."));
    }

    private void render() {
        listBox.removeAllViews();
        if (links.isEmpty()) {
            listBox.addView(Ui.text(this, "No saved links yet.", 18, true));
            return;
        }
        float d = getResources().getDisplayMetrics().density;
        for (int i = 0; i < links.size(); i++) {
            final String[] l = links.get(i);
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setPadding(0, Math.round(12 * d), 0, Math.round(8 * d));
            TextView tv = Ui.text(this, l[0] + "\n" + l[1], 18, true);
            tv.setContentDescription(l[0] + ". " + l[1]);
            item.addView(tv);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            Button open = Ui.bigButton(this, "Open", "Open " + l[0], 0xFF1E88E5);
            Button del = Ui.bigButton(this, "Delete", "Delete " + l[0], 0xFFC62828);
            open.setTextSize(18);
            del.setTextSize(18);
            open.setMinHeight(Math.round(56 * d));
            del.setMinHeight(Math.round(56 * d));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(0, 0, Math.round(6 * d), 0);
            open.setLayoutParams(lp);
            LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            del.setLayoutParams(lp2);
            row.addView(open);
            row.addView(del);
            item.addView(row);
            LinearLayout row2 = new LinearLayout(this);
            row2.setOrientation(LinearLayout.HORIZONTAL);
            Button cp = Ui.bigButton(this, "Copy link", "Copy link " + l[0], 0xFF00897B);
            Button sh = Ui.bigButton(this, "Share link", "Share link " + l[0], 0xFF8E24AA);
            cp.setTextSize(18);
            sh.setTextSize(18);
            cp.setMinHeight(Math.round(56 * d));
            sh.setMinHeight(Math.round(56 * d));
            LinearLayout.LayoutParams lp3 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp3.setMargins(0, 0, Math.round(6 * d), 0);
            cp.setLayoutParams(lp3);
            sh.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            row2.addView(cp);
            row2.addView(sh);
            item.addView(row2);
            cp.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("Link", l[1]));
                    status.setText("Link copied.");
                }
            });
            sh.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Intent s = new Intent(Intent.ACTION_SEND);
                    s.setType("text/plain");
                    s.putExtra(Intent.EXTRA_SUBJECT, l[0]);
                    s.putExtra(Intent.EXTRA_TEXT, l[1]);
                    startActivity(Intent.createChooser(s, "Share link"));
                }
            });
            listBox.addView(item);
            open.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    try {
                        Intent in = new Intent(Intent.ACTION_VIEW, Uri.parse(l[1]));
                        startActivity(in);
                    } catch (Exception e) {
                        status.setText("No app on this phone can open this link.");
                    }
                }
            });
            del.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { confirmDelete(l); }
            });
        }
    }

    private void confirmDelete(final String[] l) {
        new AlertDialog.Builder(this).setTitle("Delete " + l[0] + "?").setMessage("The saved link will move to the recycle bin, where you can put it back.")
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dlg, int w) {
                        String binId = null;
                        try {
                            String payload = new org.json.JSONObject().put("t", l[0]).put("u", l[1]).toString();
                            binId = RecycleStore.put(LinkSaverActivity.this, RecycleStore.LINK, l[0], l[1], payload, null);
                        } catch (Throwable ignored) {
                            binId = null;
                        }
                        if (binId == null) {
                            status.setText("The link could not be moved to the recycle bin, so it was not deleted.");
                            return;
                        }
                        links.remove(l);
                        persist();
                        render();
                        status.setText("Deleted " + l[0] + ".");
                    }
                }).setNegativeButton("Cancel", null).show();
    }
}
