package com.quicksense.reader;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Long picture descriptions from the AI relay's vision route. Off until the user turns it on, and
 * nothing is sent until he presses the button. The relay decides the model and keeps the per-phone
 * limit (20 photos and 100000 vision tokens a day); the app only shows what is left as a guide.
 */
final class AiVision {
    /** The relay's daily limit, used for wording only. */
    static final int DAILY_CAP = 20;
    private static final String VISION_PATH = "/vision";

    private AiVision() {}

    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("ask_prefs", Context.MODE_PRIVATE); }

    /** Always on. The description is the feature itself now, so there is nothing to switch on first. */
    static boolean enabled(Context c) { return true; }

    static void setEnabled(Context c, boolean v) {
        SharedPreferences.Editor e = sp(c).edit();
        e.putBoolean("vision", v);
        if (!v) e.remove("vision_left");
        e.apply();
    }

    /** What the relay last said is left today, or -1 when it has not said. A guide, not an exact count. */
    static int lastLeft(Context c) { return sp(c).getInt("vision_left", -1); }

    /**
     * A smaller copy for sending: about 1024 pixels on the long side, so it goes quickly on mobile
     * data, but never below 600 pixels on the short side, because a tiny picture makes the model
     * guess wrong. A picture smaller than that is sent as it is.
     */
    static byte[] smallJpeg(Bitmap bmp) {
        if (bmp == null) return null;
        try {
            Bitmap up = bmp;
            int w = bmp.getWidth(), h = bmp.getHeight();
            int mx = Math.max(w, h), mn = Math.min(w, h);
            float f = mx > 1024 ? 1024f / mx : 1f;
            if (mn * f < 600f) f = Math.min(1f, 600f / mn);
            if (f < 1f) {
                up = Bitmap.createScaledBitmap(bmp, Math.max(1, Math.round(w * f)), Math.max(1, Math.round(h * f)), true);
            }
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            up.compress(Bitmap.CompressFormat.JPEG, 80, bo);
            return bo.toByteArray();
        } catch (Throwable e) {
            return null;
        }
    }

    /** The question sent with the picture. The relay turns it into the model's instructions. */
    static String question() {
        return "Describe this picture in detail for a blind person who cannot see it. "
                + "Write several short paragraphs of plain speech. Start with what the picture is as a whole, "
                + "then say what is in it, where things are in relation to each other, what people are doing, "
                + "and any text you can read, word for word. Say the colours and the mood only when they help. "
                + "Use complete sentences, no lists, no tables, no markdown, no symbols. "
                + "Say plainly when something is unclear or you are guessing, and never invent names or facts. "
                + "Do not mention that you are an AI, and do not describe the picture as an image file.";
    }

    static final class Reply {
        String text;
        String reason;
        String code;
        int retryAfter;
        int left = -1;
    }

    /** One request. Call off the main thread. */
    static Reply describe(Context c, byte[] jpeg) {
        Reply out = new Reply();
        if (!Relay.ready()) { out.reason = "No AI service is set up in this build."; out.code = "no_relay"; return out; }
        if (jpeg == null || jpeg.length == 0) { out.reason = "The picture could not be prepared."; out.code = "no_image"; return out; }
        if (jpeg.length > 4 * 1024 * 1024) { out.reason = "This picture is too large to send."; out.code = "too_big"; return out; }
        try {
            String body = new JSONObject()
                    .put("image", android.util.Base64.encodeToString(jpeg, android.util.Base64.NO_WRAP))
                    .put("question", question())
                    .toString();
            HttpURLConnection cn = (HttpURLConnection) new URL(Relay.base() + VISION_PATH).openConnection();
            try {
                cn.setRequestMethod("POST");
                cn.setConnectTimeout(15000);
                cn.setReadTimeout(120000);
                cn.setDoOutput(true);
                cn.setRequestProperty("X-QS-Install", Relay.installId(c));
                cn.setRequestProperty("Content-Type", "application/json");
                OutputStream os = cn.getOutputStream();
                os.write(body.getBytes("UTF-8"));
                os.close();
                int code = cn.getResponseCode();
                if (code == 404) {
                    out.code = "not_live";
                    out.reason = "The AI picture service is not switched on yet. Please try again after the next update.";
                    return out;
                }
                if (code / 100 != 2) {
                    String err = readAll(cn.getErrorStream());
                    out.code = code == 429 ? "rate_limited" : "error_" + code;
                    out.reason = "The AI service did not answer, error " + code + ".";
                    try {
                        JSONObject e = new JSONObject(err).optJSONObject("error");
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
                String text = readAll(cn.getInputStream());
                JSONObject o = new JSONObject(text);
                String answer = answerFrom(o);
                int left = o.optInt("qs_vision_remaining", -1);
                if (left >= 0) sp(c).edit().putInt("vision_left", left).apply();
                out.left = left;
                if (answer == null || answer.trim().isEmpty()) {
                    out.reason = "The AI service sent an empty description.";
                    return out;
                }
                out.text = AskActivity.stripReasoning(answer.trim());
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

    /** The chat reply shape, with a plain text field as a fallback. */
    private static String answerFrom(JSONObject o) {
        JSONArray ch = o.optJSONArray("choices");
        if (ch != null && ch.length() > 0) {
            JSONObject msg = ch.optJSONObject(0) == null ? null : ch.optJSONObject(0).optJSONObject("message");
            if (msg != null) {
                String t = msg.optString("content", "");
                if (t != null && !t.isEmpty() && !"null".equals(t)) return t;
            }
        }
        String t = o.optString("text", "");
        if (t != null && !t.isEmpty()) return t;
        String d = o.optString("description", "");
        if (d != null && !d.isEmpty()) return d;
        return null;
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
