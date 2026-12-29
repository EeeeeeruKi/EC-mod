//#file-if VOICE
package com.eeeeeeruki.minecrafttweak.client.voice;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import net.minecraft.network.chat.Component;

import java.io.BufferedInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * VOICEVOX CORE と声を、公式の配布場所（GitHub の Releases）から入れる。利用規約に同意した人だけが使う。
 * 落とす版と SHA-256 はここで決めてあり、違うものが届いたら入れない。
 */
public final class VoxCoreInstaller {
    private static final String CORE_URL = "https://github.com/VOICEVOX/voicevox_core/releases/download/0.17.2/java_packages.zip";
    private static final String CORE_SHA = "97b0cfc1ab7fe8ea2f7737b01e5dd96a2636fed8e487763d2011f4fb7a6aec8f";
    private static final String ORT_URL = "https://github.com/VOICEVOX/onnxruntime-builder/releases/download/voicevox_onnxruntime-1.23.2/voicevox_onnxruntime-";
    private static final String DICT_URL = "https://github.com/r9y9/open_jtalk/releases/download/v1.11.1/open_jtalk_dic_utf_8-1.11.tar.gz";
    private static final String DICT_SHA = "fe6ba0e43542cef98339abdffd903e062008ea170b04e7e2a35da805902f382a";
    private static final String VOICE_URL = "https://github.com/VOICEVOX/voicevox_vvm/releases/download/0.18.0/";
    private static final String TERMS_SHA = "db022372617452de47271983823efaf9d66ef6f18e39fd8fd2064248680e314b";
    private static final Set<String> DICT_FILES = Set.of("COPYING", "char.bin", "left-id.def", "matrix.bin", "pos-id.def",
            "rewrite.def", "right-id.def", "sys.dic", "unk.dic");
    private static final double CORE_MB = 23.5;
    private static final double DICT_MB = 22.6;

    /** ONNX Runtime（声を作る部品）の、OS ごとの配布ファイル。 */
    private record Ort(String name, String sha256, double mb, String file) {
    }

    private static HttpClient http;
    private static volatile boolean running;
    private static volatile boolean cancelled;
    private static volatile boolean deleting;
    private static volatile Component step = Component.empty();
    private static volatile long done;
    private static volatile long total;
    private static volatile Component result;
    private static volatile boolean failed;

    private VoxCoreInstaller() {
    }

    private static Ort ort() {
        String os = System.getProperty("os.name").toLowerCase(Locale.ROOT);
        String arch = System.getProperty("os.arch").toLowerCase(Locale.ROOT);
        boolean x64 = arch.equals("amd64") || arch.equals("x86_64");
        boolean arm = arch.equals("aarch64");
        if (os.startsWith("win")) {
            return x64 ? new Ort("win-x64", "1bf9635d1c0ffd4e7345e0f628cecbabde65782c73c5051d52a52e7edf7ce11c", 5.2, "voicevox_onnxruntime.dll") : null;
        }
        if (os.startsWith("mac")) {
            return x64 ? new Ort("osx-x86_64", "48d86ebd4a588e179c3e7e91741c76b5cf7606b30fd250eee2cf62857e8fca0e", 6.3, "libvoicevox_onnxruntime.dylib")
                    : arm ? new Ort("osx-arm64", "010bdb42fefb4ca73429c0d8d3df2cb20a3b6ca0affebac3c05dc450b9fe338d", 5.4, "libvoicevox_onnxruntime.dylib") : null;
        }
        if (os.startsWith("linux")) {
            return x64 ? new Ort("linux-x64", "0860cfbd5a80201b1bf95cae13ca2db8dc01f32f5674cc8193146047a9212fdb", 7.8, "libvoicevox_onnxruntime.so")
                    : arm ? new Ort("linux-arm64", "02cf370ce89c80b3ca7e0d7ab01f2bda89f9325975957e744e0cb684dd364901", 7.0, "libvoicevox_onnxruntime.so") : null;
        }
        return null;
    }

    static boolean supported() {
        return ort() != null;
    }

    static String ortFile() {
        Ort o = ort();
        return "onnxruntime/" + (o == null ? "unsupported" : o.file());
    }

    // ---------------------------------------------------------------- 画面から見る状態

    static boolean running() {
        return running;
    }

    static Component step() {
        return step;
    }

    /** いまのファイルの進み具合（0〜1。分からなければ -1）。 */
    static double progress() {
        return total <= 0 ? -1 : Math.min(1, done / (double) total);
    }

    static Component result() {
        return result;
    }

    static boolean failed() {
        return failed;
    }

    static boolean deleting() {
        return deleting;
    }

    static void cancel() {
        cancelled = true;
    }

    /** これから落とす量（MB）。 */
    static double downloadMb(List<VoxCore.Voice> voices) {
        double mb = 0;
        for (VoxCore.Voice v : voices) {
            mb += Files.isRegularFile(VoxCore.voiceFile(v)) ? 0 : v.mb();
        }
        Path dir = VoxCore.dir();
        mb += Files.isRegularFile(dir.resolve(VoxCore.CORE_JAR)) ? 0 : CORE_MB;
        mb += Files.isRegularFile(dir.resolve("dict").resolve("sys.dic")) ? 0 : DICT_MB;
        mb += Files.isRegularFile(dir.resolve(ortFile())) || ort() == null ? 0 : ort().mb();
        return mb;
    }

    // ---------------------------------------------------------------- 利用規約

    /** 公式の利用規約の全文（声のモデルとキャラクターごとの規約、声を作る部品の規約）。別のスレッドから呼ぶ。 */
    static String terms() throws IOException, InterruptedException {
        HttpResponse<byte[]> r = http().send(HttpRequest.newBuilder(URI.create(VOICE_URL + "TERMS.txt"))
                .timeout(Duration.ofSeconds(30)).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
        if (r.statusCode() != 200 || !TERMS_SHA.equals(HexFormat.of().formatHex(sha256().digest(r.body())))) {
            throw new IOException("terms " + r.statusCode());
        }
        String ortTerms;
        try (InputStream is = VoxCoreInstaller.class.getResourceAsStream("/assets/minecrafttweak/voicevox_core_ort_terms.txt")) {
            ortTerms = new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
        return new String(r.body(), StandardCharsets.UTF_8) + "\n\n---\n\n" + ortTerms;
    }

    // ---------------------------------------------------------------- 入れる・消す

    static synchronized void install(List<VoxCore.Voice> voices) {
        if (running || ort() == null) {
            return;
        }
        running = true;
        cancelled = false;
        failed = false;
        result = null;
        List<VoxCore.Voice> list = new ArrayList<>(voices);
        Thread t = new Thread(() -> {
            try {
                run(list);
                result = Component.translatable(VoiceReader.software() == 3 ? "minecrafttweak.voice.core.done"
                        : "minecrafttweak.voice.core.done_select");
                VoiceRelay.startBench(); // 担当になれるか、確かめ直す
            } catch (Exception e) {
                failed = true;
                if (cancelled) {
                    result = Component.translatable("minecrafttweak.voice.core.cancelled");
                } else {
                    MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not install VOICEVOX CORE", e);
                    result = Component.translatable("space".equals(e.getMessage()) ? "minecrafttweak.voice.core.no_space"
                            : "hash".equals(e.getMessage()) ? "minecrafttweak.voice.core.bad_file" : "minecrafttweak.voice.core.failed");
                }
            } finally {
                running = false;
            }
        }, "minEcraft twEEk VOICEVOX CORE install");
        t.setDaemon(true);
        t.start();
    }

    private static void run(List<VoxCore.Voice> voices) throws Exception {
        Path dir = VoxCore.dir();
        Files.createDirectories(dir.resolve("voices"));
        // 広げると大きくなる辞書の分も足して、空きを確かめる
        double need = downloadMb(voices) + (Files.isRegularFile(dir.resolve("dict").resolve("sys.dic")) ? 0 : 130);
        if (Files.getFileStore(dir).getUsableSpace() < need * 1024 * 1024) {
            throw new IOException("space");
        }
        Path part = dir.resolve("download.part");
        try {
            if (!Files.isRegularFile(dir.resolve(VoxCore.CORE_JAR))) {
                download(CORE_URL, CORE_SHA, part, Component.literal("VOICEVOX CORE"));
                unzipCore(part, dir.resolve(VoxCore.CORE_JAR));
            }
            Ort ort = ort();
            if (!Files.isRegularFile(dir.resolve(ortFile()))) {
                download(ORT_URL + ort.name() + "-1.23.2.tgz", ort.sha256(), part, Component.literal("VOICEVOX ONNX Runtime"));
                untar(part, dir.resolve("onnxruntime"), true, ort.file());
            }
            if (!Files.isRegularFile(dir.resolve("dict").resolve("sys.dic"))) {
                download(DICT_URL, DICT_SHA, part, Component.translatable("minecrafttweak.voice.core.dict"));
                untar(part, dir.resolve("dict"), false, "sys.dic");
            }
            for (VoxCore.Voice v : voices) {
                Path to = VoxCore.voiceFile(v);
                if (!Files.isRegularFile(to)) {
                    download(VOICE_URL + v.file(), v.sha256(), part, Component.literal(v.names()));
                    Files.move(part, to, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        } finally {
            Files.deleteIfExists(part);
        }
    }

    private static void download(String url, String sha, Path to, Component name) throws Exception {
        step = name;
        done = 0;
        total = 0;
        HttpResponse<InputStream> r = http().send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(60)).GET().build(),
                HttpResponse.BodyHandlers.ofInputStream());
        MessageDigest digest = sha256();
        try (InputStream in = r.body(); OutputStream out = Files.newOutputStream(to)) {
            if (r.statusCode() != 200) {
                throw new IOException("download " + r.statusCode() + " " + url);
            }
            total = r.headers().firstValueAsLong("Content-Length").orElse(0);
            byte[] buf = new byte[65536];
            for (int n = in.read(buf); n >= 0; n = in.read(buf)) {
                if (cancelled) {
                    throw new IOException("cancelled");
                }
                done += n;
                if (done > 200L * 1024 * 1024) {
                    throw new IOException("hash"); // 決めてあるファイルより明らかに大きい
                }
                digest.update(buf, 0, n);
                out.write(buf, 0, n);
            }
        }
        if (!sha.equals(HexFormat.of().formatHex(digest.digest()))) {
            throw new IOException("hash");
        }
    }

    /** java_packages.zip から、PC 用の CORE の jar だけを取り出す。 */
    static void unzipCore(Path zip, Path to) throws IOException {
        try (ZipInputStream z = new ZipInputStream(new BufferedInputStream(Files.newInputStream(zip)))) {
            for (ZipEntry e = z.getNextEntry(); e != null; e = z.getNextEntry()) {
                if (e.getName().endsWith("/" + VoxCore.CORE_JAR)) {
                    save(z, to);
                    return;
                }
            }
        }
        throw new IOException("core jar not found");
    }

    /**
     * .tar.gz から要るファイルだけを取り出す。名前はこちらで決めたものだけを使う（中に書かれた場所には書かない）。
     * library なら ONNX Runtime の本体を last の名前で、そうでなければ辞書のファイルを置く。last は最後に置く
     * （これがあれば「入っている」と見なすので、途中で止まっても壊れたまま使わない）。
     */
    static void untar(Path tgz, Path dir, boolean library, String last) throws IOException {
        Files.createDirectories(dir);
        Path lastPart = dir.resolve(last + ".part");
        boolean found = false;
        try (InputStream in = new BufferedInputStream(new GZIPInputStream(Files.newInputStream(tgz)))) {
            byte[] h = new byte[512];
            while (in.readNBytes(h, 0, 512) == 512 && h[0] != 0) {
                String name = new String(h, 0, 100, StandardCharsets.US_ASCII);
                name = name.substring(0, name.indexOf(0) < 0 ? 100 : name.indexOf(0));
                name = name.substring(name.lastIndexOf('/') + 1);
                long size = Long.parseLong(new String(h, 124, 12, StandardCharsets.US_ASCII).replace('\0', ' ').trim(), 8);
                boolean file = h[156] == '0' || h[156] == 0;
                String to = null;
                if (file && library) {
                    boolean lib = name.contains("voicevox_onnxruntime") && (name.contains(".so") || name.endsWith(".dll") || name.endsWith(".dylib"));
                    to = lib ? last : name.equals("TERMS.txt") || name.equals("third-party-notices.html") ? name : null;
                } else if (file && DICT_FILES.contains(name)) {
                    to = name;
                }
                Limited body = new Limited(in, size);
                if (to != null) {
                    boolean isLast = to.equals(last);
                    found |= isLast;
                    save(body, isLast ? lastPart : dir.resolve(to));
                }
                body.skipNBytes(body.left);
                in.skipNBytes((512 - size % 512) % 512);
            }
        }
        if (!found) {
            throw new IOException(last + " not found");
        }
        Files.move(lastPart, dir.resolve(last), StandardCopyOption.REPLACE_EXISTING);
    }

    /** tar の中の1ファイル分だけを読む。 */
    private static final class Limited extends InputStream {
        private final InputStream in;
        private long left;

        private Limited(InputStream in, long left) {
            this.in = in;
            this.left = left;
        }

        @Override
        public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 0xFF;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (left <= 0) {
                return -1;
            }
            int n = in.read(b, off, (int) Math.min(len, left));
            if (n < 0) {
                throw new EOFException();
            }
            left -= n;
            return n;
        }
    }

    private static void save(InputStream in, Path to) throws IOException {
        Path part = to.resolveSibling(to.getFileName() + ".tmp");
        Files.copy(in, part, StandardCopyOption.REPLACE_EXISTING);
        Files.move(part, to, StandardCopyOption.REPLACE_EXISTING);
    }

    /** 声を1つ消す。 */
    static void delete(VoxCore.Voice v) {
        remove(VoxCore.voiceFile(v));
    }

    /** CORE・部品・辞書・声を全部消す（このmodが作ったフォルダだけ）。 */
    static void deleteAll() {
        remove(VoxCore.dir());
    }

    /** 別のスレッドで消す。Windows では、止めた直後のプロセスがファイルをつかんでいることがあるので、少し待って消し直す。 */
    private static synchronized void remove(Path target) {
        if (running) {
            return;
        }
        running = true;
        deleting = true;
        result = null;
        Thread t = new Thread(() -> {
            try {
                VoxCore.stop();
                IOException last = null;
                for (int i = 0; i < 20 && Files.exists(target); i++) {
                    if (i > 0) {
                        Thread.sleep(250);
                    }
                    last = removeOnce(target);
                }
                failed = Files.exists(target);
                if (failed) {
                    MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not delete VOICEVOX CORE files", last);
                }
                result = Component.translatable(failed ? "minecrafttweak.voice.core.delete_failed" : "minecrafttweak.voice.core.deleted");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                deleting = false;
                running = false;
            }
        }, "minEcraft twEEk VOICEVOX CORE delete");
        t.setDaemon(true);
        t.start();
    }

    /** 消せるものを全部消す。消せないものがあっても、ほかは消す。 */
    private static IOException removeOnce(Path target) {
        IOException last = null;
        try (Stream<Path> s = Files.walk(target)) {
            for (Path p : s.sorted(Comparator.reverseOrder()).toList()) {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException e) {
                    last = last == null || !(e instanceof java.nio.file.DirectoryNotEmptyException) ? e : last;
                }
            }
        } catch (IOException | java.io.UncheckedIOException e) {
            last = e instanceof IOException io ? io : ((java.io.UncheckedIOException) e).getCause();
        }
        return last;
    }

    private static synchronized HttpClient http() {
        if (http == null) {
            http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
                    .followRedirects(HttpClient.Redirect.NORMAL).build();
        }
        return http;
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
