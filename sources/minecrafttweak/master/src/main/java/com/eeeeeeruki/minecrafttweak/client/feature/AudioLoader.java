package com.eeeeeeruki.minecrafttweak.client.feature;

//#if not LEGACY
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.libc.LibCStdlib;
//#endif

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
//#if not LEGACY
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
//#endif
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;

/**
 * 曲の読み込み。URL ならダウンロードして（同じURLは2回目からファイルを使う）、ファイルならそのまま読み、
 * PCM（16ビット）にする。対応は .ogg（Ogg Vorbis）・.mp3・.wav。
 * MP3 は JavaMP3（MIT ライセンス、thirdparty/javamp3）で読む。
 */
public final class AudioLoader {
    /** これより大きいファイルは読まない（50MB）。 */
    private static final long MAX_BYTES = 50L * 1024 * 1024;

    private AudioLoader() {
    }

    /** 読み込んだ音。pcm は使い終わったら free() で返す。 */
    public static final class Audio {
        public final ShortBuffer pcm;
        public final int channels;
        public final int sampleRate;
        private final boolean fromStb;

        Audio(ShortBuffer pcm, int channels, int sampleRate, boolean fromStb) {
            this.pcm = pcm;
            this.channels = channels;
            this.sampleRate = sampleRate;
            this.fromStb = fromStb;
        }

        public void free() {
//#if LEGACY
            // 1.12.2（LWJGL 2）では Java のメモリなので、返さなくていい
//#else
            if (fromStb) {
                LibCStdlib.free(pcm);
            } else {
                MemoryUtil.memFree(pcm);
            }
//#endif
        }
    }

    /** OpenAL に渡せる（ダイレクトな）PCM の入れ物を作る。 */
    private static ShortBuffer allocShort(int count) {
//#if LEGACY
        return org.lwjgl.BufferUtils.createShortBuffer(count);
//#else
        return MemoryUtil.memAllocShort(count);
//#endif
    }

    public static class LoadException extends Exception {
        public final String key;
        public final String detail;

        LoadException(String key, String detail) {
            super(key + ": " + detail);
            this.key = key;
            this.detail = detail;
        }
    }

    public static Audio load(String source, Path cacheDir) throws LoadException {
        byte[] data = readBytes(source.trim(), cacheDir);
        String lower = source.toLowerCase(Locale.ROOT);
        boolean ogg = data.length >= 4 && data[0] == 'O' && data[1] == 'g' && data[2] == 'g' && data[3] == 'S';
        boolean wav = data.length >= 4 && data[0] == 'R' && data[1] == 'I' && data[2] == 'F' && data[3] == 'F';
        boolean id3 = data.length >= 3 && data[0] == 'I' && data[1] == 'D' && data[2] == '3';
        boolean frameSync = data.length >= 2 && (data[0] & 0xFF) == 0xFF && (data[1] & 0xE0) == 0xE0;
        if (ogg) {
            return decodeOgg(data);
        }
        if (wav) {
            return decodeWav(data);
        }
        if (id3 || frameSync) {
            return decodeMp3(data);
        }
        // 中身で分からなければ、名前で決める
        if (lower.contains(".ogg")) {
            return decodeOgg(data);
        }
        if (lower.contains(".mp3")) {
            return decodeMp3(data);
        }
        throw new LoadException("minecrafttweak.menu_music.error.format", "");
    }

    /** 保存しておく曲の上限（数と合計の大きさ）。 */
    private static final int CACHE_FILES = 10;
    private static final long CACHE_BYTES = 200L * 1024 * 1024;

    /** ダウンロードした曲がたまりすぎないように、古いものから消す（いま読んだものは残す）。 */
    private static void cleanCache(Path dir, Path keep) {
        java.util.List<Path> files = new java.util.ArrayList<>();
        try (java.nio.file.DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*.{bin,tmp}")) {
            for (Path p : stream) {
                if (Files.isRegularFile(p) && !p.equals(keep)) {
                    files.add(p);
                }
            }
            files.sort(java.util.Comparator.comparing((Path p) -> p.toFile().lastModified()).reversed());
            int count = 1;
            long bytes = Files.size(keep);
            for (Path p : files) {
                count++;
                bytes += Files.size(p);
                if (count > CACHE_FILES || bytes > CACHE_BYTES || p.toString().endsWith(".tmp")) {
                    Files.deleteIfExists(p);
                }
            }
        } catch (IOException ignored) {
            // 次に読み込んだときに、また消す
        }
    }

    private static byte[] readBytes(String source, Path cacheDir) throws LoadException {
        try {
            if (source.startsWith("http://") || source.startsWith("https://")) {
                Files.createDirectories(cacheDir);
                Path cached = cacheDir.resolve(hash(source) + ".bin");
                if (Files.isRegularFile(cached) && Files.size(cached) > 0) {
                    return Files.readAllBytes(cached);
                }
//#if LEGACY
                // 1.12.2（Java 8）には java.net.http がないので、HttpURLConnection を使う
                java.net.HttpURLConnection conn = (java.net.HttpURLConnection) new java.net.URL(source).openConnection();
                conn.setInstanceFollowRedirects(true);
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(60000);
                conn.setRequestProperty("User-Agent", "minEcraft-twEEk");
                int status = conn.getResponseCode();
                if (status / 100 != 2) {
                    throw new LoadException("minecrafttweak.menu_music.error.http", String.valueOf(status));
                }
                byte[] bytes;
                try (InputStream in = new BufferedInputStream(conn.getInputStream())) {
                    bytes = readLimited(in);
                } finally {
                    conn.disconnect();
                }
//#else
                HttpClient client = HttpClient.newBuilder()
                        .followRedirects(HttpClient.Redirect.NORMAL)
                        .connectTimeout(Duration.ofSeconds(15))
                        .build();
                HttpRequest request = HttpRequest.newBuilder(URI.create(source))
                        .timeout(Duration.ofSeconds(60))
                        .header("User-Agent", "minEcraft-twEEk")
                        .GET().build();
                HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
                if (response.statusCode() / 100 != 2) {
                    throw new LoadException("minecrafttweak.menu_music.error.http", String.valueOf(response.statusCode()));
                }
                byte[] bytes;
                try (InputStream in = new BufferedInputStream(response.body())) {
                    bytes = readLimited(in);
                }
//#endif
                Path tmp = cacheDir.resolve(hash(source) + ".tmp");
                Files.write(tmp, bytes);
                Files.move(tmp, cached, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                cleanCache(cacheDir, cached);
                return bytes;
            }
            Path file = Path.of(source.startsWith("file:") ? URI.create(source).getPath() : source);
            if (!Files.isRegularFile(file)) {
                throw new LoadException("minecrafttweak.menu_music.error.not_found", source);
            }
            if (Files.size(file) > MAX_BYTES) {
                throw new LoadException("minecrafttweak.menu_music.error.too_big", "");
            }
            return Files.readAllBytes(file);
        } catch (LoadException e) {
            throw e;
        } catch (IllegalArgumentException e) {
            throw new LoadException("minecrafttweak.menu_music.error.url", String.valueOf(e.getMessage()));
        } catch (IOException e) {
            throw new LoadException("minecrafttweak.menu_music.error.io", String.valueOf(e.getMessage()));
//#if not LEGACY
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LoadException("minecrafttweak.menu_music.error.io", "interrupted");
//#endif
        }
    }

    private static byte[] readLimited(InputStream in) throws IOException, LoadException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            if (out.size() > MAX_BYTES) {
                throw new LoadException("minecrafttweak.menu_music.error.too_big", "");
            }
        }
        return out.toByteArray();
    }

    private static String hash(String text) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            return HexFormat.of().formatHex(md.digest(text.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (Exception e) {
            return Integer.toHexString(text.hashCode());
        }
    }

    private static Audio decodeOgg(byte[] data) throws LoadException {
//#if LEGACY
        // 1.12.2 には stb がないので、Minecraft の音のライブラリ（paulscode の JOrbis）で読む
        Path tmp = null;
        try {
            tmp = Files.createTempFile("minecrafttweak-music", ".ogg");
            Files.write(tmp, data);
            paulscode.sound.codecs.CodecJOrbis codec = new paulscode.sound.codecs.CodecJOrbis();
            if (!codec.initialize(tmp.toUri().toURL())) {
                throw new LoadException("minecrafttweak.menu_music.error.decode", "ogg");
            }
            paulscode.sound.SoundBuffer sb = codec.readAll();
            codec.cleanup();
            if (sb == null || sb.audioData == null || sb.audioData.length == 0) {
                throw new LoadException("minecrafttweak.menu_music.error.decode", "ogg");
            }
            AudioFormat format = sb.audioFormat;
            int ch = format.getChannels();
            if (ch < 1 || ch > 2) {
                throw new LoadException("minecrafttweak.menu_music.error.channels", String.valueOf(ch));
            }
            ShortBuffer pcm = allocShort(sb.audioData.length / 2);
            pcm.put(ByteBuffer.wrap(sb.audioData)
                    .order(format.isBigEndian() ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN).asShortBuffer()).flip();
            return new Audio(pcm, ch, (int) format.getSampleRate(), false);
        } catch (LoadException e) {
            throw e;
        } catch (Throwable e) {
            throw new LoadException("minecrafttweak.menu_music.error.decode", "ogg: " + e.getMessage());
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                }
            }
        }
//#else
        ByteBuffer mem = MemoryUtil.memAlloc(data.length);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            mem.put(data).flip();
            IntBuffer channels = stack.mallocInt(1);
            IntBuffer rate = stack.mallocInt(1);
            ShortBuffer pcm = STBVorbis.stb_vorbis_decode_memory(mem, channels, rate);
            if (pcm == null) {
                throw new LoadException("minecrafttweak.menu_music.error.decode", "ogg");
            }
            int ch = channels.get(0);
            if (ch < 1 || ch > 2) {
                LibCStdlib.free(pcm);
                throw new LoadException("minecrafttweak.menu_music.error.channels", String.valueOf(ch));
            }
            return new Audio(pcm, ch, rate.get(0), true);
        } finally {
            MemoryUtil.memFree(mem);
        }
//#endif
    }

    private static Audio decodeMp3(byte[] data) throws LoadException {
        try (com.eeeeeeruki.minecrafttweak.thirdparty.javamp3.Sound sound =
                     new com.eeeeeeruki.minecrafttweak.thirdparty.javamp3.Sound(
                             new BufferedInputStream(new ByteArrayInputStream(skipId3(data))))) {
            int channels = sound.isStereo() ? 2 : 1;
            int rate = sound.getSamplingFrequency();
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream((int) Math.min(64L << 20, Math.max(1L << 20, data.length * 8L)));
            sound.decodeFullyInto(out);
            byte[] bytes = out.toByteArray();
            if (bytes.length == 0 || rate <= 0) {
                throw new LoadException("minecrafttweak.menu_music.error.decode", "mp3");
            }
            ShortBuffer pcm = allocShort(bytes.length / 2);
            pcm.put(ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()).flip();
            return new Audio(pcm, channels, rate, false);
        } catch (LoadException e) {
            throw e;
        } catch (Throwable e) {
            throw new LoadException("minecrafttweak.menu_music.error.decode", "mp3: " + e.getMessage());
        }
    }

    /** 先頭の ID3 タグ（曲名や画像が入っている部分）を飛ばす。 */
    private static byte[] skipId3(byte[] data) {
        int pos = 0;
        while (data.length - pos >= 10 && data[pos] == 'I' && data[pos + 1] == 'D' && data[pos + 2] == '3') {
            int size = ((data[pos + 6] & 0x7F) << 21) | ((data[pos + 7] & 0x7F) << 14)
                    | ((data[pos + 8] & 0x7F) << 7) | (data[pos + 9] & 0x7F);
            boolean footer = (data[pos + 5] & 0x10) != 0;
            pos += 10 + size + (footer ? 10 : 0);
        }
        if (pos == 0 || pos >= data.length) {
            return data;
        }
        return java.util.Arrays.copyOfRange(data, pos, data.length);
    }

    private static Audio decodeWav(byte[] data) throws LoadException {
        try (AudioInputStream original = AudioSystem.getAudioInputStream(new ByteArrayInputStream(data))) {
            AudioFormat src = original.getFormat();
            int ch = src.getChannels();
            if (ch < 1 || ch > 2) {
                throw new LoadException("minecrafttweak.menu_music.error.channels", String.valueOf(ch));
            }
            AudioFormat target = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, src.getSampleRate(), 16, ch, ch * 2,
                    src.getSampleRate(), false);
            try (AudioInputStream converted = AudioSystem.getAudioInputStream(target, original)) {
                byte[] bytes = converted.readAllBytes();
                ShortBuffer pcm = allocShort(bytes.length / 2);
                ShortBuffer view = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
                pcm.put(view).flip();
                return new Audio(pcm, ch, (int) src.getSampleRate(), false);
            }
        } catch (LoadException e) {
            throw e;
        } catch (Exception e) {
            throw new LoadException("minecrafttweak.menu_music.error.decode", String.valueOf(e.getMessage()));
        }
    }
}
