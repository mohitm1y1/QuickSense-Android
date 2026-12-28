package com.quicksense.reader;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.view.View;
import android.view.ViewParent;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Ask about this document: a chat. Each question goes to several models at once and the first real answer is shown. */
public class AskActivity extends Activity {
    private EditText input;
    private Button send;
    private LinearLayout history, bodyBox;
    private String pageText = "", docName = "";
    private boolean full, cut;
    private int pagesUsed, totalPages;
    private volatile boolean busy, dead;
    private final List<HttpURLConnection> conns = new ArrayList<HttpURLConnection>();

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        AiNotice.ensure(this);
        String path = getIntent().getStringExtra("path");
        pageText = getIntent().getStringExtra("text");
        if (path != null) {
            try {
                File f = new File(path);
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                InputStream is = new FileInputStream(f);
                byte[] buf = new byte[65536]; int n;
                while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
                is.close();
                pageText = bo.toString("UTF-8");
            } catch (Throwable e) { pageText = ""; }
        }
        docName = getIntent().getStringExtra("name");
        if (pageText == null) pageText = "";
        if (docName == null) docName = "";
        full = getIntent().getBooleanExtra("full", false);
        cut = getIntent().getBooleanExtra("cut", false);
        pagesUsed = getIntent().getIntExtra("pages", 0);
        totalPages = getIntent().getIntExtra("total", 0);
        bodyBox = Ui.page(this, full ? "Ask about full document" : "Ask about this page",
                "Type your question and press Send. The text and your question are sent over the internet to an AI service. Answers can be wrong.");
        modelBtn = Ui.bigButton(this, "", "Select model", 0xFF455A64);
        bodyBox.addView(modelBtn);
        refreshModel();
        modelBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { pickModel(); } });
        usage = Ui.text(this, "", 16, true);
        bodyBox.addView(usage);
        loadModels();
        loadUsage();
        input = new EditText(this);
        input.setHint("Your question");
        input.setContentDescription("Your question, edit box");
        input.setMinLines(2);
        input.setTextSize(20);
        bodyBox.addView(input);
        send = Ui.bigButton(this, "Send", "Send", 0xFF2E7D32);
        bodyBox.addView(send);
        history = new LinearLayout(this);
        history.setOrientation(LinearLayout.VERTICAL);
        bodyBox.addView(history);
        send.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { ask(); } });
        if (full && cut) note("Note: this document is extremely long. Only the first " + pagesUsed + " of " + totalPages + " pages could be covered.");
        else if (cut) note("Note: this page is long, so only the first part of it is used.");
        if (!Relay.ready()) { note("No AI service is set up in this build."); send.setEnabled(false); }
    }

    private void note(String t) {
        TextView v = Ui.text(this, t, 18, true);
        history.addView(v);
    }

    private void copyBtn(String label, final String text) {
        Button c = Ui.bigButton(this, label, label, 0xFF1E88E5);
        c.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("QuickSense", text));
                v.announceForAccessibility("Copied");
            }
        });
        history.addView(c);
    }

    private void scrollDown() {
        ViewParent p = bodyBox.getParent();
        while (p != null && !(p instanceof ScrollView)) p = p.getParent();
        if (p != null) { final ScrollView sv = (ScrollView) p; sv.post(new Runnable() { @Override public void run() { sv.fullScroll(View.FOCUS_DOWN); } }); }
    }

    private Button modelBtn;
    private TextView usage;
    private volatile String[] models = AskStore.ALL;

    private void refreshModel() {
        String t = "Select model: " + AskStore.model(this);
        modelBtn.setText(t);
        modelBtn.setContentDescription(t);
    }

    /** Ask the relay for its model list. If that fails, the built-in list stays. */
    private void loadModels() {
        if (!Relay.ready()) return;
        new Thread(new Runnable() { @Override public void run() {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(Relay.base() + "/models").openConnection();
                c.setConnectTimeout(8000); c.setReadTimeout(10000);
                c.setRequestProperty("X-QS-Install", Relay.installId(AskActivity.this));
                if (c.getResponseCode() / 100 != 2) { c.disconnect(); return; }
                String body = readAll(c.getInputStream());
                c.disconnect();
                List<String> l = new ArrayList<String>();
                String b = body.trim();
                if (b.startsWith("[")) {
                    JSONArray a = new JSONArray(b);
                    for (int i = 0; i < a.length(); i++) {
                        String id = a.optJSONObject(i) != null ? a.optJSONObject(i).optString("id", "") : a.optString(i, "");
                        if (!id.isEmpty()) l.add(id);
                    }
                } else {
                    JSONArray a = new JSONObject(b).optJSONArray("data");
                    if (a != null) for (int i = 0; i < a.length(); i++) {
                        String id = a.optJSONObject(i) != null ? a.optJSONObject(i).optString("id", "") : "";
                        if (!id.isEmpty()) l.add(id);
                    }
                }
                if (!l.isEmpty()) models = l.toArray(new String[0]);
            } catch (Throwable ignored) { }
        } }).start();
    }

    /** Asks the relay how much of today's allowance is used. Nothing is shown if it cannot be read. */
    private void loadUsage() {
        if (!Relay.ready()) return;
        new Thread(new Runnable() { @Override public void run() {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(Relay.base() + "/usage").openConnection();
                c.setConnectTimeout(8000); c.setReadTimeout(10000);
                c.setRequestProperty("X-QS-Install", Relay.installId(AskActivity.this));
                if (c.getResponseCode() / 100 != 2) { c.disconnect(); return; }
                String body = readAll(c.getInputStream());
                c.disconnect();
                JSONObject o = new JSONObject(body);
                final int used = o.optInt("requests_today", -1);
                final int tokens = o.optInt("tokens_today", -1);
                if (used < 0) return;
                runOnUiThread(new Runnable() { @Override public void run() {
                    if (dead) return;
                    usage.setText("Used today: " + used + " of 200 questions"
                            + (tokens >= 0 ? ", and " + tokens + " of 500000 tokens." : "."));
                } });
            } catch (Throwable ignored) { }
        } }).start();
    }

    private void pickModel() {
        if (busy) return;
        final String[] m = models;
        new android.app.AlertDialog.Builder(this).setTitle("Select model").setItems(m, new android.content.DialogInterface.OnClickListener() {
            @Override public void onClick(android.content.DialogInterface d, int w) {
                AskStore.setModel(AskActivity.this, m[w]);
                refreshModel();
                modelBtn.announceForAccessibility("Model " + m[w]);
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private void ask() {
        if (busy) return;
        final String q = input.getText().toString().trim();
        if (q.isEmpty()) { input.announceForAccessibility("Type your question first."); return; }
        busy = true;
        send.setEnabled(false);
        input.setText("");
        TextView you = Ui.text(this, "You said:\n" + q, 20, true);
        you.setPadding(0, 24, 0, 8);
        history.addView(you);
        copyBtn("Copy your message", q);
        TextView think = Ui.text(this, "Thinking", 20, true);
        think.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        history.addView(think);
        scrollDown();
        turn(think, q);
    }

    private void turn(final TextView think, final String q) {
        busy = true;
        send.setEnabled(false);
        think.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        think.setText("Thinking");
        final String model = AskStore.model(this);
        final long t0 = android.os.SystemClock.uptimeMillis();
        final Runnable tick = new Runnable() {
            @Override public void run() {
                if (dead || !busy) return;
                long s = (android.os.SystemClock.uptimeMillis() - t0) / 1000;
                think.setText("Thinking, " + s + " seconds. Waiting for " + model + ". It can take up to two minutes.");
                think.postDelayed(this, 15000);
            }
        };
        think.postDelayed(tick, 15000);
        new Thread(new Runnable() {
            @Override public void run() {
                final Reply r = work(model, q);
                runOnUiThread(new Runnable() { @Override public void run() {
                    if (dead) return;
                    busy = false;
                    send.setEnabled(true);
                    think.removeCallbacks(tick);
                    if (r.text == null) {
                        think.setText("No answer from " + model + ". " + r.reason);
                        think.announceForAccessibility("No answer from " + model);
                        final Button retry = Ui.bigButton(AskActivity.this, "Retry", "Retry", 0xFF2E7D32);
                        history.addView(retry);
                        if (r.retryAfter > 0) {
                            final int wait = r.retryAfter;
                            retry.setEnabled(false);
                            retry.setText("Retry in " + wait + " seconds");
                            retry.setContentDescription("Retry in " + wait + " seconds");
                            retry.postDelayed(new Runnable() { @Override public void run() {
                                if (dead) return;
                                retry.setEnabled(true);
                                retry.setText("Retry");
                                retry.setContentDescription("Retry");
                                retry.announceForAccessibility("Retry is ready");
                            } }, wait * 1000L);
                        }
                        retry.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
                            if (busy) return;
                            history.removeView(retry);
                            turn(think, q);
                        } });
                        return;
                    }
                    think.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
                    think.setText(model + " said:\n" + r.text);
                    copyBtn("Copy response", r.text);
                    think.announceForAccessibility("Answer from " + model);
                    scrollDown();
                } });
            }
        }).start();
    }

    /** The answer, or the reason there is none. Single model, no racing. */
    private Reply work(String model, String q) {
        String prompt = "You are helping a blind reader with a document. The text of the current page is below.\n"
                + "Use the document first. For every question, also use your general knowledge when it helps. "
                + "If the question is about something that is not in the document, do not refuse because the document lacks it. "
                + "Say clearly which parts come from the document and which from your general knowledge. "
                + "You cannot browse the internet. If you do not know or are not sure, say so honestly and do not invent facts. Keep the answer plain, with no tables.\n\n"
                + "Document: " + docName + "\n\nText:\n" + pageText + "\n\nQuestion: " + q;
        try {
            return call(model, prompt);
        } catch (java.net.SocketTimeoutException e) {
            Reply r = new Reply();
            r.reason = "It timed out. The service is slow right now. Try again.";
            return r;
        } catch (Throwable e) {
            Reply r = new Reply();
            r.reason = "The connection failed. Check your internet.";
            return r;
        }
    }

    private Reply call(String model, String prompt) throws Exception {
        Reply r = callOnce(model, prompt);
        // One retry only, and only when the service asks us to wait.
        if (r.text == null && "rate_limited".equals(r.code)) {
            int w = r.retryAfter > 0 ? Math.min(r.retryAfter, 120) : 10;
            try { Thread.sleep(w * 1000L); } catch (InterruptedException ignored) { }
            r = callOnce(model, prompt);
        }
        return r;
    }

    /** One answer, or the reason the service gave, or a request to wait before one retry. */
    private static final class Reply {
        String text;
        String reason;
        String code;
        int retryAfter;
    }

    private Reply callOnce(String model, String prompt) throws Exception {
        Reply out = new Reply();
        HttpURLConnection c = (HttpURLConnection) new URL(Relay.base() + "/chat/completions").openConnection();
        synchronized (conns) { conns.add(c); }
        try {
            c.setRequestMethod("POST");
            c.setConnectTimeout(15000);
            c.setReadTimeout(110000);
            c.setDoOutput(true);
            c.setRequestProperty("X-QS-Install", Relay.installId(this));
            c.setRequestProperty("Content-Type", "application/json");
            JSONObject msg = new JSONObject().put("role", "user").put("content", prompt);
            JSONObject req = new JSONObject().put("model", model).put("messages", new JSONArray().put(msg)).put("stream", false);
            OutputStream os = c.getOutputStream();
            os.write(req.toString().getBytes("UTF-8"));
            os.close();
            int code = c.getResponseCode();
            if (code / 100 != 2) {
                readError(out, readAll(c.getErrorStream()), code);
                int header = 0;
                try { header = (int) Double.parseDouble(String.valueOf(c.getHeaderField("Retry-After")).trim()); } catch (Throwable ignored) { }
                if (header > out.retryAfter) out.retryAfter = header;
                if (out.retryAfter > 300) out.retryAfter = 300;
                return out;
            }
            JSONObject o = new JSONObject(readAll(c.getInputStream()));
            JSONObject ch = o.getJSONArray("choices").getJSONObject(0);
            if ("tool_calls".equals(ch.optString("finish_reason"))) { out.reason = "The model sent an empty reply."; return out; }
            String t = ch.getJSONObject("message").optString("content", "");
            if (t == null || t.equals("null") || t.trim().isEmpty()) { out.reason = "The model sent an empty reply."; return out; }
            String clean = stripReasoning(t.trim());
            if (clean.isEmpty()) { out.reason = "The model sent an empty reply."; return out; }
            out.text = clean;
            return out;
        } finally {
            try { c.disconnect(); } catch (Throwable ignored) { }
            synchronized (conns) { conns.remove(c); }
        }
    }

    /** Some models put their private reasoning before the answer, ending with a think tag. A reader must not hear it. */
    static String stripReasoning(String t) {
        if (t == null) return "";
        String low = t.toLowerCase(Locale.ROOT);
        int cut = -1;
        for (String tag : new String[] {"</think>", "</think >", "</thinking>", "[/think]"}) {
            int at = low.lastIndexOf(tag);
            if (at >= 0) cut = Math.max(cut, at + tag.length());
        }
        int loose = low.lastIndexOf("</think");
        if (loose >= 0) {
            int end = low.indexOf('>', loose);
            if (end > loose) cut = Math.max(cut, end + 1);
        }
        if (cut > 0) {
            String rest = t.substring(cut).trim();
            if (!rest.isEmpty()) return rest;
        }
        return t.trim();
    }

    /** Reads the relay's error reply: a code, a sentence to show, and sometimes a wait. */
    private static void readError(Reply out, String body, int httpCode) {
        out.code = httpCode == 429 ? "rate_limited" : "error_" + httpCode;
        out.reason = "The AI service did not answer, error " + httpCode + ".";
        try {
            JSONObject e = new JSONObject(body).optJSONObject("error");
            if (e == null) return;
            String cd = e.optString("code", "");
            String m = e.optString("message", "");
            if (!cd.isEmpty()) out.code = cd;
            if (!m.isEmpty()) out.reason = m;
            out.retryAfter = e.optInt("retry_after_seconds", 0);
        } catch (Throwable ignored) { }
    }

    private static String readAll(InputStream is) throws Exception {
        if (is == null) return "";
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n;
            while ((n = is.read(buf)) > 0) { bo.write(buf, 0, n); if (bo.size() > 2000000) break; }
            return bo.toString("UTF-8");
        } finally {
            try { is.close(); } catch (Throwable ignored) { }
        }
    }

    @Override
    protected void onDestroy() {
        dead = true;
        synchronized (conns) { for (HttpURLConnection c : conns) { try { c.disconnect(); } catch (Throwable ignored) { } } conns.clear(); }
        super.onDestroy();
    }
}
