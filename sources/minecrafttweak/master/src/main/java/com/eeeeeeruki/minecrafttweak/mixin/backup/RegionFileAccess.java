//#file-if FTBB
package com.eeeeeeruki.minecrafttweak.mixin.backup;

import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.RegionFile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** リージョンファイルの頭に、そのチャンクの場所が書いてあるか（0 なら、まだ作られていないチャンク）。 */
@Mixin(RegionFile.class)
public interface RegionFileAccess {
    @Invoker("getOffset")
    int minecrafttweak$getOffset(ChunkPos pos);
}
