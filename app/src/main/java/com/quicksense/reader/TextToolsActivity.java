package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/** Text Tools: clean up and change text on the phone. Nothing leaves the phone. */
public class TextToolsActivity extends Activity {
    private EditText input;
    private TextView status;
    private String undoText;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, "Text Tools", "Type, paste or open text, then change it with one press. "
                + "Clean up joins lines that were broken in the middle of a sentence, which fixes text copied from PDFs. "
                + "The other buttons remove extra spaces, blank lines or repeated lines, sort lines, change letter case, find and replace, and count words. "
                + "Find links, Find emails and Find numbers list them from the text. Top words shows the most used words. Open file and Save file load and save plain text files. Undo brings back the text from before the last change. Read opens the text in the reader to listen to it. Nothing leaves your phone.");
        body.addView(Ui.text(this, "Your text", 18, true));
        input = new EditText(this);
        input.setContentDescription("Your text, edit box");
        input.setMinLines(6);
        input.setGravity(android.view.Gravity.TOP);
        input.setTextSize(18);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        body.addView(input);
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);

        add(body, "Paste", 0xFF1E88E5, new Runnable() { public void run() { paste(); } });
        add(body, "Clean up", 0xFF2E7D32, new Runnable() { public void run() { apply("Cleaned up.", cleanUp(txt())); } });
        add(body, "Remove spaces", 0xFF00897B, new Runnable() { public void run() { apply("Extra spaces removed.", removeSpaces(txt())); } });
        add(body, "Remove blank lines", 0xFF00897B, new Runnable() { public void run() { apply("Blank lines removed.", removeBlankLines(txt())); } });
        add(body, "Remove repeats", 0xFF00897B, new Runnable() { public void run() { apply("Repeated lines removed.", removeRepeats(txt())); } });
        add(body, "Sort lines", 0xFF00897B, new Runnable() { public void run() { apply("Lines sorted.", sortLines(txt())); } });
        add(body, "Open file", 0xFF1E88E5, new Runnable() { public void run() { pick(false); } });
        add(body, "Save file", 0xFF1E88E5, new Runnable() { public void run() { pick(true); } });
        add(body, "Sentences to lines", 0xFF00897B, new Runnable() { public void run() { apply("One sentence per line.", sentenceLines(txt())); } });
        add(body, "Number lines", 0xFF00897B, new Runnable() { public void run() { apply("Lines numbered.", numberLines(txt())); } });
        add(body, "Reverse lines", 0xFF00897B, new Runnable() { public void run() { apply("Lines reversed.", reverseLines(txt())); } });
        add(body, "Title case", 0xFF3949AB, new Runnable() { public void run() { apply("Title case.", titleCase(txt())); } });
        add(body, "Find links", 0xFF6D4C41, new Runnable() { public void run() { extract("Links", "(?i)\\b(?:https?://|www\\.)[^\\s<>\"]+"); } });
        add(body, "Find emails", 0xFF6D4C41, new Runnable() { public void run() { extract("Email addresses", "[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}"); } });
        add(body, "Find numbers", 0xFF6D4C41, new Runnable() { public void run() { extract("Numbers", "\\d[\\d,.]*\\d|\\d"); } });
        add(body, "Top words", 0xFF546E7A, new Runnable() { public void run() { topWords(); } });
        add(body, "Capital letters", 0xFF3949AB, new Runnable() { public void run() { apply("All capital letters.", txt().toUpperCase(Locale.getDefault())); } });
        add(body, "Small letters", 0xFF3949AB, new Runnable() { public void run() { apply("All small letters.", txt().toLowerCase(Locale.getDefault())); } });
        add(body, "Find and replace", 0xFF6D4C41, new Runnable() { public void run() { findReplace(); } });
        add(body, "Count", 0xFF546E7A, new Runnable() { public void run() { count(); } });
        add(body, "Undo", 0xFF757575, new Runnable() { public void run() { undo(); } });
        add(body, "Copy", 0xFF1E88E5, new Runnable() { public void run() { copy(); } });
        add(body, "Share", 0xFF8E24AA, new Runnable() { public void run() { share(); } });
        add(body, "Read", 0xFFF4511E, new Runnable() { public void run() { read(); } });
        add(body, "Clear", 0xFFC62828, new Runnable() { public void run() { apply("Cleared.", ""); } });
    }

    private void add(LinearLayout body, String name, int color, final Runnable r) {
        Button bt = Ui.bigButton(this, name, name, color);
        bt.setTextSize(20);
        body.addView(bt);
        bt.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { r.run(); } });
    }

    private static final int REQ_OPEN = 71, REQ_SAVE = 72;

    private void pick(boolean save) {
        try {
            Intent i = new Intent(save ? Intent.ACTION_CREATE_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("text/plain");
            if (save) {
                if (txt().isEmpty()) { status.setText("There is no text yet."); return; }
                i.putExtra(Intent.EXTRA_TITLE, "Text.txt");
            }
            startActivityForResult(i, save ? REQ_SAVE : REQ_OPEN);
        } catch (Exception e) { status.setText("No file picker is available."); }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        try {
            if (req == REQ_OPEN) {
                java.io.InputStream in = getContentResolver().openInputStream(data.getData());
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192]; int n; long tot = 0;
                while ((n = in.read(buf)) > 0 && tot < 5000000) { bo.write(buf, 0, n); tot += n; }
                in.close();
                undoText = txt();
                input.setText(bo.toString("UTF-8"));
                status.setText("File opened.");
            } else if (req == REQ_SAVE) {
                java.io.OutputStream o = getContentResolver().openOutputStream(data.getData());
                o.write(txt().getBytes("UTF-8"));
                o.close();
                status.setText("File saved.");
            }
        } catch (Exception e) { status.setText("The file could not be used."); }
    }

    static String sentenceLines(String s) {
        String t = s.replaceAll("\\s*\\n\\s*", " ").trim();
        return t.replaceAll("([.!?\u0964])\\s+", "$1\n");
    }

    static String numberLines(String s) {
        String[] l = s.replace("\r\n", "\n").split("\n", -1);
        StringBuilder sb = new StringBuilder();
        int k = 0;
        for (int i = 0; i < l.length; i++) {
            if (i > 0) sb.append('\n');
            if (l[i].trim().isEmpty()) sb.append(l[i]); else sb.append(++k).append(". ").append(l[i]);
        }
        return sb.toString();
    }

    static String reverseLines(String s) {
        String[] l = s.replace("\r\n", "\n").split("\n", -1);
        StringBuilder sb = new StringBuilder();
        for (int i = l.length - 1; i >= 0; i--) { sb.append(l[i]); if (i > 0) sb.append('\n'); }
        return sb.toString();
    }

    static String titleCase(String s) {
        StringBuilder sb = new StringBuilder();
        boolean up = true;
        for (char c : s.toLowerCase(Locale.getDefault()).toCharArray()) {
            if (Character.isLetter(c)) { sb.append(up ? Character.toUpperCase(c) : c); up = false; }
            else { sb.append(c); up = !(Character.isDigit(c) || c == '\''); }
        }
        return sb.toString();
    }

    private void extract(String what, String regex) {
        if (txt().isEmpty()) { status.setText("There is no text yet. Type or press Paste."); return; }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(regex).matcher(txt());
        LinkedHashSet<String> found = new LinkedHashSet<String>();
        while (m.find()) found.add(m.group());
        if (found.isEmpty()) { status.setText("No " + what.toLowerCase(Locale.getDefault()) + " found."); return; }
        StringBuilder sb = new StringBuilder();
        for (String f : found) { if (sb.length() > 0) sb.append('\n'); sb.append(f); }
        undoText = txt();
        input.setText(sb.toString());
        status.setText(found.size() + " " + what.toLowerCase(Locale.getDefault()) + " found. The text now shows only them. Undo brings your text back.");
    }

    private void topWords() {
        String s = txt().toLowerCase(Locale.getDefault());
        if (s.trim().isEmpty()) { status.setText("There is no text yet."); return; }
        java.util.HashMap<String, Integer> map = new java.util.HashMap<String, Integer>();
        java.util.HashSet<String> stop = new java.util.HashSet<String>(java.util.Arrays.asList(
                "the","a","an","and","or","of","to","in","on","at","is","are","was","were","be","it","this","that","for","with","as","by","from","i","you","he","she","we","they","not","but","if","so","do","has","have","had","will","can","its","his","her","our","their","my","your","me","us","them","no","yes","than","then","there","which","who","what","when","where","how","all","any","been","also","into","about"));
        for (String w : s.split("[^\\p{L}\\p{N}']+")) {
            if (w.length() < 3 || stop.contains(w)) continue;
            Integer c = map.get(w);
            map.put(w, c == null ? 1 : c + 1);
        }
        List<java.util.Map.Entry<String, Integer>> l = new ArrayList<java.util.Map.Entry<String, Integer>>(map.entrySet());
        Collections.sort(l, new java.util.Comparator<java.util.Map.Entry<String, Integer>>() {
            public int compare(java.util.Map.Entry<String, Integer> a, java.util.Map.Entry<String, Integer> b) { return b.getValue() - a.getValue(); }
        });
        if (l.isEmpty()) { status.setText("No words to count."); return; }
        StringBuilder sb = new StringBuilder("Most used words: ");
        for (int i = 0; i < Math.min(10, l.size()); i++) {
            if (i > 0) sb.append(", ");
            sb.append(l.get(i).getKey()).append(" ").append(l.get(i).getValue());
        }
        status.setText(sb.toString() + ".");
    }

    private String txt() { return input.getText().toString(); }

    private void apply(String msg, String result) {
        String cur = txt();
        if (cur.isEmpty() && !msg.equals("Cleared.")) { status.setText("There is no text yet. Type or press Paste."); return; }
        if (result.equals(cur)) { status.setText("Nothing to change."); return; }
        undoText = cur;
        input.setText(result);
        status.setText(msg);
    }

    private void undo() {
        if (undoText == null) { status.setText("Nothing to undo."); return; }
        String now = txt();
        input.setText(undoText);
        undoText = now;
        status.setText("Undone. Press Undo again to go forward.");
    }

    private void paste() {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData d = cm.getPrimaryClip();
        if (d == null || d.getItemCount() == 0 || d.getItemAt(0).coerceToText(this).length() == 0) { status.setText("The clipboard has no text."); return; }
        String t = d.getItemAt(0).coerceToText(this).toString();
        undoText = txt();
        input.setText(t);
        status.setText("Pasted " + t.length() + " characters.");
    }

    static String cleanUp(String s) {
        s = s.replace("\r\n", "\n").replace('\r', '\n').replace('\u00A0', ' ');
        s = s.replaceAll("(\\p{L})-\\n(\\p{Ll})", "$1$2");
        String[] paras = s.split("\\n\\s*\\n");
        StringBuilder out = new StringBuilder();
        for (String p : paras) {
            String t = p.replaceAll("\\s*\\n\\s*", " ").replaceAll("[ \\t]{2,}", " ").trim();
            if (t.isEmpty()) continue;
            if (out.length() > 0) out.append("\n\n");
            out.append(t);
        }
        return out.toString();
    }

    static String removeSpaces(String s) {
        String[] lines = s.replace("\r\n", "\n").split("\n", -1);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) out.append('\n');
            out.append(lines[i].replaceAll("[ \\t\\u00A0]{2,}", " ").trim());
        }
        return out.toString();
    }

    static String removeBlankLines(String s) {
        StringBuilder out = new StringBuilder();
        for (String l : s.replace("\r\n", "\n").split("\n")) {
            if (l.trim().isEmpty()) continue;
            if (out.length() > 0) out.append('\n');
            out.append(l);
        }
        return out.toString();
    }

    static String removeRepeats(String s) {
        LinkedHashSet<String> seen = new LinkedHashSet<String>();
        List<String> out = new ArrayList<String>();
        for (String l : s.replace("\r\n", "\n").split("\n")) {
            if (l.trim().isEmpty()) { out.add(l); continue; }
            if (seen.add(l.trim())) out.add(l);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < out.size(); i++) { if (i > 0) sb.append('\n'); sb.append(out.get(i)); }
        return sb.toString();
    }

    static String sortLines(String s) {
        List<String> l = new ArrayList<String>();
        for (String x : s.replace("\r\n", "\n").split("\n")) if (!x.trim().isEmpty()) l.add(x);
        Collections.sort(l, String.CASE_INSENSITIVE_ORDER);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < l.size(); i++) { if (i > 0) sb.append('\n'); sb.append(l.get(i)); }
        return sb.toString();
    }

    private void findReplace() {
        if (txt().isEmpty()) { status.setText("There is no text yet. Type or press Paste."); return; }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(16 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, 0);
        final EditText f = new EditText(this);
        f.setHint("Find");
        f.setContentDescription("Find, edit box");
        f.setSingleLine(true);
        final EditText r = new EditText(this);
        r.setHint("Replace with");
        r.setContentDescription("Replace with, edit box. Leave empty to delete the found text.");
        r.setSingleLine(true);
        box.addView(f);
        box.addView(r);
        new AlertDialog.Builder(this).setTitle("Find and replace").setView(box)
                .setPositiveButton("Replace all", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        String find = f.getText().toString();
                        if (find.isEmpty()) { status.setText("Type what to find."); return; }
                        String cur = txt();
                        int n = 0, i = 0;
                        String lc = cur.toLowerCase(Locale.getDefault()), lf = find.toLowerCase(Locale.getDefault());
                        while ((i = lc.indexOf(lf, i)) >= 0) { n++; i += lf.length(); }
                        if (n == 0) { status.setText("Not found."); return; }
                        String res = java.util.regex.Pattern.compile(java.util.regex.Pattern.quote(find), java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE)
                                .matcher(cur).replaceAll(java.util.regex.Matcher.quoteReplacement(r.getText().toString()));
                        undoText = cur;
                        input.setText(res);
                        status.setText("Replaced " + n + (n == 1 ? " match." : " matches."));
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    private void count() {
        String s = txt();
        if (s.trim().isEmpty()) { status.setText("There is no text yet."); return; }
        int words = s.trim().split("\\s+").length;
        int lines = s.split("\n", -1).length;
        int sentences = 0;
        for (String x : s.split("[.!?\u0964]+")) if (x.trim().length() > 0) sentences++;
        int mins = Math.max(1, Math.round(words / 160f));
        status.setText(words + " words, " + s.length() + " characters, " + lines + " lines, " + sentences + " sentences. About " + mins + (mins == 1 ? " minute" : " minutes") + " to listen.");
    }

    private void copy() {
        if (txt().isEmpty()) { status.setText("There is no text yet."); return; }
        ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Text", txt()));
        status.setText("Copied.");
    }

    private void share() {
        if (txt().isEmpty()) { status.setText("There is no text yet."); return; }
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TEXT, txt());
        startActivity(Intent.createChooser(i, "Share text"));
    }

    private void read() {
        if (txt().trim().isEmpty()) { status.setText("There is no text yet."); return; }
        try {
            File dir = new File(getFilesDir(), "open_books");
            dir.mkdirs();
            File out = new File(dir, "book-text-" + System.currentTimeMillis() + ".txt");
            FileOutputStream fo = new FileOutputStream(out);
            fo.write(txt().getBytes("UTF-8"));
            fo.close();
            Intent i = new Intent(this, ReaderActivity.class);
            i.putExtra(ReaderActivity.EXTRA_PATH, out.getAbsolutePath());
            i.putExtra(ReaderActivity.EXTRA_NAME, "Text.txt");
            i.putExtra(ReaderActivity.EXTRA_TYPE, "txt");
            startActivity(i);
        } catch (Exception e) {
            status.setText("The text could not be opened.");
        }
    }
}
