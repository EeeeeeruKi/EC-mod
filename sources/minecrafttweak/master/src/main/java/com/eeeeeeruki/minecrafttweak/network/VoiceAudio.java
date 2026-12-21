//#file-if VOICE
package com.eeeeeeruki.minecrafttweak.network;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

/** 読み上げの声を、送るために小さくする（クライアントとサーバーの両方で使う）。 */
public final class VoiceAudio {
    private VoiceAudio() {
    }

    /** rate が 0 なら WAV のまま、そうでなければ 16bit モノラルの PCM。どちらも圧縮してある。 */
    public record Packed(int rate, byte[] data) {
    }

    public static Packed pack(byte[] wav) throws IOException {
        float srcRate;
        try (AudioInputStream in = AudioSystem.getAudioInputStream(new ByteArrayInputStream(wav))) {
            srcRate = in.getFormat().getSampleRate();
        } catch (Exception e) {
            return new Packed(0, deflate(wav));
        }
        int[] tries = {srcRate > 16000f ? 16000 : (int) srcRate, (int) srcRate};
        for (int target : tries) {
            if (target <= 0) {
                continue;
            }
            try (AudioInputStream in = AudioSystem.getAudioInputStream(new ByteArrayInputStream(wav))) {
                AudioFormat out = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, target, 16, 1, 2, target, false);
                try (AudioInputStream conv = AudioSystem.getAudioInputStream(out, in)) {
                    return new Packed(target, deflate(conv.readAllBytes()));
                }
            } catch (Exception ignored) {
                // 変えられなければ、次の候補（それも無理なら WAV のまま）
            }
        }
        return new Packed(0, deflate(wav));
    }

    /** 送れる大きさ（CHUNK ずつ）に分ける。多すぎるときは null。 */
    public static List<byte[]> split(byte[] payload) {
        int total = (payload.length + VoiceNetwork.CHUNK - 1) / VoiceNetwork.CHUNK;
        if (total <= 0 || total > 200) {
            return null;
        }
        List<byte[]> parts = new ArrayList<>();
        for (int i = 0; i < total; i++) {
            int from = i * VoiceNetwork.CHUNK;
            int to = Math.min(payload.length, from + VoiceNetwork.CHUNK);
            byte[] chunk = new byte[to - from];
            System.arraycopy(payload, from, chunk, 0, chunk.length);
            parts.add(chunk);
        }
        return parts;
    }

    public static byte[] deflate(byte[] in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(in.length / 2 + 16);
        try (DeflaterOutputStream d = new DeflaterOutputStream(out, new Deflater(6))) {
            d.write(in);
        }
        return out.toByteArray();
    }
}
