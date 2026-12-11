package com.eeeeeeruki.callai;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * APIキーの暗号化。鍵は「.minecraft の外に置いた秘密のファイル」と「PCの名前」から作るので、
 * ワールドや設定ファイルをエクスポートして人に渡しても、キーは読めません。
 * 秘密のファイルの場所: ユーザーのフォルダの .callai/secret.key
 * （-Dcallai.secretFile=<パス> か、環境変数 CALLAI_SECRET_FILE で変えられます）
 */
public final class Secrets {
    private static final String PREFIX = "enc:v1:";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Map<String, String> CACHE = new ConcurrentHashMap<>();
    private static volatile SecretKeySpec key;
    private static volatile boolean warned;

    private Secrets() {}

    public static boolean isEncrypted(String s) {
        return s != null && s.startsWith(PREFIX);
    }

    /** 暗号化します（空ならそのまま空） */
    public static String enc(String plain) {
        if (plain == null || plain.isBlank() || isEncrypted(plain)) return plain == null ? "" : plain;
        try {
            byte[] iv = new byte[12];
            RANDOM.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key(), new GCMParameterSpec(128, iv));
            byte[] ct = c.doFinal(plain.trim().getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(ct, 0, out, iv.length, ct.length);
            return PREFIX + Base64.getEncoder().encodeToString(out);
        } catch (Exception e) {
            CallAI.LOGGER.error("Call AI: APIキーを暗号化できませんでした: {}", e.toString());
            return plain;
        }
    }

    /** 元に戻します。暗号化されていない古い値はそのまま、戻せない時（別のPCなど）は空 */
    public static String dec(String stored) {
        if (stored == null) return "";
        if (!isEncrypted(stored)) return stored;
        String hit = CACHE.get(stored);
        if (hit != null) return hit;
        try {
            byte[] all = Base64.getDecoder().decode(stored.substring(PREFIX.length()));
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, all, 0, 12));
            String plain = new String(c.doFinal(all, 12, all.length - 12), StandardCharsets.UTF_8);
            CACHE.put(stored, plain);
            return plain;
        } catch (Exception e) {
            if (!warned) {
                warned = true;
                CallAI.LOGGER.warn("Call AI: 暗号化されたAPIキーを読めませんでした（別のPCで暗号化されたか、{} が変わった可能性があります）。キーを設定し直してください。",
                        secretFile());
            }
            return "";
        }
    }

    private static SecretKeySpec key() throws Exception {
        SecretKeySpec k = key;
        if (k != null) return k;
        synchronized (Secrets.class) {
            if (key == null) {
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                md.update(secret());
                md.update((byte) 0);
                md.update(host().getBytes(StandardCharsets.UTF_8));
                key = new SecretKeySpec(md.digest(), "AES");
            }
            return key;
        }
    }

    static Path secretFile() {
        String p = System.getProperty("callai.secretFile");
        if (p == null || p.isBlank()) p = System.getenv("CALLAI_SECRET_FILE");
        if (p != null && !p.isBlank()) return Paths.get(p);
        return Paths.get(System.getProperty("user.home"), ".callai", "secret.key");
    }

    private static byte[] secret() throws Exception {
        Path f = secretFile();
        if (Files.exists(f)) {
            byte[] b = Base64.getDecoder().decode(Files.readString(f, StandardCharsets.UTF_8).trim());
            if (b.length >= 16) return b;
        }
        byte[] b = new byte[32];
        RANDOM.nextBytes(b);
        if (f.getParent() != null) Files.createDirectories(f.getParent());
        Files.writeString(f, Base64.getEncoder().encodeToString(b) + "\n", StandardCharsets.UTF_8);
        try {
            Files.setPosixFilePermissions(f, java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));
        } catch (Exception ignored) {
            // Windows など
        }
        CallAI.LOGGER.info("Call AI: APIキーの暗号化に使う秘密のファイルを作りました: {}", f);
        return b;
    }

    private static String host() {
        String h = System.getenv("COMPUTERNAME");
        if (h == null || h.isBlank()) h = System.getenv("HOSTNAME");
        if (h == null || h.isBlank()) {
            try {
                h = InetAddress.getLocalHost().getHostName();
            } catch (Exception e) {
                h = "";
            }
        }
        return h == null ? "" : h.trim().toLowerCase(Locale.ROOT);
    }
}
