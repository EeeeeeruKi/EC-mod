package com.example.recipecraft.client.sync;

import com.example.recipecraft.RecipeCraft;
import com.example.recipecraft.network.RecipeSyncPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * サーバーから届いた「変更されたレシピだけ」をクライアントに反映する。
 * <ol>
 *   <li>クライアントの RecipeManager / レシピブックを該当レシピだけ入れ替える</li>
 *   <li>JEI / EMI が入っていれば、該当レシピだけを差し替える（全体の再読み込みはしない）</li>
 * </ol>
 */
@EventBusSubscriber(modid = RecipeCraft.MODID, value = Dist.CLIENT)
public final class ClientRecipeSync {
    /** 1回分の変更。old = 入れ替え前のレシピ（ビューア側で消すために必要）、added = 新しいレシピ。 */
    public record Change(List<RecipeHolder<?>> old, List<RecipeHolder<?>> added, Set<ResourceLocation> ids) {
    }

    private static final int MAX_QUEUE = 64;
    private static final List<Change> JEI_QUEUE = new ArrayList<>();
    private static final List<Change> EMI_QUEUE = new ArrayList<>();
    private static final Set<String> NOTIFIED = new HashSet<>();

    private ClientRecipeSync() {
    }

    public static boolean jeiLoaded() {
        return ModList.get().isLoaded("jei");
    }

    public static boolean emiLoaded() {
        return ModList.get().isLoaded("emi");
    }

    public static void handle(RecipeSyncPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener connection = mc.getConnection();
        if (connection == null) {
            return;
        }
        RecipeManager manager = connection.getRecipeManager();
        Set<ResourceLocation> ids = new HashSet<>(packet.ids());

        List<RecipeHolder<?>> old = new ArrayList<>();
        List<RecipeHolder<?>> kept = new ArrayList<>();
        for (RecipeHolder<?> recipe : manager.getRecipes()) {
            (ids.contains(recipe.id()) ? old : kept).add(recipe);
        }
        kept.addAll(packet.added());
        manager.replaceRecipes(kept);

        if (mc.player != null && mc.level != null) {
            mc.player.getRecipeBook().setupCollections(manager.getRecipes(), mc.level.registryAccess());
        }

        com.example.recipecraft.compat.ModRecipeCaches.invalidate();

        Change change = new Change(old, List.copyOf(packet.added()), ids);
        if (jeiLoaded() && JeiBridge.isReady()) {
            // JEI がまだ始まっていないときは何もしない（始まるときに、入れ替え済みの一覧を読む。溜めておくと二重に出る）
            enqueue(JEI_QUEUE, change);
        }
        if (emiLoaded()) {
            enqueue(EMI_QUEUE, change);
        }
        // すでに準備ができていれば次のtickを待たずに反映
        flush();
    }

    private static void enqueue(List<Change> queue, Change change) {
        if (queue.size() >= MAX_QUEUE) {
            queue.remove(0);
        }
        queue.add(change);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!JEI_QUEUE.isEmpty() || !EMI_QUEUE.isEmpty()) {
            flush();
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        JEI_QUEUE.clear();
        EMI_QUEUE.clear();
        NOTIFIED.clear();
    }

    private static void flush() {
        if (!JEI_QUEUE.isEmpty() && JeiBridge.isReady()) {
            List<Change> work = new ArrayList<>(JEI_QUEUE);
            JEI_QUEUE.clear();
            for (Change change : work) {
                try {
                    JeiBridge.apply(change);
                } catch (Throwable t) {
                    RecipeCraft.LOGGER.error("JEI partial update failed", t);
                    notifyFailed("JEI");
                }
            }
        }
        if (!EMI_QUEUE.isEmpty() && EmiBridge.isReady()) {
            List<Change> work = new ArrayList<>(EMI_QUEUE);
            EMI_QUEUE.clear();
            try {
                EmiBridge.apply(work);
            } catch (Throwable t) {
                RecipeCraft.LOGGER.error("EMI partial update failed", t);
                notifyFailed("EMI");
            }
        }
    }

    /** JEI / EMI の検索欄に文字を入力中か。 */
    public static boolean isViewerSearchFocused() {
        try {
            return (jeiLoaded() && JeiBridge.isSearchFocused()) || (emiLoaded() && EmiBridge.isSearchFocused());
        } catch (Throwable t) {
            return false;
        }
    }

    private static void notifyFailed(String viewer) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && NOTIFIED.add(viewer)) {
            mc.player.sendSystemMessage(Component.translatable("msg.recipecraft.viewer_failed", viewer));
        }
    }

    /** EMI 全体の再読み込み（重い）。エディタの「EMIを再読み込み」ボタン用。 */
    public static void reloadEmi() {
        if (emiLoaded()) {
            EmiBridge.reloadAll();
        }
    }
}
