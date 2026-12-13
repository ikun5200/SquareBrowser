package com.squarebrowser.watch;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Local password store. Passwords are encrypted with an AES/GCM key held by the
 * Android Keystore; the SharedPreferences file only contains IV + ciphertext.
 */
public final class PasswordStore {

    private static final String PREFS = "square_browser_passwords";
    private static final String KEY_ENTRIES = "entries";

    public static final class Entry {
        public final String guid;
        public final String origin;
        public final String formActionOrigin;
        public final String username;
        public final String secret;
        public final long time;

        Entry(
                String guid,
                String origin,
                String formActionOrigin,
                String username,
                String secret,
                long time) {
            this.guid = guid;
            this.origin = origin;
            this.formActionOrigin = formActionOrigin;
            this.username = username;
            this.secret = secret;
            this.time = time;
        }
    }

    private final SharedPreferences prefs;
    private SecretKey key;
    private boolean available;

    public PasswordStore(Context context) {
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        available = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M;
        if (available) {
            try {
                key = KeystoreHelper.getOrCreateKey();
            } catch (Throwable error) {
                available = false;
                key = null;
            }
        }
    }

    public boolean isAvailable() {
        return available && key != null;
    }

    public List<Entry> all() {
        List<Entry> result = new ArrayList<>();
        JSONArray array = readArray();
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item == null) continue;
            String guid = item.optString("guid", "");
            String origin = item.optString("origin", "");
            String secret = item.optString("secret", "");
            if (guid.isEmpty() || origin.isEmpty() || secret.isEmpty()) continue;
            result.add(new Entry(
                    guid,
                    origin,
                    item.optString("form_action_origin", origin),
                    item.optString("username", ""),
                    secret,
                    item.optLong("time", 0L)));
        }
        return result;
    }

    public List<Entry> forDomain(String domain) {
        String host = hostOf(domain);
        List<Entry> result = new ArrayList<>();
        if (host.isEmpty()) return result;
        for (Entry entry : all()) {
            if (hostMatches(hostOf(entry.origin), host)) {
                result.add(entry);
            }
        }
        return result;
    }

    public void save(
            String origin, String formActionOrigin, String username, String password) {
        if (!isAvailable() || origin == null || origin.isEmpty()
                || password == null || password.isEmpty()) {
            return;
        }
        String user = username == null ? "" : username;
        String action = formActionOrigin == null || formActionOrigin.isEmpty()
                ? origin : formActionOrigin;
        String secret;
        try {
            secret = KeystoreHelper.encrypt(key, password);
        } catch (Throwable error) {
            return;
        }

        List<Entry> entries = all();
        String host = hostOf(origin);
        boolean updated = false;
        for (int i = 0; i < entries.size(); i++) {
            Entry old = entries.get(i);
            if (hostMatches(hostOf(old.origin), host) && user.equals(old.username)) {
                entries.set(i, new Entry(
                        old.guid, origin, action, user, secret,
                        System.currentTimeMillis()));
                updated = true;
                break;
            }
        }
        if (!updated) {
            entries.add(0, new Entry(
                    UUID.randomUUID().toString(),
                    origin,
                    action,
                    user,
                    secret,
                    System.currentTimeMillis()));
        }
        writeEntries(entries);
    }

    public String decrypt(Entry entry) {
        if (!isAvailable() || entry == null) return "";
        try {
            return KeystoreHelper.decrypt(key, entry.secret);
        } catch (Throwable error) {
            return "";
        }
    }

    public void remove(String guid) {
        if (guid == null || guid.isEmpty()) return;
        List<Entry> entries = all();
        List<Entry> kept = new ArrayList<>();
        for (Entry entry : entries) {
            if (!guid.equals(entry.guid)) kept.add(entry);
        }
        writeEntries(kept);
    }

    public void clear() {
        prefs.edit().putString(KEY_ENTRIES, "[]").apply();
    }

    public void markUsed(String guid) {
        if (guid == null || guid.isEmpty()) return;
        List<Entry> entries = all();
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            if (guid.equals(entry.guid)) {
                entries.set(i, new Entry(
                        entry.guid, entry.origin, entry.formActionOrigin,
                        entry.username, entry.secret, System.currentTimeMillis()));
                writeEntries(entries);
                return;
            }
        }
    }

    private JSONArray readArray() {
        try {
            return new JSONArray(prefs.getString(KEY_ENTRIES, "[]"));
        } catch (Exception ignored) {
            return new JSONArray();
        }
    }

    private void writeEntries(List<Entry> entries) {
        JSONArray array = new JSONArray();
        try {
            for (Entry entry : entries) {
                JSONObject item = new JSONObject();
                item.put("guid", entry.guid);
                item.put("origin", entry.origin);
                item.put("form_action_origin", entry.formActionOrigin);
                item.put("username", entry.username);
                item.put("secret", entry.secret);
                item.put("time", entry.time);
                array.put(item);
            }
        } catch (Exception ignored) {
            return;
        }
        prefs.edit().putString(KEY_ENTRIES, array.toString()).apply();
    }

    private static String hostOf(String value) {
        if (value == null || value.isEmpty()) return "";
        try {
            String host = Uri.parse(value).getHost();
            if (host != null && !host.isEmpty()) {
                return host.toLowerCase(Locale.US);
            }
        } catch (Exception ignored) {
        }
        return value.toLowerCase(Locale.US);
    }

    private static boolean hostMatches(String storedHost, String requestedHost) {
        String left = stripWww(storedHost);
        String right = stripWww(requestedHost);
        if (left.isEmpty() || right.isEmpty()) return false;
        return left.equals(right)
                || left.endsWith("." + right)
                || right.endsWith("." + left);
    }

    private static String stripWww(String host) {
        if (host == null) return "";
        String value = host.toLowerCase(Locale.US);
        return value.startsWith("www.") ? value.substring(4) : value;
    }

    @android.annotation.TargetApi(Build.VERSION_CODES.M)
    private static final class KeystoreHelper {
        private static final String KEY_ALIAS = "squarebrowser_password_key";

        static SecretKey getOrCreateKey() throws Exception {
            KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
            keyStore.load(null);
            if (keyStore.containsAlias(KEY_ALIAS)) {
                return (SecretKey) keyStore.getKey(KEY_ALIAS, null);
            }
            KeyGenerator generator = KeyGenerator.getInstance(
                    "AES", "AndroidKeyStore");
            generator.init(new android.security.keystore.KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    android.security.keystore.KeyProperties.PURPOSE_ENCRYPT
                            | android.security.keystore.KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(
                            android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true)
                    .build());
            return generator.generateKey();
        }

        static String encrypt(SecretKey key, String plain) throws Exception {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key);
            byte[] iv = cipher.getIV();
            byte[] encrypted = cipher.doFinal(
                    plain.getBytes(StandardCharsets.UTF_8));
            return Base64.encodeToString(iv, Base64.NO_WRAP)
                    + ":" + Base64.encodeToString(encrypted, Base64.NO_WRAP);
        }

        static String decrypt(SecretKey key, String encoded) throws Exception {
            if (encoded == null) return "";
            int separator = encoded.indexOf(':');
            if (separator <= 0) return "";
            byte[] iv = Base64.decode(encoded.substring(0, separator), Base64.NO_WRAP);
            byte[] encrypted = Base64.decode(encoded.substring(separator + 1), Base64.NO_WRAP);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, iv));
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        }
    }
}
