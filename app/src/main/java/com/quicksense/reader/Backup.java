package com.quicksense.reader;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import javax.crypto.Cipher;
import javax.crypto.CipherInputStream;
import javax.crypto.CipherOutputStream;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * One file that carries the app across to another phone, made through the system's create-document
 * flow so Google Drive or any other provider on the phone can be the place it goes. No account, no
 * key of ours, nothing sent anywhere else.
 *
 * What goes in is chosen by tick box: settings, preferences, the library and its reading positions,
 * notes, reminders, links, and passwords if he asks for them. The file is versioned from the first
 * release, so a later build keeps reading an older file.
 *
 * Passwords are the one part that is never written in the clear. When they are ticked, the whole file
 * is encrypted with a key made from a password he types for the file; the same password is asked for
 * on restore, and a wrong one is refused with a plain sentence instead of half a restore.
 */
final class Backup {
    /** The version this build writes; anything up to it can be read. */
    static final int FORMAT = 2;

    /** This file's own name on the phone, so tapping one opens QuickSense and nothing else. */
    static final String EXT = "qsb";
    static final String MIME = "application/vnd.quicksense.backup";

    /** The four letters that say this file is encrypted, followed by the length of the clear header. */
    static final String MAGIC = "QSB2";

    /** How much work goes into turning the typed password into the key. Slower is harder to guess. */
    private static final int ITERATIONS = 120000;

    static final String PART_SETTINGS = "settings";
    static final String PART_PREFS = "preferences";
    static final String PART_LIBRARY = "library";
    static final String PART_NOTES = "notes";
    static final String PART_REMINDERS = "reminders";
    static final String PART_LINKS = "links";
    static final String PART_PASSWORDS = "passwords";

    /** The parts in the order the screen lists them. One line each to add or rename a part. */
    static final String[][] PARTS = {
            {PART_LINKS, "Saved links"},
            {PART_PASSWORDS, "Saved passwords"},
            {PART_SETTINGS, "Settings"},
            {PART_PREFS, "Preferences"},
            {PART_LIBRARY, "Library and reading positions"},
            {PART_NOTES, "Notes"},
            {PART_REMINDERS, "Reminders"}};

    private static final String[] PREFS_SETTINGS = {"qs_settings", "lang", "tta", "ask_prefs", "account"};
    private static final String[] PREFS_OTHER = {"reader_views", "library_prefs", "last_open", "unit_conv", "knowledge",
            "timetable", "clock", "worldclock", "checklists", "my_player", "rec_prefs", "selfie", "telemetry", "update",
            "notepad_prefs", "reminder_sound"};
    private static final String[] PREFS_LIBRARY = {"reader_positions", "reader_bookmarks"};
    private static final String[] PREFS_REMINDERS = {"reminders"};
    private static final String[] PREFS_LINKS = {"links"};
    private static final String[] PREFS_PASSWORDS = {"passwords"};

    /** Never in a backup: the keys for the online voice services. */
    private static final String[] NEVER = {"tta_keys"};

    private Backup() {}

    static String[] prefsFor(String part) {
        if (PART_SETTINGS.equals(part)) return PREFS_SETTINGS;
        if (PART_PREFS.equals(part)) return PREFS_OTHER;
        if (PART_LIBRARY.equals(part)) return PREFS_LIBRARY;
        if (PART_REMINDERS.equals(part)) return PREFS_REMINDERS;
        if (PART_LINKS.equals(part)) return PREFS_LINKS;
        if (PART_PASSWORDS.equals(part)) return PREFS_PASSWORDS;
        return new String[0];
    }

    static String nameOf(String part) {
        for (String[] p : PARTS) if (p[0].equals(part)) return p[1];
        return part;
    }

    static Set<String> everything() {
        Set<String> out = new HashSet<String>();
        for (String[] p : PARTS) out.add(p[0]);
        return out;
    }

    /** What a backup holds, for saying plainly what will happen before anything is overwritten. */
    static final class Summary {
        int format;
        int books, notes, reminders, links, passwords, prefs;
        long created;
        String version = "";
        boolean encrypted;
        List<String> parts = new ArrayList<String>();

        String words() {
            List<String> bits = new ArrayList<String>();
            if (parts.contains(PART_LIBRARY)) bits.add(books + (books == 1 ? " book" : " books"));
            if (parts.contains(PART_NOTES)) bits.add(notes + (notes == 1 ? " note" : " notes"));
            if (parts.contains(PART_REMINDERS)) bits.add(reminders + (reminders == 1 ? " reminder" : " reminders"));
            if (parts.contains(PART_LINKS)) bits.add(links + (links == 1 ? " saved link" : " saved links"));
            if (parts.contains(PART_PASSWORDS)) bits.add(passwords + (passwords == 1 ? " saved password" : " saved passwords"));
            bits.add(prefs + " groups of settings");
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < bits.size(); i++) {
                if (i > 0) sb.append(i == bits.size() - 1 ? " and " : ", ");
                sb.append(bits.get(i));
            }
            return sb.toString();
        }
    }

    /** Thrown when the password does not open the file, so the screen can say that and nothing else. */
    static final class WrongPassword extends Exception {
        WrongPassword() { super("That password does not open this backup."); }
    }

    private static boolean never(String name) {
        for (String n : NEVER) if (n.equals(name)) return true;
        return false;
    }

    // ------------------------------------------------------------------ writing

    /**
     * Writes the chosen parts. With a password, the whole file is encrypted with a key made from it,
     * and the only thing readable without the password is the short header that says what is inside.
     */
    static Summary write(Context c, OutputStream raw, Set<String> chosen, String password) throws Exception {
        Summary s = new Summary();
        s.format = FORMAT;
        s.created = System.currentTimeMillis();
        s.version = versionName(c);
        for (String[] p : PARTS) if (chosen.contains(p[0])) s.parts.add(p[0]);

        JSONObject prefs = new JSONObject();
        for (String part : s.parts) {
            for (String name : prefsFor(part)) {
                if (never(name)) continue;
                JSONObject one = dump(c, name);
                if (one.length() == 0) continue;
                prefs.put(name, one);
                s.prefs++;
            }
        }
        if (chosen.contains(PART_LIBRARY)) s.books = Library.list(c).size();
        if (chosen.contains(PART_NOTES)) s.notes = notesCount(c);
        if (chosen.contains(PART_REMINDERS)) s.reminders = c.getSharedPreferences("reminders", Context.MODE_PRIVATE).getAll().size();
        if (chosen.contains(PART_LINKS)) s.links = c.getSharedPreferences("links", Context.MODE_PRIVATE).getAll().size();
        if (chosen.contains(PART_PASSWORDS)) s.passwords = c.getSharedPreferences("passwords", Context.MODE_PRIVATE).getAll().size();

        JSONObject manifest = new JSONObject();
        manifest.put("format", FORMAT);
        manifest.put("app", "QuickSense");
        manifest.put("version", s.version);
        manifest.put("created", s.created);
        manifest.put("books", s.books);
        manifest.put("notes", s.notes);
        manifest.put("reminders", s.reminders);
        manifest.put("links", s.links);
        manifest.put("passwords", s.passwords);
        manifest.put("prefs", s.prefs);
        JSONArray parts = new JSONArray();
        for (String p : s.parts) parts.put(p);
        manifest.put("parts", parts);

        // The zip is built in a temp file first, because the header has to be written before it when
        // the file is encrypted, and the header carries the counts.
        File tmp = new File(c.getCacheDir(), "backup-build.tmp");
        ZipOutputStream z = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(tmp), 65536));
        entry(z, "manifest.json", manifest.toString().getBytes("UTF-8"));
        entry(z, "prefs.json", prefs.toString().getBytes("UTF-8"));
        if (chosen.contains(PART_LIBRARY)) {
            File idx = new File(c.getFilesDir(), "library.json");
            if (idx.exists()) fileEntry(z, "library.json", idx);
            File libDir = new File(c.getFilesDir(), "library");
            File[] books = libDir.listFiles();
            if (books != null) for (File f : books) if (f.isFile()) fileEntry(z, "library/" + f.getName(), f);
        }
        if (chosen.contains(PART_NOTES)) {
            File notes = new File(c.getFilesDir(), "notepad.json");
            if (notes.exists()) fileEntry(z, "notepad.json", notes);
        }
        z.finish();
        z.close();

        if (password == null || password.isEmpty()) {
            copyFile(tmp, raw);
            s.encrypted = false;
        } else {
            encrypt(tmp, raw, manifest, password);
            s.encrypted = true;
        }
        tmp.delete();
        return s;
    }

    private static void encrypt(File zip, OutputStream raw, JSONObject manifest, String password) throws Exception {
        byte[] salt = new byte[16];
        byte[] iv = new byte[12];
        new SecureRandom().nextBytes(salt);
        new SecureRandom().nextBytes(iv);
        SecretKey key = keyFrom(password.toCharArray(), salt, ITERATIONS);
        JSONObject header = new JSONObject(manifest.toString());
        header.put("encrypted", true);
        header.put("kdf", "PBKDF2WithHmacSHA256");
        header.put("iterations", ITERATIONS);
        header.put("salt", android.util.Base64.encodeToString(salt, android.util.Base64.NO_WRAP));
        header.put("iv", android.util.Base64.encodeToString(iv, android.util.Base64.NO_WRAP));
        byte[] head = header.toString().getBytes("UTF-8");
        DataOutputStream out = new DataOutputStream(new BufferedOutputStream(raw, 65536));
        out.write(MAGIC.getBytes("UTF-8"));
        out.writeShort(head.length);
        out.write(head);
        Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
        ci.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
        CipherOutputStream cos = new CipherOutputStream(out, ci);
        FileInputStream in = new FileInputStream(zip);
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) cos.write(buf, 0, n);
        in.close();
        cos.close();
    }

    // ------------------------------------------------------------------ reading

    /** True when the file says it is encrypted, decided from its first four bytes. */
    static boolean isEncrypted(InputStream raw) throws Exception {
        byte[] head = new byte[4];
        int read = 0;
        while (read < 4) {
            int n = raw.read(head, read, 4 - read);
            if (n <= 0) break;
            read += n;
        }
        return read == 4 && MAGIC.equals(new String(head, "UTF-8"));
    }

    /**
     * The summary, without the password. For an encrypted file this comes from the short clear header,
     * which carries counts and dates only, never anything private.
     */
    static Summary peek(InputStream raw) throws Exception {
        byte[] head = new byte[4];
        DataInputStream in = new DataInputStream(raw);
        in.readFully(head);
        if (MAGIC.equals(new String(head, "UTF-8"))) {
            int len = in.readUnsignedShort();
            byte[] hb = new byte[len];
            in.readFully(hb);
            JSONObject h = new JSONObject(new String(hb, "UTF-8"));
            Summary s = fromJson(h);
            s.encrypted = true;
            check(s);
            return s;
        }
        // Not encrypted: an ordinary zip from this build or an older one. Read its manifest.
        ZipInputStream z = new ZipInputStream(new java.io.SequenceInputStream(
                new java.io.ByteArrayInputStream(head), raw));
        try {
            ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                if ("manifest.json".equals(e.getName())) {
                    Summary s = fromJson(new JSONObject(readAll(z)));
                    s.encrypted = false;
                    check(s);
                    return s;
                }
            }
        } finally {
            try { z.close(); } catch (Throwable ignored) { }
        }
        throw new Exception("This file is not a QuickSense backup.");
    }

    private static Summary fromJson(JSONObject m) {
        Summary s = new Summary();
        s.format = m.optInt("format", 0);
        s.version = m.optString("version", "");
        s.created = m.optLong("created", 0);
        s.books = m.optInt("books", 0);
        s.notes = m.optInt("notes", 0);
        s.reminders = m.optInt("reminders", 0);
        s.links = m.optInt("links", 0);
        s.passwords = m.optInt("passwords", 0);
        s.prefs = m.optInt("prefs", 0);
        JSONArray a = m.optJSONArray("parts");
        if (a != null) for (int i = 0; i < a.length(); i++) s.parts.add(a.optString(i, ""));
        if (s.parts.isEmpty()) {
            // An older file did not name its parts; say what it always held.
            s.parts.add(PART_SETTINGS);
            s.parts.add(PART_PREFS);
            s.parts.add(PART_LIBRARY);
            s.parts.add(PART_NOTES);
            s.parts.add(PART_REMINDERS);
            s.parts.add(PART_LINKS);
        }
        return s;
    }

    private static void check(Summary s) throws Exception {
        if (s.format <= 0) throw new Exception("This file is not a QuickSense backup.");
        if (s.format > FORMAT) throw new Exception("This backup was made by a newer version of QuickSense. Update the app, then restore it.");
    }

    /**
     * Unpacks an encrypted backup to a temp file, which also proves the password. A wrong password is
     * refused here, before anything on the phone has been touched.
     */
    static void unlock(InputStream raw, String password, File to) throws Exception {
        DataInputStream in = new DataInputStream(raw);
        byte[] magic = new byte[4];
        in.readFully(magic);
        if (!MAGIC.equals(new String(magic, "UTF-8"))) throw new Exception("This backup is not encrypted.");
        int len = in.readUnsignedShort();
        byte[] hb = new byte[len];
        in.readFully(hb);
        JSONObject h = new JSONObject(new String(hb, "UTF-8"));
        byte[] salt = android.util.Base64.decode(h.optString("salt", ""), android.util.Base64.NO_WRAP);
        byte[] iv = android.util.Base64.decode(h.optString("iv", ""), android.util.Base64.NO_WRAP);
        int iterations = h.optInt("iterations", ITERATIONS);
        SecretKey key = keyFrom(password == null ? new char[0] : password.toCharArray(), salt, iterations);
        Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
        ci.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, iv));
        CipherInputStream cis = new CipherInputStream(in, ci);
        FileOutputStream out = new FileOutputStream(to);
        byte[] buf = new byte[65536];
        int n;
        try {
            while ((n = cis.read(buf)) > 0) out.write(buf, 0, n);
        } catch (java.io.IOException e) {
            out.close();
            to.delete();
            throw new WrongPassword();
        }
        out.close();
        cis.close();
        if (to.length() < 100) { to.delete(); throw new WrongPassword(); }
    }

    /** Replaces what the backup holds. Everything else on the phone is left alone. */
    static Summary apply(Context c, InputStream raw) throws Exception {
        return apply(c, raw, false, null);
    }

    /**
     * Reads a backup back into the phone.
     *
     * merge true keeps what is on the phone and adds the backup's entries to it, with the backup
     * winning where both have the same id. only limits the restore to those parts; null means every
     * part in the file.
     */
    static Summary apply(Context c, InputStream raw, boolean merge, Set<String> only) throws Exception {
        ZipInputStream z = new ZipInputStream(raw);
        Summary s = new Summary();
        try {
            ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                String name = e.getName();
                if ("manifest.json".equals(name)) {
                    s = fromJson(new JSONObject(readAll(z)));
                } else if ("prefs.json".equals(name)) {
                    JSONObject all = new JSONObject(readAll(z));
                    JSONArray names = all.names();
                    if (names != null) {
                        for (int i = 0; i < names.length(); i++) {
                            String pname = names.optString(i, "");
                            if (pname.isEmpty() || never(pname)) continue;
                            if (only != null && !allowed(pname, only)) continue;
                            JSONObject one = all.optJSONObject(pname);
                            if (one != null) putPrefs(c, pname, one);
                        }
                    }
                } else if ("library.json".equals(name)) {
                    if (only != null && !only.contains(PART_LIBRARY)) continue;
                    if (merge) mergeLibrary(c, readAll(z)); else writeFile(new File(c.getFilesDir(), "library.json"), z);
                } else if ("notepad.json".equals(name)) {
                    if (only != null && !only.contains(PART_NOTES)) continue;
                    if (merge) mergeNotepad(c, readAll(z)); else writeFile(new File(c.getFilesDir(), "notepad.json"), z);
                } else if (name.startsWith("library/") && name.length() > 8) {
                    if (only != null && !only.contains(PART_LIBRARY)) continue;
                    String fileName = name.substring(8);
                    if (fileName.contains("/") || fileName.contains("..")) continue;
                    File dir = new File(c.getFilesDir(), "library");
                    if (!dir.exists()) dir.mkdirs();
                    writeFile(new File(dir, fileName), z);
                }
                // Anything this build does not know is skipped on purpose, so a newer file still restores.
            }
        } finally {
            try { z.close(); } catch (Throwable ignored) { }
        }
        return s;
    }

    /** True when this preference group belongs to one of the parts being restored. */
    private static boolean allowed(String prefName, Set<String> only) {
        for (String part : only) {
            for (String n : prefsFor(part)) if (n.equals(prefName)) return true;
        }
        return false;
    }

    /**
     * Adds the backup's books to the library on the phone, by id. A book on both sides is taken from
     * the backup, because that is the copy the person asked to restore; a book only on the phone stays.
     */
    private static void mergeLibrary(Context c, String json) throws Exception {
        File f = new File(c.getFilesDir(), "library.json");
        JSONArray merged = new JSONArray();
        Set<String> seen = new HashSet<String>();
        JSONArray fromBackup = new JSONArray(json);
        for (int i = 0; i < fromBackup.length(); i++) {
            JSONObject o = fromBackup.optJSONObject(i);
            if (o == null) continue;
            merged.put(o);
            seen.add(o.optString("id", "") + "." + o.optString("ext", ""));
        }
        if (f.exists()) {
            try {
                JSONArray here = new JSONArray(readAll(new FileInputStream(f)));
                for (int i = 0; i < here.length(); i++) {
                    JSONObject o = here.optJSONObject(i);
                    if (o == null) continue;
                    if (seen.contains(o.optString("id", "") + "." + o.optString("ext", ""))) continue;
                    merged.put(o);
                }
            } catch (Throwable ignored) { }
        }
        writeText(f, merged.toString());
    }

    /** Adds the backup's categories and notes to the notepad, by id, keeping notes only on the phone. */
    private static void mergeNotepad(Context c, String json) throws Exception {
        File f = new File(c.getFilesDir(), "notepad.json");
        JSONArray merged = new JSONArray();
        Map<String, JSONObject> byId = new HashMap<String, JSONObject>();
        JSONArray fromBackup = new JSONArray(json);
        for (int i = 0; i < fromBackup.length(); i++) {
            JSONObject cat = fromBackup.optJSONObject(i);
            if (cat == null) continue;
            JSONObject copy = new JSONObject(cat.toString());
            merged.put(copy);
            byId.put(copy.optString("id", ""), copy);
        }
        if (f.exists()) {
            try {
                JSONArray here = new JSONArray(readAll(new FileInputStream(f)));
                for (int i = 0; i < here.length(); i++) {
                    JSONObject cat = here.optJSONObject(i);
                    if (cat == null) continue;
                    String id = cat.optString("id", "");
                    JSONObject mine = byId.get(id);
                    if (mine == null) { merged.put(cat); continue; }
                    // Same category on both sides: keep its notes, and add the ones only on the phone.
                    JSONArray have = mine.optJSONArray("notes");
                    Set<String> noteIds = new HashSet<String>();
                    if (have != null) for (int j = 0; j < have.length(); j++) {
                        JSONObject n = have.optJSONObject(j);
                        if (n != null) noteIds.add(n.optString("id", ""));
                    }
                    JSONArray local = cat.optJSONArray("notes");
                    if (local != null) for (int j = 0; j < local.length(); j++) {
                        JSONObject n = local.optJSONObject(j);
                        if (n == null) continue;
                        if (noteIds.contains(n.optString("id", ""))) continue;
                        if (have == null) { have = new JSONArray(); mine.put("notes", have); }
                        have.put(n);
                    }
                }
            } catch (Throwable ignored) { }
        }
        writeText(f, merged.toString());
    }

    /** Checks a whole backup without touching anything: every part must parse. */
    static Summary validate(InputStream raw) throws Exception {
        ZipInputStream z = new ZipInputStream(raw);
        Summary s = new Summary();
        boolean manifest = false;
        try {
            ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                String name = e.getName();
                if ("manifest.json".equals(name)) {
                    s = fromJson(new JSONObject(readAll(z)));
                    manifest = true;
                } else if ("prefs.json".equals(name)) {
                    new JSONObject(readAll(z));
                } else if ("library.json".equals(name) || "notepad.json".equals(name)) {
                    new JSONArray(readAll(z));
                } else if (name.startsWith("library/")) {
                    readAll(z);
                }
            }
        } finally {
            try { z.close(); } catch (Throwable ignored) { }
        }
        if (!manifest) throw new Exception("this file is not a QuickSense backup");
        return s;
    }

    // ------------------------------------------------------------------ pieces

    private static SecretKey keyFrom(char[] password, byte[] salt, int iterations) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, 256);
        SecretKeyFactory f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
        byte[] key = f.generateSecret(spec).getEncoded();
        spec.clearPassword();
        return new SecretKeySpec(key, "AES");
    }

    private static void copyFile(File from, OutputStream to) throws Exception {
        FileInputStream in = new FileInputStream(from);
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) to.write(buf, 0, n);
        in.close();
        to.close();
    }

    /** Writes a small text file whole, through a temporary copy, so a failure cannot leave half of it. */
    private static void writeText(File f, String text) throws Exception {
        File tmp = new File(f.getParentFile(), f.getName() + ".tmp");
        java.io.FileOutputStream out = new java.io.FileOutputStream(tmp);
        try { out.write(text.getBytes("UTF-8")); } finally { out.close(); }
        if (tmp.renameTo(f)) return;
        if (f.delete() && tmp.renameTo(f)) return;
        tmp.delete();
        throw new Exception("could not write " + f.getName());
    }

    private static JSONObject dump(Context c, String name) {
        JSONObject out = new JSONObject();
        try {
            SharedPreferences sp = c.getSharedPreferences(name, Context.MODE_PRIVATE);
            for (Map.Entry<String, ?> e : sp.getAll().entrySet()) {
                Object v = e.getValue();
                JSONObject one = new JSONObject();
                if (v instanceof String) { one.put("t", "s"); one.put("v", v); }
                else if (v instanceof Boolean) { one.put("t", "b"); one.put("v", v); }
                else if (v instanceof Integer) { one.put("t", "i"); one.put("v", v); }
                else if (v instanceof Long) { one.put("t", "l"); one.put("v", v); }
                else if (v instanceof Float) { one.put("t", "f"); one.put("v", ((Float) v).doubleValue()); }
                else if (v instanceof Set) {
                    JSONArray a = new JSONArray();
                    for (Object o : (Set<?>) v) a.put(String.valueOf(o));
                    one.put("t", "set");
                    one.put("v", a);
                } else continue;
                out.put(e.getKey(), one);
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static int notesCount(Context c) {
        File f = new File(c.getFilesDir(), "notepad.json");
        if (!f.exists()) return 0;
        try {
            JSONArray a = new JSONArray(readAll(new FileInputStream(f)));
            int n = 0;
            for (int i = 0; i < a.length(); i++) {
                JSONObject cat = a.optJSONObject(i);
                JSONArray ns = cat == null ? null : cat.optJSONArray("notes");
                if (ns != null) n += ns.length();
            }
            return n;
        } catch (Throwable e) {
            return 0;
        }
    }

    private static void entry(ZipOutputStream z, String name, byte[] data) throws Exception {
        z.putNextEntry(new ZipEntry(name));
        z.write(data);
        z.closeEntry();
    }

    private static void fileEntry(ZipOutputStream z, String name, File f) throws Exception {
        z.putNextEntry(new ZipEntry(name));
        FileInputStream in = new FileInputStream(f);
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) z.write(buf, 0, n);
        in.close();
        z.closeEntry();
    }

    private static void putPrefs(Context c, String name, JSONObject one) {
        try {
            SharedPreferences.Editor ed = c.getSharedPreferences(name, Context.MODE_PRIVATE).edit();
            ed.clear();
            JSONArray keys = one.names();
            if (keys != null) {
                for (int i = 0; i < keys.length(); i++) {
                    String k = keys.optString(i, "");
                    JSONObject v = one.optJSONObject(k);
                    if (v == null) continue;
                    String t = v.optString("t", "s");
                    if ("b".equals(t)) ed.putBoolean(k, v.optBoolean("v", false));
                    else if ("i".equals(t)) ed.putInt(k, v.optInt("v", 0));
                    else if ("l".equals(t)) ed.putLong(k, v.optLong("v", 0));
                    else if ("f".equals(t)) ed.putFloat(k, (float) v.optDouble("v", 0));
                    else if ("set".equals(t)) {
                        Set<String> set = new HashSet<String>();
                        JSONArray a = v.optJSONArray("v");
                        if (a != null) for (int j = 0; j < a.length(); j++) set.add(a.optString(j, ""));
                        ed.putStringSet(k, set);
                    } else ed.putString(k, v.optString("v", ""));
                }
            }
            if ("account".equals(name)) {
                // The profile travels; the Google session does not. A restored phone signs in again.
                ed.remove("signed_in");
            }
            ed.apply();
        } catch (Throwable ignored) {
        }
    }

    private static void writeFile(File to, InputStream in) throws Exception {
        File tmp = new File(to.getAbsolutePath() + ".restoring");
        FileOutputStream out = new FileOutputStream(tmp);
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        out.close();
        if (to.exists()) to.delete();
        if (!tmp.renameTo(to)) {
            FileInputStream back = new FileInputStream(tmp);
            FileOutputStream direct = new FileOutputStream(to);
            while ((n = back.read(buf)) > 0) direct.write(buf, 0, n);
            back.close();
            direct.close();
            tmp.delete();
        }
    }

    private static String readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        return bo.toString("UTF-8");
    }

    private static String versionName(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Throwable e) {
            return "";
        }
    }
}
