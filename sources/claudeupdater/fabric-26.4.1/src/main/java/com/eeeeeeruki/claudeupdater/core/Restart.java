package com.eeeeeeruki.claudeupdater.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Starts the game again after the swap ("適用して再起動").
 *
 * <p>The game works out how to start itself and writes it to restart.txt (UTF-8: the folder to start in on the
 * first line, then one argument per line). The helper process reads it after the swap and runs it. A file is used
 * instead of command-line arguments so that non-ASCII paths (e.g. a Japanese instance name) never pass through
 * the Windows code page.
 *
 * <p>Like {@link Apply}, this class also runs in the helper process, so it may use nothing but the JDK.
 */
public final class Restart {
    private Restart() {
    }

    public record Plan(Path dir, List<String> command, String how) {
    }

    /** How to start this game again, or empty when it cannot be worked out. Runs inside the game. */
    public static Optional<Plan> plan(Path gameDir) {
        Optional<Plan> p = viaLauncher(gameDir);
        if (p.isPresent()) return p;
        return sameCommand(gameDir);
    }

    /**
     * Prism Launcher / MultiMC / PolyMC: the launcher puts INST_ID in the game's environment, and
     * "launcher --launch id" starts the instance again (handing over to a launcher that is already open).
     * Works on Windows, Linux (installed, portable, AppImage, Flatpak) and macOS.
     */
    private static Optional<Plan> viaLauncher(Path gameDir) {
        String id = System.getenv("INST_ID");
        if (id == null || id.trim().isEmpty()) return Optional.empty();
        Path exe = findLauncher();
        if (exe == null) return Optional.empty();
        String flag = exe.getFileName().toString().toLowerCase(Locale.ROOT).startsWith("multimc") ? "-l" : "--launch";
        Path dir = exe.getParent() != null ? exe.getParent() : gameDir;
        List<String> cmd = new ArrayList<>();
        cmd.add(exe.toString());
        cmd.add(flag);
        cmd.add(id);
        return Optional.of(new Plan(dir, cmd, "launcher"));
    }

    private static final String OS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
    private static final boolean WINDOWS = OS.contains("win");
    private static final boolean MAC = OS.contains("mac") || OS.contains("darwin");

    /** The launcher program that started this game, or null. */
    static Path findLauncher() {
        // Linux AppImage: the program seen from here lives in a temporary mount, so start the AppImage file itself
        String appImage = System.getenv("APPIMAGE");
        if (!WINDOWS && !MAC && appImage != null && isLauncherName(Paths.get(appImage)) && Files.isRegularFile(Paths.get(appImage)))
            return Paths.get(appImage);

        // the parent process (newer versions of the game; the Java 8 versions cannot see it)
        String parentCmd = Sys.parentCommand().orElse(null);
        if (parentCmd != null) {
            Path p = Paths.get(parentCmd);
            if (isLauncherName(p) && Files.isRegularFile(p)) return p;
        }

        List<Path> candidates = new ArrayList<>();
        // portable installs keep the launcher next to the instances folder (INST_DIR = <root>/instances/<id>)
        String instDir = System.getenv("INST_DIR");
        Path root = null;
        if (instDir != null && Paths.get(instDir).getParent() != null) root = Paths.get(instDir).getParent().getParent();
        if (root != null) {
            for (String n : new String[]{"prismlauncher.exe", "PrismLauncher.exe", "MultiMC.exe", "polymc.exe", "PolyMC.exe",
                    "prismlauncher", "PrismLauncher", "MultiMC", "polymc", "PolyMC",
                    "bin/prismlauncher", "bin/MultiMC", "bin/polymc"}) {
                candidates.add(root.resolve(n));
            }
        }
        String home = System.getProperty("user.home", "");
        if (WINDOWS) {
            String local = System.getenv("LOCALAPPDATA");
            if (local != null) candidates.add(Paths.get(local, "Programs", "PrismLauncher", "prismlauncher.exe"));
            String pf = System.getenv("ProgramFiles");
            if (pf != null) candidates.add(Paths.get(pf, "PrismLauncher", "prismlauncher.exe"));
        } else if (MAC) {
            for (String base : new String[]{"/Applications", home + "/Applications"}) {
                candidates.add(Paths.get(base, "Prism Launcher.app", "Contents", "MacOS", "prismlauncher"));
                candidates.add(Paths.get(base, "PrismLauncher.app", "Contents", "MacOS", "prismlauncher"));
                candidates.add(Paths.get(base, "MultiMC.app", "Contents", "MacOS", "MultiMC"));
                candidates.add(Paths.get(base, "PolyMC.app", "Contents", "MacOS", "polymc"));
            }
        } else {
            // Flatpak: the game runs inside the launcher's sandbox, where the launcher is /app/bin/prismlauncher
            if (System.getenv("FLATPAK_ID") != null) candidates.add(Paths.get("/app/bin/prismlauncher"));
            String path = System.getenv("PATH");
            if (path != null) {
                for (String d : path.split(":")) {
                    if (d.isEmpty()) continue;
                    candidates.add(Paths.get(d, "prismlauncher"));
                    candidates.add(Paths.get(d, "polymc"));
                    candidates.add(Paths.get(d, "multimc"));
                }
            }
            for (String d : new String[]{"/usr/bin", "/usr/local/bin", home + "/.local/bin", "/opt/prismlauncher", "/opt/multimc"}) {
                candidates.add(Paths.get(d, "prismlauncher"));
                candidates.add(Paths.get(d, "MultiMC"));
            }
        }
        for (Path c : candidates) {
            try {
                if (Files.isRegularFile(c) && (WINDOWS || Files.isExecutable(c))) return c;
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    private static boolean isLauncherName(Path exe) {
        Path f = exe.getFileName();
        if (f == null) return false;
        String n = f.toString().toLowerCase(Locale.ROOT);
        return n.startsWith("prismlauncher") || n.startsWith("prism launcher")
                || n.startsWith("multimc") || n.startsWith("polymc");
    }

    /** Any other launcher: run the same Java command again, when the OS tells us what it was. */
    private static Optional<Plan> sameCommand(Path gameDir) {
        Optional<List<String>> line = Sys.commandLine();
        if (!line.isPresent()) return Optional.empty();
        List<String> c = new ArrayList<>(line.get());
        Path dir = Paths.get(System.getProperty("user.dir", gameDir.toString()));
        return Optional.of(new Plan(dir, c, "command"));
    }

    public static void write(Path file, Plan plan) throws IOException {
        List<String> lines = new ArrayList<>();
        lines.add(plan.dir().toString());
        lines.addAll(plan.command());
        Files.createDirectories(file.getParent());
        Files.write(file, lines, StandardCharsets.UTF_8);
    }

    /** Runs the plan in restart.txt, if there is one. Runs in the helper process after the swap. */
    static void runIfRequested(Path file) {
        if (!Files.isRegularFile(file)) return;
        List<String> lines;
        try {
            lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            Files.deleteIfExists(file);
        } catch (IOException e) {
            log("restart.txt を読めませんでした: " + e);
            return;
        }
        if (lines.size() < 2) return;
        try {
            Thread.sleep(2000); // let the launcher notice that the game has closed
            ProcessBuilder pb = new ProcessBuilder(lines.subList(1, lines.size()));
            pb.directory(Paths.get(lines.get(0)).toFile());
            pb.redirectErrorStream(true);
            pb.redirectOutput(new java.io.File(System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win") ? "NUL" : "/dev/null")); // Redirect.DISCARD is Java 9+
            pb.start();
            log("ゲームをもう一度起動しました: " + lines.get(1));
        } catch (Exception e) {
            log("ゲームをもう一度起動できませんでした: " + e);
        }
    }

    private static void log(String s) {
        System.out.println(LocalDateTime.now().withNano(0) + " " + s);
    }
}
