//#file-if EASYSET
package com.eeeeeeruki.minecrafttweak.mixin.easy;

import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(MinecraftServer.class)
public interface EasySpawnAccess {
    @Invoker("updateMobSpawningFlags")
    void minecrafttweak$updateSpawning();
}
