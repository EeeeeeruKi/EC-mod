package com.example.recipecraft.client.sync;

import com.example.recipecraft.RecipeCraft;
import com.example.recipecraft.client.RecipeIndex;
import com.example.recipecraft.client.RecipeMarks;
import com.example.recipecraft.network.RecipeSyncPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ClientRecipeBook;
import net.minecraft.client.gui.screens.recipebook.RecipeUpdateListener;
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
import net.neoforged.neoforge.client.event.RecipesUpdatedEvent;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

    /** 届いたけれど、まだ反映していない変更（ID → 新しいレシピ。削除は null）。1tick 分をまとめて1回で反映する。 */
    private static final Map<ResourceLocation, RecipeHolder<?>> INCOMING = new LinkedHashMap<>();
    /** EMI の準備ができるまで溜めておく変更（ID → 新しいレシピ。削除は null）。 */
    private static final Map<ResourceLocation, RecipeHolder<?>> EMI_PENDING = new LinkedHashMap<>();
    /** レシピブックは、次に使う画面を開くときに作り直す（全レシピ分を作るので重い）。 */
    private static boolean bookDirty;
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
        for (ResourceLocation id : packet.ids()) {
            INCOMING.put(id, null);
        }
        for (RecipeHolder<?> recipe : packet.added()) {
            INCOMING.put(recipe.id(), recipe);
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        flush();
    }

    /** サーバーから全レシピが届き直した（参加・/reload）。それより前に届いた変更は、もう全部入っている。 */
    @SubscribeEvent
    public static void onRecipesUpdated(RecipesUpdatedEvent event) {
        INCOMING.clear();
        EMI_PENDING.clear();
        bookDirty = false;
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        INCOMING.clear();
        EMI_PENDING.clear();
        bookDirty = false;
        NOTIFIED.clear();
        RecipeMarks.clear();
    }

    /** レシピブックのある画面（インベントリ・作業台・かまど）を開くとき。 */
    @SubscribeEvent
    public static void onScreenOpening(net.neoforged.neoforge.client.event.ScreenEvent.Opening event) {
        Minecraft mc = Minecraft.getInstance();
        if (!bookDirty || !(event.getNewScreen() instanceof RecipeUpdateListener) || mc.player == null || mc.level == null) {
            return;
        }
        bookDirty = false;
        ClientRecipeBook book = mc.player.getRecipeBook();
        book.setupCollections(mc.level.getRecipeManager().getRecipes(), mc.level.registryAccess());
        // 作り直すと「覚えているレシピ」の印が消えるので、付け直す（付けないとレシピブックが空になる）
        book.getCollections().forEach(collection -> collection.updateKnownRecipes(book));
    }

    private static void flush() {
        if (!INCOMING.isEmpty()) {
            Map<ResourceLocation, RecipeHolder<?>> work = new LinkedHashMap<>(INCOMING);
            INCOMING.clear();
            applyChanges(work);
        }
        if (!EMI_PENDING.isEmpty() && EmiBridge.isReady()) {
            Map<ResourceLocation, RecipeHolder<?>> work = new LinkedHashMap<>(EMI_PENDING);
            EMI_PENDING.clear();
            try {
                EmiBridge.apply(work);
            } catch (Throwable t) {
                RecipeCraft.LOGGER.error("EMI partial update failed", t);
                notifyFailed("EMI");
            }
        }
    }

    private static void applyChanges(Map<ResourceLocation, RecipeHolder<?>> changes) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null) {
            return;
        }
        RecipeManager manager = connection.getRecipeManager();
        List<RecipeHolder<?>> old = new ArrayList<>();
        Collection<RecipeHolder<?>> current = manager.getRecipes();
        List<RecipeHolder<?>> kept = new ArrayList<>(current.size() + changes.size());
        for (RecipeHolder<?> recipe : current) {
            (changes.containsKey(recipe.id()) ? old : kept).add(recipe);
        }
        List<RecipeHolder<?>> added = new ArrayList<>();
        for (RecipeHolder<?> recipe : changes.values()) {
            if (recipe != null) {
                added.add(recipe);
            }
        }
        kept.addAll(added);
        manager.replaceRecipes(kept);

        bookDirty = true;
        RecipeIndex.update(changes.keySet());
        com.example.recipecraft.compat.ModRecipeCaches.invalidate();

        if (jeiLoaded() && JeiBridge.isReady()) {
            // JEI がまだ始まっていないときは何もしない（始まるときに、入れ替え済みの一覧を読む。溜めておくと二重に出る）
            try {
                JeiBridge.apply(new Change(old, added, changes.keySet()));
            } catch (Throwable t) {
                RecipeCraft.LOGGER.error("JEI partial update failed", t);
                notifyFailed("JEI");
            }
        }
        if (emiLoaded()) {
            EMI_PENDING.putAll(changes);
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
