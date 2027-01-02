//#file-if TEXTRA
package com.eeeeeeruki.minecrafttweak.server.translate;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import net.neoforged.fml.loading.FMLPaths;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

/**
 * コンフィグに書くキーを暗号化する（AES-256-GCM）。鍵はユーザーのフォルダの .minecrafttweak/secret.key（ゲームのフォルダの外）。
 * サーバーのフォルダを人に渡してもキーが読めないようにするもので、そのPCのユーザーのファイルを見られる人は戻せる。
 */
final class SecretBox {
    static final String PREFIX = "enc:v1:";

    private SecretBox() {
    }

    /** 鍵の場所。サーバー（.minecraft）のフォルダごと人に渡しても鍵が付いていかないように、ユーザーのフォルダに置く。 */
    private static Path keyFile() {
        return Path.of(System.getProperty("user.home"), ".minecrafttweak", "secret.key");
    }

    private static SecretKeySpec key() throws IOException {
        Path file = keyFile();
        if (!Files.isRegularFile(file)) {
            Files.createDirectories(file.getParent());
            Path old = FMLPaths.CONFIGDIR.get().resolve("minecrafttweak").resolve("secret.key");
            if (Files.isRegularFile(old)) {
                Files.move(old, file); // 27.1.2b3 で作った鍵を移す
            } else {
                byte[] made = new byte[32];
                new SecureRandom().nextBytes(made);
                Files.write(file, made);
            }
            try {
                Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
            } catch (UnsupportedOperationException ignored) {
                // Windows はこの形の権限がない
            }
        }
        return new SecretKeySpec(Files.readAllBytes(file), "AES");
    }

    /** 暗号化できなかったときは null。 */
    static String encrypt(String plain) {
        try {
            byte[] iv = new byte[12];
            new SecureRandom().nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key(), new GCMParameterSpec(128, iv));
            byte[] sealed = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] out = Arrays.copyOf(iv, iv.length + sealed.length);
            System.arraycopy(sealed, 0, out, iv.length, sealed.length);
            return PREFIX + Base64.getEncoder().encodeToString(out);
        } catch (IOException | GeneralSecurityException e) {
            MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not encrypt a TexTra setting: {}", e.getClass().getSimpleName());
            return null;
        }
    }

    /** 暗号化していない値はそのまま返す。戻せないとき（鍵が違うなど）は空。 */
    static String decrypt(String value) {
        if (!value.startsWith(PREFIX)) {
            return value;
        }
        try {
            byte[] in = Base64.getDecoder().decode(value.substring(PREFIX.length()));
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, in, 0, 12));
            return new String(cipher.doFinal(in, 12, in.length - 12), StandardCharsets.UTF_8);
        } catch (IOException | GeneralSecurityException | IllegalArgumentException e) {
            MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not decrypt a TexTra setting. Enter it again.");
            return "";
        }
    }
}
