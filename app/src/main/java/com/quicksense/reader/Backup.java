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

    /** Ceilings for the parts that have to be held in memory to be read as JSON at all. */
    private static final int MANIFEST_MAX = 4 * 1024 * 1024;
    private static final int INDEX_MAX = 64 * 1024 * 1024;

    static final String PART_SETTINGS = "settings";
    static final String PART_PREFS = "preferences";
    static final String PART_LIBRARY = "library";
    static final String PART_NOTES = "notes";
    static final String PART_STUDY = "study";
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
            {PART_STUDY, "Study notes and highlights"},
            {PART_REMINDERS, "Reminders"}};

    private static final String[] PREFS_SETTINGS = {"qs_settings", "lang", "tta", "ask_prefs", "account"};
    private static final String[] PREFS_OTHER = {"reader_views", "library_prefs", "last_open", "unit_conv", "knowledge",
            "timetable", "clock", "worldclock", "checklists", "my_player", "rec_prefs", "selfie", "telemetry", "update",
            "notepad_prefs", "reminder_sound", "reading_history", "ui_lang", "recycle"};
    private static final String[] PREFS_LIBRARY = {"reader_positions", "reader_bookmarks"};
    private static final String[] PREFS_REMINDERS = {"reminders"};
    private static final String[] PREFS_LINKS = {"links"};
    private static final String[] PREFS_PASSWORDS = new String[0];

    /**
     * Preference groups that keep one whole JSON list under one key, with the fields that identify an
     * entry. A merge joins these item by item instead of letting one side's list replace the other's.
     */
    private static final String[][] LIST_STORES = {
            {"reminders", "items", "id"},
            {"links", "items", "u"},
            {"timetable", "items", "d,m,s"},
            {"checklists", "lists", "n"}};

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
        if (PART_STUDY.equals(part)) return new String[0];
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
        int books, notes, reminders, links, passwords, prefs, study;
        /** Preference groups the restore could not write, so the screen never claims more than happened. */
        int prefsFailed;
        long created;
        String version = "";
        boolean encrypted;
        /** Something the person should hear about this file or this restore, or null. */
        String warn;
        List<String> parts = new ArrayList<String>();

        String words() {
            List<String> bits = new ArrayList<String>();
            if (parts.contains(PART_LIBRARY)) bits.add(books + (books == 1 ? " book" : " books"));
            if (parts.contains(PART_NOTES)) bits.add(notes + (notes == 1 ? " note" : " notes"));
            if (parts.contains(PART_STUDY)) bits.add(study + (study == 1 ? " study item" : " study items"));
            if (parts.contains(PART_REMINDERS)) bits.add(reminders + (reminders == 1 ? " reminder" : " reminders"));
            if (parts.contains(PART_LINKS)) bits.add(links + (links == 1 ? " saved link" : " saved links"));
            if (parts.contains(PART_PASSWORDS)) bits.add(passwords + (passwords == 1 ? " saved password" : " saved passwords"));
            if (prefs > 0) bits.add(prefs + (prefs == 1 ? " group of settings" : " groups of settings"));
            if (bits.isEmpty()) return "nothing";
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
        return write(c, raw, chosen, password, false);
    }

    /**
     * The same file, plus one mode for the copy this phone keeps of itself before a restore. That copy
     * never leaves the phone, so it carries saved passwords the way this phone already holds them: the
     * vault file itself, still locked with this phone's own key, never in the clear.
     */
    static Summary write(Context c, OutputStream raw, Set<String> chosen, String password, boolean recovery) throws Exception {
        Summary s = new Summary();
        s.format = FORMAT;
        s.created = System.currentTimeMillis();
        s.version = versionName(c);
        for (String[] p : PARTS) if (chosen.contains(p[0])) s.parts.add(p[0]);
        boolean withPasswords = chosen.contains(PART_PASSWORDS) && !recovery;
        if (withPasswords && (password == null || password.isEmpty())) {
            // The one thing this file never does is carry saved passwords without being locked.
            throw new Exception("Saved passwords need a password on the file, so nothing was written.");
        }

        JSONObject prefs = new JSONObject();
        for (String part : s.parts) {
            for (String name : prefsFor(part)) {
                if (never(name)) continue;
                JSONObject one = dump(c, name);
                // The group is written even when it is empty: that is how a restore is told to clear it.
                prefs.put(name, one);
                if (one.length() > 0) s.prefs++;
            }
        }
        if (chosen.contains(PART_LIBRARY)) s.books = Library.list(c).size();
        if (chosen.contains(PART_NOTES)) s.notes = notesCount(c);
        if (chosen.contains(PART_STUDY)) s.study = StudyStore.read(c).items.size();
        if (chosen.contains(PART_REMINDERS)) s.reminders = ReminderStore.list(c).size();
        if (chosen.contains(PART_LINKS)) s.links = listCount(c, "links", "items");
        String vaultJson = null;
        if (withPasswords) {
            vaultJson = PasswordStore.exportJson(c);
            if (vaultJson == null) {
                s.warn = "Saved passwords could not be opened on this phone, so they are not in this file.";
            } else {
                try { s.passwords = new JSONArray(vaultJson).length(); } catch (Throwable t) { s.passwords = 0; }
            }
        }

        JSONObject manifest = new JSONObject();
        manifest.put("format", FORMAT);
        manifest.put("app", "QuickSense");
        manifest.put("version", s.version);
        manifest.put("created", s.created);
        manifest.put("books", s.books);
        manifest.put("notes", s.notes);
        manifest.put("study", s.study);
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
            else entry(z, "library.json", "[]".getBytes("UTF-8"));
            File libDir = new File(c.getFilesDir(), "library");
            File[] books = libDir.listFiles();
            if (books != null) for (File f : books) if (f.isFile()) fileEntry(z, "library/" + f.getName(), f);
        }
        if (chosen.contains(PART_NOTES)) {
            File notes = new File(c.getFilesDir(), "notepad.json");
            if (notes.exists()) fileEntry(z, "notepad.json", notes);
            else entry(z, "notepad.json", "[]".getBytes("UTF-8"));
        }
        if (chosen.contains(PART_STUDY)) {
            File study = StudyStore.file(c);
            if (study.exists()) fileEntry(z, "study.json", study);
            else entry(z, "study.json", StudyStore.toJson(new StudyStore.Data()).getBytes("UTF-8"));
        }
        if (vaultJson != null) entry(z, "passwords.json", vaultJson.getBytes("UTF-8"));
        if (recovery) {
            // This phone's own vault file, which only this phone's key can open. It is the undo of a
            // restore that brought its own saved passwords in.
            File vault = new File(c.getFilesDir(), "vault.bin");
            if (vault.exists()) fileEntry(z, "vault.bin", vault);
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
        s.study = m.optInt("study", 0);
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
        return apply(c, raw, merge, only, false);
    }

    /**
     * Puts the file's parts back on the phone. Replace writes the parts it is given over what is here;
     * merge adds to what is here and never drops anything. `fromRecovery` is this phone's own copy of
     * itself, the only file allowed to put the vault file back exactly as it was.
     */
    static Summary apply(Context c, InputStream raw, boolean merge, Set<String> only, boolean fromRecovery) throws Exception {
        // What the phone holds now is read before anything is written, so a merge that cannot read it
        // stops here instead of writing a list built only from the backup over the top of it.
        JSONArray localLibrary = null, localNotes = null;
        String localStudy = null;
        if (merge) {
            localLibrary = localJson(new File(c.getFilesDir(), "library.json"),
                    "The library on this phone could not be read, so nothing was changed.");
            localNotes = localJson(new File(c.getFilesDir(), "notepad.json"),
                    "The notes on this phone could not be read, so nothing was changed.");
            File sf = StudyStore.file(c);
            if (sf.exists()) {
                try {
                    localStudy = readAll(new FileInputStream(sf));
                } catch (Throwable t) {
                    throw new Exception("The study notes on this phone could not be read, so nothing was changed.");
                }
            }
        }
        ZipInputStream z = new ZipInputStream(raw);
        Summary s = new Summary();
        Set<String> restored = new HashSet<String>();
        int prefsFailed = 0;
        String warn = null;
        try {
            ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                String name = e.getName();
                if ("manifest.json".equals(name)) {
                    s = fromJson(new JSONObject(readLimited(z, MANIFEST_MAX)));
                } else if ("prefs.json".equals(name)) {
                    JSONObject all = new JSONObject(readLimited(z, INDEX_MAX));
                    JSONArray names = all.names();
                    if (names != null) {
                        for (int i = 0; i < names.length(); i++) {
                            String pname = names.optString(i, "");
                            if (pname.isEmpty() || never(pname)) continue;
                            if (only != null && !allowed(pname, only)) continue;
                            JSONObject one = all.optJSONObject(pname);
                            if (one == null) continue;
                            if (putPrefs(c, pname, one, merge)) {
                                String part = partOfPref(pname);
                                if (part != null) restored.add(part);
                            } else {
                                prefsFailed++;
                            }
                        }
                    }
                } else if ("library.json".equals(name)) {
                    if (only != null && !only.contains(PART_LIBRARY)) continue;
                    if (merge) mergeLibrary(c, readLimited(z, INDEX_MAX), localLibrary);
                    else writeFile(new File(c.getFilesDir(), "library.json"), z);
                    restored.add(PART_LIBRARY);
                } else if ("notepad.json".equals(name)) {
                    if (only != null && !only.contains(PART_NOTES)) continue;
                    if (merge) mergeNotepad(c, readLimited(z, INDEX_MAX), localNotes);
                    else writeFile(new File(c.getFilesDir(), "notepad.json"), z);
                    restored.add(PART_NOTES);
                } else if ("study.json".equals(name)) {
                    if (only != null && !only.contains(PART_STUDY)) continue;
                    String incoming = readLimited(z, INDEX_MAX);
                    if (merge) {
                        String merged = StudyStore.merge(localStudy, incoming);
                        if (merged == null) throw new Exception("The study notes on this phone could not be read, so nothing was changed.");
                        writeText(new File(c.getFilesDir(), "study.json"), merged);
                    } else {
                        writeText(new File(c.getFilesDir(), "study.json"), incoming);
                    }
                    restored.add(PART_STUDY);
                } else if ("passwords.json".equals(name)) {
                    if (only != null && !only.contains(PART_PASSWORDS)) continue;
                    int held = PasswordStore.importJson(c, readLimited(z, INDEX_MAX), merge);
                    if (held < 0) {
                        warn = "Saved passwords could not be put back. The ones this phone had are unchanged.";
                    } else {
                        restored.add(PART_PASSWORDS);
                    }
                } else if ("vault.bin".equals(name)) {
                    // Only this phone's own before-restore copy carries this, and only this phone can open it.
                    if (!fromRecovery) { skipEntry(z); continue; }
                    if (merge) {
                        // A merge adds to what is here. It must never put older file contents over the
                        // vault that is live now, so saved passwords are left exactly as they are.
                        skipEntry(z);
                        warn = "Saved passwords were not changed: a merge never replaces them.";
                        continue;
                    }
                    if (only != null && !only.contains(PART_PASSWORDS)) { skipEntry(z); continue; }
                    writeFile(new File(c.getFilesDir(), "vault.bin"), z);
                    restored.add(PART_PASSWORDS);
                } else if (name.startsWith("library/") && name.length() > 8) {
                    if (only != null && !only.contains(PART_LIBRARY)) { skipEntry(z); continue; }
                    String fileName = name.substring(8);
                    if (fileName.contains("/") || fileName.contains("..")) { skipEntry(z); continue; }
                    File dir = new File(c.getFilesDir(), "library");
                    if (!dir.exists()) dir.mkdirs();
                    File dest = new File(dir, fileName);
                    // A merge keeps the copy of a book that is already here.
                    if (merge && dest.exists()) { skipEntry(z); continue; }
                    writeFile(dest, z);
                    restored.add(PART_LIBRARY);
                }
                // Anything this build does not know is skipped on purpose, so a newer file still restores.
            }
        } finally {
            try { z.close(); } catch (Throwable ignored) { }
        }
        // What this restore actually did, counted on the phone afterwards, so the sentence on screen
        // describes the restore and not the file.
        List<String> did = new ArrayList<String>();
        for (String p : s.parts) if (restored.contains(p)) did.add(p);
        s.parts = did;
        s.prefs = did.isEmpty() ? 0 : countPrefs(c, did);
        s.prefsFailed = prefsFailed;
        s.warn = warn;
        if (restored.contains(PART_LIBRARY)) s.books = Library.list(c).size();
        if (restored.contains(PART_NOTES)) s.notes = notesCount(c);
        if (restored.contains(PART_STUDY)) s.study = StudyStore.read(c).items.size();
        if (restored.contains(PART_REMINDERS)) s.reminders = ReminderStore.list(c).size();
        if (restored.contains(PART_LINKS)) s.links = listCount(c, "links", "items");
        if (restored.contains(PART_PASSWORDS)) {
            List<PasswordStore.Entry> vault = PasswordStore.load(c);
            s.passwords = PasswordStore.lastLoadFailed ? 0 : vault.size();
            if (PasswordStore.lastLoadFailed) s.warn = "Saved passwords could not be opened on this phone after the restore.";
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
    /**
     * Adds the backup's books to the library on the phone, by id. A book on both sides stays exactly as
     * the phone holds it: a merge adds, it never replaces.
     */
    private static void mergeLibrary(Context c, String json, JSONArray here) throws Exception {
        File f = new File(c.getFilesDir(), "library.json");
        JSONArray fromBackup = new JSONArray(json);
        Set<String> mine = new HashSet<String>();
        JSONArray merged = new JSONArray();
        if (here != null) {
            for (int i = 0; i < here.length(); i++) {
                JSONObject o = here.optJSONObject(i);
                if (o == null) continue;
                mine.add(idOf(o));
                merged.put(o);
            }
        }
        for (int i = 0; i < fromBackup.length(); i++) {
            JSONObject o = fromBackup.optJSONObject(i);
            if (o == null) continue;
            if (!mine.add(idOf(o))) continue;
            merged.put(o);
        }
        writeText(f, merged.toString());
    }

    private static String idOf(JSONObject o) { return o.optString("id", "") + "." + o.optString("ext", ""); }

    /** Adds the backup's categories and notes to the notepad, by id. The newer copy of a note wins. */
    private static void mergeNotepad(Context c, String json, JSONArray here) throws Exception {
        File f = new File(c.getFilesDir(), "notepad.json");
        String merged = BackupMerge.mergeNotes(here == null ? null : here.toString(), json);
        if (merged == null) throw new Exception("The notes on this phone could not be read, so nothing was changed.");
        writeText(f, merged);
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
                    s = fromJson(new JSONObject(readLimited(z, MANIFEST_MAX)));
                    manifest = true;
                } else if ("prefs.json".equals(name)) {
                    new JSONObject(readLimited(z, INDEX_MAX));
                } else if ("library.json".equals(name) || "notepad.json".equals(name) || "passwords.json".equals(name)) {
                    new JSONArray(readLimited(z, INDEX_MAX));
                } else if ("study.json".equals(name)) {
                    new JSONObject(readLimited(z, INDEX_MAX));
                } else if (name.startsWith("library/") || "vault.bin".equals(name)) {
                    // A book or the vault file can be any size, so it is streamed through one fixed buffer
                    // instead of being held in memory just to be checked.
                    skipEntry(z);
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

    /**
     * Writes one preference group. Replace clears it first. Merge keeps what the phone holds: the list
     * groups are joined item by item, and for everything else a key the phone already has keeps the
     * phone's value and only missing keys are filled in. False when the group could not be written, so
     * the screen can say that instead of claiming a clean restore.
     */
    private static boolean putPrefs(Context c, String name, JSONObject one, boolean merge) {
        try {
            SharedPreferences prefs = c.getSharedPreferences(name, Context.MODE_PRIVATE);
            SharedPreferences.Editor ed = prefs.edit();
            String[] store = listStore(name);
            if (!merge) {
                ed.clear();
                JSONArray keys = one.names();
                if (keys != null) {
                    for (int i = 0; i < keys.length(); i++) putValue(ed, keys.optString(i, ""), one.optJSONObject(keys.optString(i, "")));
                }
            } else {
                if (store != null) {
                    String merged = mergeListValue(name, store, prefs, one);
                    // A list that cannot be read is left alone rather than replaced with the backup's.
                    if (merged == null) return false;
                    if (!merged.isEmpty()) {
                        ed.putString(store[1], merged);
                        if (PART_REMINDERS.equals(partOfPref(name))) bumpNext(ed, prefs, merged);
                    }
                }
                JSONArray keys = one.names();
                if (keys != null) {
                    for (int i = 0; i < keys.length(); i++) {
                        String k = keys.optString(i, "");
                        if (store != null && k.equals(store[1])) continue;
                        if (prefs.contains(k)) continue;   // what the phone holds stays
                        putValue(ed, k, one.optJSONObject(k));
                    }
                }
            }
            if ("account".equals(name)) {
                // The profile travels; the Google session does not. A restored phone signs in again.
                ed.remove("signed_in");
            }
            ed.apply();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static void putValue(SharedPreferences.Editor ed, String k, JSONObject v) {
        if (v == null) return;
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

    /** The list group a preference name is, or null when it is an ordinary group of single values. */
    private static String[] listStore(String name) {
        for (String[] s : LIST_STORES) if (s[0].equals(name)) return s;
        return null;
    }

    /** The merged JSON for a list group, or null when the phone's own list cannot be read. */
    private static String mergeListValue(String name, String[] store, SharedPreferences prefs, JSONObject one) {
        String local = prefs.getString(store[1], "");
        // The backup holds each value as {t: type, v: value}, so the list itself is that "v".
        JSONObject held = one.optJSONObject(store[1]);
        String backup = held == null ? "" : held.optString("v", "");
        if ("checklists".equals(name)) return BackupMerge.mergeChecklists(local, backup);
        return BackupMerge.mergeList(local, backup, store[2]);
    }

    /** New reminders take the next free number, so a merged reminder can never share an id with a new one. */
    private static void bumpNext(SharedPreferences.Editor ed, SharedPreferences prefs, String merged) {
        try {
            int max = 0;
            JSONArray a = new JSONArray(merged);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o != null) max = Math.max(max, o.optInt("id", 0));
            }
            if (max + 1 > prefs.getInt("next", 1)) ed.putInt("next", max + 1);
        } catch (Throwable ignored) { }
    }

    /** The part a preference group belongs to, or null when no part owns it. */
    private static String partOfPref(String name) {
        for (String[] p : PARTS) {
            for (String n : prefsFor(p[0])) if (n.equals(name)) return p[0];
        }
        return null;
    }

    /** How many groups of settings these parts hold on the phone right now. Reminders, links and the
     *  library's own positions are data, not settings, and are counted in their own words. */
    private static int countPrefs(Context c, List<String> parts) {
        int n = 0;
        for (String part : parts) {
            if (!PART_SETTINGS.equals(part) && !PART_PREFS.equals(part)) continue;
            for (String name : prefsFor(part)) {
                if (never(name)) continue;
                try {
                    if (!c.getSharedPreferences(name, Context.MODE_PRIVATE).getAll().isEmpty()) n++;
                } catch (Throwable ignored) { }
            }
        }
        return n;
    }

    private static int listCount(Context c, String pref, String key) {
        try {
            return new JSONArray(c.getSharedPreferences(pref, Context.MODE_PRIVATE).getString(key, "[]")).length();
        } catch (Throwable t) {
            return 0;
        }
    }

    /**
     * A JSON list on the phone: an empty answer when there is no file, and a refusal when there is one
     * that cannot be read, which is what a merge has to stop on.
     */
    private static JSONArray localJson(File f, String message) throws Exception {
        if (!f.exists()) return null;
        try {
            return new JSONArray(readAll(new FileInputStream(f)));
        } catch (Throwable t) {
            throw new Exception(message);
        }
    }

    /** Reads one entry, refusing anything absurdly large so a broken file cannot exhaust memory. */
    private static String readLimited(InputStream in, int max) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) {
            if (bo.size() + n > max) throw new Exception("That part of the backup is too large to read.");
            bo.write(buf, 0, n);
        }
        return bo.toString("UTF-8");
    }

    /** Reads an entry and throws the bytes away, in one fixed buffer, whatever its size. */
    private static void skipEntry(InputStream in) throws Exception {
        byte[] buf = new byte[65536];
        while (in.read(buf) > 0) { }
    }

    /** True when this file opens as a backup and its manifest reads: the check the recovery copy gets. */
    static boolean looksComplete(File f) {
        if (f == null || !f.exists() || f.length() == 0) return false;
        ZipInputStream z = null;
        try {
            z = new ZipInputStream(new FileInputStream(f));
            ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                if ("manifest.json".equals(e.getName())) {
                    new JSONObject(readLimited(z, MANIFEST_MAX));
                    return true;
                }
                skipEntry(z);
            }
            return false;
        } catch (Throwable t) {
            return false;
        } finally {
            try { if (z != null) z.close(); } catch (Throwable ignored) { }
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
