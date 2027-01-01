package com.eeeeeeruki.minecrafttweak.core;

import java.io.File;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * 保存したファイルを Windows Defender（MpCmdRun.exe）に調べてもらう。Windows だけ。
 * 調べられなかったときは「未チェック」にする。問題が見つからなくても、安全だとは言えない。
 * 時間がかかるので、別のスレッドから呼ぶ。
 */
public final class VirusScan {
    public enum Result { CLEAN, DETECTED, REMOVED, UNCHECKED }

    private VirusScan() {
    }

    public static Result scan(File file) {
        File temp = null;
        try {
            if (!file.exists()) {
                return Result.REMOVED; // 保存した直後に、ウイルス対策ソフトが消した
            }
            File tool = tool();
            if (tool == null) {
                return Result.UNCHECKED;
            }
            temp = File.createTempFile("minecrafttweak-scan", ".txt");
            Process p = new ProcessBuilder(tool.getPath(), "-Scan", "-ScanType", "3", "-File", file.getAbsolutePath())
                    .redirectErrorStream(true).redirectOutput(temp).start();
            // 大きいファイルは時間がかかるので、10MB ごとに1秒足す（4GB で約8分）
            if (!p.waitFor(90 + file.length() / (10L * 1024 * 1024), TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return Result.UNCHECKED;
            }
            String out = new String(Files.readAllBytes(temp.toPath()), Charset.defaultCharset());
            return judge(p.exitValue(), out, file.exists());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Result.UNCHECKED;
        } catch (Exception e) {
            return Result.UNCHECKED;
        } finally {
            if (temp != null && !temp.delete()) {
                temp.deleteOnExit();
            }
        }
    }

    /** MpCmdRun の終了コードは、0 = 何もないか取り除いた、2 = 取り除けていない、または失敗。 */
    static Result judge(int code, String output, boolean stillExists) {
        if (!stillExists) {
            return Result.REMOVED;
        }
        if (code == 0) {
            return Result.CLEAN;
        }
        String lower = output.toLowerCase(Locale.ROOT);
        boolean failed = lower.contains("hr = 0x") || lower.contains("hr=0x") || lower.contains("failed");
        return code == 2 && !failed && lower.contains("threat") ? Result.DETECTED : Result.UNCHECKED;
    }

    private static File tool() {
        if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows")) {
            return null;
        }
        // 新しい版は ProgramData の Platform の下にある
        String data = System.getenv("ProgramData");
        if (data != null) {
            File[] versions = new File(data, "Microsoft\\Windows Defender\\Platform").listFiles();
            File best = null;
            if (versions != null) {
                for (File v : versions) {
                    File exe = new File(v, "MpCmdRun.exe");
                    if (exe.isFile() && (best == null || v.getName().compareTo(best.getParentFile().getName()) > 0)) {
                        best = exe;
                    }
                }
            }
            if (best != null) {
                return best;
            }
        }
        String programs = System.getenv("ProgramFiles");
        File exe = programs == null ? null : new File(programs, "Windows Defender\\MpCmdRun.exe");
        return exe != null && exe.isFile() ? exe : null;
    }
}
