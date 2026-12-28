package com.quicksense.reader;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** Shared helpers for files opened from outside the app and from inside a zip. */
final class OpenUtil {
    private OpenUtil() {}

    static final long MAX_COPY = 300L * 1024 * 1024;       // one document
    static final long MAX_ZIP_COPY = 2000L * 1024 * 1024;   // one zip file, copied but never unpacked as a whole

    static final class TooBig extends IOException {
        TooBig(String m) { super(m); }
    }

    static File booksDir(Context c) {
        File d = new File(c.getFilesDir(), "open_books");
        d.mkdirs();
        return d;
    }

    static File zipDir(Context c) {
        File d = new File(c.getFilesDir(), "open_zips");
        d.mkdirs();
        return d;
    }

    /** True when the path is inside this app's open_books or open_zips folder. Stops other apps pointing us at other files. */
    static boolean ownCopy(Context c, String path) {
        if (path == null) return false;
        try {
            String p = new File(path).getCanonicalPath();
            return p.startsWith(booksDir(c).getCanonicalPath() + "/") || p.startsWith(zipDir(c).getCanonicalPath() + "/");
        } catch (Exception e) {
            return false;
        }
    }

    /** Removes old copies: documents older than a week (newest five kept), zips older than a day. */
    static void cleanOld(Context c) {
        File[] old = booksDir(c).listFiles();
        if (old != null) {
            java.util.Arrays.sort(old, new java.util.Comparator<File>() {
                @Override public int compare(File x, File y) { return Long.compare(y.lastModified(), x.lastModified()); }
            });
            long week = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000;
            for (int i = 5; i < old.length; i++) if (old[i].lastModified() < week) old[i].delete();
        }
        File[] z = zipDir(c).listFiles();
        if (z != null) {
            long day = System.currentTimeMillis() - 24L * 60 * 60 * 1000;
            for (File f : z) if (f.lastModified() < day) f.delete();
        }
    }

    /** Copies a stream to a file, counting the bytes really read, and fails past the limit. The file is deleted on failure. */
    static long copy(InputStream in, File out, long max) throws IOException {
        long n = 0;
        OutputStream o = new java.io.FileOutputStream(out);
        boolean ok = false;
        try {
            byte[] buf = new byte[65536];
            int r;
            while ((r = in.read(buf)) > 0) {
                n += r;
                if (n > max) throw new TooBig("limit");
                o.write(buf, 0, r);
            }
            ok = true;
        } finally {
            try { o.close(); } catch (Exception ignored) {}
            try { in.close(); } catch (Exception ignored) {}
            if (!ok) out.delete();
        }
        return n;
    }

    static String ext(String name) {
        if (name == null) return "bin";
        int i = name.lastIndexOf('.');
        if (i < 0 || i == name.length() - 1) return "bin";
        String e = name.substring(i + 1).toLowerCase(java.util.Locale.ROOT);
        return e.matches("[a-z0-9]{1,5}") ? e : "bin";
    }

    /** pdf, docx, txt, epub, zip, audio, or null when QuickSense cannot open it. */
    static String kind(String name, String mime) {
        String d = DocTypes.detect(name, mime);
        if (d != null) return d;
        String e = ext(name);
        if (e.equals("zip") || (mime != null && (mime.equals("application/zip") || mime.equals("application/x-zip-compressed") || mime.equals("application/x-zip")))) return "zip";
        if ((mime != null && (mime.startsWith("audio/") || mime.equals("application/ogg")))
                || e.matches("mp3|m4a|wav|ogg|oga|opus|aac|flac|amr|3gp|wma|mka")) return "audio";
        // Every picture format the phone can show, so a share from WhatsApp or a gallery "Open with" lands here.
        if ((mime != null && mime.startsWith("image/"))
                || e.matches("jpg|jpeg|png|webp|gif|bmp|heic|heif|avif|tif|tiff|dng|jfif")) return "image";
        return null;
    }

    static String displayName(Context c, Uri uri) {
        String name = null;
        if ("file".equals(uri.getScheme()) && uri.getPath() != null) {
            name = new File(uri.getPath()).getName();
        } else {
            Cursor cur = null;
            try {
                cur = c.getContentResolver().query(uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null);
                if (cur != null && cur.moveToFirst()) {
                    int i = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (i >= 0 && cur.getString(i) != null) name = cur.getString(i);
                }
            } catch (Exception ignored) {
            } finally {
                if (cur != null) cur.close();
            }
        }
        if (name == null || name.trim().isEmpty()) {
            // Only when the app gave no name: use the last part of the address, decoded.
            String seg = uri.getLastPathSegment();
            name = DocMeta.decode(seg == null ? "file" : seg);
        }
        // A name the app gave us is kept exactly as it is, apart from stripping any folder part.
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0 && slash < name.length() - 1) name = name.substring(slash + 1);
        return name == null || name.trim().isEmpty() ? "file" : name;
    }

    static String size(long b) {
        if (b < 0) return "";
        if (b < 1024) return b + " bytes";
        if (b < 1024 * 1024) return String.format(java.util.Locale.US, "%.0f KB", b / 1024.0);
        return String.format(java.util.Locale.US, "%.1f MB", b / 1048576.0);
    }
}
