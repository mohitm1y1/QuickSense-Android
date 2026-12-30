package com.quicksense.reader;

import android.content.Context;
import android.os.StatFs;

import java.io.File;

/** Sizes of the things the app keeps, in one place, so the storage screen and the bin agree. */
final class Storage {
    private Storage() {}

    static String sizeText(long bytes) {
        if (bytes < 1024) return bytes + " bytes";
        if (bytes < 1024L * 1024L) return (bytes / 1024) + " KB";
        if (bytes < 1024L * 1024L * 1024L) return oneDecimal(bytes / (1024.0 * 1024.0)) + " MB";
        return oneDecimal(bytes / (1024.0 * 1024.0 * 1024.0)) + " GB";
    }

    private static String oneDecimal(double v) {
        long rounded = Math.round(v * 10);
        return (rounded / 10) + "." + (rounded % 10);
    }

    static long dirSize(File f) {
        if (f == null || !f.exists()) return 0;
        if (f.isFile()) return f.length();
        long n = 0;
        File[] l = f.listFiles();
        if (l != null) for (File x : l) n += dirSize(x);
        return n;
    }

    static long library(Context c) { return dirSize(new File(c.getFilesDir(), "library")); }

    static long drafts(Context c) { return dirSize(Draft.root(c)); }

    static long recoveryCopy(Context c) {
        File f = new File(c.getFilesDir(), "before-restore.qsb");
        return f.exists() ? f.length() : 0;
    }

    static long textToAudio(Context c) { return dirSize(new File(c.getCacheDir(), "tta")); }

    static long sharedFiles(Context c) { return dirSize(new File(c.getCacheDir(), "share")); }

    /** Everything the app's cache holds, which the system may clear anyway. */
    static long cache(Context c) { return dirSize(c.getCacheDir()); }

    /** The app's own folder, without the library and the drafts, which are counted on their own. */
    static long appData(Context c) {
        return dirSize(c.getFilesDir()) - library(c) - drafts(c);
    }

    static long free(Context c) {
        try {
            StatFs s = new StatFs(c.getFilesDir().getAbsolutePath());
            return s.getAvailableBytes();
        } catch (Throwable t) {
            return -1;
        }
    }

    static long total(Context c) {
        try {
            StatFs s = new StatFs(c.getFilesDir().getAbsolutePath());
            return s.getTotalBytes();
        } catch (Throwable t) {
            return -1;
        }
    }
}
