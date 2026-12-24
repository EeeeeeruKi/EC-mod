//#file-if AFK
package com.eeeeeeruki.minecrafttweak.server.afk;

import com.eeeeeeruki.minecrafttweak.feature.world.AfkFeature;
import com.eeeeeeruki.minecrafttweak.mixin.afk.AfkDistanceManagerAccess;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectSet;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.server.level.TickingTracker;
import net.minecraft.world.level.ChunkPos;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * AFK状態の人の周りの演算距離を短くする。
 * バニラは「人のいるチャンク」に演算用のチケットを置く。そのチャンクに AFK の人しかいないときだけ、短いチケットに置きかえる。
 * （近くにふつうの人がいれば、その人の分はいつもどおり動く）
 */
final class AfkChunks {
    private static final TicketType<ChunkPos> TICKET = TicketType.create("minecrafttweak_afk", Comparator.comparingLong(ChunkPos::toLong));
    /** ワールドごとの、短いチケットを置いたチャンクとその値。 */
    private static final Map<ServerLevel, Long2IntOpenHashMap> PLACED = new HashMap<>();

    private AfkChunks() {
    }

    static void update(Collection<ServerPlayer> away, boolean refresh) {
        if (away.isEmpty() && PLACED.isEmpty()) {
            return;
        }
        int distance = AfkFeature.get(AfkFeature.INSTANCE.simulationDistance, 4);
        int level = Math.max(0, ChunkLevel.byStatus(FullChunkStatus.ENTITY_TICKING) - distance);
        for (ServerPlayer p : away) {
            long pos = p.getLastSectionPos().chunk().toLong();
            Long2IntOpenHashMap placed = PLACED.get(p.serverLevel());
            AfkDistanceManagerAccess dm = access(p.serverLevel());
            if ((placed == null || !placed.containsKey(pos)) && onlyAway(dm, pos) && level > dm.minecrafttweak$playerTicketLevel()) {
                ChunkPos chunk = new ChunkPos(pos);
                TickingTracker tracker = dm.minecrafttweak$tracker();
                tracker.addTicket(TICKET, chunk, level, chunk);
                tracker.removeTicket(TicketType.PLAYER, chunk, dm.minecrafttweak$playerTicketLevel(), chunk);
                PLACED.computeIfAbsent(p.serverLevel(), l -> new Long2IntOpenHashMap()).put(pos, level);
            }
        }
        for (Iterator<Map.Entry<ServerLevel, Long2IntOpenHashMap>> it = PLACED.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<ServerLevel, Long2IntOpenHashMap> e = it.next();
            AfkDistanceManagerAccess dm = access(e.getKey());
            TickingTracker tracker = dm.minecrafttweak$tracker();
            for (Iterator<Long2IntMap.Entry> chunks = e.getValue().long2IntEntrySet().iterator(); chunks.hasNext(); ) {
                Long2IntMap.Entry c = chunks.next();
                ChunkPos chunk = new ChunkPos(c.getLongKey());
                int normal = dm.minecrafttweak$playerTicketLevel();
                if (onlyAway(dm, c.getLongKey()) && c.getIntValue() == level && level > normal) {
                    if (refresh) { // ふつうの人が通りすぎたあとに残ったチケットを片づける
                        tracker.removeTicket(TicketType.PLAYER, chunk, normal, chunk);
                    }
                    continue;
                }
                ObjectSet<ServerPlayer> here = dm.minecrafttweak$playersPerChunk().get(c.getLongKey());
                if (here != null && !here.isEmpty()) {
                    tracker.addTicket(TicketType.PLAYER, chunk, normal, chunk);
                }
                tracker.removeTicket(TICKET, chunk, c.getIntValue(), chunk);
                chunks.remove();
            }
            if (e.getValue().isEmpty()) {
                it.remove();
            }
        }
    }

    static void clear(MinecraftServer server) {
        PLACED.clear();
    }

    private static AfkDistanceManagerAccess access(ServerLevel level) {
        return (AfkDistanceManagerAccess) level.getChunkSource().chunkMap.getDistanceManager();
    }

    /** このチャンクにいるのが AFK状態の人だけか（だれもいなければ false）。 */
    private static boolean onlyAway(AfkDistanceManagerAccess dm, long chunk) {
        ObjectSet<ServerPlayer> here = dm.minecrafttweak$playersPerChunk().get(chunk);
        if (here == null || here.isEmpty()) {
            return false;
        }
        for (ServerPlayer p : here) {
            if (!AfkRules.isAway(p)) {
                return false;
            }
        }
        return true;
    }
}
