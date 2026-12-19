//#file-if SAVESCREEN
package com.eeeeeeruki.minecrafttweak.mixin.save;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** ワールドの保存画面:「もう一度保存」で level.dat を書くため。 */
@Mixin(MinecraftServer.class)
public interface SaveServerAccess {
    @Accessor("storageSource")
    LevelStorageSource.LevelStorageAccess minecrafttweak$storage();
}
