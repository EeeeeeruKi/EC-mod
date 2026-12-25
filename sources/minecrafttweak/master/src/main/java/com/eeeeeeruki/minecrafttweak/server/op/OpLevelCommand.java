//#file-if OPLEVEL
package com.eeeeeeruki.minecrafttweak.server.op;

import com.eeeeeeruki.minecrafttweak.feature.world.OpLevelFeature;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.server.players.ServerOpListEntry;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.Collection;

/**
 * /op &lt;名前&gt; &lt;1〜4&gt;。バニラの /op に「レベル」を足すだけなので、/op &lt;名前&gt; はいつもどおり動く。
 * - 自分のレベルまでしか渡せない。自分より上のレベルの人は変えられない。
 * - もうOPの人にも使える（レベルの変更）。
 */
public final class OpLevelCommand {
    private static final String[] ABOUT = {
            "Can build inside spawn protection.",
            "Can also use cheat commands and command blocks.",
            "Can also manage players (/kick, /ban, /op) and the twEEk settings.",
            "Can use every command, including /stop.",
    };
    private static boolean shown;

    private OpLevelCommand() {
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW, OpLevelCommand::register);
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            // 途中でオン・オフしたら、入力の候補も変わるように送りなおす
            MinecraftServer server = e.getServer();
            if (server.isDedicatedServer() && server.getTickCount() % 20 == 0 && shown != OpLevelFeature.on()) {
                shown = !shown;
                for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                    server.getCommands().sendCommands(p);
                }
            }
        });
    }

    private static void register(RegisterCommandsEvent event) {
        if (event.getCommandSelection() == Commands.CommandSelection.INTEGRATED) {
            return; // 1人プレイには /op がない
        }
        event.getDispatcher().register(Commands.literal("op")
                .requires(s -> s.hasPermission(3))
                .then(Commands.argument("targets", GameProfileArgument.gameProfile())
                        .then(Commands.argument("level", IntegerArgumentType.integer(1, 4))
                                .requires(s -> OpLevelFeature.on() && s.hasPermission(3))
                                .suggests((ctx, builder) -> {
                                    for (int i = 1; i <= 4; i++) {
                                        if (ctx.getSource().hasPermission(i) && String.valueOf(i).startsWith(builder.getRemaining())) {
                                            builder.suggest(i, Component.translatableWithFallback("minecrafttweak.op_level.about." + i, ABOUT[i - 1]));
                                        }
                                    }
                                    return builder.buildFuture();
                                })
                                .executes(ctx -> op(ctx.getSource(), GameProfileArgument.getGameProfiles(ctx, "targets"),
                                        IntegerArgumentType.getInteger(ctx, "level"))))));
    }

    private static int op(CommandSourceStack source, Collection<GameProfile> targets, int level) {
        if (!source.hasPermission(level)) {
            source.sendFailure(Component.translatableWithFallback("minecrafttweak.op_level.too_high",
                    "You cannot give a level above your own."));
            return 0;
        }
        MinecraftServer server = source.getServer();
        PlayerList list = server.getPlayerList();
        int changed = 0;
        for (GameProfile target : targets) {
            int now = server.getProfilePermissions(target);
            if (now > 0 && !source.hasPermission(now)) {
                source.sendFailure(Component.translatableWithFallback("minecrafttweak.op_level.above_you",
                        "%s has a higher level than you (level %s).", target.getName(), now));
                continue;
            }
            if (now == level && list.getOps().get(target) != null) {
                source.sendFailure(Component.translatableWithFallback("minecrafttweak.op_level.same",
                        "%s is already a level %s operator.", target.getName(), level));
                continue;
            }
            if (EventHooks.onPermissionChanged(target, level, list)) {
                source.sendFailure(Component.translatableWithFallback("minecrafttweak.op_level.blocked",
                        "Another mod blocked changing the level of %s.", target.getName()));
                continue;
            }
            list.getOps().add(new ServerOpListEntry(target, level, list.getOps().canBypassPlayerLimit(target)));
            ServerPlayer online = list.getPlayer(target.getId());
            if (online != null) {
                list.sendPlayerPermissionLevel(online);
            }
            changed++;
            source.sendSuccess(() -> now > 0
                    ? Component.translatableWithFallback("minecrafttweak.op_level.changed",
                            "Changed the operator level of %s from %s to %s.", target.getName(), now, level)
                    : Component.translatableWithFallback("minecrafttweak.op_level.done",
                            "Made %s a level %s operator.", target.getName(), level), true);
        }
        return changed;
    }
}
