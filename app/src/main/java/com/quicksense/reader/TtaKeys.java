package com.quicksense.reader;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * The user's own keys for the online voice services. Each value is encrypted with a key that lives in
 * Android's Keystore, so it is never plain text in the app's files. It is never logged, never in a
 * crash report, and the app carries no key of its own.
 */
final class TtaKeys {
    private static final String PREF = "tta_keys";
    private static final String ALIAS = "qs_tta_key";

    static final String ELEVEN_KEY = "eleven.key";
    static final String CUSTOM_URL = "custom.url";
    static final String CUSTOM_KEY = "custom.key";
    static final String CUSTOM_VOICE = "custom.voice";

    private TtaKeys() {}

    private static SharedPreferences sp(Context c) { return c.getSharedPreferences(PREF, Context.MODE_PRIVATE); }

    static void set(Context c, String field, String value) {
        String v = value == null ? "" : value.trim();
        if (v.isEmpty()) { remove(c, field); return; }
        try {
            Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
            ci.init(Cipher.ENCRYPT_MODE, key());
            byte[] ct = ci.doFinal(v.getBytes("UTF-8"));
            String store = Base64.encodeToString(ci.getIV(), Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP);
            sp(c).edit().putString(field, store).apply();
        } catch (Throwable e) {
            // If the phone cannot encrypt, nothing is stored rather than storing it in the clear.
            sp(c).edit().remove(field).apply();
        }
    }

    static String get(Context c, String field) {
        String store = sp(c).getString(field, "");
        if (store == null || store.isEmpty()) return "";
        int cut = store.indexOf(':');
        if (cut <= 0) return "";
        try {
            byte[] iv = Base64.decode(store.substring(0, cut), Base64.NO_WRAP);
            byte[] ct = Base64.decode(store.substring(cut + 1), Base64.NO_WRAP);
            Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
            ci.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, iv));
            return new String(ci.doFinal(ct), "UTF-8");
        } catch (Throwable e) {
            return "";
        }
    }

    static boolean has(Context c, String field) { return !get(c, field).isEmpty(); }

    static void remove(Context c, String field) { sp(c).edit().remove(field).apply(); }

    static void removeAll(Context c) {
        sp(c).edit().clear().apply();
    }

    /** A short, safe description for the screen: never the key itself. */
    static String describe(Context c, String field) {
        String v = get(c, field);
        if (v.isEmpty()) return "not set";
        if (CUSTOM_URL.equals(field)) return v;
        if (field != null && field.endsWith(".voice")) return v;
        return "set, ending " + v.substring(Math.max(0, v.length() - 4));
    }

    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(ALIAS)) {
            KeyStore.Entry e = ks.getEntry(ALIAS, null);
            if (e instanceof KeyStore.SecretKeyEntry) return ((KeyStore.SecretKeyEntry) e).getSecretKey();
        }
        KeyGenerator kg = KeyGenerator.getInstance("AES", "AndroidKeyStore");
        kg.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return kg.generateKey();
    }
}
