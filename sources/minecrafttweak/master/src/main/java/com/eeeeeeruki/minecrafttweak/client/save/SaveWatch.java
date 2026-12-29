//#file-if SAVESCREEN
package com.eeeeeeruki.minecrafttweak.client.save;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.feature.client.SaveScreenFeature;
import com.eeeeeeruki.minecrafttweak.mixin.save.SaveServerAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ワールドの保存画面の中身。シングルプレイから抜けて保存を待つあいだだけ、サーバーと保存の
 * ログを拾って「いま何をしているか」を覚える。「もう一度保存」と「強制終了」もここで受ける。
 */
public final class SaveWatch {
    private SaveWatch() {
    }

    /** 画面に出す1行（言語のキーと、そこに入れる値） */
    public static final class Entry {
        final String key;
        String[] args;
        int count = 1;
        final boolean error;

        Entry(String key, boolean error, String... args) {
            this.key = key;
            this.error = error;
            this.args = args;
        }

        public boolean error() {
            return error;
        }

        public String text() {
            if (key.equals("raw")) {
                return args[0];
            }
            if (key.equals("failed") && count > 1) {
                return I18n.get("minecrafttweak.save_screen.act.failed_many", args[0], count - 1);
            }
            return I18n.get("minecrafttweak.save_screen.act." + key, (Object[]) args);
        }
    }

    private static final int KEEP = 20;
    private static final Deque<Entry> ENTRIES = new ArrayDeque<>();
    private static volatile boolean active;
    /** 強制終了を押した時刻（0 = 押していない） */
    private static volatile long abortAt;
    private static volatile boolean retrying;
    private static volatile long lastRetryEnd;
    private static volatile IntegratedServer server;
    private static Tap tap;
    /** 差しかえる前の画面（切断の理由の画面など）。保存が終わったら、これに戻す。 */
    private static Screen original;

    private static final Pattern CHUNKS = Pattern.compile("Saving chunks for level '(.*)'/(\\S+)");
    private static final Pattern CHUNKS_DONE = Pattern.compile("ThreadedAnvilChunkStorage(?: \\((.*)\\))?: All chunks are saved");
    private static final Pattern FAILED = Pattern.compile("Failed to (?:save|store) (?:entity )?chunk \\[?(-?\\d+), ?(-?\\d+)\\]?");

    // ---------------------------------------------------------------- はじまりと終わり

    /** Minecraft.disconnect の頭。シングルプレイなら、保存を待つ画面を差しかえる。 */
    public static Screen begin(IntegratedServer s, Screen next) {
        if (s == null || active || !SaveScreenFeature.on()) {
            return next;
        }
        server = s;
        abortAt = 0L;
        retrying = false;
        lastRetryEnd = 0L;
        synchronized (ENTRIES) {
            ENTRIES.clear();
        }
        active = true;
        addTap();
        original = next;
        return new SavingScreen(next);
    }

    /** Minecraft.disconnect の終わり。 */
    public static void end() {
        if (!active) {
            return;
        }
        boolean aborted = abortAt > 0L;
        IntegratedServer s = server;
        boolean stopped = s == null || s.isShutdown();
        active = false;
        abortAt = 0L;
        server = null;
        removeTap();
        // 切断（エラーやキック）で抜けたときは、渡された画面がそのまま残る。保存画面のままだと出られなくなるので戻す
        Screen back = original;
        original = null;
        if (back != null && Minecraft.getInstance().screen instanceof SavingScreen) {
            Minecraft.getInstance().setScreen(back);
        }
        if (aborted) {
            Minecraft mc = Minecraft.getInstance();
            if (stopped) {
                MinecraftTweak.LOGGER.warn("[twEEk] Stopped saving the world early (force quit)");
                SystemToast.add(mc.getToasts(), SystemToast.SystemToastId.WORLD_ACCESS_FAILURE,
                        Component.translatable("minecrafttweak.save_screen.stopped.title"),
                        Component.translatable("minecrafttweak.save_screen.stopped.body"));
            } else {
                MinecraftTweak.LOGGER.warn("[twEEk] Saving did not respond; left the world without waiting (force quit)");
                SystemToast.add(mc.getToasts(), SystemToast.SystemToastId.WORLD_ACCESS_FAILURE,
                        Component.translatable("minecrafttweak.save_screen.forced.title"),
                        Component.translatable("minecrafttweak.save_screen.forced.body"));
            }
        }
    }

    /** 強制終了で、止まるのを待つ秒数。 */
    public static int stopTimeout() {
        SaveScreenFeature f = SaveScreenFeature.INSTANCE;
        try {
            return f != null ? f.stopTimeout.get() : 5;
        } catch (RuntimeException e) {
            return 5;
        }
    }

    /** 強制終了を押したあと（保存の処理に「止まって」と伝えている間も含む）。 */
    public static boolean aborting() {
        return active && abortAt > 0L;
    }

    /** 止まるのを待っても応答がなかったので、待つのをやめる（中断）。 */
    public static boolean forced() {
        long at = abortAt;
        return active && at > 0L && System.currentTimeMillis() >= at + stopTimeout() * 1000L;
    }

    /** 中断するまでの残りミリ秒（押していなければ -1）。 */
    public static long abortRemaining() {
        long at = abortAt;
        return at > 0L ? Math.max(0L, at + stopTimeout() * 1000L - System.currentTimeMillis()) : -1L;
    }

    /** 強制終了: まず保存の処理に止まってもらい、止まらなければ stopTimeout 秒で中断する。 */
    public static void force() {
        if (active && abortAt == 0L) {
            abortAt = System.currentTimeMillis();
            add(new Entry("stopping_save", true));
            MinecraftTweak.LOGGER.warn("[twEEk] Force quit pressed: asking the world saving to stop");
        }
    }

    /** サーバーのスレッドで、保存の処理を飛ばしてよいか（強制終了のあと）。 */
    public static boolean skipSaving() {
        return aborting() && "Server thread".equals(Thread.currentThread().getName());
    }

    /** BlockableEventLoop.managedBlock の待ち条件に「強制終了したらやめる」を足す。 */
    public static java.util.function.BooleanSupplier wrapBlock(java.util.function.BooleanSupplier done) {
        if (done == null) {
            return null;
        }
        return () -> done.getAsBoolean() || skipSaving();
    }

    public static boolean retrying() {
        return retrying;
    }

    public static long lastRetryEnd() {
        return lastRetryEnd;
    }

    /** 新しいものから n 個。 */
    public static List<Entry> recent(int n) {
        List<Entry> out = new ArrayList<>();
        synchronized (ENTRIES) {
            for (Entry e : ENTRIES) {
                if (out.size() >= n) {
                    break;
                }
                out.add(e);
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- 作業を覚える

    private static void add(Entry e) {
        synchronized (ENTRIES) {
            Entry last = ENTRIES.peekFirst();
            if (last != null && last.key.equals(e.key) && (e.key.equals("failed") || java.util.Arrays.equals(last.args, e.args))) {
                last.count++;
                last.args = e.args;
                return;
            }
            ENTRIES.addFirst(e);
            while (ENTRIES.size() > KEEP) {
                ENTRIES.removeLast();
            }
        }
    }

    private static void onLog(String thread, String message, boolean error) {
        if (!active || message == null || thread == null) {
            return;
        }
        if (!thread.equals("Server thread") && !thread.startsWith("IO-Worker") && !thread.startsWith("twEEk-save")) {
            return;
        }
        String m = message.strip();
        if (m.isEmpty() || thread.startsWith("twEEk-save")) {
            return;
        }
        Matcher x;
        if (m.equals("Stopping server")) {
            add(new Entry("stopping", false));
        } else if (m.equals("Saving players")) {
            add(new Entry("players", false));
        } else if (m.equals("Saving worlds")) {
            add(new Entry("worlds", false));
        } else if ((x = CHUNKS.matcher(m)).find()) {
            add(new Entry("chunks", false, x.group(2)));
        } else if ((x = CHUNKS_DONE.matcher(m)).find()) {
            add(new Entry("chunks_done", false, x.group(1) != null ? x.group(1) : "?"));
        } else if (m.startsWith("ThreadedAnvilChunkStorage: All dimensions are saved")) {
            add(new Entry("all_done", false));
        } else if ((x = FAILED.matcher(m)).find()) {
            add(new Entry("failed", true, x.group(1) + "," + x.group(2)));
        } else {
            int nl = m.indexOf('\n');
            if (nl >= 0) {
                m = m.substring(0, nl);
            }
            if (m.length() > 120) {
                m = m.substring(0, 120) + "…";
            }
            add(new Entry("raw", error, m));
        }
    }

    private static final class Tap extends AbstractAppender {
        Tap() {
            super("twEEkSaveScreen", null, null, true, Property.EMPTY_ARRAY);
        }

        @Override
        public void append(LogEvent event) {
            try {
                boolean notable = event.getLevel().isMoreSpecificThan(org.apache.logging.log4j.Level.WARN);
                String logger = event.getLoggerName();
                if (!notable && (!event.getLevel().isMoreSpecificThan(org.apache.logging.log4j.Level.INFO)
                        || (logger != null && logger.startsWith("net.neoforged.")))) {
                    return; // 開発用のログ（コンフィグの読み書きなど）は出さない
                }
                onLog(event.getThreadName(), event.getMessage().getFormattedMessage(),
                        event.getLevel().isMoreSpecificThan(org.apache.logging.log4j.Level.WARN));
            } catch (RuntimeException ignored) {
                // 表示のためだけなので、失敗しても何もしない
            }
        }
    }

    private static void addTap() {
        try {
            if (tap == null) {
                tap = new Tap();
                tap.start();
            }
            ((org.apache.logging.log4j.core.Logger) LogManager.getRootLogger()).addAppender(tap);
        } catch (RuntimeException | LinkageError e) {
            MinecraftTweak.LOGGER.warn("[twEEk] Could not watch the saving log: {}", e.toString());
        }
    }

    private static void removeTap() {
        try {
            if (tap != null) {
                ((org.apache.logging.log4j.core.Logger) LogManager.getRootLogger()).removeAppender(tap);
            }
        } catch (RuntimeException | LinkageError ignored) {
        }
    }

    // ---------------------------------------------------------------- もう一度保存

    /**
     * もう一度保存する。プレイヤーデータと level.dat は、サーバーのスレッドに頼んで書く（saveOnServer）。
     * チャンクの書き込み待ちは、サーバーが保存の途中で止まっていても、別のスレッドから流しなおせる。
     */
    public static void retry() {
        IntegratedServer s = server;
        if (!active || s == null || retrying) {
            return;
        }
        retrying = true;
        Thread t = new Thread(() -> {
            try {
                add(new Entry("retry_start", false));
                MinecraftTweak.LOGGER.info("[twEEk] Saving the world again (requested on the saving screen)");
                saveOnServer(s);
                for (ServerLevel level : s.getAllLevels()) {
                    String dim = level.dimension().location().toString();
                    add(new Entry("retry_chunks", false, dim));
                    try {
                        flushChunks(level.getChunkSource().chunkMap).get(15, TimeUnit.SECONDS);
                        add(new Entry("retry_chunks_done", false, dim));
                    } catch (Throwable e) {
                        fail(e);
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                lastRetryEnd = System.currentTimeMillis();
                retrying = false;
            }
        }, "twEEk-save-retry");
        t.setDaemon(true);
        t.start();
    }

    /**
     * プレイヤーデータと level.dat を、サーバーのスレッドで書く。別のスレッドから書くと、サーバーの保存と重なって
     * 壊れるおそれがあるため。サーバーが保存中で手が空かなければ、あきらめてサーバーの保存に任せる。
     */
    private static void saveOnServer(IntegratedServer s) throws InterruptedException {
        java.util.concurrent.atomic.AtomicBoolean taken = new java.util.concurrent.atomic.AtomicBoolean();
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        s.execute(() -> {
            if (!taken.compareAndSet(false, true)) {
                return; // もう待っていない
            }
            try {
                s.getPlayerList().saveAll();
                add(new Entry("retry_players", false));
            } catch (Throwable e) {
                fail(e);
            }
            try {
                ((SaveServerAccess) s).minecrafttweak$storage().saveDataTag(s.registryAccess(), s.getWorldData(),
                        s.getPlayerList().getSingleplayerData());
                add(new Entry("retry_level", false));
            } catch (Throwable e) {
                fail(e);
            }
            done.countDown();
        });
        if (!done.await(5, TimeUnit.SECONDS)) {
            if (taken.compareAndSet(false, true)) {
                add(new Entry("retry_busy", false));
            } else {
                done.await(30, TimeUnit.SECONDS); // もう書き始めているので、終わるのを待つ
            }
        }
    }

    /**
     * チャンクの書き込み待ちを流しなおす。版によって synchronize の場所が違うので、名前で探す
     * （チャンクの保存のクラスか、その中の IOWorker）。見つからなければ何もしない。
     */
    @SuppressWarnings("unchecked")
    private static java.util.concurrent.CompletableFuture<?> flushChunks(Object chunkMap) throws Exception {
        for (Class<?> c = chunkMap.getClass(); c != null; c = c.getSuperclass()) {
            for (java.lang.reflect.Method m : c.getDeclaredMethods()) {
                if (m.getName().equals("synchronize") && m.getParameterCount() == 1 && m.getParameterTypes()[0] == boolean.class) {
                    m.setAccessible(true);
                    return (java.util.concurrent.CompletableFuture<?>) m.invoke(chunkMap, true);
                }
            }
            for (java.lang.reflect.Field f : c.getDeclaredFields()) {
                if (f.getType().getSimpleName().equals("IOWorker")) {
                    f.setAccessible(true);
                    Object worker = f.get(chunkMap);
                    if (worker != null) {
                        java.lang.reflect.Method m = worker.getClass().getMethod("synchronize", boolean.class);
                        return (java.util.concurrent.CompletableFuture<?>) m.invoke(worker, true);
                    }
                }
            }
        }
        return java.util.concurrent.CompletableFuture.completedFuture(null);
    }

    private static void fail(Throwable e) {
        Throwable c = e;
        while (c.getCause() != null && c.getCause() != c) {
            c = c.getCause();
        }
        String msg = c.getMessage() != null ? c.getMessage() : c.getClass().getSimpleName();
        MinecraftTweak.LOGGER.warn("[twEEk] Saving again failed", e);
        add(new Entry("retry_failed", true, msg.length() > 80 ? msg.substring(0, 80) + "…" : msg));
    }
}
