//#file-if AUTOTPS
package com.eeeeeeruki.minecrafttweak.server.tps;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.feature.world.AutoTpsFeature;
import com.eeeeeeruki.minecrafttweak.mixin.tps.AutoTpsAttackAccessor;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerTickRateManager;
import net.minecraft.server.level.ServerPlayer;

import java.util.Arrays;

/**
 * 100ティックごとに、実際のTPSと1ティックの処理時間を見て速さを決める。
 * 下げるのは続けて2回遅い時、上げるのは続けて6回（約30秒）余裕がある時に1ずつ。
 * /tick rate などで別の速さになっている間は、何もしない。
 *
 * TT20 がある時は、下げた速さをクライアントに知らせない（クライアントは20のまま）。
 * サーバーの処理の回数だけが減り、食べる・掘るなどの遅れは TT20 が埋める。
 */
public final class AutoTps {
    private static final int NORMAL = 20;
    private static final int WINDOW = 100;
    /** これより長く止まった（ポーズなど）ら、測りなおす。 */
    private static final long GAP = 2_000_000_000L;
    private static final int LOWER_AFTER = 2;
    private static final int RAISE_AFTER = 6;

    private static MinecraftServer current;
    private static int applied = NORMAL;
    private static long windowStart;
    private static long lastTick;
    private static int count;
    private static int slowCount;
    private static int roomCount;
    /** 攻撃の溜めの、遅れている分（ティック）。TT20 はここを埋めないので、こっちで足す。 */
    private static double missedTicks;
    private static Boolean tt20;

    private AutoTps() {
    }

    private static boolean hasTt20() {
        if (tt20 == null) {
//#if FABRIC
            tt20 = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("tt20");
//#elif NEO21
            tt20 = net.neoforged.fml.ModList.get().isLoaded("tt20");
//#else
            tt20 = net.minecraftforge.fml.ModList.get().isLoaded("tt20");
//#endif
        }
        return tt20;
    }

    /** クライアントに本当の速さを知らせず、20のままにするか。 */
    public static boolean hidesFromClients(float rate) {
        return applied != NORMAL && rate == applied && hasTt20();
    }

    private static void keepAttackSpeed(MinecraftServer server) {
        missedTicks += (double) NORMAL / applied - 1.0;
        int add = (int) missedTicks;
        if (add <= 0) {
            return;
        }
        missedTicks -= add;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            AutoTpsAttackAccessor attack = (AutoTpsAttackAccessor) player;
            attack.minecrafttweak$setAttackTicks(attack.minecrafttweak$getAttackTicks() + add);
        }
    }

    public static void tick(MinecraftServer server) {
        if (server != current) {
            current = server;
            applied = NORMAL;
            reset();
        }
        AutoTpsFeature feature = AutoTpsFeature.INSTANCE;
        if (feature == null) {
            return;
        }
        ServerTickRateManager rates = server.tickRateManager();
        float rate = rates.tickrate();
        if (!feature.isEnabled() || server.getPlayerList().getPlayerCount() == 0) {
            if (applied != NORMAL && rate == applied) {
                rates.setTickRate(NORMAL);
            }
            applied = NORMAL;
            reset();
            return;
        }
        if (rate != applied) {
            if (rate != NORMAL) {
                reset();
                return;
            }
            applied = NORMAL;
        }
        if (rates.isFrozen() || rates.isSprinting() || rates.isSteppingForward()) {
            reset();
            return;
        }
        if (hidesFromClients(rate)) {
            keepAttackSpeed(server);
        }
        long now = System.nanoTime();
        if (lastTick == 0 || now - lastTick > GAP) {
            lastTick = now;
            windowStart = now;
            count = 0;
            return;
        }
        lastTick = now;
        if (++count < WINDOW) {
            return;
        }
        double actual = count * 1.0e9 / (now - windowStart);
        windowStart = now;
        count = 0;
        adjust(server, feature, actual, workMillis(server));
    }

    private static void adjust(MinecraftServer server, AutoTpsFeature feature, double actual, double work) {
        int min = feature.minTps.get();
        boolean slow = work > 1000.0 / applied * 0.95 || actual < applied * 0.92;
        if (slow && applied > min) {
            roomCount = 0;
            if (++slowCount < LOWER_AFTER) {
                return;
            }
            slowCount = 0;
            double possible = Math.min(1000.0 / (work * 1.1), actual);
            change(server, feature, (int) Math.max(min, Math.min(applied - 1, Math.floor(possible))), work);
        } else if (!slow && applied < NORMAL && work * 1.15 < 1000.0 / (applied + 1) && actual > applied * 0.97) {
            slowCount = 0;
            if (++roomCount >= RAISE_AFTER) {
                roomCount = 0;
                change(server, feature, applied + 1, work);
            }
        } else {
            slowCount = 0;
            roomCount = 0;
        }
    }

    /** 直近の1ティックの処理時間の平均（長い方の5個は、一瞬の固まりとして外す）。 */
    private static double workMillis(MinecraftServer server) {
        long[] times = server.getTickTimesNanos().clone();
        Arrays.sort(times);
        int n = Math.max(1, times.length - 5);
        long sum = 0;
        for (int i = 0; i < n; i++) {
            sum += times[i];
        }
        return sum / (double) n / 1.0e6;
    }

    private static void change(MinecraftServer server, AutoTpsFeature feature, int next, double work) {
        int before = applied;
        applied = next;
        server.tickRateManager().setTickRate(next);
        MinecraftTweak.LOGGER.info("minEcraft twEEk: tick rate {} -> {} ({} ms per tick)", before, next, Math.round(work));
        if (!feature.notice.get()) {
            return;
        }
        Component message = Component.translatableWithFallback("minecrafttweak.auto_tps.changed",
                "TPSを%sから%sに変えました（1ティックの処理: %sms）。", before, next, Math.round(work));
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (isOp(player)) {
                player.sendSystemMessage(message);
            }
        }
    }

    private static boolean isOp(ServerPlayer p) {
//#if MC>=260400
        return p.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER);
//#elif MC>=12111
        return net.minecraft.commands.Commands.LEVEL_GAMEMASTERS.check(p.permissions());
//#else
        return p.hasPermissions(2);
//#endif
    }

    private static void reset() {
        lastTick = 0;
        count = 0;
        slowCount = 0;
        roomCount = 0;
    }
}
