package com.example.recipecraft.server;

import com.example.recipecraft.RecipeCraft;
import com.example.recipecraft.util.BackupCodec;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * ワールドごとのバックアップ。改変・新規作成したレシピのJSONと、削除したレシピのIDを保存する。
 * 保存先: ワールドフォルダ/recipecraft/backups/backup_番号.json（中身は書き出したファイルと同じ形式）
 */
public final class RecipeBackups {
    public record Info(int slot, String name, long created, int count, int removed) {
    }

    private RecipeBackups() {
    }

    private static Path dir(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("recipecraft").resolve("backups");
    }

    private static Path file(MinecraftServer server, int slot) {
        return dir(server).resolve("backup_" + slot + ".json");
    }

    private static int slotOf(Path path) {
        String n = path.getFileName().toString();
        if (!n.startsWith("backup_") || !n.endsWith(".json")) {
            return -1;
        }
        try {
            return Integer.parseInt(n.substring(7, n.length() - 5));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public static List<Info> list(MinecraftServer server) {
        List<Info> result = new ArrayList<>();
        Path d = dir(server);
        if (!Files.isDirectory(d)) {
            return result;
        }
        try (Stream<Path> files = Files.list(d)) {
            for (Path p : (Iterable<Path>) files::iterator) {
                int slot = slotOf(p);
                if (slot < 0) {
                    continue;
                }
                try {
                    BackupCodec.Snapshot s = BackupCodec.fromJson(
                            JsonParser.parseString(Files.readString(p, StandardCharsets.UTF_8)).getAsJsonObject());
                    result.add(new Info(slot, s.name(), s.created(), s.size(), s.removed().size()));
                } catch (Exception e) {
                    RecipeCraft.LOGGER.warn("Could not read backup {}", p, e);
                }
            }
        } catch (IOException e) {
            RecipeCraft.LOGGER.error("Could not list backups", e);
        }
        result.sort((a, b) -> Integer.compare(a.slot(), b.slot()));
        return result;
    }

    /** 新しい番号でバックアップを作り、その番号を返す。 */
    public static int create(MinecraftServer server, BackupCodec.Snapshot snapshot) throws IOException {
        int slot = 1;
        for (Info info : list(server)) {
            slot = Math.max(slot, info.slot() + 1);
        }
        while (Files.exists(file(server, slot))) {
            slot++; // 壊れていて一覧に出ないバックアップを上書きしない
        }
        Files.createDirectories(dir(server));
        Path f = file(server, slot);
        Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
        Files.writeString(tmp, BackupCodec.pretty(snapshot), StandardCharsets.UTF_8);
        Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
        return slot;
    }

    public static Optional<BackupCodec.Snapshot> read(MinecraftServer server, int slot) {
        if (slot < 0) {
            return Optional.empty();
        }
        Path f = file(server, slot);
        if (!Files.exists(f)) {
            return Optional.empty();
        }
        try {
            return Optional.of(BackupCodec.fromJson(
                    JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject()));
        } catch (Exception e) {
            RecipeCraft.LOGGER.error("Could not read backup {}", f, e);
            return Optional.empty();
        }
    }

    public static boolean delete(MinecraftServer server, int slot) {
        if (slot < 0) {
            return false;
        }
        try {
            return Files.deleteIfExists(file(server, slot));
        } catch (IOException e) {
            RecipeCraft.LOGGER.error("Could not delete backup {}", slot, e);
            return false;
        }
    }

    /** 一覧をクライアントへ送るJSON。 */
    public static String listJson(MinecraftServer server) {
        JsonArray arr = new JsonArray();
        for (Info i : list(server)) {
            JsonObject o = new JsonObject();
            o.addProperty("slot", i.slot());
            o.addProperty("name", i.name());
            o.addProperty("created", i.created());
            o.addProperty("count", i.count());
            o.addProperty("removed", i.removed());
            arr.add(o);
        }
        return arr.toString();
    }
}
