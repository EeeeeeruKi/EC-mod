//#file-if EASYSET
package com.eeeeeeruki.minecrafttweak.mixin.easy;

import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(PlayerList.class)
public interface EasyPlayersAccess {
    @Mutable
    @Accessor("maxPlayers")
    void minecrafttweak$setMaxPlayers(int max);
}
