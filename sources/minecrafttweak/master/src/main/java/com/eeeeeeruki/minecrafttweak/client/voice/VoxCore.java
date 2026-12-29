//#file-if VOICE
package com.eeeeeeruki.minecrafttweak.client.voice;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.feature.client.VoiceReadingFeature;
import net.minecraft.client.Minecraft;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * VOICEVOX CORE で読み上げる（VOICEVOX を起動しなくてよい）。
 * jar には入れず、入れると決めた人だけが {@link VoxCoreInstaller} で公式の配布場所から入れる。
 * 声は別のプロセス（{@link VoxCoreProcess}）で作る。しばらく読むものがなければ、そのプロセスは閉じる。
 */
public final class VoxCore {
    static final String CORE_JAR = "voicevoxcore-0.17.2.jar";
    private static final long IDLE_MS = 10 * 60_000L;

    /** 声のファイル1つ。speakers は キャラクター → (スタイル → 番号)。 */
    public record Voice(String file, String sha256, double mb, Map<String, Map<String, Integer>> speakers) {
        String names() {
            return String.join("・", speakers.keySet());
        }
    }

    static final class MissingException extends IOException {
        MissingException() {
            super("VOICEVOX CORE is not installed");
        }
    }

    private static final Object CATALOG_LOCK = new Object();
    private static volatile List<Voice> catalog;
    private static volatile Process process;
    private static DataOutputStream out;
    private static DataInputStream in;
    private static String processVoices = "";
    private static volatile long lastUse;
    private static volatile long request;
    private static volatile boolean closing;

    private VoxCore() {
    }

    // ---------------------------------------------------------------- 入っているもの

    static Path dir() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve(MinecraftTweak.MODID).resolve("voicevox_core");
    }

    static Path voiceFile(Voice v) {
        return dir().resolve("voices").resolve(v.file());
    }

    /** 声を作っている間（synthesize が VoxCore を占有している間）も、画面が待たされないように別の鍵を使う。 */
    static List<Voice> catalog() {
        List<Voice> ready = catalog;
        if (ready != null) {
            return ready;
        }
        synchronized (CATALOG_LOCK) {
            if (catalog == null) {
                catalog = readCatalog();
            }
            return catalog;
        }
    }

    private static List<Voice> readCatalog() {
        List<Voice> all = new ArrayList<>();
        try (InputStream is = VoxCore.class.getResourceAsStream("/assets/minecrafttweak/voicevox_core_voices.txt");
             BufferedReader r = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            for (String line = r.readLine(); line != null; line = r.readLine()) {
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                String[] c = line.split("\\|", 4);
                Map<String, Map<String, Integer>> speakers = new LinkedHashMap<>();
                for (String sp : c[3].split(";")) {
                    int colon = sp.indexOf(':');
                    Map<String, Integer> styles = new LinkedHashMap<>();
                    for (String st : sp.substring(colon + 1).split(",")) {
                        int eq = st.lastIndexOf('=');
                        styles.put(st.substring(0, eq), Integer.parseInt(st.substring(eq + 1)));
                    }
                    speakers.put(sp.substring(0, colon), styles);
                }
                all.add(new Voice(c[0], c[1], Double.parseDouble(c[2]), speakers));
            }
        } catch (IOException | RuntimeException e) {
            MinecraftTweak.LOGGER.error("minEcraft twEEk: could not read the VOICEVOX voice list", e);
        }
        return List.copyOf(all);
    }

    static boolean partsInstalled() {
        return Files.isRegularFile(dir().resolve(CORE_JAR)) && Files.isRegularFile(dir().resolve(VoxCoreInstaller.ortFile()))
                && Files.isRegularFile(dir().resolve("dict").resolve("sys.dic"));
    }

    static List<Voice> installedVoices() {
        return catalog().stream().filter(v -> Files.isRegularFile(voiceFile(v))).collect(Collectors.toList());
    }

    /** 入っている声の一覧（/voicevox list など）。同じキャラクターが別のファイルにもいれば、まとめる。 */
    static Map<String, Map<String, Integer>> installedSpeakers() {
        Map<String, Map<String, Integer>> all = new LinkedHashMap<>();
        if (partsInstalled()) {
            for (Voice v : installedVoices()) {
                v.speakers().forEach((name, styles) -> all.computeIfAbsent(name, k -> new LinkedHashMap<>()).putAll(styles));
            }
        }
        return all;
    }

    /** 入っていない声の番号のときに、代わりに使う声。 */
    private static int usable(int speaker, List<Voice> voices) {
        List<Integer> first = new ArrayList<>();
        for (Voice v : voices) {
            for (Map<String, Integer> styles : v.speakers().values()) {
                if (styles.containsValue(speaker)) {
                    return speaker;
                }
                first.add(styles.values().iterator().next());
            }
        }
        // 自分の声の設定はいちばん上のキャラクター、ほかの人は番号で振り分ける
        return first.get(speaker == VoiceReadingFeature.INSTANCE.speaker.get() ? 0 : Math.floorMod(speaker, first.size()));
    }

    // ---------------------------------------------------------------- 声を作る

    static synchronized byte[] synthesize(String text, int speaker, int speedPercent) throws IOException {
        List<Voice> voices = installedVoices();
        if (voices.isEmpty() || !partsInstalled()) {
            throw new MissingException();
        }
        ensureProcess(voices);
        long mine = ++request;
        Process p = process;
        // 返事がないまま固まったら、プロセスを閉じて次からやり直す
        CompletableFuture.delayedExecutor(60, TimeUnit.SECONDS).execute(() -> {
            if (request == mine && p.isAlive()) {
                p.destroyForcibly();
            }
        });
        try {
            byte[] raw = text.getBytes(StandardCharsets.UTF_8);
            out.writeInt(usable(speaker, voices));
            out.writeInt(speedPercent);
            out.writeInt(raw.length);
            out.write(raw);
            out.flush();
            int state = in.readByte();
            byte[] answer = new byte[in.readInt()];
            in.readFully(answer);
            if (state != 0) {
                String reason = new String(answer, StandardCharsets.UTF_8);
                if (reason.contains("AnalyzeTextException")) {
                    return silence(); // 「！？」だけなど、読めるものがない文
                }
                throw new IllegalStateException("VOICEVOX CORE: " + reason);
            }
            return answer;
        } catch (IOException e) {
            if (process != p) {
                return silence(); // 機能をオフにした・削除したなど、こちらから止めた（失敗ではない）
            }
            stop();
            throw new IOException("VOICEVOX CORE stopped (see " + dir().resolve("log.txt") + ")", e);
        } finally {
            request++;
            lastUse = System.currentTimeMillis();
            closeWhenIdle();
        }
    }

    private static void ensureProcess(List<Voice> voices) throws IOException {
        String now = voices.stream().map(Voice::file).collect(Collectors.joining(","));
        if (process != null && process.isAlive() && now.equals(processVoices)) {
            return;
        }
        stop();
        Path dir = dir();
        // 声を作るプログラム（このmodの VoxCoreProcess だけ）を取り出す
        String cls = VoxCoreProcess.class.getName().replace('.', '/') + ".class";
        Path target = dir.resolve("helper").resolve(cls);
        Files.createDirectories(target.getParent());
        try (InputStream is = VoxCore.class.getResourceAsStream("/" + cls)) {
            if (is == null) {
                throw new IOException("helper class not found");
            }
            Files.copy(is, target, StandardCopyOption.REPLACE_EXISTING);
        }
        // CORE は DLL を一時フォルダに取り出す。ゲームを2つ起動してもぶつからないように、毎回別のフォルダにする
        Path temps = dir.resolve("tmp");
        cleanTemps(temps);
        Files.createDirectories(temps);
        Path temp = Files.createTempDirectory(temps, "p");

        boolean win = File.separatorChar == '\\';
        Path bin = Path.of(System.getProperty("java.home"), "bin");
        Path java = bin.resolve(win ? "javaw.exe" : "java");
        if (win && !Files.isRegularFile(java)) {
            java = bin.resolve("java.exe");
        }
        // ゲームのフォルダに日本語があっても動くように、作業フォルダからの相対の場所で渡す
        List<String> command = new ArrayList<>(List.of(java.toString(), "-Xmx256m", "-XX:+UseSerialGC",
                "-Djava.io.tmpdir=tmp/" + temp.getFileName(), "-cp", "helper" + File.pathSeparator + CORE_JAR,
                VoxCoreProcess.class.getName(), VoxCoreInstaller.ortFile(), "dict",
                String.valueOf(Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 2)))));
        for (Voice v : voices) {
            command.add(v.speakers().values().stream().flatMap(m -> m.values().stream()).map(String::valueOf)
                    .collect(Collectors.joining(",")) + "=voices/" + v.file());
        }
        ProcessBuilder pb = new ProcessBuilder(command).directory(dir.toFile())
                .redirectError(dir.resolve("log.txt").toFile());
        pb.environment().put("RUST_LOG", "error");
        Process p = pb.start();
        process = p;
        if (!closing) {
            closing = true;
            Runtime.getRuntime().addShutdownHook(new Thread(VoxCore::stop, "minEcraft twEEk VOICEVOX CORE stop"));
        }
        out = new DataOutputStream(new BufferedOutputStream(p.getOutputStream()));
        in = new DataInputStream(new BufferedInputStream(p.getInputStream()));
        CompletableFuture<Integer> hello = CompletableFuture.supplyAsync(() -> {
            try {
                return p.getInputStream().read();
            } catch (IOException e) {
                return -1;
            }
        });
        int first;
        try {
            first = hello.get(60, TimeUnit.SECONDS);
        } catch (Exception e) {
            first = -1;
        }
        if (first != 'R') {
            stop();
            throw new IOException("VOICEVOX CORE did not start (see " + dir.resolve("log.txt") + ")");
        }
        processVoices = now;
        MinecraftTweak.LOGGER.info("[twEEk] voice reading: VOICEVOX CORE started ({} voice files)", voices.size());
    }

    private static void closeWhenIdle() {
        Process p = process;
        CompletableFuture.delayedExecutor(IDLE_MS + 1000, TimeUnit.MILLISECONDS).execute(() -> {
            if (p != null && p == process && System.currentTimeMillis() - lastUse >= IDLE_MS) {
                stop();
            }
        });
    }

    static void stop() {
        Process p = process;
        process = null;
        if (p != null && p.isAlive()) {
            p.destroyForcibly();
            try {
                p.waitFor(3, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private static void cleanTemps(Path temps) {
        if (!Files.isDirectory(temps)) {
            return;
        }
        try (Stream<Path> s = Files.walk(temps)) {
            s.sorted(Comparator.reverseOrder()).forEach(f -> {
                try {
                    Files.deleteIfExists(f);
                } catch (IOException ignored) {
                    // もう1つのゲームが使っている分は残す
                }
            });
        } catch (IOException | java.io.UncheckedIOException ignored) {
            // 次のときにまた片付ける
        }
    }

    /** 0.1秒の無音（24kHz・16bit・モノラル）。 */
    private static byte[] silence() {
        int data = 4800;
        ByteBuffer b = ByteBuffer.allocate(44 + data).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + data).put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII));
        b.putInt(16).putShort((short) 1).putShort((short) 1).putInt(24000).putInt(48000).putShort((short) 2).putShort((short) 16);
        b.put("data".getBytes(StandardCharsets.US_ASCII)).putInt(data);
        return b.array();
    }
}
