//#file-if AFK
package com.eeeeeeruki.minecrafttweak.mixin.afk;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.objects.ObjectSet;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TickingTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(DistanceManager.class)
public interface AfkDistanceManagerAccess {
    @Accessor("tickingTicketsTracker")
    TickingTracker minecrafttweak$tracker();

    @Accessor("playersPerChunk")
    Long2ObjectMap<ObjectSet<ServerPlayer>> minecrafttweak$playersPerChunk();

    @Invoker("getPlayerTicketLevel")
    int minecrafttweak$playerTicketLevel();
}
