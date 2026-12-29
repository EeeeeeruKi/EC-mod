package com.example.recipecraft.client;

import com.example.recipecraft.RecipeCraft;
import com.example.recipecraft.network.ActionPacket;
import com.example.recipecraft.network.ResultPacket;
import com.example.recipecraft.server.ServerActions;
import com.example.recipecraft.util.BackupCodec;
import com.example.recipecraft.util.KubeScript;
import com.example.recipecraft.network.NetworkHandler;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * バックアップ画面。
 * <ul>
 *     <li>ワールドのバックアップ: 改変・新規作成・削除したレシピ（反映待ちも含む）を番号つきで保存し、あとで読み込む。
 *     読み込むと反映待ちになり、エディタの「反映する」で反映される</li>
 *     <li>ファイル/コードに書き出して、他のワールドへ持ち込める（取り込むと、そのワールドの新しいバックアップになる）</li>
 * </ul>
 */
public class BackupScreen extends Screen {
    private record Entry(int slot, String name, int count, int removed) {
    }

    /** count が -1 なら読めないファイル。 */
    private record FileEntry(Path path, String name, int count, int removed) {
    }

    private static final int ROW = 24;
    /** サーバー宛てのパケットは約32KBまでなので、コードを分けて送る。 */
    private static final int IMPORT_PART_CHARS = 28000;
    private static final int MAX_IMPORT_PARTS = 400;
    private static final int COLOR_INFO = 0xA0A0A0;
    private static final int COLOR_OK = 0x55FF55;
    private static final int COLOR_ERROR = 0xFF5555;

    private final Screen parent;
    private boolean filesTab = false;
    private List<Entry> entries = new ArrayList<>();
    private List<FileEntry> files = new ArrayList<>();
    private int page = 0;
    /** 2回押しの確認待ち（"load:番号" / "delete:番号"。なければ空）。 */
    private String confirm = "";
    /** ほかの人の反映待ちが消えることを確認したときに、サーバーへ送り返す文字。 */
    private String loadToken = ServerActions.ASK;
    private Component status = Component.empty();
    private int statusColor = COLOR_INFO;
    private boolean requested = false;
    /** 受信中の書き出しコード。 */
    private StringBuilder exportBuffer;

    public BackupScreen(Screen parent) {
        super(Component.translatable("screen.recipecraft.backup_title"));
        this.parent = parent;
    }

    /** サーバー側がバックアップに対応しているか（古い版のサーバーに知らない操作を送らないため）。 */
    public static boolean isAvailable() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.isLocalServer()) {
            return true; // シングルプレイ（同じmodが動いている）
        }
        var connection = mc.getConnection();
        return connection != null && NetworkHandler.FEATURES.isRemotePresent(connection.getConnection());
    }

    /** 書き出したファイルを置くフォルダ（ゲームフォルダ/recipecraft/exports）。ワールドをまたいで使える。 */
    public static Path exportDir() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("recipecraft").resolve("exports");
    }

    private static Component tr(String key) {
        return Component.translatable(key);
    }

    private void send(ActionPacket.Action action, String path, String json) {
        NetworkHandler.CHANNEL.sendToServer(new ActionPacket(action, new ResourceLocation(RecipeCraft.MODID, path), json, false, false));
    }

    private void setStatus(Component text, int color) {
        this.status = text;
        this.statusColor = color;
    }

    private int boxWidth() {
        return Math.min(340, this.width - 20);
    }

    private int listTop() {
        return 52;
    }

    private int perPage() {
        return Mth.clamp((this.height - listTop() - 100) / ROW, 2, 8);
    }

    private int listSize() {
        return filesTab ? files.size() : entries.size();
    }

    @Override
    protected void init() {
        int w = boxWidth();
        int x = (this.width - w) / 2;
        int per = perPage();
        int pages = Math.max(1, (listSize() + per - 1) / per);
        page = Mth.clamp(page, 0, pages - 1);

        // タブ
        Button worldTab = addRenderableWidget(Button.builder(tr("gui.recipecraft.backup_tab_world"), b -> switchTab(false))
                .bounds(x, 26, w / 2 - 2, 20).build());
        Button fileTab = addRenderableWidget(Button.builder(tr("gui.recipecraft.backup_tab_files"), b -> switchTab(true))
                .bounds(x + w / 2 + 2, 26, w - w / 2 - 2, 20).build());
        worldTab.active = filesTab;
        fileTab.active = !filesTab;

        int top = listTop();
        for (int i = 0; i < per; i++) {
            int index = page * per + i;
            if (index >= listSize()) {
                break;
            }
            int y = top + i * ROW;
            if (filesTab) {
                addFileRow(files.get(index), x, w, y);
            } else {
                addBackupRow(entries.get(index), x, w, y);
            }
        }

        int by = top + per * ROW + 4;
        Button prev = addRenderableWidget(Button.builder(Component.literal("<"), b -> {
            page--;
            confirm = "";
            rebuildWidgets();
        }).bounds(x, by, 20, 20).build());
        Button next = addRenderableWidget(Button.builder(Component.literal(">"), b -> {
            page++;
            confirm = "";
            rebuildWidgets();
        }).bounds(x + w - 20, by, 20, 20).build());
        prev.active = page > 0;
        next.active = page < pages - 1;
        if (filesTab) {
            addRenderableWidget(Button.builder(tr("gui.recipecraft.backup_open_folder"), b -> openFolder())
                    .bounds(x + 24, by, w - 48, 20).build());
        } else {
            addRenderableWidget(Button.builder(tr("gui.recipecraft.backup_create"), b -> {
                send(ActionPacket.Action.BACKUP_CREATE, "create", "");
                setStatus(tr("msg.recipecraft.sending"), COLOR_INFO);
            }).tooltip(Tooltip.create(tr("gui.recipecraft.backup_create_hint"))).bounds(x + 24, by, w / 2 - 26, 20).build());
            addRenderableWidget(Button.builder(tr("gui.recipecraft.kubejs_export"), b -> exportKubeJs())
                    .tooltip(Tooltip.create(tr("gui.recipecraft.kubejs_export_hint")))
                    .bounds(x + w / 2 + 2, by, w - w / 2 - 26, 20).build());
        }
        addRenderableWidget(Button.builder(tr("gui.recipecraft.backup_import_code"), b -> importClipboard())
                .tooltip(Tooltip.create(tr("gui.recipecraft.backup_import_code_hint")))
                .bounds(x, by + 24, w / 2 - 2, 20).build());
        addRenderableWidget(Button.builder(tr("gui.recipecraft.backup_back"), b -> onClose())
                .bounds(x + w / 2 + 2, by + 24, w - w / 2 - 2, 20).build());

        if (!requested) {
            requested = true;
            send(ActionPacket.Action.BACKUP_LIST, "list", "");
        }
    }

    private void addBackupRow(Entry e, int x, int w, int y) {
        int right = x + w;
        String loadKey = "load:" + e.slot();
        String deleteKey = "delete:" + e.slot();
        addRenderableWidget(Button.builder(
                tr(loadKey.equals(confirm) ? "gui.recipecraft.backup_confirm" : "gui.recipecraft.backup_load"), b -> {
                    if (loadKey.equals(confirm)) {
                        confirm = "";
                        send(ActionPacket.Action.BACKUP_LOAD, String.valueOf(e.slot()), loadToken);
                        setStatus(tr("msg.recipecraft.sending"), COLOR_INFO);
                        rebuildWidgets();
                    } else {
                        confirm = loadKey;
                        loadToken = ServerActions.ASK;
                        rebuildWidgets();
                    }
                }).tooltip(Tooltip.create(tr("gui.recipecraft.backup_load_hint"))).bounds(right - 178, y, 56, 20).build());
        addRenderableWidget(Button.builder(tr("gui.recipecraft.backup_export_file"), b -> exportBackup(e.slot(), "file"))
                .tooltip(Tooltip.create(tr("gui.recipecraft.backup_export_file_hint"))).bounds(right - 120, y, 38, 20).build());
        addRenderableWidget(Button.builder(tr("gui.recipecraft.backup_export_code"), b -> exportBackup(e.slot(), "code"))
                .tooltip(Tooltip.create(tr("gui.recipecraft.backup_export_code_hint"))).bounds(right - 80, y, 38, 20).build());
        addRenderableWidget(Button.builder(
                tr(deleteKey.equals(confirm) ? "gui.recipecraft.backup_confirm" : "gui.recipecraft.backup_delete"), b -> {
                    if (deleteKey.equals(confirm)) {
                        confirm = "";
                        send(ActionPacket.Action.BACKUP_DELETE, String.valueOf(e.slot()), "");
                        rebuildWidgets();
                    } else {
                        confirm = deleteKey;
                        rebuildWidgets();
                    }
                }).bounds(right - 40, y, 40, 20).build());
    }

    private void addFileRow(FileEntry f, int x, int w, int y) {
        Button b = addRenderableWidget(Button.builder(tr("gui.recipecraft.backup_import"), btn -> importFile(f.path()))
                .tooltip(Tooltip.create(tr("gui.recipecraft.backup_import_hint"))).bounds(x + w - 60, y, 60, 20).build());
        b.active = f.count() >= 0;
    }

    private void switchTab(boolean toFiles) {
        filesTab = toFiles;
        page = 0;
        confirm = "";
        if (toFiles) {
            refreshFiles();
        }
        rebuildWidgets();
    }

    // ---------------------------------------------------------------- ファイル・コード

    private static long modified(Path p) {
        try {
            return Files.getLastModifiedTime(p).toMillis();
        } catch (IOException e) {
            return 0L;
        }
    }

    private void refreshFiles() {
        List<FileEntry> list = new ArrayList<>();
        Path dir = exportDir();
        if (Files.isDirectory(dir)) {
            List<Path> paths = new ArrayList<>();
            try (Stream<Path> stream = Files.list(dir)) {
                stream.filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json"))
                        .forEach(paths::add);
            } catch (IOException e) {
                RecipeCraft.LOGGER.warn("Could not list {}", dir, e);
            }
            paths.sort((a, b) -> Long.compare(modified(b), modified(a))); // 新しい順
            for (Path p : paths) {
                String fileName = p.getFileName().toString();
                try {
                    BackupCodec.Snapshot s = BackupCodec.decode(Files.readString(p, StandardCharsets.UTF_8));
                    list.add(new FileEntry(p, fileName, s.size(), s.removed().size()));
                } catch (Exception e) {
                    list.add(new FileEntry(p, fileName, -1, 0));
                }
            }
        }
        files = list;
    }

    private void openFolder() {
        Path dir = exportDir();
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            RecipeCraft.LOGGER.warn("Could not create {}", dir, e);
        }
        Util.getPlatform().openFile(dir.toFile());
    }

    private void exportBackup(int slot, String mode) {
        exportBuffer = null;
        send(ActionPacket.Action.BACKUP_EXPORT, String.valueOf(slot), mode);
        setStatus(tr("msg.recipecraft.sending"), COLOR_INFO);
    }

    /** 今の編集内容を KubeJS のスクリプトにする。 */
    private void exportKubeJs() {
        exportBuffer = null;
        send(ActionPacket.Action.BACKUP_EXPORT, ServerActions.CURRENT, "kubejs");
        setStatus(tr("msg.recipecraft.sending"), COLOR_INFO);
    }

    private void importFile(Path path) {
        try {
            importText(Files.readString(path, StandardCharsets.UTF_8));
        } catch (IOException e) {
            setStatus(tr("msg.recipecraft.backup_bad_code"), COLOR_ERROR);
        }
    }

    private void importClipboard() {
        String text = this.minecraft.keyboardHandler.getClipboard();
        if (text == null || text.isBlank()) {
            setStatus(tr("msg.recipecraft.backup_clipboard_empty"), COLOR_ERROR);
            return;
        }
        importText(text);
    }

    /** コードかJSONを読んで、サーバーへ分けて送る（サーバーで新しいバックアップになる）。 */
    private void importText(String text) {
        BackupCodec.Snapshot snapshot;
        try {
            snapshot = BackupCodec.decode(text);
        } catch (RuntimeException e) {
            setStatus(tr("msg.recipecraft.backup_bad_code"), COLOR_ERROR);
            return;
        }
        if (snapshot.isEmpty()) {
            setStatus(tr("msg.recipecraft.backup_import_empty"), COLOR_ERROR);
            return;
        }
        List<String> parts = BackupCodec.split(BackupCodec.encode(snapshot), IMPORT_PART_CHARS);
        if (parts.size() > MAX_IMPORT_PARTS) {
            setStatus(tr("msg.recipecraft.backup_too_large"), COLOR_ERROR);
            return;
        }
        for (int i = 0; i < parts.size(); i++) {
            send(ActionPacket.Action.BACKUP_IMPORT, "import/" + i + "/" + parts.size(), parts.get(i));
        }
        setStatus(tr("msg.recipecraft.sending"), COLOR_INFO);
    }

    private void receiveExport(ResultPacket packet) {
        if (!packet.ok()) {
            exportBuffer = null;
            // 古い版のサーバーは「今の編集内容」を知らないので、番号のまちがいとして返してくる
            boolean old = ServerActions.CURRENT.equals(packet.id().getPath())
                    && "msg.recipecraft.backup_not_found".equals(packet.messageKey());
            setStatus(old ? tr("msg.recipecraft.kubejs_old_server")
                    : Component.translatable(packet.messageKey(), packet.detail()), COLOR_ERROR);
            return;
        }
        int index;
        int total;
        try {
            String[] p = packet.detail().split("/");
            index = Integer.parseInt(p[0]);
            total = Integer.parseInt(p[1]);
        } catch (RuntimeException e) {
            return;
        }
        if (index == 0) {
            exportBuffer = new StringBuilder();
        }
        if (exportBuffer == null) {
            return;
        }
        exportBuffer.append(packet.json());
        if (index + 1 < total) {
            setStatus(Component.translatable("msg.recipecraft.backup_receiving", index + 1, total), COLOR_INFO);
            return;
        }
        String code = exportBuffer.toString();
        exportBuffer = null;

        if ("code".equals(packet.messageKey())) {
            this.minecraft.keyboardHandler.setClipboard(code);
            setStatus(Component.translatable("msg.recipecraft.backup_copied", code.length()), COLOR_OK);
            return;
        }
        if ("kubejs".equals(packet.messageKey())) {
            try {
                KubeScript.Result script = KubeScript.write(BackupCodec.decodeJson(code), worldLabel(),
                        java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")),
                        I18n::get);
                String name = writeNewFile("recipecrafter_export", ".js", script.text()).getFileName().toString();
                setStatus(script.manual() == 0
                        ? Component.translatable("msg.recipecraft.kubejs_exported", name, script.count())
                        : Component.translatable("msg.recipecraft.kubejs_exported_manual", name, script.count(), script.manual()),
                        COLOR_OK);
            } catch (Exception e) {
                RecipeCraft.LOGGER.error("Could not write the KubeJS script", e);
                setStatus(Component.translatable("msg.recipecraft.backup_write_failed", String.valueOf(e.getMessage())),
                        COLOR_ERROR);
            }
            return;
        }
        try {
            Path file = writeExportFile(BackupCodec.decode(code));
            setStatus(Component.translatable("msg.recipecraft.backup_exported", file.getFileName().toString()), COLOR_OK);
            if (filesTab) {
                refreshFiles();
                rebuildWidgets();
            }
        } catch (Exception e) {
            RecipeCraft.LOGGER.error("Could not write backup file", e);
            setStatus(Component.translatable("msg.recipecraft.backup_write_failed", String.valueOf(e.getMessage())),
                    COLOR_ERROR);
        }
    }

    private static Path writeExportFile(BackupCodec.Snapshot snapshot) throws IOException {
        String base = sanitize(worldLabel() + "_" + (snapshot.name().isBlank() ? "backup" : snapshot.name()));
        return writeNewFile(base, ".json", BackupCodec.pretty(snapshot));
    }

    /** 同じ名前のファイルがあれば、番号を付けて別のファイルにする。 */
    private static Path writeNewFile(String base, String ext, String text) throws IOException {
        Path dir = exportDir();
        Files.createDirectories(dir);
        Path file = dir.resolve(base + ext);
        for (int n = 2; Files.exists(file); n++) {
            file = dir.resolve(base + "_" + n + ext);
        }
        Files.writeString(file, text, StandardCharsets.UTF_8);
        return file;
    }

    private static String worldLabel() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getSingleplayerServer() != null) {
            return mc.getSingleplayerServer().getWorldData().getLevelName();
        }
        if (mc.getCurrentServer() != null) {
            return mc.getCurrentServer().name;
        }
        return "world";
    }

    /** ファイル名に使えない文字を置き換える。 */
    private static String sanitize(String s) {
        String t = s.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        while (t.endsWith(".")) {
            t = t.substring(0, t.length() - 1);
        }
        if (t.length() > 80) {
            t = t.substring(0, 80);
        }
        return t.isEmpty() ? "backup" : t;
    }

    // ---------------------------------------------------------------- サーバーからの結果

    public void onResult(ResultPacket packet) {
        if (packet.action() == ActionPacket.Action.BACKUP_LIST) {
            List<Entry> list = new ArrayList<>();
            try {
                JsonArray arr = JsonParser.parseString(packet.json()).getAsJsonArray();
                for (JsonElement el : arr) {
                    JsonObject o = el.getAsJsonObject();
                    int removed = o.has("removed") ? o.get("removed").getAsInt() : 0;
                    list.add(new Entry(o.get("slot").getAsInt(), o.get("name").getAsString(),
                            o.get("count").getAsInt(), removed));
                }
            } catch (RuntimeException ignored) {
                // 読めなければ空の一覧にする
            }
            entries = list;
            confirm = "";
            rebuildWidgets();
            return;
        }
        if (packet.action() == ActionPacket.Action.BACKUP_EXPORT) {
            receiveExport(packet);
            return;
        }

        // detail はタブ区切りで複数の値を入れられる
        Object[] args = packet.detail().isEmpty() ? new Object[0] : packet.detail().split("\t");
        setStatus(Component.translatable(packet.messageKey(), args), packet.ok() ? COLOR_OK : COLOR_ERROR);
        if (ServerActions.LOAD_OTHERS.equals(packet.messageKey())) {
            confirm = "load:" + packet.id().getPath(); // もう1回押すと読み込む
            loadToken = packet.json();
            rebuildWidgets();
        }
        if (!packet.ok()) {
            return;
        }
        if (packet.action() == ActionPacket.Action.BACKUP_IMPORT && filesTab) {
            filesTab = false; // 取り込んだバックアップが見えるように
            page = 0;
        }
        send(ActionPacket.Action.BACKUP_LIST, "list", ""); // 一覧を取り直す
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        this.renderBackground(g);
        super.render(g, mx, my, partialTick);
        g.drawCenteredString(this.font, this.title, this.width / 2, 10, 0xFFFFFF);

        int w = boxWidth();
        int x = (this.width - w) / 2;
        int top = listTop();
        int per = perPage();
        if (listSize() == 0) {
            Component empty = tr(filesTab ? "gui.recipecraft.backup_files_empty" : "gui.recipecraft.backup_empty");
            List<FormattedCharSequence> lines = this.font.split(empty, w);
            for (int i = 0; i < lines.size(); i++) {
                g.drawCenteredString(this.font, lines.get(i), this.width / 2, top + 6 + i * 10, COLOR_INFO);
            }
        }
        int textWidth = filesTab ? w - 66 : w - 184;
        for (int i = 0; i < per; i++) {
            int index = page * per + i;
            if (index >= listSize()) {
                break;
            }
            int y = top + i * ROW;
            String line1;
            Component line2;
            if (filesTab) {
                FileEntry f = files.get(index);
                line1 = this.font.plainSubstrByWidth(f.name(), textWidth);
                line2 = f.count() < 0 ? tr("gui.recipecraft.backup_file_bad")
                        : Component.translatable("gui.recipecraft.backup_count", f.count(), f.removed());
            } else {
                Entry e = entries.get(index);
                line1 = this.font.plainSubstrByWidth("#" + e.slot() + "  " + e.name(), textWidth);
                line2 = Component.translatable("gui.recipecraft.backup_count", e.count(), e.removed());
            }
            g.drawString(this.font, line1, x, y + 1, 0xFFFFFF, false);
            g.drawString(this.font, this.font.plainSubstrByWidth(line2.getString(), textWidth), x, y + 11, COLOR_INFO, false);
        }

        int by = top + per * ROW + 4;
        List<FormattedCharSequence> lines = this.font.split(status, w);
        for (int i = 0; i < lines.size() && i < 4; i++) {
            g.drawCenteredString(this.font, lines.get(i), this.width / 2, by + 50 + i * 10, statusColor);
        }
    }
}
