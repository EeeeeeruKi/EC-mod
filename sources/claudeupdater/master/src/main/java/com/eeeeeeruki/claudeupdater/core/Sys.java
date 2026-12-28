package com.eeeeeeruki.claudeupdater.core;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * What the updater needs from the operating system: the game's process, its Java command, and waiting for it to
 * exit. Java 9+ has ProcessHandle for all of this; the Java 8 versions of the game (1.12.2, 1.16.5) do not, so
 * there the game holds a lock on a file while it runs and the helper waits until it can take that lock.
 *
 * <p>Like {@link Apply}, this class also runs in the helper process, so it may use nothing but the JDK.
 */
public final class Sys {
    private Sys() {
    }

    /** Held for as long as the game runs (Java 8 versions only). */
    private static FileChannel lockChannel;
    private static FileLock lock;

    public static long pid() {
//#if DOWNGRADE
        String name = java.lang.management.ManagementFactory.getRuntimeMXBean().getName(); // "1234@host"
        try {
            return Long.parseLong(name.substring(0, name.indexOf('@')));
        } catch (Exception e) {
            return -1;
        }
//#else
        return ProcessHandle.current().pid();
//#endif
    }

    /** The java (javaw on Windows, so no console window opens) that runs this game. */
    public static String javaExecutable() {
        boolean win = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
//#if not DOWNGRADE
        String cmd = ProcessHandle.current().info().command().orElse(null);
        if (cmd != null) {
            Path p = Paths.get(cmd);
            String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
            if (n.equals("java.exe")) {
                Path w = p.resolveSibling("javaw.exe");
                if (Files.isRegularFile(w)) return w.toString();
            }
            if (n.startsWith("java")) return cmd;
        }
//#endif
        return Paths.get(System.getProperty("java.home"), "bin", win ? "javaw.exe" : "java").toString();
    }

    /** The program that started the game (the launcher), when the OS tells us. */
    public static Optional<String> parentCommand() {
//#if DOWNGRADE
        return Optional.empty();
//#else
        Optional<ProcessHandle> parent = ProcessHandle.current().parent();
        if (!parent.isPresent()) return Optional.empty();
        return parent.get().info().command();
//#endif
    }

    /** This game's own command line (program first), when the OS tells us. */
    public static Optional<List<String>> commandLine() {
//#if DOWNGRADE
        return Optional.empty();
//#else
        ProcessHandle.Info info = ProcessHandle.current().info();
        Optional<String> cmd = info.command();
        Optional<String[]> args = info.arguments();
        if (!cmd.isPresent() || !args.isPresent() || args.get().length == 0) return Optional.empty();
        List<String> c = new ArrayList<>();
        c.add(cmd.get());
        for (String a : args.get()) c.add(a);
        return Optional.of(c);
//#endif
    }

    /** Called in the game at startup: on Java 8, take the lock the helper waits on. */
    public static void holdGameLock(Path lockFile) {
//#if DOWNGRADE
        try {
            Files.createDirectories(lockFile.getParent());
            lockChannel = new RandomAccessFile(lockFile.toFile(), "rw").getChannel();
            lock = lockChannel.tryLock();
        } catch (Exception e) {
            Log.warn(Lang.t("ロックファイルを作れませんでした: ", "Could not create the lock file: ") + e);
        }
//#endif
    }

    /** Helper process: waits until the game has exited. Returns false when it cannot tell. */
    public static boolean waitForExit(long pid, Path lockFile) {
//#if DOWNGRADE
        if (!Files.isRegularFile(lockFile)) return true;
        try (FileChannel ch = new RandomAccessFile(lockFile.toFile(), "rw").getChannel()) {
            while (true) {
                try {
                    FileLock l = ch.tryLock();
                    if (l != null) {
                        l.release();
                        return true;
                    }
                } catch (java.nio.channels.OverlappingFileLockException | IOException ignored) {
                }
                Thread.sleep(500);
            }
        } catch (Exception e) {
            return false;
        }
//#else
        Optional<ProcessHandle> game = ProcessHandle.of(pid);
        if (!game.isPresent()) return true;
        try {
            game.get().onExit().get(); // started while the game runs, so wait as long as it takes
            return true;
        } catch (Exception e) {
            return false;
        }
//#endif
    }
}
