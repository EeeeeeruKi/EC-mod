package com.example.recipecraft.server;

import com.example.recipecraft.RecipeCraft;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;
import java.util.Set;

@Mod.EventBusSubscriber(modid = RecipeCraft.MODID)
public final class ServerEvents {
    /** ワールドを開いてからしばらくは、ほかのmodにレシピ一覧を入れ替えられていないか毎秒確かめる（tick数）。 */
    private static final int WATCH_TICKS = 20 * 60;
    /** 当て直しても消され続けるときは、この回数であきらめる（取り合いとログの増えすぎを防ぐ）。 */
    private static final int MAX_REAPPLY = 5;
    private static int watchLeft = 0;
    private static int reapplied = 0;

    private ServerEvents() {
    }

    @SubscribeEvent
    public static void onServerAboutToStart(ServerAboutToStartEvent event) {
        resetAll();
        try {
            RecipeStore.applyFile(event.getServer());
        } catch (IOException e) {
            RecipeCraft.LOGGER.error("Could not read the recipe edits; they are not applied", e);
        }
    }

    /** 起動処理がすべて終わったあと（ほかのmodの起動時の処理のあと）にも確かめる。 */
    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        watchLeft = WATCH_TICKS;
        reapplyIfLost(event.getServer(), "server started");
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        resetAll();
    }

    private static void resetAll() {
        RecipeStore.reset();
        ServerActions.reset();
        watchLeft = 0;
        reapplied = 0;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || watchLeft <= 0) {
            return;
        }
        if (--watchLeft % 20 == 0) {
            reapplyIfLost(event.getServer(), "watch");
        }
    }

    /**
     * 編集が消えていたら当て直して、全員に送り直す。
     * ほかのmod（KubeJS・CraftTweaker など）がレシピ一覧をまるごと入れ替えると、先に当てた編集が消えてしまうため。
     */
    private static void reapplyIfLost(MinecraftServer server, String when) {
        if (RecipeStore.stillApplied(server)) {
            return;
        }
        if (reapplied >= MAX_REAPPLY) {
            RecipeCraft.LOGGER.error("Another mod keeps replacing the recipe list; giving up ({})", when);
            watchLeft = 0;
            return;
        }
        reapplied++;
        RecipeCraft.LOGGER.warn("Edited recipes were replaced by something else ({}); applying them again", when);
        RecipeStore.reapply(server);
        RecipeStore.sync(server, RecipeStore.applied().ids());
    }

    /**
     * レシピがクライアントへ送られる直前。
     * <ul>
     *     <li>getPlayer() が null: /reload のあと。レシピ一覧は新しく作り直されているので、編集を当て直す（送信はバニラが行う）</li>
     *     <li>null でない: そのプレイヤーのログイン。編集が消えていたら、送る前に当て直す</li>
     * </ul>
     */
    @SubscribeEvent
    public static void onDatapackSync(OnDatapackSyncEvent event) {
        MinecraftServer server = event.getPlayerList().getServer();
        if (event.getPlayer() == null) {
            RecipeStore.reapply(server);
            event.getPlayerList().getPlayers().forEach(RecipeStore::sendMarks);
        } else {
            reapplyIfLost(server, "player join");
            RecipeStore.sendMarks(event.getPlayer());
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ServerActions.forgetImport(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("recipecraft")
                        .requires(source -> source.hasPermission(2))
                        // ファイルの内容を反映して（反映待ちも含む）、すぐ全員に送る
                        .then(Commands.literal("reload").executes(ctx -> {
                            MinecraftServer server = ctx.getSource().getServer();
                            try {
                                Set<ResourceLocation> ids = RecipeStore.applyFile(server);
                                ids.addAll(RecipeStore.applied().ids());
                                RecipeStore.sync(server, ids);
                            } catch (IOException e) {
                                RecipeCraft.LOGGER.error("Could not read the recipe edits", e);
                                ctx.getSource().sendFailure(Component.translatable("msg.recipecraft.invalid",
                                        String.valueOf(e.getMessage())));
                                return 0;
                            }
                            ctx.getSource().sendSuccess(() -> Component.translatable("commands.recipecraft.reloaded"), true);
                            return 1;
                        }))
                        // 編集済みのレシピをすべて、全員に差分で送り直す（クライアントの表示がずれたとき用）
                        .then(Commands.literal("sync").executes(ctx -> {
                            RecipeStore.sync(ctx.getSource().getServer(), RecipeStore.applied().ids());
                            ctx.getSource().sendSuccess(() -> Component.translatable("commands.recipecraft.synced"), true);
                            return 1;
                        })));
    }
}
