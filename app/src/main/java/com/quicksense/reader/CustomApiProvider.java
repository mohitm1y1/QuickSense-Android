package com.quicksense.reader;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/**
 * Any speech service the user has an address and a key for. The text is posted as JSON with the key in
 * an Authorization Bearer header, and the reply body is taken as the audio. Whatever the service says
 * when it fails is shown as it said it, so the user can see what went wrong.
 */
final class CustomApiProvider extends TtaProvider {
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override String id() { return TtaStore.PROVIDER_CUSTOM; }
    @Override String name() { return "Custom endpoint"; }
    @Override boolean online() { return true; }
    @Override boolean needsKey() { return true; }
    @Override int maxChunkChars() { return 2000; }

    /** No voice list to choose from, so the plain line stays. */
    @Override Class<?> pickerActivity() { return null; }

    @Override void prepare(final Context c, final Ready ready) {
        final boolean ok = !TtaKeys.get(c, TtaKeys.CUSTOM_URL).isEmpty();
        ui.post(new Runnable() {
            @Override public void run() {
                ready.onReady(ok, ok ? null : "No custom address yet. Add the address and key in More options, then Account and key.");
            }
        });
    }

    @Override boolean ready() { return true; }

    @Override List<TtaVoice> voices(Context c) {
        List<TtaVoice> out = new ArrayList<TtaVoice>();
        if (TtaKeys.get(c, TtaKeys.CUSTOM_URL).isEmpty()) return out;
        String voice = TtaKeys.get(c, TtaKeys.CUSTOM_VOICE);
        out.add(new TtaVoice("custom", voice.isEmpty() ? "The endpoint's default voice" : voice, false));
        return out;
    }

    @Override void synthesize(final Context c, final String voiceId, final float rate, final float pitch, final String text, final File out, final Done done) {
        new Thread(new Runnable() {
            @Override public void run() {
                String error = null;
                String url = TtaKeys.get(c, TtaKeys.CUSTOM_URL);
                String key = TtaKeys.get(c, TtaKeys.CUSTOM_KEY);
                String voice = TtaKeys.get(c, TtaKeys.CUSTOM_VOICE);
                if (url.isEmpty()) error = "No custom address yet. Add it in More options, then Account and key.";
                HttpURLConnection cn = null;
                try {
                    if (error == null) {
                        cn = (HttpURLConnection) new URL(url).openConnection();
                        cn.setRequestMethod("POST");
                        cn.setConnectTimeout(15000);
                        cn.setReadTimeout(180000);
                        cn.setDoOutput(true);
                        cn.setRequestProperty("Content-Type", "application/json");
                        cn.setRequestProperty("Accept", "audio/mpeg, audio/wav, audio/*");
                        if (!key.isEmpty()) cn.setRequestProperty("Authorization", "Bearer " + key);
                        JSONObject body = new JSONObject().put("text", text);
                        if (!voice.isEmpty()) body.put("voice", voice);
                        OutputStream os = cn.getOutputStream();
                        os.write(body.toString().getBytes("UTF-8"));
                        os.close();
                        int code = cn.getResponseCode();
                        if (code / 100 != 2) {
                            String said = readAll(cn.getErrorStream());
                            if (said != null && said.trim().length() > 0) {
                                String clean = said.trim();
                                if (clean.length() > 300) clean = clean.substring(0, 300);
                                error = "The service said: " + clean;
                            } else {
                                error = "The service did not answer, error " + code + ".";
                            }
                        } else {
                            InputStream in = cn.getInputStream();
                            FileOutputStream fo = new FileOutputStream(out);
                            byte[] buf = new byte[65536];
                            int n;
                            while ((n = in.read(buf)) > 0) fo.write(buf, 0, n);
                            in.close();
                            fo.close();
                            if (out.length() < 500) error = "The service sent no audio.";
                        }
                    }
                } catch (Throwable e) {
                    error = "Could not reach the address. Check it and your internet.";
                } finally {
                    if (cn != null) try { cn.disconnect(); } catch (Throwable ignored) { }
                }
                final String err = error;
                ui.post(new Runnable() {
                    @Override public void run() { done.onDone(err == null ? out : null, err); }
                });
            }
        }).start();
    }

    private static String readAll(InputStream is) {
        if (is == null) return "";
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) { bo.write(buf, 0, n); if (bo.size() > 200000) break; }
            return bo.toString("UTF-8");
        } catch (Throwable e) {
            return "";
        } finally {
            try { is.close(); } catch (Throwable ignored) { }
        }
    }

    @Override void stop() { }

    @Override void shutdown() { }
}
