package com.eeeeeeruki.minecrafttweak.client.feature;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.core.VirusScan;
import com.eeeeeeruki.minecrafttweak.feature.client.ChatFileFeature;
import com.eeeeeeruki.minecrafttweak.network.ChatImageNetwork;
import com.eeeeeeruki.minecrafttweak.server.ChatFileFormat;
import com.eeeeeeruki.minecrafttweak.server.ChatImageFormat;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * チャットのファイル添付（クライアント側）。
 * 受け取ったファイルは、確認の画面で「保存する」を押すまでディスクに書かない。保存しても開かない。
 * 保存先はゲームのフォルダの中の minecrafttweak-downloads。同じ名前があれば番号を付ける。
 */
public final class ChatFiles {
    /** 返事やデータがこの時間（ミリ秒）来なければ、あきらめる。 */
    private static final long TIMEOUT = 120_000;
    private static final ExecutorService POOL = com.eeeeeeruki.minecrafttweak.core.Workers.pool("minEcraft twEEk chat files", 1);

    private static Path pending;
    private static Upload upload;
    private static Download download;
    private static ScheduledExecutorService timer;
    private static ScheduledFuture<?> ticking;
    private static int ticks;

    /** 送っている途中のファイル。 */
    private static final class Upload {
        InputStream in;
        String name;
        long size;
        int total;
        int sent;
        int written; // サーバーが「書けた」と返事した数
        boolean started;
        long last = System.currentTimeMillis();
    }

    /** 受け取っている途中のファイル。 */
    private static final class Download {
        String id;
        String name;
        long size;
        long got;
        int total;
        int next;
        int asked; // 何個目から頼んだか
        int window; // 1回の頼みで届く数（サーバーが知らせる）
        File dir;
        File part;
        OutputStream out; // 「保存する」を押すまで null
        boolean confirming;
        long last = System.currentTimeMillis();
    }

    private ChatFiles() {
    }

    public static boolean enabled() {
        return ChatFileFeature.INSTANCE != null && ChatFileFeature.INSTANCE.isEnabled();
    }

    public static long maxBytes() {
        try {
            // ほかの人のサーバーでは、ホストの上限に合わせる
            return (long) com.eeeeeeruki.minecrafttweak.core.HostSettings.number(ChatFileFeature.INSTANCE.id(), "max_file_kb",
                    ChatFileFeature.INSTANCE.maxFileKb.get()) * 1024L;
        } catch (Exception e) {
            return 2048 * 1024L;
        }
    }

    // ---------------------------------------------------------------- 送る

    public static Path pending() {
        return pending;
    }

    public static void setPending(Path file) {
        ChatImages.clearPending(); // 添付は一度に1つ
        pending = file;
    }

    public static void clear() {
        pending = null;
    }

    /** サーバーから抜けたとき。 */
    public static void reset() {
        pending = null;
        closeUpload();
        closeDownload();
        stopTicking();
    }

    /** 添付する前に確かめる。だめなら理由の翻訳キー、よければ null。 */
    public static String checkFile(Path file) {
        try {
            long size = Files.size(file);
            if (size > maxBytes()) {
                return "minecrafttweak.chat_files.error.too_big";
            }
            return size == 0 || !Files.isRegularFile(file) ? "minecrafttweak.chat_files.error.read" : null;
        } catch (Exception e) {
            return "minecrafttweak.chat_files.error.read";
        }
    }

    /** チャットを送るとき。ファイルを添付していれば送って true。 */
    public static boolean onSend(String message) {
        if (pending == null || !enabled()) {
            return false;
        }
        String text = message == null ? "" : message.strip();
        if (text.startsWith("/")) {
            return false;
        }
        if (upload != null) {
            say(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.busy_transfer"));
            return true; // 添付は残しておく。終わったら送り直せる
        }
        Path file = pending;
        pending = null;
        if (!ChatImages.serverSupportsFiles()) {
            say(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.error.unavailable"));
            return true;
        }
        if (text.length() > 256) {
            text = text.substring(0, 256);
        }
        Upload up = new Upload();
        try {
            if (checkFile(file) != null) {
                throw new IOException("changed");
            }
            up.size = Files.size(file);
            up.in = new DataInputStream(Files.newInputStream(file));
        } catch (IOException e) {
            say(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.error.read"));
            return true;
        }
        up.name = ChatFileFormat.safeName(file.getFileName().toString());
        up.total = ChatFileFormat.chunks(up.size, ChatFileFormat.UP_CHUNK);
        upload = up;
        ChatImageNetwork.sendUpload(0, up.total, ChatFileFormat.BEGIN, ChatFileFormat.packHeader(text, up.name, up.size));
        say(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.sending", up.name, ChatFileFormat.size(up.size))
                .append(new net.minecraft.network.chat.TextComponent(" ")).append(cancelButton()));
        startTicking();
        if (!text.isEmpty()) {
            Minecraft.getInstance().gui.getChat().addRecentChat(text);
        }
        return true;
    }

    // ---------------------------------------------------------------- 受け取る

    /** チャットの「[ファイル]」「フォルダを開く」「中止」を押した（コピーのかわりにここに来る）。 */
    public static boolean onClipboard(String value) {
        if (ChatFileFormat.OPEN_FOLDER.equals(value)) {
            openFolder();
            return true;
        }
        if (ChatFileFormat.CANCEL_TAG.equals(value)) {
            cancel();
            return true;
        }
        if (!value.startsWith(ChatFileFormat.TAG_PREFIX) || !enabled()) {
            return false;
        }
        String id = value.substring(ChatFileFormat.TAG_PREFIX.length());
        if (!ChatImageFormat.validId(id)) {
            return false;
        }
        if (!ChatImages.serverSupportsFiles()) {
            say(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.error.unavailable"));
            return true;
        }
        if (download != null && download.out != null) {
            say(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.busy_transfer"));
            return true;
        }
        download = new Download();
        download.id = id;
        ChatImageNetwork.sendRequest(ChatFileFormat.REQUEST_PREFIX + id);
        startTicking();
        return true;
    }

    public static void onServerData(String id, int index, int total, byte[] data) {
        if (ChatFileFormat.ACK_ID.equals(id)) {
            onAck(index);
            return;
        }
        Download down = download;
        if (down == null) {
            return;
        }
        String base = ChatFileFormat.REQUEST_PREFIX + down.id;
        if (id.equals(base) && total <= 0) {
            closeDownload();
            say(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.error.missing"));
        } else if (id.equals(base) && down.out == null && !down.confirming) {
            ChatFileFormat.Header info = ChatFileFormat.readInfo(data);
            if (info == null || index <= 0 || total > info.size) {
                closeDownload();
                say(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.error.read"));
                return;
            }
            down.name = info.name;
            down.size = info.size;
            down.total = total;
            down.window = index;
            confirm(down);
        } else if (id.equals(base + ":d") && down.out != null) {
            onChunk(down, index, data);
        }
    }

    private static void onAck(int written) {
        Upload up = upload;
        if (up == null) {
            return;
        }
        if (written < 0) {
            boolean began = up.started;
            closeUpload();
            if (began) { // 始める前に断られたときは、理由をサーバーがチャットで知らせる
                say(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.failed"));
            }
            return;
        }
        up.started = true;
        up.written = written;
        up.last = System.currentTimeMillis();
        if (written >= up.total) {
            say(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.sent", up.name));
            closeUpload();
        }
    }

    private static void onChunk(Download down, int index, byte[] data) {
        if (index != down.next || down.got + data.length > down.size) {
            closeDownload();
            say(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.failed"));
            return;
        }
        try {
            down.out.write(data);
        } catch (IOException e) {
            MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not save a chat file", e);
            closeDownload();
            say(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.error.save"));
            return;
        }
        down.got += data.length;
        down.next++;
        down.last = System.currentTimeMillis();
        if (down.next >= down.total) {
            finish(down);
        } else if (down.next - down.asked >= down.window) {
            request(down);
        }
    }

    private static void request(Download down) {
        down.asked = down.next;
        ChatImageNetwork.sendRequest(ChatFileFormat.REQUEST_PREFIX + down.id + ":" + down.next);
    }

    // ---------------------------------------------------------------- 送り続ける・進み具合

    private static void startTicking() {
        if (ticking != null) {
            return;
        }
        if (timer == null) {
            timer = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread thread = new Thread(r, "minEcraft twEEk file transfer");
                thread.setDaemon(true);
                return thread;
            });
        }
        ticking = timer.scheduleWithFixedDelay(() -> Minecraft.getInstance().execute(ChatFiles::tick), 50, 50,
                TimeUnit.MILLISECONDS);
    }

    private static void stopTicking() {
        if (ticking != null) {
            ticking.cancel(false);
            ticking = null;
        }
    }

    /** 0.05秒ごと。返事より先に送りすぎないようにして、続きを送る。 */
    private static void tick() {
        if (ticking == null) {
            return;
        }
        if (Minecraft.getInstance().getConnection() == null) {
            reset();
            return;
        }
        long now = System.currentTimeMillis();
        Upload up = upload;
        if (up != null) {
            if (now - up.last > TIMEOUT) {
                cancelUpload();
                say(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.failed"));
            } else {
                pump(up);
            }
        }
        Download down = download;
        if (down != null && !down.confirming && now - down.last > TIMEOUT) {
            closeDownload();
            say(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.failed"));
        }
        if (++ticks % 20 == 0) {
            progress();
        }
        if (upload == null && download == null) {
            stopTicking();
        }
    }

    private static void pump(Upload up) {
        int count = 0;
        while (up.started && up.sent < up.total && up.sent - up.written < ChatFileFormat.UP_WINDOW
                && count++ < ChatFileFormat.UP_PER_TICK) {
            byte[] chunk = new byte[(int) Math.min(ChatFileFormat.UP_CHUNK, up.size - (long) up.sent * ChatFileFormat.UP_CHUNK)];
            try {
                ((DataInputStream) up.in).readFully(chunk);
            } catch (IOException e) {
                // 送っている途中でファイルが小さくなった・読めなくなった
                cancelUpload();
                say(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.error.read"));
                return;
            }
            ChatImageNetwork.sendUpload(up.sent++, up.total, ChatFileFormat.CHUNK, chunk);
        }
    }

    private static void progress() {
        if (Minecraft.getInstance().player == null) {
            return;
        }
        MutableComponent text = null;
        if (upload != null && upload.started) {
            long done = Math.min(upload.size, (long) upload.written * ChatFileFormat.UP_CHUNK);
            text = new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.progress.up", ChatFileFormat.percent(done, upload.size),
                    ChatFileFormat.size(done), ChatFileFormat.size(upload.size));
        }
        if (download != null && download.out != null) {
            MutableComponent down = new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.progress.down",
                    ChatFileFormat.percent(download.got, download.size), ChatFileFormat.size(download.got),
                    ChatFileFormat.size(download.size));
            text = text == null ? down : text.append(new net.minecraft.network.chat.TextComponent("  ")).append(down);
        }
        if (text != null) {
            overlay(text);
        }
    }

    private static void cancel() {
        if (upload == null && download == null) {
            return;
        }
        cancelUpload();
        closeDownload();
        say(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.canceled"));
    }

    private static void cancelUpload() {
        if (upload != null && Minecraft.getInstance().getConnection() != null) {
            ChatImageNetwork.sendUpload(0, 0, ChatFileFormat.CANCEL, new byte[0]);
        }
        closeUpload();
    }

    private static void closeUpload() {
        if (upload != null) {
            try {
                upload.in.close();
            } catch (IOException ignored) {
            }
            upload = null;
        }
    }

    /** 受け取りをやめる。途中のファイルは消す。 */
    private static void closeDownload() {
        Download down = download;
        download = null;
        if (down == null || down.out == null) {
            return;
        }
        try {
            down.out.close();
        } catch (IOException ignored) {
        }
        if (down.part.exists() && !down.part.delete()) {
            down.part.deleteOnExit();
        }
    }

    private static void confirm(Download down) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null && !(mc.screen instanceof ChatScreen)) {
            // ほかの画面を使っているときは、じゃまをしない
            closeDownload();
            say(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.busy"));
            return;
        }
        down.confirming = true;
        MutableComponent text = new net.minecraft.network.chat.TextComponent(down.name + " (" + ChatFileFormat.size(down.size) + ")\n\n")
                .append(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.confirm.message"));
        if (ChatFileFormat.risky(down.name)) {
            text.append(new net.minecraft.network.chat.TextComponent("\n\n"))
                    .append(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.confirm.risky").withStyle(ChatFormatting.RED));
        }
        mc.setScreen(new ConfirmScreen(ok -> {
            if (download == down) {
                down.confirming = false;
                if (ok) {
                    start(down);
                } else {
                    download = null;
                }
            }
            mc.setScreen(null);
        }, new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.confirm.title"), text,
                new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.confirm.save"),
                new net.minecraft.network.chat.TranslatableComponent("gui.cancel")));
    }

    /** 「保存する」を押した。途中のファイル（.part）を作って、中身を頼む。 */
    private static void start(Download down) {
        try {
            Path dir = saveFolder();
            down.dir = dir.toFile();
            if (down.dir.getUsableSpace() < down.size + 256L * 1024 * 1024) {
                download = null;
                say(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.no_space"));
                return;
            }
            down.part = new File(down.dir, down.name + "." + down.id + ".part");
            Files.deleteIfExists(down.part.toPath()); // 前に途中で切れたもの
            down.out = Files.newOutputStream(down.part.toPath(), StandardOpenOption.CREATE_NEW);
        } catch (Exception e) {
            MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not save a chat file", e);
            download = null;
            say(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.error.save"));
            return;
        }
        down.last = System.currentTimeMillis();
        say(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.receiving").append(new net.minecraft.network.chat.TextComponent(" ")).append(cancelButton()));
        request(down);
        startTicking();
    }

    /** 最後に保存したフォルダ（「フォルダを開く」で開く場所）。 */
    private static File savedIn;

    /** 設定した保存先。使えない場所なら null。 */
    private static File chosenFolder() {
        String setting = "";
        try {
            setting = ChatFileFeature.INSTANCE.folder.get();
        } catch (Exception ignored) {
        }
        return ChatFileFormat.downloadFolder(Minecraft.getInstance().gameDirectory, setting);
    }

    private static File defaultFolder() {
        return ChatFileFormat.downloadFolder(Minecraft.getInstance().gameDirectory, "");
    }

    private static File folder() {
        if (savedIn != null) {
            return savedIn;
        }
        File chosen = chosenFolder();
        return chosen != null ? chosen : defaultFolder();
    }

    /** 保存に使うフォルダを作る。設定した場所が使えなければ、知らせていつもの場所にする。 */
    private static Path saveFolder() throws IOException {
        File chosen = chosenFolder();
        if (chosen != null) {
            try {
                Files.createDirectories(chosen.toPath());
                savedIn = chosen;
                return chosen.toPath();
            } catch (Exception e) {
                MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not use the chosen download folder", e);
            }
        }
        say(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.error.folder").withStyle(ChatFormatting.YELLOW));
        File fallback = defaultFolder();
        Files.createDirectories(fallback.toPath());
        savedIn = fallback;
        return fallback.toPath();
    }

    private static void finish(Download down) {
        File target;
        try {
            down.out.close();
            if (down.got != down.size) {
                throw new IOException("size mismatch");
            }
            target = ChatFileFormat.moveUnique(down.part, down.dir, down.name); // 上書きしない
        } catch (Exception e) {
            MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not save a chat file", e);
            closeDownload();
            say(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.error.save"));
            return;
        }
        download = null;
        markDownloaded(target);
        say(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.saved", target.getName()).append(new net.minecraft.network.chat.TextComponent(" "))
                .append(openButton()));
        boolean scan = true;
        try {
            scan = ChatFileFeature.INSTANCE.scan.get();
        } catch (Exception ignored) {
        }
        String name = target.getName();
        if (!scan) {
            say(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.scan.unchecked", name).withStyle(ChatFormatting.YELLOW));
            return;
        }
        say(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.scan.running", name).withStyle(ChatFormatting.GRAY));
        File saved = target;
        POOL.submit(() -> {
            VirusScan.Result result = VirusScan.scan(saved);
            ChatFormatting color = result == VirusScan.Result.CLEAN ? ChatFormatting.GREEN
                    : result == VirusScan.Result.UNCHECKED ? ChatFormatting.YELLOW : ChatFormatting.RED;
            String key = "minecrafttweak.chat_files.scan." + result.name().toLowerCase(java.util.Locale.ROOT);
            Minecraft.getInstance().execute(() -> say(new net.minecraft.network.chat.TranslatableComponent(key, name).withStyle(color)));
        });
    }

    /** Windows に「インターネットから来たファイル」と伝える（開くときに警告が出るようになる）。 */
    private static void markDownloaded(File file) {
        if (!System.getProperty("os.name", "").startsWith("Windows")) {
            return;
        }
        try (FileOutputStream out = new FileOutputStream(file.getPath() + ":Zone.Identifier")) {
            out.write("[ZoneTransfer]\r\nZoneId=3\r\n".getBytes(StandardCharsets.US_ASCII));
        } catch (Exception ignored) {
            // NTFS でないドライブには付けられない
        }
    }

    private static Component openButton() {
        return new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.open_folder").withStyle(s -> s.withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, ChatFileFormat.OPEN_FOLDER))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new net.minecraft.network.chat.TextComponent(folder().getAbsolutePath()))));
    }

    private static Component cancelButton() {
        return new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.cancel").withStyle(st -> st.withColor(ChatFormatting.RED)
                .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, ChatFileFormat.CANCEL_TAG)));
    }

    /** 持ち物の上の一行表示。 */
    private static void overlay(Component text) {
        Minecraft.getInstance().gui.setOverlayMessage(text, false);
    }

    private static void openFolder() {
        File dir = folder();
        if (!dir.isDirectory()) {
            return;
        }
        net.minecraft.Util.getPlatform().openUri(dir.toURI());
    }

    private static void say(Component text) {
        Minecraft.getInstance().gui.getChat().addMessage(text);
    }
}
