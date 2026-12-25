//#file-if EASYSET
package com.eeeeeeruki.minecrafttweak.mixin.easy;

import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.dedicated.DedicatedServerSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(DedicatedServer.class)
public interface EasyServerAccess {
    @Accessor("settings")
    DedicatedServerSettings minecrafttweak$settings();
}
