package cn.tgu.shangmao2;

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
 * 账号密码保存，按「realm」分开：
 *   portal —— 融合门户 / 学工平台（学工号 + 密码）
 *   cx     —— 学习通（超星账号 + 密码，和门户不是一套）
 *
 * 优先用 Android Keystore 的 AES/GCM 加密后存 SharedPreferences；Keystore 不可用时退化为明文。
 */
public class Creds {

    public static final String PORTAL = "portal";
    public static final String CX = "cx";

    private static final String PREF = "tgu";
    private static final String ALIAS = "tgu_cred_key";
    private static final String TRANSFORM = "AES/GCM/NoPadding";

    private static SharedPreferences p(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    private static String ku(String realm) { return "cred_user_" + realm; }
    private static String kp(String realm) { return "cred_pass_" + realm; }
    private static String ke(String realm) { return "cred_enc_" + realm; }

    public static void save(Context c, String realm, String user, String pass) {
        String enc = encrypt(pass);
        p(c).edit()
                .putString(ku(realm), user == null ? "" : user)
                .putString(kp(realm), enc)
                .putBoolean(ke(realm), enc != null)
                .apply();
    }

    public static void clear(Context c, String realm) {
        p(c).edit().remove(ku(realm)).remove(kp(realm)).remove(ke(realm)).apply();
    }

    public static String user(Context c, String realm) {
        String v = p(c).getString(ku(realm), "");
        if (!v.isEmpty()) return v;
        // 兼容旧版本只有一个账号的情况
        return PORTAL.equals(realm) ? p(c).getString("cred_user", "") : "";
    }

    public static String pass(Context c, String realm) {
        String v = p(c).getString(kp(realm), "");
        if (v.isEmpty() && PORTAL.equals(realm)) v = p(c).getString("cred_pass", "");
        if (v.isEmpty()) return "";
        if (v.startsWith("enc:")) {
            String d = decrypt(v);
            return d == null ? "" : d;
        }
        return v;
    }

    public static boolean has(Context c, String realm) {
        return !user(c, realm).isEmpty() && !pass(c, realm).isEmpty();
    }

    /* ---------------- 加解密 ---------------- */

    private static SecretKey key() {
        try {
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            if (ks.containsAlias(ALIAS)) {
                return ((KeyStore.SecretKeyEntry) ks.getEntry(ALIAS, null)).getSecretKey();
            }
            KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
            kg.init(new KeyGenParameterSpec.Builder(ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build());
            return kg.generateKey();
        } catch (Throwable t) {
            return null;
        }
    }

    /** 返回 null 表示加密失败（此时按明文存） */
    private static String encrypt(String plain) {
        if (plain == null) plain = "";
        try {
            SecretKey k = key();
            if (k == null) return plain;
            Cipher c = Cipher.getInstance(TRANSFORM);
            c.init(Cipher.ENCRYPT_MODE, k);
            byte[] iv = c.getIV();
            byte[] ct = c.doFinal(plain.getBytes("UTF-8"));
            byte[] all = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, all, 0, iv.length);
            System.arraycopy(ct, 0, all, iv.length, ct.length);
            return "enc:" + Base64.encodeToString(all, Base64.NO_WRAP);
        } catch (Throwable t) {
            return plain;
        }
    }

    static boolean storeStudyConfig(Context c,String json) {
        if(json.isEmpty())return p(c).edit().remove("studyAI.v1").commit();
        String ciphertext=encrypt(json);
        if(ciphertext==null || !ciphertext.startsWith("enc:") || !json.equals(decrypt(ciphertext)))return false;
        return p(c).edit().putString("studyAI.v1",ciphertext).commit();
    }

    static StudyAI studyConfig(Context c) {
        String saved=p(c).getString("studyAI.v1","");
        return StudyAI.read(saved.startsWith("enc:") ? decrypt(saved) : "");
    }

    private static String decrypt(String stored) {
        if (stored == null || !stored.startsWith("enc:")) return stored;
        try {
            SecretKey k = key();
            if (k == null) return null;
            byte[] all = Base64.decode(stored.substring(4), Base64.NO_WRAP);
            Cipher c = Cipher.getInstance(TRANSFORM);
            c.init(Cipher.DECRYPT_MODE, k, new GCMParameterSpec(128, all, 0, 12));
            byte[] pt = c.doFinal(all, 12, all.length - 12);
            return new String(pt, "UTF-8");
        } catch (Throwable t) {
            return null;
        }
    }
}
