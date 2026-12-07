package com.quicksense.reader;

import android.content.Context;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/** A private recording draft: a folder of finished segments and a small info file. */
final class Draft {
    String id;
    String name;
    String format = "m4a";   // m4a or wav
    String mode = "mic";     // mic, stereo, internal
    int rate = 44100;
    int channels = 1;
    String status = "paused"; // recording, paused, stopped, interrupted
    long updated;
    File dir;

    static File root(Context c) {
        File d = new File(c.getFilesDir(), "drafts");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    static Draft create(Context c, String name, String format, String mode, int rate, int channels) {
        Draft d = new Draft();
        d.id = "d" + System.currentTimeMillis();
        d.dir = new File(root(c), d.id);
        d.dir.mkdirs();
        d.name = name;
        d.format = format;
        d.mode = mode;
        d.rate = rate;
        d.channels = channels;
        d.status = "recording";
        d.updated = System.currentTimeMillis();
        d.save();
        return d;
    }

    static Draft load(File dir) {
        try {
            FileInputStream in = new FileInputStream(new File(dir, "info.json"));
            byte[] b = new byte[(int) new File(dir, "info.json").length()];
            int n = 0;
            while (n < b.length) { int r = in.read(b, n, b.length - n); if (r <= 0) break; n += r; }
            in.close();
            JSONObject o = new JSONObject(new String(b, "UTF-8"));
            Draft d = new Draft();
            d.dir = dir;
            d.id = dir.getName();
            d.name = o.optString("name", dir.getName());
            d.format = o.optString("format", "m4a");
            d.mode = o.optString("mode", "mic");
            d.rate = o.optInt("rate", 44100);
            d.channels = o.optInt("channels", 1);
            d.status = o.optString("status", "paused");
            d.updated = o.optLong("updated", dir.lastModified());
            return d;
        } catch (Exception e) {
            return null;
        }
    }

    static List<Draft> all(Context c) {
        List<Draft> out = new ArrayList<Draft>();
        File[] ds = root(c).listFiles();
        if (ds == null) return out;
        for (File f : ds) { Draft d = load(f); if (d != null) out.add(d); }
        java.util.Collections.sort(out, new Comparator<Draft>() {
            @Override public int compare(Draft a, Draft b) { return a.updated < b.updated ? 1 : (a.updated > b.updated ? -1 : 0); }
        });
        return out;
    }

    void save() {
        try {
            JSONObject o = new JSONObject().put("name", name).put("format", format).put("mode", mode).put("rate", rate)
                    .put("channels", channels).put("status", status).put("updated", updated);
            FileOutputStream fo = new FileOutputStream(new File(dir, "info.json"));
            fo.write(o.toString().getBytes("UTF-8"));
            fo.close();
        } catch (Exception ignored) {}
    }

    void touch(String st) { status = st; updated = System.currentTimeMillis(); save(); }

    List<File> segments() {
        File[] fs = dir.listFiles();
        List<File> out = new ArrayList<File>();
        if (fs == null) return out;
        Arrays.sort(fs);
        for (File f : fs) if (f.getName().startsWith("seg") && f.getName().endsWith(".wav")) out.add(f);
        return out;
    }

    File nextSegment() {
        return new File(dir, String.format(java.util.Locale.US, "seg%04d.wav", segments().size()));
    }

    void repairAll() { for (File f : segments()) WavUtil.repair(f, rate, channels); }

    long durationMs() {
        long total = 0;
        for (File f : segments()) total += WavUtil.dataLength(f);
        return total * 1000L / ((long) rate * channels * 2);
    }

    void deleteAll() {
        File[] fs = dir.listFiles();
        if (fs != null) for (File f : fs) f.delete();
        dir.delete();
    }
}
