package com.quicksense.reader;

import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.text.DateFormat;
import java.util.Date;
import java.util.List;

/** Shared helpers for the Voice Recorder screens. */
final class RecTools {
    private RecTools() {}

    static android.content.SharedPreferences prefs(Context c) { return c.getSharedPreferences("rec_prefs", Context.MODE_PRIVATE); }

    // Defaults chosen in the recorder Settings: "ask" means ask every time.
    static String defFormat(Context c) { return prefs(c).getString("d_fmt", "ask"); }
    static String defMode(Context c) { String m = prefs(c).getString("d_mode", "ask"); return m.equals("dual") ? "mic" : m; }
    static boolean sysSound(Context c) { return prefs(c).getBoolean("sys_sound", false); }
    static String defChannels(Context c) { return prefs(c).getString("d_ch", "ask"); }
    static String defQuality(Context c) { return prefs(c).getString("d_rate", "ask"); }

    static String ext(Draft d) { return d.format.equals("wav") ? "wav" : d.format.equals("mp3") ? "mp3" : "m4a"; }
    static String mime(Draft d) { return d.format.equals("wav") ? "audio/wav" : d.format.equals("mp3") ? "audio/mpeg" : "audio/mp4"; }
    static String formatName(String f) { return f.equals("wav") ? "WAV, full quality, large files" : f.equals("mp3") ? "MP3, works everywhere" : "M4A, small files"; }
    /** Set when an MP3 could not be made and the recording was switched to WAV. The caller reads and clears it. */
    static volatile boolean mp3Failed;

    static String dur(long ms) {
        long s = ms / 1000;
        return s / 60 + " minutes " + s % 60 + " seconds";
    }

    static String clock(long ms) {
        long s = ms / 1000;
        return s / 60 + ":" + String.format(java.util.Locale.US, "%02d", s % 60);
    }

    static String rateName(int r) {
        if (r == 16000) return "Voice, 16 kilohertz";
        if (r == 22050) return "Normal, 22 kilohertz";
        if (r == 44100) return "High, 44 kilohertz";
        return "Highest, 48 kilohertz";
    }

    static String modeName(String m) {
        if (m.equals("dual")) return "Microphone with system sound";
        if (m.equals("internal")) return "Internal audio only";
        if (m.equals("stereo")) return "Dual microphone stereo";
        return "Microphone";
    }

    static String when(long t) {
        return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(t));
    }

    static String safeName(String n) {
        String s = n.trim().replaceAll("[\\\\/:*?\"<>|]", "_");
        return s;
    }

    /** Writes the whole draft to a WAV or M4A file. Blocking: call off the main thread. */
    static void exportTo(Draft d, File out, WavUtil.Progress p) throws Exception {
        d.repairAll();
        List<File> segs = d.segments();
        if (segs.isEmpty()) throw new Exception("empty");
        if (d.format.equals("wav")) WavUtil.writeWav(segs, d.rate, d.channels, out);
        else if (d.format.equals("mp3")) {
            File tmpWav = new File(out.getParentFile(), "mp3work.wav");
            try {
                WavUtil.writeWav(segs, d.rate, d.channels, tmpWav);
                Mp3Encoder.encode(tmpWav, out, d.rate, d.channels);
            } catch (Throwable e) {
                // keep the recording safe: switch it to WAV so it can be saved again
                out.delete();
                d.format = "wav";
                d.touch(d.status);
                mp3Failed = true;
                throw new Exception("mp3");
            } finally {
                tmpWav.delete();
            }
        }
        else WavUtil.writeM4a(segs, d.rate, d.channels, out, p);
    }

    /** Copies a file to Music/QuickSense (Android 10 and newer, needs no permission). Returns the new item or null. */
    static Uri saveToMusic(Context c, Draft d, File src) {
        if (Build.VERSION.SDK_INT < 29) return null;
        try {
            ContentValues v = new ContentValues();
            v.put(MediaStore.Audio.Media.DISPLAY_NAME, d.name + "." + ext(d));
            v.put(MediaStore.Audio.Media.MIME_TYPE, mime(d));
            v.put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/QuickSense");
            v.put(MediaStore.Audio.Media.IS_PENDING, 1);
            Uri u = c.getContentResolver().insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, v);
            if (u == null) return null;
            OutputStream os = c.getContentResolver().openOutputStream(u);
            FileInputStream in = new FileInputStream(src);
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            in.close();
            os.close();
            ContentValues done = new ContentValues();
            done.put(MediaStore.Audio.Media.IS_PENDING, 0);
            c.getContentResolver().update(u, done, null, null);
            return u;
        } catch (Throwable e) {
            return null;
        }
    }

    /** Keeps only startMs to endMs of the recording. Blocking. */
    static void trim(Draft d, long startMs, long endMs) throws Exception {
        d.repairAll();
        int frame = d.channels * 2;
        long bytesPerSec = (long) d.rate * frame;
        long from = (startMs * bytesPerSec / 1000) / frame * frame;
        long to = (endMs * bytesPerSec / 1000) / frame * frame;
        File tmp = new File(d.dir, "trim.tmp");
        FileOutputStream fo = new FileOutputStream(tmp);
        long pos = 0;
        byte[] buf = new byte[65536];
        for (File seg : d.segments()) {
            FileInputStream in = new FileInputStream(seg);
            in.skip(WavUtil.HEADER);
            int n;
            while ((n = in.read(buf)) > 0) {
                long s = Math.max(from - pos, 0), e = Math.min(to - pos, n);
                if (e > s) fo.write(buf, (int) s, (int) (e - s));
                pos += n;
            }
            in.close();
        }
        fo.close();
        for (File seg : d.segments()) seg.delete();
        File first = new File(d.dir, "seg0000.wav");
        java.io.RandomAccessFile out = new java.io.RandomAccessFile(first, "rw");
        out.setLength(0);
        WavUtil.writeHeader(out, d.rate, d.channels, tmp.length());
        out.seek(WavUtil.HEADER);
        FileInputStream in = new FileInputStream(tmp);
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        out.close();
        tmp.delete();
        d.touch(d.status.equals("recording") ? "stopped" : d.status);
    }
}
