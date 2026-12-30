package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

/** Checklists: make lists such as shopping or things to pack, add items, tick them off. Kept on the phone. */
public class ChecklistActivity extends Activity {
    private SharedPreferences sp;
    private JSONArray lists;   // [{n: name, i: [{t: text, d: bool}]}]
    private int open = -1;
    private LinearLayout body;
    private TextView status;

    private void save() { sp.edit().putString("lists", lists.toString()).apply(); }

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        sp = getSharedPreferences("checklists", MODE_PRIVATE);
        try { lists = new JSONArray(sp.getString("lists", "[]")); } catch (Exception e) { lists = new JSONArray(); }
        body = Ui.page(this, "Checklists", "Make a list, add items, and press an item to tick it.", false, true);
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        draw();
    }

    @Override
    public void onBackPressed() {
        if (open >= 0) { open = -1; draw(); status.setText("Your lists."); } else super.onBackPressed();
    }

    private void draw() {
        body.removeAllViews();
        body.addView(status);
        if (open < 0) drawLists(); else drawItems();
    }

    private void drawLists() {
        final EditText name = new EditText(this);
        name.setHint("New list name");
        name.setContentDescription("New list name");
        name.setTextSize(22);
        name.setSingleLine(true);
        body.addView(name);
        Button add = Ui.bigButton(this, "Add list", "Add list", 0xFF2E7D32);
        body.addView(add);
        add.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String n = name.getText().toString().trim();
                if (n.isEmpty()) { status.setText("Type a list name first."); return; }
                try { lists.put(new JSONObject().put("n", n).put("i", new JSONArray())); } catch (Exception e) { return; }
                save();
                open = lists.length() - 1;
                draw();
                status.setText(n + " list made. Type an item and press Add item.");
            }
        });
        TextView h = Ui.text(this, lists.length() == 0 ? "No lists yet." : "Your lists", 24, true);
        h.setAccessibilityHeading(true);
        h.setTypeface(null, android.graphics.Typeface.BOLD);
        body.addView(h);
        for (int k = 0; k < lists.length(); k++) {
            final int idx = k;
            JSONObject o = lists.optJSONObject(k);
            if (o == null) continue;
            JSONArray it = o.optJSONArray("i");
            int total = it == null ? 0 : it.length(), done = 0;
            for (int j = 0; j < total; j++) if (it.optJSONObject(j) != null && it.optJSONObject(j).optBoolean("d")) done++;
            String label = o.optString("n") + ", " + done + " of " + total + " done";
            Button bt = Ui.bigButton(this, label, "Open list " + label, 0xFF1565C0);
            bt.setTextSize(18);
            bt.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { open = idx; draw(); status.setText("List opened."); } });
            body.addView(bt);
        }
    }

    private void drawItems() {
        final JSONObject o = lists.optJSONObject(open);
        if (o == null) { open = -1; draw(); return; }
        final JSONArray it = o.optJSONArray("i");
        TextView h = Ui.text(this, o.optString("n"), 26, true);
        h.setAccessibilityHeading(true);
        h.setTypeface(null, android.graphics.Typeface.BOLD);
        body.addView(h);
        final EditText item = new EditText(this);
        item.setHint("New item");
        item.setContentDescription("New item");
        item.setTextSize(22);
        item.setSingleLine(true);
        body.addView(item);
        Button add = Ui.bigButton(this, "Add item", "Add item", 0xFF2E7D32);
        body.addView(add);
        add.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String t = item.getText().toString().trim();
                if (t.isEmpty()) { status.setText("Type an item first."); return; }
                try { it.put(new JSONObject().put("t", t).put("d", false)); } catch (Exception e) { return; }
                save();
                draw();
                status.setText(t + " added.");
            }
        });
        for (int k = 0; k < it.length(); k++) {
            final int idx = k;
            final JSONObject e = it.optJSONObject(k);
            if (e == null) continue;
            boolean d = e.optBoolean("d");
            Button bt = Ui.bigButton(this, (d ? "Done: " : "") + e.optString("t"), e.optString("t") + (d ? ", done. Press to untick." : ", not done. Press to tick."), d ? 0xFF455A64 : 0xFF1565C0);
            bt.setTextSize(18);
            bt.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    try { e.put("d", !e.optBoolean("d")); } catch (Exception x) { return; }
                    save();
                    boolean nd = e.optBoolean("d");
                    draw();
                    status.setText(e.optString("t") + (nd ? ", done." : ", not done."));
                }
            });
            bt.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) { confirmItem(it, idx); return true; }
            });
            body.addView(bt);
        }
        if (it.length() > 0) body.addView(Ui.text(this, "To remove one item, press and hold it. Or use Remove done items.", 16, true));
        Button clr = Ui.bigButton(this, "Remove done items", "Remove done items", 0xFFEF6C00);
        Button del = Ui.bigButton(this, "Delete list", "Delete this list", 0xFFC62828);
        Button back = Ui.bigButton(this, "Back to lists", "Back to lists", 0xFF455A64);
        body.addView(clr); body.addView(del); body.addView(back);
        clr.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                JSONArray keep = new JSONArray();
                int n = 0;
                for (int k = 0; k < it.length(); k++) { JSONObject e = it.optJSONObject(k); if (e != null && !e.optBoolean("d")) keep.put(e); else n++; }
                try { o.put("i", keep); } catch (Exception x) { return; }
                save();
                draw();
                status.setText(n + " done items removed.");
            }
        });
        del.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                new AlertDialog.Builder(ChecklistActivity.this).setTitle("Delete this list?")
                    .setMessage(o.optString("n") + ". The list moves to the recycle bin, where you can put it back.")
                    .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) {
                            String binId = null;
                            try {
                                binId = RecycleStore.put(ChecklistActivity.this, RecycleStore.CHECKLIST, o.optString("n"), "", o.toString(), null);
                            } catch (Throwable ignored) {
                                binId = null;
                            }
                            if (binId == null) {
                                status.setText("The list could not be moved to the recycle bin, so it was not deleted.");
                                return;
                            }
                            JSONArray nl = new JSONArray();
                            for (int k = 0; k < lists.length(); k++) if (k != open) nl.put(lists.opt(k));
                            lists = nl; save(); open = -1; draw(); status.setText("List moved to the recycle bin.");
                        }
                    }).setNegativeButton("Cancel", null).show();
            }
        });
        back.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { open = -1; draw(); status.setText("Your lists."); } });
    }

    private void confirmItem(final JSONArray it, final int idx) {
        JSONObject e = it.optJSONObject(idx);
        if (e == null) return;
        new AlertDialog.Builder(this).setTitle("Remove this item?").setMessage(e.optString("t"))
            .setPositiveButton("Remove", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    JSONArray keep = new JSONArray();
                    for (int k = 0; k < it.length(); k++) if (k != idx) keep.put(it.opt(k));
                    try { lists.optJSONObject(open).put("i", keep); } catch (Exception x) { return; }
                    save(); draw(); status.setText("Item removed.");
                }
            }).setNegativeButton("Cancel", null).show();
    }
}
