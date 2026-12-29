//#file-if VOICE
package com.eeeeeeruki.minecrafttweak.client.voice;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * VOICEVOX 以外の読み上げ（自分のPCだけ。みんなには中継しない）。
 * - 棒読みちゃん: 「アプリケーション連携」の TCP に文を送る。声は棒読みちゃんが鳴らす。
 * - Open JTalk: open_jtalk（コマンドのプログラム）で WAV を作る。鳴らすのは VoiceReader。
 */
final class LocalSpeech {
    /** /voicevox voice で決めた声の番号の置き場所（VOICEVOX の番号と重ならないようにする）。 */
    static final int BOUYOMI_BASE = 2_000_000_000;
    static final int JTALK_BASE = 2_100_000_000;
    static final String[] BOUYOMI_VOICES = {"女性1", "女性2", "男性1", "男性2", "中性", "ロボット", "機械1", "機械2"};

    /** open_jtalk は1行 1023 バイトまでしか読めないので、余裕を見て分ける。 */
    private static final int MAX_BYTES = 600;

    /** Open JTalk に要るものが見つからないとき。what は exe / dic / voice。 */
    static final class MissingException extends IOException {
        final String what;

        MissingException(String what) {
            super("open_jtalk: " + what + " not found");
            this.what = what;
        }
    }

    private record JTalk(Path exe, Path dic, Charset charset, List<Path> voices) {
    }

    private static String foundFor;
    private static JTalk found;

    private LocalSpeech() {
    }

    // ---------------------------------------------------------------- 棒読みちゃん

    /** 棒読みちゃんに文を送る。voice は 0 が棒読みちゃんの設定、1〜8 が声。volume は -1 が棒読みちゃんの設定、0〜100。 */
    static void bouyomi(String host, int port, String text, int voice, int volume) throws IOException {
        byte[] message = text.getBytes(StandardCharsets.UTF_8);
        ByteBuffer b = ByteBuffer.allocate(15 + message.length).order(ByteOrder.LITTLE_ENDIAN);
        b.putShort((short) 1); // 読み上げ
        b.putShort((short) -1).putShort((short) -1); // 速さと高さは棒読みちゃんの設定
        b.putShort((short) volume).putShort((short) voice);
        b.put((byte) 0); // UTF-8
        b.putInt(message.length).put(message);
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), 3000);
            socket.getOutputStream().write(b.array());
            socket.getOutputStream().flush();
        }
    }

    // ---------------------------------------------------------------- Open JTalk

    /** 使える声（.htsvoice）の名前。見つからなければ例外。 */
    static List<String> jtalkVoices(String setting) throws IOException {
        List<String> names = new ArrayList<>();
        for (Path p : find(setting).voices()) {
            String n = p.getFileName().toString();
            names.add(n.substring(0, n.length() - ".htsvoice".length()));
        }
        return names;
    }

    /** Open JTalk で WAV を作る。読めるものがない文なら null。voice は 0 から（多すぎれば最初に戻る）。 */
    static byte[] jtalk(String setting, String text, int voice, double speed) throws IOException, InterruptedException {
        JTalk j = find(setting);
        Path model = j.voices().get(Math.floorMod(voice, j.voices().size()));
        List<byte[]> wavs = new ArrayList<>();
        for (byte[] line : lines(text, j.charset())) {
            byte[] wav = runJTalk(j, model, line, speed);
            if (wav.length > 44) {
                wavs.add(wav);
            }
        }
        return wavs.isEmpty() ? null : wavs.size() == 1 ? wavs.get(0) : join(wavs);
    }

    private static byte[] runJTalk(JTalk j, Path model, byte[] line, double speed) throws IOException, InterruptedException {
        Path in = Files.createTempFile("twEEk-voice", ".txt");
        Path out = Files.createTempFile("twEEk-voice", ".wav");
        try {
            Files.write(in, line);
            Process p = new ProcessBuilder(j.exe().toString(), "-x", j.dic().toString(), "-m", model.toString(),
                    "-r", String.format(Locale.ROOT, "%.2f", speed), "-ow", out.toString(), in.toString())
                    .directory(j.exe().getParent().toFile())
                    .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            p.getOutputStream().close();
            try {
                if (!p.waitFor(30, TimeUnit.SECONDS)) {
                    throw new IOException("open_jtalk timed out");
                }
            } finally {
                p.destroyForcibly();
            }
            if (p.exitValue() != 0) {
                throw new IOException("open_jtalk exit " + p.exitValue());
            }
            return Files.readAllBytes(out);
        } finally {
            Files.deleteIfExists(in);
            Files.deleteIfExists(out);
        }
    }

    /** 辞書の文字コードにして、長い文は句読点などで分ける。その文字コードにない文字（絵文字など）は捨てる。 */
    static List<byte[]> lines(String text, Charset charset) {
        CharsetEncoder encoder = charset.newEncoder();
        List<byte[]> all = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        int bytes = 0;
        boolean readable = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isSurrogate(c) || Character.isISOControl(c)) {
                c = ' ';
            }
            c = c == ' ' ? '\u3000' : c > ' ' && c <= '~' ? (char) (c - '!' + '\uff01') : c; // 半角は全角にする
            if (!encoder.canEncode(c)) {
                continue;
            }
            line.append(c);
            bytes += 3;
            readable |= Character.isLetterOrDigit(c);
            boolean stop = "。、！？　".indexOf(c) >= 0;
            if (bytes >= MAX_BYTES || stop && bytes >= MAX_BYTES / 2) {
                if (readable) {
                    all.add((line + "\n").getBytes(charset));
                }
                line.setLength(0);
                bytes = 0;
                readable = false;
            }
        }
        if (readable) {
            all.add((line + "\n").getBytes(charset));
        }
        return all;
    }

    private static byte[] join(List<byte[]> wavs) throws IOException {
        ByteArrayOutputStream pcm = new ByteArrayOutputStream();
        AudioFormat format = null;
        for (byte[] wav : wavs) {
            try (AudioInputStream in = AudioSystem.getAudioInputStream(new ByteArrayInputStream(wav))) {
                format = in.getFormat();
                in.transferTo(pcm);
            } catch (javax.sound.sampled.UnsupportedAudioFileException e) {
                throw new IOException(e);
            }
        }
        byte[] data = pcm.toByteArray();
        ByteArrayOutputStream out = new ByteArrayOutputStream(data.length + 44);
        AudioSystem.write(new AudioInputStream(new ByteArrayInputStream(data), format, data.length / format.getFrameSize()),
                AudioFileFormat.Type.WAVE, out);
        return out.toByteArray();
    }

    /** 設定の場所（open_jtalk のファイルか、そのフォルダ）から、プログラム・辞書・声を探す。 */
    private static synchronized JTalk find(String setting) throws IOException {
        String key = setting.trim();
        if (key.length() > 1 && key.startsWith("\"") && key.endsWith("\"")) {
            key = key.substring(1, key.length() - 1);
        }
        if (key.equals(foundFor) && found != null && Files.isRegularFile(found.exe())) {
            return found;
        }
        found = null;
        if (key.isEmpty()) {
            throw new MissingException("exe");
        }
        Path given;
        try {
            given = Path.of(key).toAbsolutePath();
        } catch (java.nio.file.InvalidPathException e) {
            throw new MissingException("exe");
        }
        Path exe = null;
        if (Files.isRegularFile(given)) {
            exe = given;
        } else if (Files.isDirectory(given)) {
            exe = search(given, n -> n.equals("open_jtalk.exe") || n.equals("open_jtalk")).stream().findFirst().orElse(null);
        }
        if (exe == null) {
            throw new MissingException("exe");
        }
        // 近い場所から順に探す: 設定のフォルダ、プログラムのフォルダ、その上のフォルダ、Linux・Mac の決まった場所
        List<Path> places = new ArrayList<>();
        if (Files.isDirectory(given)) {
            places.add(given);
        }
        Path dir = exe.getParent();
        boolean system = dir.startsWith("/usr") || dir.startsWith("/bin") || dir.startsWith("/opt/homebrew");
        if (!system) {
            places.add(dir);
            if (dir.getParent() != null && dir.getParent().getParent() != null) {
                places.add(dir.getParent());
            }
        }
        if (File.separatorChar == '/') {
            for (String p : new String[]{"/var/lib/mecab/dic", "/usr/share/hts-voice", "/usr/local/opt/open-jtalk", "/opt/homebrew/opt/open-jtalk"}) {
                places.add(Path.of(p));
            }
        }
        Path sysDic = null;
        List<Path> voices = List.of();
        for (Path place : places) {
            if (sysDic == null) {
                sysDic = search(place, n -> n.equals("sys.dic")).stream().findFirst().orElse(null);
            }
            if (voices.isEmpty()) {
                voices = search(place, n -> n.endsWith(".htsvoice"));
            }
        }
        if (sysDic == null) {
            throw new MissingException("dic");
        }
        if (voices.isEmpty()) {
            throw new MissingException("voice");
        }
        found = new JTalk(exe, sysDic.getParent(), dictionaryCharset(sysDic), voices);
        foundFor = key;
        return found;
    }

    private static List<Path> search(Path root, java.util.function.Predicate<String> name) {
        if (!Files.isDirectory(root)) {
            return List.of();
        }
        List<Path> hits = new ArrayList<>();
        try {
            Files.walkFileTree(root, java.util.EnumSet.of(java.nio.file.FileVisitOption.FOLLOW_LINKS), 5,
                    new java.nio.file.SimpleFileVisitor<>() {
                        private int seen;

                        @Override
                        public java.nio.file.FileVisitResult visitFile(Path f, java.nio.file.attribute.BasicFileAttributes a) {
                            if (a.isRegularFile() && name.test(f.getFileName().toString().toLowerCase(Locale.ROOT))) {
                                hits.add(f);
                            }
                            // 大きなフォルダを指定されても、いつまでも探さない
                            return ++seen > 20_000 ? java.nio.file.FileVisitResult.TERMINATE : java.nio.file.FileVisitResult.CONTINUE;
                        }

                        @Override
                        public java.nio.file.FileVisitResult visitFileFailed(Path f, IOException e) {
                            return java.nio.file.FileVisitResult.CONTINUE; // 開けない場所は飛ばす
                        }
                    });
        } catch (IOException e) {
            // 途中まで見つかった分だけ使う
        }
        hits.sort(Comparator.comparing((Path p) -> p.getFileName().toString().toLowerCase(Locale.ROOT))
                .thenComparing(Path::toString));
        return hits;
    }

    /** 辞書（sys.dic）の頭に書いてある文字コード。Windows 用に配られているものは Shift_JIS と UTF-8 の両方がある。 */
    static Charset dictionaryCharset(Path sysDic) {
        try (DataInputStream in = new DataInputStream(Files.newInputStream(sysDic))) {
            byte[] head = new byte[72];
            in.readFully(head);
            int end = 40;
            while (end < 72 && head[end] != 0) {
                end++;
            }
            String n = new String(head, 40, end - 40, StandardCharsets.US_ASCII).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
            if (n.contains("utf8")) {
                return StandardCharsets.UTF_8;
            }
            if (n.contains("euc")) {
                return Charset.forName("EUC-JP");
            }
            if (n.contains("jis") || n.contains("932") || n.contains("31j")) {
                return Charset.forName("windows-31j");
            }
        } catch (IOException | IllegalArgumentException e) {
            // 読めなければ、下の決まりにする
        }
        return File.separatorChar == '\\' ? Charset.forName("windows-31j") : StandardCharsets.UTF_8;
    }
}
