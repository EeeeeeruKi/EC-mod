//#file-if FTBB
package com.eeeeeeruki.minecrafttweak.server.backup;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.feature.world.FtbBackupsFeature;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * FTB Backups 2 のバックアップを使う処理の中心。
 * - 戻すバックアップを決めて（pending）サーバーを止め、止まってファイルを閉じたあと（MinecraftServer.stopServer の最後）に入れかえる。
 * - 読み込めなかったチャンクを、新しいバックアップから順に探して返す（RegionFileStorage の mixin から呼ぶ）。
 */
public final class BackupManager {
    private BackupManager() {
    }

    private static volatile MinecraftServer server;
    private static volatile Path pendingWorld;
    private static volatile FtbBackups.Entry pendingBackup;
    /** 一人用で戻し終わったワールドのフォルダ名（クライアントが開きなおすのに使う）。失敗したら "" 。 */
    public static volatile String restoredWorld;
    private static long noticeWindow;
    private static int noticeCount;

    /** MinecraftServer.loadLevel の頭（mixin）。 */
    public static void onServerStarting(MinecraftServer s) {
        server = s;
    }

    public static MinecraftServer server() {
        return server;
    }

    public static Path worldOf(MinecraftServer s) {
        return s.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
    }

    public static List<FtbBackups.Entry> backups(MinecraftServer s) {
        return FtbBackups.list(worldOf(s));
    }

    /** 戻すバックアップを決めて、サーバーを止める。 */
    public static void scheduleRestore(MinecraftServer s, FtbBackups.Entry backup) {
        pendingWorld = worldOf(s);
        pendingBackup = backup;
        restoredWorld = null;
        MinecraftTweak.LOGGER.info("minEcraft twEEk: restoring {} from FTB Backups 2 backup {} after the server stops", pendingWorld, backup.location());
        if (s.isDedicatedServer()) {
            s.halt(false);
        } else {
            com.eeeeeeruki.minecrafttweak.client.backup.BackupClient.leaveAndReopen(pendingWorld.getFileName().toString());
        }
    }

    /** MinecraftServer.stopServer の最後（mixin）。ワールドのファイルはもう閉じている。 */
    public static void onServerStopped(MinecraftServer s) {
        if (server == s) {
            server = null;
        }
        Path world = pendingWorld;
        FtbBackups.Entry backup = pendingBackup;
        pendingWorld = null;
        pendingBackup = null;
        if (world == null || backup == null) {
            return;
        }
        try {
            Path old = FtbBackups.restore(world, backup);
            MinecraftTweak.LOGGER.info("minEcraft twEEk: restored {} from {} (the previous world was kept as {})", world, backup.location(), old);
            if (s.isDedicatedServer()) {
                MinecraftTweak.LOGGER.info("minEcraft twEEk: the world was restored. Please start the server again.");
            }
            restoredWorld = world.getFileName().toString();
        } catch (Exception e) {
            MinecraftTweak.LOGGER.error("minEcraft twEEk: could not restore the world from {}", backup.location(), e);
            restoredWorld = "";
        }
    }

    // ---------------------------------------------------------------- チャンク

    /**
     * 読み込めなかったチャンクを、新しいバックアップから順に探す（解凍した NBT を返す。なければ null）。
     * folder はリージョンファイルのフォルダ（region、DIM-1/region、entities、poi など）。
     */
    public static byte[] recoverChunk(Path folder, ChunkPos pos) {
        if (!FtbBackupsFeature.chunkRecoveryOn()) {
            return null;
        }
        try {
            Path dir = folder.toAbsolutePath().normalize();
            Path world = dir;
            int up = 0;
            while (world != null && !Files.isRegularFile(world.resolve("level.dat")) && up++ < 6) {
                world = world.getParent();
            }
            if (world == null || !Files.isRegularFile(world.resolve("level.dat"))) {
                return null;
            }
            String rel = world.relativize(dir).toString().replace('\\', '/');
            String prefix = rel.isEmpty() ? "" : rel + "/";
            int x = pos.x;
            int z = pos.z;
            String region = prefix + "r." + (x >> 5) + "." + (z >> 5) + ".mca";
            for (FtbBackups.Entry backup : FtbBackups.list(world)) {
                try {
                    byte[] nbt = FtbBackups.chunkFromRegion(FtbBackups.readFile(backup, region), x, z, name -> {
                        try {
                            return FtbBackups.readFile(backup, prefix + name);
                        } catch (Exception e) {
                            return null;
                        }
                    });
                    if (nbt != null && FtbBackups.validNbt(nbt)) {
                        MinecraftTweak.LOGGER.warn("minEcraft twEEk: chunk {} in {} could not be read, loaded it from FTB Backups 2 backup {}", pos, rel, backup.location());
                        notifyOps(x, z, rel, backup.label());
                        return nbt;
                    }
                } catch (Exception e) {
                    MinecraftTweak.LOGGER.debug("minEcraft twEEk: could not read chunk {} from {}", pos, backup.location(), e);
                }
            }
            MinecraftTweak.LOGGER.warn("minEcraft twEEk: chunk {} in {} could not be read and was not found in the FTB Backups 2 backups", pos, rel);
        } catch (Exception e) {
            MinecraftTweak.LOGGER.debug("minEcraft twEEk: chunk recovery failed for {}", pos, e);
        }
        return null;
    }

    /** OP（レベル2から）に知らせる。たくさん続くときは1分に10件まで。 */
    private static void notifyOps(int x, int z, String folder, String backup) {
        MinecraftServer s = server;
        if (s == null) {
            return;
        }
        synchronized (BackupManager.class) {
            long now = System.currentTimeMillis();
            if (now - noticeWindow > 60_000) {
                noticeWindow = now;
                noticeCount = 0;
            }
            if (++noticeCount > 10) {
                return;
            }
        }
        Component msg = Component.translatableWithFallback("minecrafttweak.ftb_backups.chunk_restored",
                "Chunk (%s, %s) in %s could not be read, so it was loaded from the FTB Backups 2 backup %s.",
                x, z, folder, backup).withStyle(ChatFormatting.YELLOW);
        s.execute(() -> {
            for (ServerPlayer p : s.getPlayerList().getPlayers()) {
                if (p.hasPermissions(2)) {
//#if MC<11900
                    com.eeeeeeruki.minecrafttweak.compat.Texts.sendSystem(p, msg);
//#else
                    p.sendSystemMessage(msg);
//#endif
                }
            }
        });
    }
}
