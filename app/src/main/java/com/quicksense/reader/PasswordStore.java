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
