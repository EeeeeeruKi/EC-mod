package com.example.recipecraft.client;

import com.example.recipecraft.RecipeCraft;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

public final class ClientSetup {
    public static final KeyMapping OPEN_KEY = new KeyMapping(
            "key.recipecraft.open",
            KeyConflictContext.UNIVERSAL,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_K,
            "key.categories.recipecraft");

    private ClientSetup() {
    }

    @Mod.EventBusSubscriber(modid = RecipeCraft.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModBus {
        @SubscribeEvent
        public static void onRegisterKeys(RegisterKeyMappingsEvent event) {
            event.register(OPEN_KEY);
        }
    }

    @Mod.EventBusSubscriber(modid = RecipeCraft.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
    public static final class ForgeBus {
        @SubscribeEvent
        public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
            RecipeEditorScreen.clearSessionState();
        }

        /** 画面が開いていないとき（ゲーム中）にキーで開く。 */
        @SubscribeEvent
        public static void onClientTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) {
                return;
            }
            Minecraft mc = Minecraft.getInstance();
            while (OPEN_KEY.consumeClick()) {
                if (mc.player != null && mc.screen == null) {
                    mc.setScreen(new RecipeEditorScreen(""));
                }
            }
        }

        /** インベントリ等の画面で、カーソル下のアイテムのレシピを探した状態で開く。 */
        @SubscribeEvent(priority = EventPriority.LOW)
        public static void onScreenKey(ScreenEvent.KeyPressed.Pre event) {
            Screen screen = event.getScreen();
            if (screen instanceof RecipeEditorScreen || !(screen instanceof AbstractContainerScreen<?> container)) {
                return;
            }
            if (isTyping(screen)) {
                return; // 検索欄などに文字を入力中
            }
            if (!OPEN_KEY.isActiveAndMatches(InputConstants.getKey(event.getKeyCode(), event.getScanCode()))) {
                return;
            }
            Slot slot = container.getSlotUnderMouse();
            RecipeEditorScreen editor;
            if (slot != null && slot.hasItem()) {
                Item item = slot.getItem().getItem();
                ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
                if (RecipeEditorScreen.itemsWithRecipe().contains(item)) {
                    // レシピのあるアイテム → そのアイテムのレシピだけを一覧に出して開く
                    editor = RecipeEditorScreen.showingRecipesOf(item);
                } else {
                    // レシピのないアイテム → そのアイテムを完成品にした新規レシピで開く
                    editor = new RecipeEditorScreen("", id);
                }
            } else {
                editor = new RecipeEditorScreen("");
            }
            Minecraft.getInstance().setScreen(editor.returningTo(screen));
            event.setCanceled(true);
        }

        /**
         * 文字を入力する欄を使っているところか。
         * クリエイティブの検索欄などは画面側の getFocused() に出てこないので、中の部品も全部見る。
         */
        private static boolean isTyping(Screen screen) {
            return anyTextFocused(screen.children())
                    || com.example.recipecraft.client.sync.ClientRecipeSync.isViewerSearchFocused();
        }

        private static boolean anyTextFocused(java.util.List<? extends GuiEventListener> children) {
            for (GuiEventListener child : children) {
                if (child instanceof EditBox box && box.isFocused() && box.isVisible()) {
                    return true;
                }
                if (child instanceof ContainerEventHandler container && anyTextFocused(container.children())) {
                    return true;
                }
            }
            return false;
        }
    }
}
