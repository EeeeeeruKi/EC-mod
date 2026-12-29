//#file-if EXITFIX
package com.eeeeeeruki.minecrafttweak.server;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.core.Feature;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.function.IntSupplier;

/** サーバーの停止後に残ったプロセスを終了させる（専用サーバーだけ）。 */
public final class StopExitWatcher {
    /** System.exit の終了処理も止まるときに、強制終了するまでの秒数 */
    private static final int HALT_AFTER = 10;

    private StopExitWatcher() {
    }

    public static void init(Feature feature, IntSupplier seconds) {
        // ほかのmodの停止処理で止まっても数え始められるように、いちばん先に受け取る
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, ServerStoppedEvent.class, event -> {
            if (event.getServer().isDedicatedServer() && feature.isEnabledLocally()) {
                start(seconds.getAsInt());
            }
        });
    }

    private static void start(int seconds) {
        // デーモンなので、ふつうに終了できるサーバーでは何もせずに消える
        Thread watcher = new Thread(() -> {
            if (!sleep(seconds)) {
                return;
            }
            MinecraftTweak.LOGGER.warn("minEcraft twEEk: the process is still alive {} seconds after the server stopped. "
                    + "Remaining threads:", seconds);
            logThreads();
            Thread halt = new Thread(() -> {
                if (sleep(HALT_AFTER)) {
                    MinecraftTweak.LOGGER.warn("minEcraft twEEk: shutdown did not finish, halting the process");
                    Runtime.getRuntime().halt(0);
                }
            }, "twEEk stop halt");
            halt.setDaemon(true);
            halt.start();
            System.exit(0);
        }, "twEEk stop watcher");
        watcher.setDaemon(true);
        watcher.start();
    }

    private static void logThreads() {
        for (Map.Entry<Thread, StackTraceElement[]> entry : Thread.getAllStackTraces().entrySet()) {
            Thread thread = entry.getKey();
            if (thread.isDaemon() || !thread.isAlive()) {
                continue;
            }
            StringBuilder text = new StringBuilder();
            text.append('"').append(thread.getName()).append("\" ").append(thread.getState())
                    .append(" (").append(thread.getClass().getName()).append(')');
            text.append(timerTasks(thread));
            for (StackTraceElement element : entry.getValue()) {
                text.append(System.lineSeparator()).append("    at ").append(element);
            }
            MinecraftTweak.LOGGER.warn("minEcraft twEEk: {}", text);
        }
    }

    /**
     * java.util.Timer のスレッドはスタックトレースに作ったmodが出ないので、予約されている作業のクラスを調べる。
     * 中身は公開されていないので Unsafe で読むだけ（書きかえない）。読めなければ何も足さない。
     */
    private static String timerTasks(Thread thread) {
        if (!thread.getClass().getName().equals("java.util.TimerThread")) {
            return "";
        }
        try {
            Field access = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
            access.setAccessible(true);
            sun.misc.Unsafe unsafe = (sun.misc.Unsafe) access.get(null);
            Object queue = read(unsafe, thread, "queue");
            StringBuilder text = new StringBuilder();
            for (Object task : (Object[]) read(unsafe, queue, "queue")) {
                if (task != null) {
                    text.append(System.lineSeparator()).append("    timer task: ").append(task.getClass().getName())
                            .append(" (mod file: ").append(task.getClass().getModule().getName()).append(')');
                }
            }
            return text.length() == 0 ? System.lineSeparator() + "    timer task: none" : text.toString();
        } catch (Throwable e) {
            return "";
        }
    }

    @SuppressWarnings("removal")
    private static Object read(sun.misc.Unsafe unsafe, Object owner, String name) throws NoSuchFieldException {
        return unsafe.getObject(owner, unsafe.objectFieldOffset(owner.getClass().getDeclaredField(name)));
    }

    private static boolean sleep(int seconds) {
        try {
            Thread.sleep(seconds * 1000L);
            return true;
        } catch (InterruptedException e) {
            return false;
        }
    }
}
