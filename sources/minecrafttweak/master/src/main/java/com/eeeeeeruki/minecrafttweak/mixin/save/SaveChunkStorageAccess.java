//#file-if SAVESCREEN
package com.eeeeeeruki.minecrafttweak.mixin.save;

import net.minecraft.world.level.chunk.storage.ChunkStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.concurrent.CompletableFuture;

/** ワールドの保存画面:「もう一度保存」でチャンクの書き込みを待ちなおすため。 */
@Mixin(ChunkStorage.class)
public interface SaveChunkStorageAccess {
    @Invoker("synchronize")
    CompletableFuture<Void> minecrafttweak$synchronize(boolean flush);
}
