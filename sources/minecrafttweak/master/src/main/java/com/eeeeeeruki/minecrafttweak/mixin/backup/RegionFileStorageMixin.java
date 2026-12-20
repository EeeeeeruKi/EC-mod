//#file-if FTBB
package com.eeeeeeruki.minecrafttweak.mixin.backup;

import com.eeeeeeruki.minecrafttweak.server.backup.BackupManager;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionFileStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.io.ByteArrayInputStream;
import java.io.DataInput;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Path;

/**
 * 読み込めなかったチャンクを、FTB Backups 2 のバックアップから読む。
 * - リージョンファイルの頭には場所があるのに中身が読めない（壊れている・途中で切れている）
 * - 中身の NBT が読めない
 * のどちらかのとき、新しいバックアップから順に同じチャンクを探して、その NBT を返す。
 */
@Mixin(RegionFileStorage.class)
public abstract class RegionFileStorageMixin {
    @Shadow
    @Final
    private Path folder;

    @Redirect(method = "read", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/storage/RegionFile;getChunkDataInputStream(Lnet/minecraft/world/level/ChunkPos;)Ljava/io/DataInputStream;"))
    private DataInputStream minecrafttweak$backupStream(RegionFile file, ChunkPos pos) throws IOException {
        DataInputStream in = null;
        IOException error = null;
        try {
            in = file.getChunkDataInputStream(pos);
        } catch (IOException e) {
            error = e;
        }
        if (in == null && (error != null || ((RegionFileAccess) file).minecrafttweak$getOffset(pos) != 0)) {
            byte[] nbt = BackupManager.recoverChunk(folder, pos);
            if (nbt != null) {
                return new DataInputStream(new ByteArrayInputStream(nbt));
            }
        }
        if (error != null) {
            throw error;
        }
        return in;
    }

    @Redirect(method = "read", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/nbt/NbtIo;read(Ljava/io/DataInput;)Lnet/minecraft/nbt/CompoundTag;"))
    private CompoundTag minecrafttweak$backupNbt(DataInput input, ChunkPos pos) throws IOException {
        try {
            return NbtIo.read(input);
        } catch (IOException | RuntimeException e) {
            byte[] nbt = BackupManager.recoverChunk(folder, pos);
            if (nbt != null) {
                return NbtIo.read(new DataInputStream(new ByteArrayInputStream(nbt)));
            }
            throw e;
        }
    }
}
