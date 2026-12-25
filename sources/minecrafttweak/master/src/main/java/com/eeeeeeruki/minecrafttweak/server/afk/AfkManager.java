//#file-if AFK
package com.eeeeeeruki.minecrafttweak.server.afk;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.feature.world.AfkFeature;
import com.eeeeeeruki.minecrafttweak.network.AfkNetwork;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** AFKモードのサーバー側。始める・終わる・待機状態から AFK状態への切りかえ。 */
public final class AfkManager {
    private static final class Entry {
        ServerPlayer player;
        int elapsed;
        int total;
        boolean away;
    }

    private static final Map<UUID, Entry> ENTRIES = new LinkedHashMap<>();
    private static CommandDispatcher<CommandSourceStack> registeredTo;

    private AfkManager() {
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(AfkManager::onTick);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (LivingDeathEvent e) -> {
            // 死ぬときは先に AFK を終わる（スペクテイター扱いのままだと、持ち物が落ちない）
            if (e.getEntity() instanceof ServerPlayer p) {
                stop(p);
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) {
                for (Entry entry : ENTRIES.values()) {
                    AfkNetwork.send(p, state(entry));
                }
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) {
                stop(p);
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.Clone e) -> {
            Entry entry = ENTRIES.get(e.getEntity().getUUID());
            if (entry != null && e.getEntity() instanceof ServerPlayer p) {
                entry.player = p;
                ((AfkPlayer) p).minecrafttweak$setAway(entry.away);
            }
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> {
            ENTRIES.clear();
            AfkChunks.clear(e.getServer());
            registeredTo = null;
        });
        // 操作はプレイヤーの側でも止めているけれど、サーバーでも受け付けない。AFK状態の人への攻撃・右クリックもなかったことにする
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (AttackEntityEvent e) -> {
            if (active(e.getEntity().getUUID()) || AfkRules.isAway(e.getTarget())) {
                e.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (PlayerInteractEvent.EntityInteract e) -> {
            if (blocked(e) || AfkRules.isAway(e.getTarget())) {
                e.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (PlayerInteractEvent.EntityInteractSpecific e) -> {
            if (blocked(e) || AfkRules.isAway(e.getTarget())) {
                e.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (PlayerInteractEvent.RightClickBlock e) -> {
            if (blocked(e)) {
                e.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (PlayerInteractEvent.RightClickItem e) -> {
            if (blocked(e)) {
                e.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (PlayerInteractEvent.LeftClickBlock e) -> {
            if (blocked(e)) {
                e.setCanceled(true);
            }
        });
    }

    private static boolean blocked(PlayerInteractEvent e) {
        return !e.getLevel().isClientSide && active(e.getEntity().getUUID());
    }

    private static boolean active(UUID id) {
        return ENTRIES.containsKey(id);
    }

    // ---------------------------------------------------------------- 始める・終わる

    /** 本人のクライアントから。 */
    public static void request(ServerPlayer player, boolean start) {
        if (start) {
            start(player);
        } else {
            stop(player);
        }
    }

    public static int toggle(ServerPlayer player) {
        if (active(player.getUUID())) {
            stop(player);
            return 1;
        }
        return start(player) ? 1 : 0;
    }

    private static boolean start(ServerPlayer player) {
        if (active(player.getUUID())) {
            return true;
        }
        if (!AfkFeature.on()) {
            tell(player, "off", "AFKモードの機能がオフです。", "AFK mode is turned off.");
            return false;
        }
        if (!AfkNetwork.canSend(player)) {
            tell(player, "need_mod", "AFKモードには、minEcraft twEEk を入れたクライアントが必要です。", "AFK mode needs minEcraft twEEk on your client.");
            return false;
        }
        if (!player.isAlive() || AfkRules.realSpectator(player)) {
            tell(player, "cannot", "今はAFKモードにできません。", "You cannot go AFK right now.");
            return false;
        }
        Entry e = new Entry();
        e.player = player;
        e.total = Math.max(1, AfkFeature.get(AfkFeature.INSTANCE.waitSeconds, 300) * 20);
        ENTRIES.put(player.getUUID(), e);
        closeMenu(player);
        player.stopUsingItem();
        broadcast(player.server, state(e));
        return true;
    }

    public static void stop(ServerPlayer player) {
        Entry e = ENTRIES.remove(player.getUUID());
        if (e == null) {
            return;
        }
        if (e.away) {
            ((AfkPlayer) player).minecrafttweak$setAway(false);
            player.noPhysics = false;
            player.resetFallDistance();
            player.serverLevel().updateSleepingPlayerList();
            AfkChunks.update(awayPlayers(), true);
            MinecraftTweak.LOGGER.info("[twEEk] {} is no longer AFK ({} s)", player.getGameProfile().getName(), e.elapsed / 20);
        }
        broadcast(player.server, new AfkNetwork.State(player.getUUID(), AfkNetwork.OFF, e.elapsed, e.total, 100));
    }

    /** チェストなどを開いているときだけ閉じる（いつも閉じると、書きかけの本やチャットまで消えてしまう）。 */
    private static void closeMenu(ServerPlayer player) {
        if (player.containerMenu != player.inventoryMenu) {
            player.closeContainer();
        }
    }

    private static void becomeAway(Entry e) {
        ServerPlayer player = e.player;
        e.away = true;
        if (player.isSleeping()) {
            player.stopSleepInBed(true, true);
        }
        player.stopRiding();
        player.ejectPassengers();
        closeMenu(player);
        ((AfkPlayer) player).minecrafttweak$setAway(true);
        for (Mob mob : player.serverLevel().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(64), m -> m.getTarget() == player)) {
            mob.setTarget(null);
        }
        player.serverLevel().updateSleepingPlayerList();
        MinecraftTweak.LOGGER.info("[twEEk] {} is AFK", player.getGameProfile().getName());
        broadcast(player.server, state(e));
    }

    private static void onTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        AfkRules.resetScope();
        if (server.getTickCount() % 20 == 0) {
            ensureCommand(server);
        }
        if (!ENTRIES.isEmpty()) {
            if (!AfkFeature.on()) {
                for (Entry e : new ArrayList<>(ENTRIES.values())) {
                    stop(e.player);
                }
            }
            for (Entry e : new ArrayList<>(ENTRIES.values())) {
                e.elapsed++;
                if (!e.away && e.elapsed >= e.total && e.player.isAlive()) {
                    becomeAway(e);
                }
            }
        }
        AfkChunks.update(awayPlayers(), server.getTickCount() % 20 == 0);
    }

    private static List<ServerPlayer> awayPlayers() {
        List<ServerPlayer> list = new ArrayList<>();
        for (Entry e : ENTRIES.values()) {
            if (e.away) {
                list.add(e.player);
            }
        }
        return list;
    }

    // ---------------------------------------------------------------- 知らせる

    private static AfkNetwork.State state(Entry e) {
        return new AfkNetwork.State(e.player.getUUID(), e.away ? AfkNetwork.AWAY : AfkNetwork.STANDBY, e.elapsed, e.total,
                AfkFeature.get(AfkFeature.INSTANCE.opacity, 50));
    }

    private static void broadcast(MinecraftServer server, AfkNetwork.State state) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            AfkNetwork.send(p, state);
        }
    }

    /** mod のない人にも読めるように、その人の言語に合わせて日本語か英語で出す。 */
    private static void tell(ServerPlayer player, String key, String ja, String en) {
        boolean japanese = player.clientInformation().language().startsWith("ja");
        player.sendSystemMessage(Component.translatableWithFallback("minecrafttweak.afk." + key, japanese ? ja : en));
    }

    // ---------------------------------------------------------------- コマンド

    private static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("afk").executes(ctx -> toggle(ctx.getSource().getPlayerOrException()));
    }

    /**
     * /afk は、機能がオンのときだけ登録する（ほかの mod の /afk を、使わないのに取り上げないため）。
     * /reload で作り直されたときと、途中でオンにしたときも、ここで登録する。
     */
    private static void ensureCommand(MinecraftServer server) {
        CommandDispatcher<CommandSourceStack> dispatcher = server.getCommands().getDispatcher();
        if (registeredTo == dispatcher || !AfkFeature.on()) {
            return;
        }
        registeredTo = dispatcher;
        dispatcher.register(node());
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            server.getCommands().sendCommands(p);
        }
    }
}
