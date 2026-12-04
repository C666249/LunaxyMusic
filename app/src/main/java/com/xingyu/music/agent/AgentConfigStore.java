package com.xingyu.music.agent;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.security.KeyStore;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Local provider/settings store for Lunaxy Agent.
 * The API key is encrypted with Android Keystore before it enters SharedPreferences.
 */
public final class AgentConfigStore {
    public static final String PREFS = "lunaxy_agent_v1";
    private static final String KEY_BASE_URL = "base_url";
    private static final String KEY_MODEL = "model";
    private static final String KEY_API_KEY = "api_key";
    private static final String KEY_PROVIDER = "active_provider";
    private static final String KEY_DEEPSEEK_KEY = "deepseek_api_key";
    private static final String KEY_DEEPSEEK_MODEL = "deepseek_model";
    public static final String DEEPSEEK_URL = "https://api.deepseek.com";
    public static final String DEEPSEEK_MODEL = "deepseek-flash";
    private static final String KEY_WAKE = "wake_enabled";
    private static final String KEY_WAKE_WORD = "wake_word";
    private static final String KEY_WAKE_TEMPLATES = "wake_templates_v1";
    private static final String KEY_ALIAS = "lunaxy_agent_api_key_v1";
    private static final String ENC_PREFIX = "enc1:";
    private final SharedPreferences prefs;

    public AgentConfigStore(Context context) {
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public record Provider(boolean deepSeek, String baseUrl, String model, String apiKey) {
        public String name() { return deepSeek ? "DeepSeek" : "Agnes / 兼容接口"; }
        @Override public String toString() { return name() + " · " + model; }
    }

    public synchronized boolean usesDeepSeek() { return prefs.getBoolean(KEY_PROVIDER, false); }

    public synchronized Provider snapshot() { return profile(usesDeepSeek()); }

    public synchronized Provider profile(boolean deepSeek) {
        if (deepSeek) return new Provider(true, DEEPSEEK_URL,
                prefs.getString(KEY_DEEPSEEK_MODEL, DEEPSEEK_MODEL), unprotect(prefs.getString(KEY_DEEPSEEK_KEY, "")));
        return new Provider(false, prefs.getString(KEY_BASE_URL, "https://apihub.agnes-ai.com/v1"),
                prefs.getString(KEY_MODEL, "agnes-3.0-flash"), legacyApiKey());
    }

    public String baseUrl() { return snapshot().baseUrl(); }
    public String model() { return snapshot().model(); }
    public boolean wakeEnabled() { return prefs.getBoolean(KEY_WAKE, false); }
    public String wakeWord() { return prefs.getString(KEY_WAKE_WORD, "露娜希"); }

    public String apiKey() { return snapshot().apiKey(); }

    private String legacyApiKey() {
        String stored = prefs.getString(KEY_API_KEY, "");
        if (stored == null || stored.isEmpty()) return "";
        if (!stored.startsWith(ENC_PREFIX)) {
            // One-time migration from pre-Agent/plain prototype prefs.
            String legacy = stored.trim();
            if (!legacy.isEmpty()) {
                String migrated = protect(legacy);
                if (!migrated.isEmpty()) prefs.edit().putString(KEY_API_KEY, migrated).apply();
            }
            return legacy;
        }
        return unprotect(stored);
    }

    public synchronized boolean saveProvider(boolean deepSeek, String baseUrl, String model, String apiKey) {
        String cleanBase = baseUrl == null ? "" : baseUrl.trim();
        int minLength = cleanBase.indexOf("://") >= 0 ? cleanBase.indexOf("://") + 3 : 1;
        while (cleanBase.endsWith("/") && cleanBase.length() > minLength) cleanBase = cleanBase.substring(0, cleanBase.length() - 1);
        String cleanKey = apiKey == null ? "" : apiKey.trim();
        String protectedKey = cleanKey.isEmpty() ? "" : protect(cleanKey);
        if (!cleanKey.isEmpty() && protectedKey.isEmpty()) return false;
        String cleanModel = model == null ? "" : model.trim();
        if (deepSeek) {
            prefs.edit().putBoolean(KEY_PROVIDER, true)
                    .putString(KEY_DEEPSEEK_MODEL, cleanModel.isEmpty() ? DEEPSEEK_MODEL : cleanModel)
                    .putString(KEY_DEEPSEEK_KEY, protectedKey).apply();
            return true;
        }
        if (!cleanBase.isEmpty()) {
            try {
                java.net.URI endpoint = java.net.URI.create(cleanBase);
                if (!"https".equalsIgnoreCase(endpoint.getScheme()) || endpoint.getHost() == null
                        || endpoint.getUserInfo() != null || endpoint.getQuery() != null || endpoint.getFragment() != null) {
                    return false;
                }
            } catch (IllegalArgumentException invalidEndpoint) { return false; }
        }
        prefs.edit()
                .putBoolean(KEY_PROVIDER, false)
                .putString(KEY_BASE_URL, cleanBase.isEmpty() ? "https://apihub.agnes-ai.com/v1" : cleanBase)
                .putString(KEY_MODEL, cleanModel.isEmpty() ? "agnes-3.0-flash" : cleanModel)
                .putString(KEY_API_KEY, protectedKey)
                .apply();
        return true;
    }

    public void setWakeEnabled(boolean enabled) { prefs.edit().putBoolean(KEY_WAKE, enabled).apply(); }
    public void setWakeWord(String word) {
        prefs.edit().putString(KEY_WAKE_WORD, word == null || word.trim().isEmpty() ? "露娜希" : word.trim()).apply();
    }

    /** Personal wake templates are device-local voice features, never uploaded to the model. */
    public List<float[]> wakeTemplates() {
        ArrayList<float[]> out = new ArrayList<>();
        String raw = prefs.getString(KEY_WAKE_TEMPLATES, "");
        if (raw == null || raw.trim().isEmpty()) return out;
        String[] parts = raw.split("\\|");
        for (String part : parts) {
            try {
                byte[] bytes = Base64.decode(part, Base64.NO_WRAP);
                if (bytes.length < 4 || (bytes.length % 4) != 0) continue;
                ByteBuffer buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
                float[] f = new float[bytes.length / 4];
                for (int i = 0; i < f.length; i++) f[i] = buffer.getFloat();
                out.add(f);
            } catch (Throwable ignored) { }
        }
        return out;
    }

    public int wakeTemplateCount() { return wakeTemplates().size(); }

    public boolean addWakeTemplate(float[] features) {
        if (features == null || features.length == 0) return false;
        ArrayList<float[]> list = new ArrayList<>(wakeTemplates());
        if (list.size() >= 3) list.remove(0);
        list.add(features);
        return saveWakeTemplates(list);
    }

    public boolean saveWakeTemplates(List<float[]> templates) {
        try {
            StringBuilder raw = new StringBuilder();
            if (templates != null) {
                for (float[] f : templates) {
                    if (f == null || f.length == 0) continue;
                    ByteBuffer buffer = ByteBuffer.allocate(f.length * 4).order(ByteOrder.LITTLE_ENDIAN);
                    for (float v : f) buffer.putFloat(v);
                    if (raw.length() > 0) raw.append('|');
                    raw.append(Base64.encodeToString(buffer.array(), Base64.NO_WRAP));
                }
            }
            prefs.edit().putString(KEY_WAKE_TEMPLATES, raw.toString()).apply();
            return true;
        } catch (Throwable ignored) { return false; }
    }

    public void clearWakeTemplates() { prefs.edit().remove(KEY_WAKE_TEMPLATES).apply(); }

    private String protect(String plaintext) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());
            byte[] iv = cipher.getIV();
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            byte[] packed = new byte[1 + iv.length + ciphertext.length];
            packed[0] = (byte) iv.length;
            System.arraycopy(iv, 0, packed, 1, iv.length);
            System.arraycopy(ciphertext, 0, packed, 1 + iv.length, ciphertext.length);
            return ENC_PREFIX + Base64.encodeToString(packed, Base64.NO_WRAP);
        } catch (Throwable ignored) {
            // Do not persist an unencrypted credential if Keystore is unavailable.
            return "";
        }
    }

    private String unprotect(String stored) {
        try {
            byte[] packed = Base64.decode(stored.substring(ENC_PREFIX.length()), Base64.NO_WRAP);
            if (packed.length < 14) return "";
            int ivLen = packed[0] & 0xff;
            if (ivLen < 8 || ivLen > 32 || packed.length <= 1 + ivLen) return "";
            byte[] iv = new byte[ivLen];
            byte[] ciphertext = new byte[packed.length - 1 - ivLen];
            System.arraycopy(packed, 1, iv, 0, ivLen);
            System.arraycopy(packed, 1 + ivLen, ciphertext, 0, ciphertext.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), new GCMParameterSpec(128, iv));
            return new String(cipher.doFinal(ciphertext), java.nio.charset.StandardCharsets.UTF_8);
        } catch (Throwable ignored) {
            return "";
        }
    }

    private SecretKey getOrCreateKey() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        java.security.Key existing = store.getKey(KEY_ALIAS, null);
        if (existing instanceof SecretKey) return (SecretKey) existing;
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return generator.generateKey();
    }
}
