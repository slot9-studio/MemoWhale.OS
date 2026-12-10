package com.ryuulee.memowhale;

import android.content.Context;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * 密码保险箱独立加密存储（files/vault.enc）。
 *
 * <p>采用真实 PBKDF2WithHmacSHA256（65536 次迭代 + 16 字节随机盐）派生 256 位密钥，
 * 以 AES-256-GCM（12 字节随机 IV + 128 位认证标签）整库加密，tmp + fsync + 原子 rename 落盘。
 * 磁盘上绝不落任何明文密码或机密条目正文。
 */
public final class VaultStore {

    public static final String FILE_NAME = "vault.enc";
    private static final int ITERATIONS = 65536;
    private static final int KEY_BITS = 256;

    public static final class SecretItem {
        public long id;
        public String title = "";
        public String body = "";
        public String tag = "机密";
        public long updatedAt;
    }

    private VaultStore() { }

    private static File file(Context ctx) {
        return new File(ctx.getFilesDir(), FILE_NAME);
    }

    public static boolean isInitialized(Context ctx) {
        File f = file(ctx);
        return f.exists() && f.length() > 0;
    }

    public static String readHint(Context ctx) {
        File f = file(ctx);
        if (!f.exists() || f.length() == 0) return "";
        try {
            String raw = new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            JSONObject obj = new JSONObject(raw);
            return obj.optString("hint", "");
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static boolean initVault(Context ctx, String password, String hint) {
        if (password == null || password.isEmpty()) return false;
        return save(ctx, password, hint == null ? "" : hint.trim(), new ArrayList<>());
    }

    /** 用主密码解密整个保险箱；密码错误或文件损坏返回 null。 */
    public static List<SecretItem> unlock(Context ctx, String password) {
        if (password == null || password.isEmpty()) return null;
        File f = file(ctx);
        if (!f.exists() || f.length() == 0) return null;
        try {
            String raw = new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            JSONObject wrap = new JSONObject(raw);
            byte[] salt = Base64.decode(wrap.getString("salt"), Base64.NO_WRAP);
            byte[] iv = Base64.decode(wrap.getString("iv"), Base64.NO_WRAP);
            byte[] ct = Base64.decode(wrap.getString("ct"), Base64.NO_WRAP);

            SecretKeySpec key = deriveKey(password, salt);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, iv));
            byte[] plain = cipher.doFinal(ct);

            JSONArray arr = new JSONArray(new String(plain, StandardCharsets.UTF_8));
            List<SecretItem> out = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                SecretItem it = new SecretItem();
                it.id = o.optLong("id", 0);
                it.title = o.optString("title", "");
                it.body = o.optString("body", "");
                it.tag = o.optString("tag", "机密");
                it.updatedAt = o.optLong("updatedAt", it.id);
                out.add(it);
            }
            return out;
        } catch (Throwable t) {
            return null;
        }
    }

    /** 每次保存重新生成随机盐与随机 IV，全库 AES-256-GCM 加密后原子落盘。 */
    public static boolean save(Context ctx, String password, String hint, List<SecretItem> items) {
        if (password == null || password.isEmpty()) return false;
        try {
            JSONArray arr = new JSONArray();
            if (items != null) {
                for (SecretItem it : items) {
                    JSONObject o = new JSONObject();
                    o.put("id", it.id);
                    o.put("title", it.title == null ? "" : it.title);
                    o.put("body", it.body == null ? "" : it.body);
                    o.put("tag", it.tag == null ? "机密" : it.tag);
                    o.put("updatedAt", it.updatedAt);
                    arr.put(o);
                }
            }
            byte[] plain = arr.toString().getBytes(StandardCharsets.UTF_8);
            SecureRandom rng = new SecureRandom();
            byte[] salt = new byte[16];
            byte[] iv = new byte[12];
            rng.nextBytes(salt);
            rng.nextBytes(iv);

            SecretKeySpec key = deriveKey(password, salt);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
            byte[] ct = cipher.doFinal(plain);

            JSONObject wrap = new JSONObject();
            wrap.put("v", 1);
            wrap.put("alg", "PBKDF2-HMAC-SHA256+AES-256-GCM");
            wrap.put("hint", hint == null ? "" : hint.trim());
            wrap.put("salt", Base64.encodeToString(salt, Base64.NO_WRAP));
            wrap.put("iv", Base64.encodeToString(iv, Base64.NO_WRAP));
            wrap.put("ct", Base64.encodeToString(ct, Base64.NO_WRAP));

            File dst = file(ctx);
            File tmp = new File(dst.getParentFile(), FILE_NAME + ".tmp");
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                fos.write(wrap.toString(2).getBytes(StandardCharsets.UTF_8));
                fos.flush();
                fos.getFD().sync();
            }
            if (tmp.renameTo(dst)) return true;
            if (dst.exists() && !dst.delete()) return false;
            return tmp.renameTo(dst);
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean wipe(Context ctx) {
        File f = file(ctx);
        return !f.exists() || f.delete();
    }

    private static SecretKeySpec deriveKey(String password, byte[] salt) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_BITS);
        try {
            SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            byte[] raw = skf.generateSecret(spec).getEncoded();
            return new SecretKeySpec(raw, "AES");
        } finally {
            spec.clearPassword();
        }
    }
}
