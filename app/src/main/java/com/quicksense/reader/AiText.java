package com.quicksense.reader;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Asking the relay to translate text. Uses the same chat route and the same model as Ask. */
final class AiText {
    private AiText() {}

    static final class Reply {
        String text;
        String reason;
        String code;
        int retryAfter;
    }

    /** One translation. Call off the main thread. */
    static Reply translate(Context c, String text, String sourceCode, String targetCode) {
        Reply out = new Reply();
        if (!Relay.ready()) { out.reason = "No AI service is set up in this build."; out.code = "no_relay"; return out; }
        if (text == null || text.trim().isEmpty()) { out.reason = "There is no text to translate."; out.code = "empty"; return out; }
        String target = LangStore.name(targetCode);
        String source = LangStore.name(sourceCode);
        StringBuilder p = new StringBuilder();
        p.append("Translate the text below into ").append(target).append(". ");
        if (!"auto".equals(sourceCode)) p.append("The text is in ").append(source).append(". ");
        p.append("Reply with the translation only. No notes, no explanation, no quotation marks, no markdown. ")
         .append("Keep the paragraphs as they are. If the text is already in ").append(target).append(", reply with it unchanged.\n\n")
         .append(text.trim());
        try {
            HttpURLConnection cn = (HttpURLConnection) new URL(Relay.base() + "/chat/completions").openConnection();
            try {
                cn.setRequestMethod("POST");
                cn.setConnectTimeout(15000);
                cn.setReadTimeout(120000);
                cn.setDoOutput(true);
                cn.setRequestProperty("X-QS-Install", Relay.installId(c));
                cn.setRequestProperty("Content-Type", "application/json");
                JSONObject msg = new JSONObject().put("role", "user").put("content", p.toString());
                JSONObject req = new JSONObject().put("model", AskStore.model(c))
                        .put("messages", new JSONArray().put(msg)).put("stream", false);
                OutputStream os = cn.getOutputStream();
                os.write(req.toString().getBytes("UTF-8"));
                os.close();
                int code = cn.getResponseCode();
                if (code / 100 != 2) {
                    out.code = code == 429 ? "rate_limited" : "error_" + code;
                    out.reason = "The AI service did not answer, error " + code + ".";
                    try {
                        JSONObject e = new JSONObject(readAll(cn.getErrorStream())).optJSONObject("error");
                        if (e != null) {
                            String cd = e.optString("code", "");
                            String m = e.optString("message", "");
                            if (!cd.isEmpty()) out.code = cd;
                            if (!m.isEmpty()) out.reason = m;
                            out.retryAfter = e.optInt("retry_after_seconds", 0);
                        }
                    } catch (Throwable ignored) { }
                    return out;
                }
                JSONObject o = new JSONObject(readAll(cn.getInputStream()));
                JSONArray ch = o.optJSONArray("choices");
                if (ch != null && ch.length() > 0) {
                    JSONObject m = ch.optJSONObject(0) == null ? null : ch.optJSONObject(0).optJSONObject("message");
                    if (m != null) {
                        String t = m.optString("content", "");
                        if (t != null && !t.isEmpty() && !"null".equals(t)) {
                            out.text = AskActivity.stripReasoning(t.trim());
                            return out;
                        }
                    }
                }
                out.reason = "The AI service sent an empty translation.";
                return out;
            } finally {
                try { cn.disconnect(); } catch (Throwable ignored) { }
            }
        } catch (java.net.SocketTimeoutException e) {
            out.reason = "It timed out. The service is slow right now. Try again.";
            return out;
        } catch (Throwable e) {
            out.reason = "The connection failed. Check your internet.";
            return out;
        }
    }

    private static String readAll(InputStream is) {
        if (is == null) return "";
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) { bo.write(buf, 0, n); if (bo.size() > 2000000) break; }
            return bo.toString("UTF-8");
        } catch (Throwable e) {
            return "";
        } finally {
            try { is.close(); } catch (Throwable ignored) { }
        }
    }
}
