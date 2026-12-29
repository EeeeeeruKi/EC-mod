package com.example.recipecraft.server;

import com.example.recipecraft.RecipeCraft;
import com.example.recipecraft.network.ActionPacket;
import com.example.recipecraft.network.MarksPacket;
import com.example.recipecraft.network.NetworkHandler;
import com.example.recipecraft.network.ResultPacket;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraftforge.network.PacketDistributor;

import com.example.recipecraft.util.BackupCodec;
import com.example.recipecraft.util.KubeScript;
import com.google.gson.JsonArray;

import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.List;
import java.util.Optional;

/** クライアントからの編集リクエストを、権限チェックしたうえで処理する。 */
public final class ServerActions {
    private ServerActions() {
    }

    public static void handle(ServerPlayer player, ActionPacket packet) {
        MinecraftServer server = player.server;
        ResourceLocation id = packet.id();

        if (!player.hasPermissions(2)) {
            reply(player, packet, false, "msg.recipecraft.no_permission", "", "");
            return;
        }

        switch (packet.action()) {
            case LOAD -> load(player, packet, server, id);
            case SAVE, DELETE, RESTORE -> edit(player, packet, server, id);
            case APPLY -> applyPending(player, packet, server);
            case BACKUP_LIST -> reply(player, packet, true, "", "", RecipeBackups.listJson(server));
            case BACKUP_CREATE -> backupCreate(player, packet, server);
            case BACKUP_LOAD -> backupLoad(player, packet, server);
            case BACKUP_DELETE -> backupDelete(player, packet, server);
            case BACKUP_EXPORT -> backupExport(player, packet, server);
            case BACKUP_IMPORT -> backupImport(player, packet, server);
        }
    }

    // ---------------------------------------------------------------- バックアップ

    /** 取り込み中のコード（分割して届くので、プレイヤーごとにつなげる）。 */
    private static final Map<UUID, StringBuilder> IMPORT_BUFFERS = new HashMap<>();
    private static final Map<UUID, Integer> IMPORT_NEXT = new HashMap<>();
    /** 取り込める分割数の上限（1つ約28000文字）。 */
    private static final int MAX_IMPORT_PARTS = 400;
    /** クライアントへ送るコードの1回分の文字数（受け取り側の上限 262144 文字より小さく）。 */
    private static final int EXPORT_PART_CHARS = 200000;

    /** エラーの説明の長さの上限（パケットの上限は 2048 文字）。 */
    private static final int MAX_DETAIL = 600;
    /** 返事に入れるJSONの長さの上限（パケットの上限は 262144 文字）。 */
    private static final int MAX_REPLY_JSON = 262144;

    private static int slotOf(ResourceLocation id) {
        try {
            return Integer.parseInt(id.getPath());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static String now() {
        return java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
    }

    /** 今の編集内容。「一旦保存」して反映待ちのもの、溜めているだけのものも含む。 */
    private static RecipeStore.Data currentState(MinecraftServer server) throws IOException {
        RecipeStore.Data data = RecipeStore.load(server);
        StagedEdits.mergeInto(data);
        return data;
    }

    /** 今の状態（改変・新規作成・削除したレシピ。反映待ちも含む）を、新しい番号でバックアップする。 */
    private static void backupCreate(ServerPlayer player, ActionPacket packet, MinecraftServer server) {
        try {
            RecipeStore.Data data = currentState(server);
            if (data.overrides.isEmpty() && data.removed.isEmpty()) {
                reply(player, packet, false, "msg.recipecraft.backup_nothing", "", "");
                return;
            }
            String name = packet.json().isBlank() ? now() : packet.json().trim();
            int slot = createBackup(server, data, name);
            RecipeCraft.LOGGER.info("{} created recipe backup #{} ({} recipes)",
                    player.getGameProfile().getName(), slot, data.ids().size());
            reply(player, packet, true, "msg.recipecraft.backup_created", String.valueOf(slot), "");
        } catch (IOException e) {
            RecipeCraft.LOGGER.error("Failed to create backup", e);
            reply(player, packet, false, "msg.recipecraft.invalid", String.valueOf(e.getMessage()), "");
        }
    }

    private static int createBackup(MinecraftServer server, RecipeStore.Data data, String name) throws IOException {
        AutoIds.pin(server, data);
        return RecipeBackups.create(server, new BackupCodec.Snapshot(name, System.currentTimeMillis(),
                new LinkedHashMap<>(data.overrides), new LinkedHashSet<>(data.removed),
                new LinkedHashMap<>(data.origins)));
    }

    /** BACKUP_LOAD の json がこれなら、ほかの人の反映待ちが消えるときに確認を返してよい（26.12.29 以降のクライアント）。 */
    public static final String ASK = "ask";
    /** ほかの人の反映待ちが消えるときの確認。json に入れた文字を BACKUP_LOAD でそのまま送り返すと読み込む。 */
    public static final String LOAD_OTHERS = "msg.recipecraft.backup_load_others";

    /**
     * バックアップの状態にする。ファイルには書くが、反映はしない（「反映する」まで反映待ち）。
     * バックアップに無いレシピは元のレシピに戻り（新規作成したものは無くなる）、あるレシピはバックアップの内容・削除状態になる。
     * 今の反映待ちは消えるので、ほかの人の分があるときは先に確認する。
     */
    private static void backupLoad(ServerPlayer player, ActionPacket packet, MinecraftServer server) {
        int slot = slotOf(packet.id());
        Optional<BackupCodec.Snapshot> snapshot = RecipeBackups.read(server, slot);
        if (snapshot.isEmpty()) {
            reply(player, packet, false, "msg.recipecraft.backup_not_found", "", "");
            return;
        }
        RecipeStore.Data data = new RecipeStore.Data();
        data.overrides.putAll(snapshot.get().overrides());
        data.removed.addAll(snapshot.get().removed());
        data.removed.removeAll(data.overrides.keySet());
        data.origins.putAll(snapshot.get().origins());
        data = RecipeStore.fitToCurrent(server, data); // KubeJS の自動IDは、バックアップしたときと変わっていることがある
        try {
            RecipeStore.Data now = currentState(server);
            PendingAuthors.Others others = PendingAuthors.lost(player, now, data);
            if (others != null && !others.token().equals(packet.json())) {
                if (!packet.json().isEmpty()) {
                    // 確認のあとに反映待ちが変わったときも、token が合わないのでもう一度聞く
                    reply(player, packet, false, LOAD_OTHERS, others.count() + "\t" + others.names(), others.token());
                    return;
                }
                // 古い版のクライアントには確認を出せないので、消える前の状態をバックアップに残す
                int kept = createBackup(server, now, now() + " 読み込み前 / before loading #" + slot);
                RecipeCraft.LOGGER.info("Kept {} pending recipe edits by {} as backup #{}",
                        others.count(), others.names(), kept);
            }
            RecipeStore.save(server, data);
        } catch (IOException e) {
            RecipeCraft.LOGGER.error("Failed to save recipe edits", e);
            reply(player, packet, false, "msg.recipecraft.invalid", String.valueOf(e.getMessage()), "");
            return;
        }
        StagedEdits.clear(); // 溜めているだけの編集は捨てる（バックアップの状態にするため）
        Set<ResourceLocation> changed = RecipeStore.diff(RecipeStore.applied(), data); // 反映待ちになるレシピ
        PendingAuthors.replaceAll(changed, player);

        RecipeCraft.LOGGER.info("{} loaded recipe backup #{} ({} recipes pending)",
                player.getGameProfile().getName(), slot, changed.size());
        // 反映待ちのID（エディタの「反映する(N)」の数用）。パケットの上限を超えないように、多すぎる分は送らない（数は detail で送る）
        JsonArray ids = new JsonArray();
        int chars = 2;
        for (ResourceLocation id : changed) {
            chars += id.toString().length() + 3;
            if (chars > 200000) {
                break;
            }
            ids.add(id.toString());
        }
        reply(player, packet, true, "msg.recipecraft.backup_loaded", String.valueOf(changed.size()), ids.toString());
    }

    private static void backupDelete(ServerPlayer player, ActionPacket packet, MinecraftServer server) {
        boolean ok = RecipeBackups.delete(server, slotOf(packet.id()));
        reply(player, packet, ok, ok ? "msg.recipecraft.backup_deleted" : "msg.recipecraft.backup_not_found", "", "");
    }

    /** バックアップをコードにしてクライアントへ送る（大きいときは分けて送る）。json は "file" か "code"。 */
    private static void backupExport(ServerPlayer player, ActionPacket packet, MinecraftServer server) {
        if (CURRENT.equals(packet.id().getPath())) {
            exportCurrent(player, packet, server);
            return;
        }
        Optional<BackupCodec.Snapshot> snapshot = RecipeBackups.read(server, slotOf(packet.id()));
        if (snapshot.isEmpty()) {
            reply(player, packet, false, "msg.recipecraft.backup_not_found", "", "");
            return;
        }
        String mode = "code".equals(packet.json()) ? "code" : "file";
        sendExport(player, packet, mode, BackupCodec.encode(snapshot.get()));
    }

    /** BACKUP_EXPORT の id がこれなら、バックアップではなく今の編集内容。古い版のサーバーは「見つかりません」を返す。 */
    public static final String CURRENT = "current";

    /** 今の編集内容（反映待ちも含む）を、KubeJS のスクリプトを作るのに要る情報と一緒に送る。スクリプトにするのはクライアント。 */
    private static void exportCurrent(ServerPlayer player, ActionPacket packet, MinecraftServer server) {
        RecipeStore.Data data;
        try {
            data = currentState(server);
        } catch (IOException e) {
            RecipeCraft.LOGGER.error("Failed to read recipe edits", e);
            reply(player, packet, false, "msg.recipecraft.invalid", String.valueOf(e.getMessage()), "");
            return;
        }
        if (data.overrides.isEmpty() && data.removed.isEmpty()) {
            reply(player, packet, false, "msg.recipecraft.kubejs_nothing", "", "");
            return;
        }
        JsonObject root = BackupCodec.toJson(new BackupCodec.Snapshot("", System.currentTimeMillis(),
                data.overrides, data.removed, Map.of()));
        JsonObject scripted = new JsonObject();
        JsonArray changed = new JsonArray();
        for (ResourceLocation id : data.ids()) {
            Recipe<?> original = RecipeStore.original(server, id);
            if (original == null) {
                continue; // 新規作成したレシピ
            }
            Optional<JsonObject> file = RecipeStore.readOriginal(server, id);
            if (file.isEmpty()) {
                JsonObject content = CurrentRecipe.content(server, id, original);
                scripted.add(id.toString(), content == null ? new JsonObject() : content);
            } else if (!CurrentRecipe.json(server, id, original).equals(file)) {
                changed.add(id.toString());
            }
        }
        root.add(KubeScript.SCRIPTED, scripted);
        root.add(KubeScript.CHANGED, changed);
        sendExport(player, packet, "kubejs", BackupCodec.encode(root));
    }

    private static void sendExport(ServerPlayer player, ActionPacket packet, String mode, String code) {
        List<String> parts = BackupCodec.split(code, EXPORT_PART_CHARS);
        for (int i = 0; i < parts.size(); i++) {
            sendResult(player, new ResultPacket(ActionPacket.Action.BACKUP_EXPORT, packet.id(), true, mode,
                    i + "/" + parts.size(), parts.get(i)));
        }
    }

    /** 分けて届いたコードをつなげて、新しいバックアップとして取り込む。id は recipecraft:import/番号/全体の数。 */
    private static void backupImport(ServerPlayer player, ActionPacket packet, MinecraftServer server) {
        UUID uuid = player.getUUID();
        int index;
        int total;
        try {
            String[] path = packet.id().getPath().split("/");
            index = Integer.parseInt(path[1]);
            total = Integer.parseInt(path[2]);
        } catch (RuntimeException e) {
            index = -1;
            total = 0;
        }
        if (index == 0) {
            IMPORT_BUFFERS.put(uuid, new StringBuilder());
            IMPORT_NEXT.put(uuid, 0);
        }
        StringBuilder buffer = IMPORT_BUFFERS.get(uuid);
        Integer next = IMPORT_NEXT.get(uuid);
        if (buffer == null || next == null || index != next || total <= 0 || total > MAX_IMPORT_PARTS) {
            IMPORT_BUFFERS.remove(uuid);
            IMPORT_NEXT.remove(uuid);
            if (index == 0 || buffer != null) {
                reply(player, packet, false, "msg.recipecraft.backup_bad_code", "", "");
            }
            return;
        }
        buffer.append(packet.json());
        IMPORT_NEXT.put(uuid, index + 1);
        if (index + 1 < total) {
            return; // 続きを待つ
        }
        IMPORT_BUFFERS.remove(uuid);
        IMPORT_NEXT.remove(uuid);

        BackupCodec.Snapshot snapshot;
        try {
            snapshot = BackupCodec.decode(buffer.toString());
        } catch (RuntimeException e) {
            reply(player, packet, false, "msg.recipecraft.backup_bad_code", "", "");
            return;
        }
        if (snapshot.isEmpty()) {
            reply(player, packet, false, "msg.recipecraft.backup_import_empty", "", "");
            return;
        }
        // このワールドで使えないレシピ（必要なmodが無いなど）を数えておく。取り込み自体はそのまま行う
        int invalid = 0;
        for (Map.Entry<ResourceLocation, JsonObject> e : snapshot.overrides().entrySet()) {
            try {
                RecipeStore.validate(e.getKey(), e.getValue());
            } catch (Exception ex) {
                invalid++;
            }
        }
        String name = snapshot.name().isBlank() ? now() : snapshot.name();
        try {
            int slot = RecipeBackups.create(server, snapshot.withName(name, System.currentTimeMillis()));
            RecipeCraft.LOGGER.info("{} imported recipe backup #{} ({} recipes, {} unusable)",
                    player.getGameProfile().getName(), slot, snapshot.size(), invalid);
            if (invalid == 0) {
                reply(player, packet, true, "msg.recipecraft.backup_imported", String.valueOf(slot), "");
            } else {
                reply(player, packet, true, "msg.recipecraft.backup_imported_invalid", slot + "\t" + invalid, "");
            }
        } catch (IOException e) {
            RecipeCraft.LOGGER.error("Failed to import backup", e);
            reply(player, packet, false, "msg.recipecraft.invalid", String.valueOf(e.getMessage()), "");
        }
    }

    private static void sendResult(ServerPlayer player, ResultPacket result) {
        NetworkHandler.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), result);
    }

    /**
     * SAVE / DELETE / RESTORE。
     * <ul>
     *     <li>そのまま: ファイルに書いて、すぐ全員に反映する（反映待ちの分も一緒に反映される）</li>
     *     <li>saveOnly: ファイルにだけ書く。サーバーのレシピも他のプレイヤーの画面も、「反映する」まで変わらない</li>
     *     <li>defer: ファイルにも書かずに溜めておく（古い版のクライアント用）</li>
     * </ul>
     */
    private static void edit(ServerPlayer player, ActionPacket packet, MinecraftServer server, ResourceLocation id) {
        JsonObject json = null;
        if (packet.action() == ActionPacket.Action.SAVE) {
            try {
                JsonElement element = JsonParser.parseString(packet.json());
                if (!element.isJsonObject()) {
                    throw new IllegalArgumentException("JSON object expected");
                }
                json = element.getAsJsonObject();
                RecipeStore.validate(id, json);
            } catch (Exception e) {
                reply(player, packet, false, "msg.recipecraft.invalid", String.valueOf(e.getMessage()), "");
                return;
            }
        }
        if (packet.defer() && !packet.saveOnly()) {
            StagedEdits.put(id, new StagedEdits.StagedEdit(packet.action(), json));
            PendingAuthors.put(id, player);
            reply(player, packet, true, "msg.recipecraft.staged", "", "");
            return;
        }

        String who = player.getGameProfile().getName();
        try {
            RecipeStore.Data data = RecipeStore.load(server);
            StagedEdits.edit(data, packet.action(), id, json);
            RecipeStore.save(server, data);
            StagedEdits.remove(id); // 溜めていた同じレシピの編集より、あとの保存を優先する
            if (packet.saveOnly()) {
                PendingAuthors.put(id, player);
                RecipeCraft.LOGGER.info("{} saved recipe {} ({}, not applied yet)", who, id, packet.action());
                reply(player, packet, true, "msg.recipecraft.saved_only", "", "");
                return;
            }
            Set<ResourceLocation> changed = RecipeStore.applyFile(server);
            changed.add(id);
            RecipeStore.sync(server, changed);
        } catch (IOException e) {
            RecipeCraft.LOGGER.error("Failed to save recipe edits", e);
            reply(player, packet, false, "msg.recipecraft.invalid", String.valueOf(e.getMessage()), "");
            return;
        }
        RecipeCraft.LOGGER.info("{} changed recipe {} ({})", who, id, packet.action());
        reply(player, packet, true, switch (packet.action()) {
            case SAVE -> "msg.recipecraft.saved";
            case DELETE -> "msg.recipecraft.deleted";
            default -> "msg.recipecraft.restored";
        }, "", "");
    }

    private static void load(ServerPlayer player, ActionPacket packet, MinecraftServer server, ResourceLocation id) {
        RecipeStore.Data data;
        try {
            data = currentState(server);
        } catch (IOException e) {
            RecipeCraft.LOGGER.error("Failed to read recipe edits", e);
            reply(player, packet, false, "msg.recipecraft.invalid", String.valueOf(e.getMessage()), "");
            return;
        }
        JsonObject edited = data.overrides.get(id);
        if (edited != null) {
            reply(player, packet, true, "msg.recipecraft.loaded_override", "", RecipeStore.pretty(edited));
            return;
        }
        // KubeJS などが変えた・足したレシピも、いまゲーム内で使われている中身で開く
        Recipe<?> recipe = RecipeStore.original(server, id);
        Optional<JsonObject> json = recipe != null
                ? CurrentRecipe.json(server, id, recipe) : RecipeStore.readOriginal(server, id);
        if (json.isEmpty()) {
            reply(player, packet, false, "msg.recipecraft.not_found", "", "");
            return;
        }
        String key = data.removed.contains(id) ? "msg.recipecraft.loaded_removed"
                // 古い版のクライアントはこの文章を持っていない
                : recipe == null && MarksPacket.supported(player) ? "msg.recipecraft.loaded_gone" : "msg.recipecraft.loaded";
        reply(player, packet, true, key, "", RecipeStore.pretty(json.get()));
    }

    /** 反映待ちの編集（「一旦保存」・読み込んだバックアップ・溜めた編集）を反映し、変わったレシピだけを全員に送る。 */
    private static void applyPending(ServerPlayer player, ActionPacket packet, MinecraftServer server) {
        try {
            if (!StagedEdits.view().isEmpty()) {
                RecipeStore.save(server, currentState(server)); // ファイルへの書き込みはここで1回だけ
                StagedEdits.clear();
            }
            Set<ResourceLocation> changed = RecipeStore.applyFile(server);
            if (changed.isEmpty()) {
                reply(player, packet, true, "msg.recipecraft.nothing_pending", "", "");
                return;
            }
            RecipeStore.sync(server, changed);
            RecipeCraft.LOGGER.info("{} applied {} recipe edits", player.getGameProfile().getName(), changed.size());
            reply(player, packet, true, "msg.recipecraft.applied", String.valueOf(changed.size()), "");
        } catch (IOException e) {
            RecipeCraft.LOGGER.error("Failed to apply recipe edits", e);
            reply(player, packet, false, "msg.recipecraft.invalid", String.valueOf(e.getMessage()), "");
        }
    }

    /** 途中まで届いた取り込みを捨てる（ログアウトしたとき）。 */
    public static void forgetImport(UUID player) {
        IMPORT_BUFFERS.remove(player);
        IMPORT_NEXT.remove(player);
    }

    /** サーバーの開始・停止時。 */
    public static void reset() {
        IMPORT_BUFFERS.clear();
        IMPORT_NEXT.clear();
        StagedEdits.clear();
        PendingAuthors.clear();
    }

    private static void reply(ServerPlayer player, ActionPacket request, boolean ok,
                              String messageKey, String detail, String json) {
        // エラーの説明にはレシピのJSONがまるごと入ることがある。長すぎると送れない（切断される）ので短くする
        String d = detail.length() > MAX_DETAIL ? detail.substring(0, MAX_DETAIL) + "…" : detail;
        if (json.length() > MAX_REPLY_JSON) {
            sendResult(player, new ResultPacket(request.action(), request.id(), false, "msg.recipecraft.too_large", "", ""));
            return;
        }
        sendResult(player, new ResultPacket(request.action(), request.id(), ok, messageKey, d, json));
    }
}
