package com.quicksense.reader;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * The last few things that went wrong, as short identifiers only: the kind of failure and when.
 *
 * Nothing private goes in here. No document text, no note, no address, no saved password, no key,
 * and not even the failure's own message, because a message can carry a file path or a file name.
 * It exists so a diagnostic report can say something useful without saying anything personal.
 */
final class ErrorLog {
    private static final int MAX = 20;

    private ErrorLog() {}

    private static File file(Context c) { return new File(c.getFilesDir(), "errors.json"); }

    /** Records one failure by kind, for example "BackupApply" or "LibrarySave". */
    static synchronized void record(Context c, String kind) {
        if (kind == null || kind.isEmpty()) return;
        List<String[]> all = list(c);
        String[] row = new String[] { String.valueOf(System.currentTimeMillis()), kind };
        all.add(row);
        while (all.size() > MAX) all.remove(0);
        try {
            JSONArray a = new JSONArray();
            for (String[] r : all) a.put(new JSONObject().put("at", Long.parseLong(r[0])).put("kind", r[1]));
            File tmp = new File(c.getFilesDir(), "errors.json.tmp");
            FileOutputStream out = new FileOutputStream(tmp);
            try { out.write(a.toString().getBytes("UTF-8")); } finally { out.close(); }
            File target = file(c);
            if (!tmp.renameTo(target)) { target.delete(); tmp.renameTo(target); }
        } catch (Throwable ignored) { }
    }

    /** Newest last. Each row is {time as text, kind}. */
    static synchronized List<String[]> list(Context c) {
        List<String[]> out = new ArrayList<String[]>();
        File f = file(c);
        if (!f.exists()) return out;
        try {
            JSONArray a = new JSONArray(read(f));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                out.add(new String[] { String.valueOf(o.optLong("at", 0)), o.optString("kind", "") });
            }
        } catch (Throwable ignored) { }
        return out;
    }

    static synchronized void clear(Context c) {
        try { file(c).delete(); } catch (Throwable ignored) { }
    }

    /** The list as one line per failure, newest first, or a plain sentence when there are none. */
    static String words(Context c) {
        List<String[]> all = list(c);
        if (all.isEmpty()) return "No recent failures.";
        StringBuilder sb = new StringBuilder();
        SimpleDateFormat f = new SimpleDateFormat("d MMM HH:mm", Locale.US);
        for (int i = all.size() - 1; i >= 0; i--) {
            if (sb.length() > 0) sb.append("; ");
            long at = 0;
            try { at = Long.parseLong(all.get(i)[0]); } catch (Throwable ignored) { }
            sb.append(all.get(i)[1]).append(" at ").append(at == 0 ? "an unknown time" : f.format(new Date(at)));
        }
        return sb.toString();
    }

    private static String read(File f) throws Exception {
        FileInputStream in = new FileInputStream(f);
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        try {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        } finally { in.close(); }
        return bo.toString("UTF-8");
    }
}
