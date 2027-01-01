//#file-if EASYSET
package com.eeeeeeruki.minecrafttweak.server.easy;

import com.eeeeeeruki.minecrafttweak.feature.world.EasySettingsFeature;
import com.eeeeeeruki.minecrafttweak.mixin.easy.EasyPlayersAccess;
import com.eeeeeeruki.minecrafttweak.mixin.easy.EasyServerAccess;
import com.eeeeeeruki.minecrafttweak.mixin.easy.EasySettingsAccess;
import com.eeeeeeruki.minecrafttweak.mixin.easy.EasySpawnAccess;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.tree.CommandNode;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.dedicated.DedicatedServerProperties;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.function.BiConsumer;

/**
 * /gamerule に、server.properties の設定を足す（専用サーバーだけ・OPレベル3以上）。
 * 変えるとすぐに効いて、server.properties にも残る。名前は server.properties と同じ。
 * ただし、バニラ 1.21.9 からゲームルールになった4つは、そのゲームルールと同じ名前と返事の文にする。
 * 入れるのは、動いたまま変えても安全なものだけ（ポート・online-mode・rcon などは入れない）。
 */
public final class EasySettingsCommand {
    /**
     * property は server.properties の名前。gamerule は、バニラではゲームルール（1人プレイでも変えられる）の項目で、
     * コマンドの名前と返事の文をバニラに揃える。label は、バニラの設定画面にある項目の翻訳キー。
     */
    private record Setting(String property, ArgumentType<?> type, BiConsumer<DedicatedServer, Object> apply,
                           boolean gamerule, String label) {
    }

    private static final Map<String, Setting> SETTINGS = new LinkedHashMap<>();
    private static boolean shown;

    static {
        // 何もしないものは、ゲームが使うたびに server.properties の値を見ている
        gamerule("pvp", "pvp", (s, v) -> s.setPvpAllowed((Boolean) v));
        bool("allow-flight", (s, v) -> s.setFlightAllowed((Boolean) v));
        gamerule("allowEnteringNetherUsingPortals", "allow-nether", (s, v) -> { });
        gamerule("commandBlocksEnabled", "enable-command-block", (s, v) -> { });
        bool("enforce-whitelist", (s, v) -> s.setEnforceWhitelist((Boolean) v));
        bool("force-gamemode", (s, v) -> { });
        bool("hide-online-players", (s, v) -> s.invalidateStatus());
        bool("spawn-animals", (s, v) -> ((EasySpawnAccess) s).minecrafttweak$updateSpawning());
        gamerule("spawnMonsters", "spawn-monsters", (s, v) -> ((EasySpawnAccess) s).minecrafttweak$updateSpawning());
        bool("spawn-npcs", (s, v) -> { });
        number("spawn-protection", 0, 1000, (s, v) -> { });
        number("max-players", 1, 1000, (s, v) -> {
            ((EasyPlayersAccess) s.getPlayerList()).minecrafttweak$setMaxPlayers((Integer) v);
            s.invalidateStatus();
        });
        number("view-distance", 3, 32, "options.renderDistance", (s, v) -> s.getPlayerList().setViewDistance((Integer) v));
        number("simulation-distance", 3, 32, "options.simulationDistance", (s, v) -> s.getPlayerList().setSimulationDistance((Integer) v));
        number("player-idle-timeout", 0, 1440, (s, v) -> s.setPlayerIdleTimeout((Integer) v));
        number("entity-broadcast-range-percentage", 10, 1000, (s, v) -> { });
        add("motd", StringArgumentType.greedyString(), (s, v) -> {
            s.setMotd((String) v);
            s.invalidateStatus();
        });
    }

    private static void bool(String name, BiConsumer<DedicatedServer, Object> apply) {
        add(name, BoolArgumentType.bool(), apply);
    }

    private static void gamerule(String name, String property, BiConsumer<DedicatedServer, Object> apply) {
        SETTINGS.put(name, new Setting(property, BoolArgumentType.bool(), apply, true, null));
    }

    private static void number(String name, int min, int max, BiConsumer<DedicatedServer, Object> apply) {
        add(name, IntegerArgumentType.integer(min, max), apply);
    }

    private static void number(String name, int min, int max, String label, BiConsumer<DedicatedServer, Object> apply) {
        SETTINGS.put(name, new Setting(name, IntegerArgumentType.integer(min, max), apply, false, label));
    }

    private static void add(String name, ArgumentType<?> type, BiConsumer<DedicatedServer, Object> apply) {
        SETTINGS.put(name, new Setting(name, type, apply, false, null));
    }

    private EasySettingsCommand() {
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW, EasySettingsCommand::register);
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            // 途中でオン・オフしたら、入力の候補も変わるように送りなおす
            MinecraftServer server = e.getServer();
            if (server.isDedicatedServer() && server.getTickCount() % 20 == 0 && shown != EasySettingsFeature.on()) {
                shown = !shown;
                for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                    server.getCommands().sendCommands(p);
                }
            }
        });
    }

    private static void register(RegisterCommandsEvent event) {
        if (event.getCommandSelection() == Commands.CommandSelection.INTEGRATED) {
            return; // 1人プレイには server.properties がない
        }
        CommandNode<CommandSourceStack> old = event.getDispatcher().getRoot().getChild("gamerule");
        LiteralArgumentBuilder<CommandSourceStack> rule = Commands.literal("gamerule").requires(s -> s.hasPermission(2));
        SETTINGS.forEach((name, setting) -> {
            if (old != null && old.getChild(name) != null) {
                return; // 同じ名前のゲームルールがあれば、そちらを優先
            }
            rule.then(Commands.literal(name)
                    // ふつうのゲームルールはレベル2。サーバーの設定なのでレベル3から
                    .requires(s -> EasySettingsFeature.on() && s.hasPermission(3))
                    .executes(ctx -> query(ctx.getSource(), name, setting))
                    .then(Commands.argument("value", setting.type())
                            .executes(ctx -> set(ctx.getSource(), name, setting, ctx.getArgument("value", Object.class)))));
        });
        event.getDispatcher().register(rule);
    }

    private static Properties current(DedicatedServer server) {
        return ((EasySettingsAccess) server.getProperties()).minecrafttweak$copy();
    }

    private static int query(CommandSourceStack source, String name, Setting setting) {
        if (!(source.getServer() instanceof DedicatedServer server)) {
            return 0;
        }
        String value = current(server).getProperty(setting.property(), "");
        source.sendSuccess(() -> setting.gamerule()
                ? Component.translatable("commands.gamerule.query", name, value)
                : Component.translatableWithFallback("minecrafttweak.easy_settings.query",
                        "Server setting %s is currently: %s", shownName(name, setting), value), false);
        return 1;
    }

    private static int set(CommandSourceStack source, String name, Setting setting, Object value) {
        if (!(source.getServer() instanceof DedicatedServer server)) {
            return 0;
        }
        Properties next = current(server);
        next.setProperty(setting.property(), String.valueOf(value));
        ((EasyServerAccess) server).minecrafttweak$settings().update(p -> new DedicatedServerProperties(next)); // ファイルにも保存される
        setting.apply().accept(server, value);
        source.sendSuccess(() -> setting.gamerule()
                ? Component.translatable("commands.gamerule.set", name, String.valueOf(value))
                : Component.translatableWithFallback("minecrafttweak.easy_settings.set",
                        "Server setting %s is now set to: %s (saved to server.properties)", shownName(name, setting),
                        String.valueOf(value)), true);
        return 1;
    }

    /** バニラの設定画面に同じ項目があれば、その表記。なければ名前のまま。 */
    private static Object shownName(String name, Setting setting) {
        return setting.label() == null ? name : Component.translatable(setting.label());
    }
}
