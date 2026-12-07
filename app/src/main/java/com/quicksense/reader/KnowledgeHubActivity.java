package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;

/** Study Hub: finds readable topic pages (Wikipedia) in a chosen language. */
public class KnowledgeHubActivity extends Activity {
    private EditText topic;
    private Button langBtn;
    private TextView status;
    private LinearLayout recentBox;
    private LinearLayout trendBox;
    private LinearLayout resultBox;
    private SharedPreferences prefs;
    private String lang;
    private volatile int searchGen;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        prefs = getSharedPreferences("knowledge", Context.MODE_PRIVATE);
        lang = prefs.getString("lang", "en");
        LinearLayout body = Ui.page(this, "Study Hub", "Find readable pages about any topic, in the language you choose. "
                + "Type a topic or choose a trending or recent search, choose a language, then press Search Topic. "
                + "Open a result and it opens in the Document Reader, where you can turn pages, Listen, search, bookmark, add it to your library or share it. "
                + "Recent searches and your last language are remembered. Needs internet. Results and languages depend on the service. "
                + "Example: search digital privacy and open a result. Content is from Wikipedia.");
        body.addView(Ui.text(this, "Topic", 18, true));
        topic = new EditText(this);
        topic.setContentDescription("Topic");
        topic.setHint("For example: digital privacy");
        topic.setSingleLine(true);
        topic.setMinHeight(Math.round(56 * getResources().getDisplayMetrics().density));
        topic.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        topic.setInputType(InputType.TYPE_CLASS_TEXT);
        body.addView(topic);
        langBtn = Ui.bigButton(this, langLabel(), "Language", 0xFF546E7A);
        langBtn.setTextSize(18);
        body.addView(langBtn);
        Button go = Ui.bigButton(this, "Search Topic", "Search Topic", 0xFF2E7D32);
        body.addView(go);
        status = Ui.text(this, "", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        resultBox = section(body, "Results");
        recentBox = section(body, "Recent searches");
        Button clear = Ui.bigButton(this, "Clear recent searches", "Clear recent searches", 0xFF8D6E63);
        clear.setTextSize(16);
        body.addView(clear);
        trendBox = section(body, "Trending topics");
        topic.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int id, android.view.KeyEvent e) {
                if (id == EditorInfo.IME_ACTION_SEARCH) { search(); return true; }
                return false;
            }
        });
        go.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { search(); }
        });
        langBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { chooseLang(); }
        });
        clear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                prefs.edit().remove("recent").apply();
                renderRecent();
                status.setText("Recent searches cleared.");
            }
        });
        renderRecent();
        loadTrending();
    }

    private LinearLayout section(LinearLayout body, String title) {
        TextView h = Ui.text(this, title, 22, true);
        h.setTypeface(null, android.graphics.Typeface.BOLD);
        h.setAccessibilityHeading(true);
        body.addView(h);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        body.addView(box);
        return box;
    }

    private String langLabel() { return "Language: " + WikiApi.langName(lang) + ". Press to change"; }

    private void chooseLang() {
        String[] names = new String[WikiApi.LANGS.length];
        int cur = 0;
        for (int i = 0; i < names.length; i++) { names[i] = WikiApi.LANGS[i][1]; if (WikiApi.LANGS[i][0].equals(lang)) cur = i; }
        new AlertDialog.Builder(this).setTitle("Language").setSingleChoiceItems(names, cur, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dlg, int which) {
                lang = WikiApi.LANGS[which][0];
                prefs.edit().putString("lang", lang).apply();
                langBtn.setText(langLabel());
                dlg.dismiss();
                status.setText("Language " + WikiApi.langName(lang) + ".");
                loadTrending();
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private List<String> recent() {
        List<String> out = new ArrayList<String>();
        try {
            JSONArray a = new JSONArray(prefs.getString("recent", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(a.getString(i));
        } catch (Exception e) {
            // empty
        }
        return out;
    }

    private void remember(String term) {
        List<String> r = recent();
        for (int i = r.size() - 1; i >= 0; i--) if (r.get(i).equalsIgnoreCase(term)) r.remove(i);
        r.add(0, term);
        while (r.size() > 10) r.remove(r.size() - 1);
        JSONArray a = new JSONArray();
        for (String s : r) a.put(s);
        prefs.edit().putString("recent", a.toString()).apply();
        renderRecent();
    }

    private void renderRecent() {
        recentBox.removeAllViews();
        List<String> r = recent();
        if (r.isEmpty()) { recentBox.addView(Ui.text(this, "No recent searches.", 18, true)); return; }
        for (final String s : r) recentBox.addView(item(s, s, new View.OnClickListener() {
            @Override
            public void onClick(View v) { pick(s); }
        }));
    }

    private TextView item(String text, String desc, View.OnClickListener l) {
        float d = getResources().getDisplayMetrics().density;
        TextView tv = Ui.text(this, text, 20, true);
        tv.setClickable(true);
        tv.setContentDescription(desc + ". Double tap to select");
        tv.setMinHeight(Math.round(56 * d));
        tv.setGravity(android.view.Gravity.CENTER_VERTICAL);
        tv.setOnClickListener(l);
        return tv;
    }

    private void pick(String s) {
        topic.setText(s);
        topic.setSelection(s.length());
        status.setText("Topic " + s + " entered. Press Search Topic.");
    }

    private void loadTrending() {
        trendBox.removeAllViews();
        trendBox.addView(Ui.text(this, "Loading trending topics ...", 18, true));
        final String l = lang;
        new Thread(new Runnable() {
            @Override
            public void run() {
                List<String> t = null;
                try { t = WikiApi.trending(l); } catch (Exception e) { t = null; }
                final List<String> ft = t;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isDestroyed() || !l.equals(lang)) return;
                        trendBox.removeAllViews();
                        if (ft == null) { trendBox.addView(Ui.text(KnowledgeHubActivity.this, "Trending topics are not available now. Check your internet.", 18, true)); return; }
                        for (final String s : ft) trendBox.addView(item(s, s, new View.OnClickListener() {
                            @Override
                            public void onClick(View v) { pick(s); }
                        }));
                    }
                });
            }
        }).start();
    }

    private void search() {
        final String term = topic.getText().toString().trim();
        if (term.isEmpty()) { status.setText("Type a topic first."); topic.requestFocus(); return; }
        final String l = lang;
        final int gen = ++searchGen;
        status.setText("Searching for " + term + " ...");
        resultBox.removeAllViews();
        new Thread(new Runnable() {
            @Override
            public void run() {
                List<WikiApi.Hit> hits = null;
                try { hits = WikiApi.search(l, term); } catch (Exception e) { hits = null; }
                final List<WikiApi.Hit> fh = hits;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isDestroyed() || gen != searchGen) return;
                        if (fh == null) { status.setText("The search did not work. Check your internet and try again."); return; }
                        remember(term);
                        if (fh.isEmpty()) { status.setText("No results for " + term + " in " + WikiApi.langName(l) + "."); return; }
                        status.setText(fh.size() + " results for " + term + ". Double tap a result to open it.");
                        for (final WikiApi.Hit h : fh) {
                            String shown = h.snippet.isEmpty() ? h.title : h.title + "\n" + h.snippet;
                            resultBox.addView(item(shown, h.title + ". " + h.snippet, new View.OnClickListener() {
                                @Override
                                public void onClick(View v) {
                                    Intent i = new Intent(KnowledgeHubActivity.this, TopicActivity.class);
                                    i.putExtra("lang", l);
                                    i.putExtra("title", h.title);
                                    startActivity(i);
                                }
                            }));
                        }
                    }
                });
            }
        }).start();
    }
}
