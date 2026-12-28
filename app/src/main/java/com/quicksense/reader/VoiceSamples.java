package com.quicksense.reader;

import android.content.Context;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * One short sample per voice, kept on the phone, so a preview costs nothing after the first time.
 *
 * A preview is a real request to an online service: it spends a few characters of a free allowance,
 * or a few of the person's own credits. A sample is therefore made once, about three seconds at a low
 * bitrate (ten to fifteen kilobytes), and played from the phone from then on.
 *
 * The phone's own voices need nothing here: their preview is spoken by the engine on the phone, so it
 * never touches the network and never costs anything.
 */
final class VoiceSamples {
    private static final long SMALLEST_USEFUL = 2000;

    private VoiceSamples() {}

    private static File dir(Context c) {
        File d = new File(c.getCacheDir(), "voice-samples");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /** Where the sample for one voice in one language lives, if it has been made. */
    static File file(Context c, String provider, String voice, String lang) {
        String key = provider + "-" + voice + "-" + (lang == null ? "x" : lang);
        key = key.replaceAll("[^A-Za-z0-9._-]", "_");
        if (key.length() > 90) key = key.substring(0, 90);
        return new File(dir(c), key + ".sample");
    }

    static boolean ready(File f) { return f != null && f.exists() && f.length() > SMALLEST_USEFUL; }

    /**
     * The sample shipped inside the app for a voice that is the same for everyone, as a raw resource.
     * Zero when this voice has no bundled sample, which is the case for voices that belong to one
     * person's own account.
     */
    static int bundledRes(Context c, String provider, String voice) {
        if (c == null || provider == null || voice == null) return 0;
        String name = ("voice_" + provider + "_" + voice).toLowerCase(java.util.Locale.US).replaceAll("[^a-z0-9_]", "_");
        try { return c.getResources().getIdentifier(name, "raw", c.getPackageName()); } catch (Throwable t) { return 0; }
    }

    /** Copies a freshly made sample into the store and returns where it now lives. */
    static File save(Context c, File from, String provider, String voice, String lang) {
        File to = file(c, provider, voice, lang);
        try {
            InputStream in = new FileInputStream(from);
            OutputStream out = new FileOutputStream(to);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            in.close();
            out.close();
        } catch (Throwable ignored) {
            return null;
        }
        return to;
    }

    /** How many samples are kept, and how much room they take, for saying it plainly. */
    static int count(Context c) {
        File[] all = dir(c).listFiles();
        if (all == null) return 0;
        int n = 0;
        for (File f : all) if (ready(f)) n++;
        return n;
    }

    static long bytes(Context c) {
        File[] all = dir(c).listFiles();
        if (all == null) return 0;
        long total = 0;
        for (File f : all) if (f.length() > 0) total += f.length();
        return total;
    }

    /** Forgets every sample, so the next preview of each voice is made again. */
    static void clear(Context c) {
        File[] all = dir(c).listFiles();
        if (all == null) return;
        for (File f : all) f.delete();
    }
}
