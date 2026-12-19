package com.eeeeeeruki.claudeupdater.paper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The helper process: started while the server runs, it waits until the server has stopped (its jars are no
 * longer in use) and then swaps the plugin jars listed in pending.tsv. Uses nothing but the JDK, because it runs
 * outside the server with only a copy of this jar on the class path.
 *
 * <p>Usage: java -cp helper.jar com.eeeeeeruki.claudeupdater.paper.Apply &lt;server pid&gt; &lt;pending.tsv&gt;
 */
public final class Apply {
    private Apply() {
    }

    /** One swap: delete "remove", then move "from" to "to". */
    public static final class Op {
        public String id;
        public String version;
        public String remove;
        public String from;
        public String to;
    }

    public static void main(String[] args) {
        // Ctrl+C in the server's terminal reaches this process too: keep waiting and do the swap anyway
        for (String sig : new String[]{"INT", "HUP"}) {
            try {
                sun.misc.Signal.handle(new sun.misc.Signal(sig), sun.misc.SignalHandler.SIG_IGN);
            } catch (Throwable ignored) {
            }
        }
        long pid = Long.parseLong(args[0]);
        Path pending = Path.of(args[1]);
        Optional<ProcessHandle> server = ProcessHandle.of(pid);
        if (server.isPresent()) {
            try {
                server.get().onExit().get(); // as long as the server runs
            } catch (Exception e) {
                log("サーバーの終了を待てませんでした: " + e);
                return;
            }
        }
        applyNow(pending);
        restartIfAsked(pending.resolveSibling("restart.txt"));
    }

    /**
     * After an automatic update the plugin writes restart.txt (line 1: the start script, line 2: the server
     * folder): the server is started again here, after the jars were swapped, so it loads the new versions.
     */
    static void restartIfAsked(Path file) {
        if (!Files.isRegularFile(file)) return;
        List<String> lines;
        try {
            lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            Files.deleteIfExists(file); // once only, even if starting fails
        } catch (IOException e) {
            log("restart.txt を読めませんでした: " + e);
            return;
        }
        if (lines.size() < 2) return;
        Path script = Path.of(lines.get(0).trim());
        Path dir = Path.of(lines.get(1).trim());
        if (!Files.isRegularFile(script)) {
            log("起動スクリプトがありません: " + script);
            return;
        }
        boolean win = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win");
        List<String> cmd = new ArrayList<>();
        if (win) {
            // its own console window, like starting the .bat by hand
            cmd.add("cmd");
            cmd.add("/c");
            cmd.add("start");
            cmd.add("Minecraft Server");
            cmd.add("/D");
            cmd.add(dir.toString());
            cmd.add(script.toString());
        } else {
            cmd.add("/bin/sh");
            cmd.add(script.toString());
        }
        try {
            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.directory(dir.toFile());
            if (!win) {
                pb.redirectInput(ProcessBuilder.Redirect.from(new java.io.File("/dev/null")));
                pb.redirectOutput(ProcessBuilder.Redirect.DISCARD); // the server writes logs/latest.log itself
                pb.redirectErrorStream(true);
            }
            pb.start();
            log("サーバーを起動し直しました: " + script);
        } catch (IOException e) {
            log("サーバーを起動し直せませんでした: " + e);
        }
    }

    /** Swaps everything in the list; what cannot be swapped yet stays in the list for the next stop. */
    static void applyNow(Path pending) {
        List<Op> ops = read(pending);
        if (ops.isEmpty()) return;
        List<Op> left = new ArrayList<>();
        for (Op op : ops) {
            if (!swap(op)) left.add(op);
        }
        try {
            write(pending, left);
        } catch (IOException e) {
            log("pending.tsv を書けませんでした: " + e);
        }
    }

    private static boolean swap(Op op) {
        Path from = Path.of(op.from);
        Path to = Path.of(op.to);
        Path remove = op.remove == null || op.remove.isEmpty() ? null : Path.of(op.remove);
        if (!Files.isRegularFile(from)) {
            log(op.id + ": ダウンロードしたファイルがありません（取り消されたか、もう入れ替え済み）");
            return true;
        }
        // Windows can keep the file locked for a moment after the server is gone
        for (int i = 0; i < 30; i++) {
            try {
                if (remove != null && !remove.equals(to)) Files.deleteIfExists(remove);
                Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
                log(op.id + ": " + op.version + " に入れ替えました（" + to.getFileName() + "）");
                return true;
            } catch (IOException e) {
                if (i == 29) {
                    log(op.id + ": 入れ替えられませんでした（次にサーバーを止めたときにもう一度試します）: " + e);
                    return false;
                }
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException ie) {
                    return false;
                }
            }
        }
        return false;
    }

    static List<Op> read(Path file) {
        List<Op> out = new ArrayList<>();
        try {
            if (!Files.isRegularFile(file)) return out;
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                if (line.isBlank()) continue;
                String[] f = line.split("\t", -1);
                if (f.length < 5) continue;
                Op op = new Op();
                op.id = f[0];
                op.version = f[1];
                op.remove = f[2];
                op.from = f[3];
                op.to = f[4];
                out.add(op);
            }
        } catch (IOException e) {
            log("pending.tsv を読めませんでした: " + e);
        }
        return out;
    }

    static void write(Path file, List<Op> ops) throws IOException {
        if (ops.isEmpty()) {
            Files.deleteIfExists(file);
            return;
        }
        Files.createDirectories(file.getParent());
        StringBuilder sb = new StringBuilder();
        for (Op op : ops) {
            sb.append(op.id).append('\t').append(op.version).append('\t').append(op.remove == null ? "" : op.remove)
                    .append('\t').append(op.from).append('\t').append(op.to).append('\n');
        }
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(tmp, sb.toString(), StandardCharsets.UTF_8);
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
    }

    private static void log(String s) {
        System.out.println(LocalDateTime.now().withNano(0) + " " + s);
    }
}
