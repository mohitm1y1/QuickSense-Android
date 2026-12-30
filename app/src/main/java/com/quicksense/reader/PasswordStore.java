package com.quicksense.reader;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.List;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Password Saver storage. The whole list is encrypted with an AES-GCM key held in the Android Keystore. */
final class PasswordStore {
    static final class Entry {
        String id;
        String label;
        String user;
        String pass;
    }

    private static final String ALIAS = "qs_password_saver";
    /** Set when the file exists but could not be decrypted (for example the key was lost). */
    static volatile boolean lastLoadFailed;

    private PasswordStore() {}

    private static File file(Context c) { return new File(c.getFilesDir(), "vault.bin"); }

    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (!ks.containsAlias(ALIAS)) {
            KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
            kg.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256).build());
            return kg.generateKey();
        }
        return (SecretKey) ks.getKey(ALIAS, null);
    }

    static synchronized List<Entry> load(Context c) {
        lastLoadFailed = false;
        List<Entry> out = new ArrayList<Entry>();
        File f = file(c);
        if (!f.exists()) return out;
        try {
            FileInputStream in = new FileInputStream(f);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            byte[] all = bo.toByteArray();
            if (all.length < 13) throw new Exception("short");
            Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
            ci.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, all, 0, 12));
            byte[] plain = ci.doFinal(all, 12, all.length - 12);
            JSONArray a = new JSONArray(new String(plain, "UTF-8"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Entry e = new Entry();
                e.id = o.getString("id");
                e.label = o.getString("label");
                e.user = o.optString("user", "");
                e.pass = o.optString("pass", "");
                out.add(e);
            }
        } catch (Throwable t) {
            lastLoadFailed = true;
            out.clear();
        }
        return out;
    }

    /**
     * The records as plain JSON, for a backup that is itself encrypted with a password. Null when the
     * vault could not be opened, so a backup never carries an empty list in place of details it could
     * not read.
     */
    static synchronized String exportJson(Context c) {
        List<Entry> l = load(c);
        if (lastLoadFailed) return null;
        try {
            JSONArray a = new JSONArray();
            for (Entry e : l) {
                a.put(new JSONObject().put("id", e.id).put("label", e.label).put("user", e.user).put("pass", e.pass));
            }
            return a.toString();
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * Puts records from a backup into this phone's vault, locked again with this phone's own key.
     * Replace makes the backup's records the whole vault; merge adds the ones this phone does not
     * already hold. Returns how many records the vault holds afterwards, or -1 when nothing was written.
     */
    static synchronized int importJson(Context c, String json, boolean merge) {
        List<Entry> from = new ArrayList<Entry>();
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Entry e = new Entry();
                e.id = o.optString("id", "");
                if (e.id.isEmpty()) e.id = NotepadStore.newId();
                e.label = o.optString("label", "");
                e.user = o.optString("user", "");
                e.pass = o.optString("pass", "");
                if (e.label.isEmpty()) continue;
                from.add(e);
            }
        } catch (Throwable t) {
            return -1;
        }
        List<Entry> out;
        if (merge) {
            out = load(c);
            // A vault that cannot be read is left alone: writing now would replace it with nothing.
            if (lastLoadFailed) return -1;
            for (Entry e : from) {
                boolean have = false;
                for (Entry x : out) {
                    if (x.label.equalsIgnoreCase(e.label) && x.user.equals(e.user)) { have = true; break; }
                }
                if (!have) out.add(0, e);
            }
        } else {
            out = from;
        }
        return save(c, out) ? out.size() : -1;
    }

    static synchronized boolean save(Context c, List<Entry> list) {
        try {
            JSONArray a = new JSONArray();
            for (Entry e : list) a.put(new JSONObject().put("id", e.id).put("label", e.label).put("user", e.user).put("pass", e.pass));
            Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
            ci.init(Cipher.ENCRYPT_MODE, key());
            byte[] iv = ci.getIV();
            byte[] enc = ci.doFinal(a.toString().getBytes("UTF-8"));
            File tmp = new File(c.getFilesDir(), "vault.bin.tmp");
            FileOutputStream fo = new FileOutputStream(tmp);
            fo.write(iv);
            fo.write(enc);
            fo.close();
            File dst = file(c);
            return tmp.renameTo(dst) || (dst.delete() && tmp.renameTo(dst));
        } catch (Throwable t) {
            return false;
        }
    }
}
