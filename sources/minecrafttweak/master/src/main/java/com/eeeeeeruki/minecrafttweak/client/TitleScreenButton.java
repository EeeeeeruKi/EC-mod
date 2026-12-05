package com.eeeeeeruki.minecrafttweak.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import com.eeeeeeruki.minecrafttweak.feature.client.HideSettingsButtonFeature;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
//#if NEO21
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
//#elif FORGELIKE and MC>=12100
import net.minecraftforge.eventbus.api.EventPriority;
//#endif
//#if FORGELIKE
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.common.MinecraftForge;
//#elif FABRIC
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.resources.ResourceLocation;
//#endif
//#if FORGELIKE and MC<12100
import net.minecraftforge.eventbus.api.EventPriority;
//#endif

import java.util.List;

/**
 * タイトル画面とポーズ画面に、Quark の「q」ボタンと同じような小さいボタンを足す。押すと設定のホームが開く。
 * 「設定ボタンを隠す」がオンなら出さない（MOD一覧の「設定」と Quark のメニューからは開ける）。
 * ポーズ画面では「設定…」の段のいちばん右の横に置く。
 * まず「Mod」ボタンの段のいちばん右の横に置く（Essential などがタイトル画面の左下や左右に出すものと重ならないように）。
 * そこがあいていなければ、言語ボタンの左か、アクセシビリティのボタンの右の、あいているほうに置く（Quark のボタンとは重ならない）。
 */
public final class TitleScreenButton {
    private TitleScreenButton() {
    }

    public static void register() {
//#if NEO21
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, TitleScreenButton::onInit);
//#elif FORGELIKE
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, TitleScreenButton::onInit);
//#else
        // ほかのMOD（Essential など）がボタンを足し終わってから置く
//#endif
//#if FABRIC and MC>=12100
        ResourceLocation late = ResourceLocation.fromNamespaceAndPath("minecrafttweak", "late");
//#elif FABRIC and MC<12100
        ResourceLocation late = new ResourceLocation("minecrafttweak", "late");
//#endif
//#if FABRIC
        ScreenEvents.AFTER_INIT.addPhaseOrdering(Event.DEFAULT_PHASE, late);
        ScreenEvents.AFTER_INIT.register(late, (client, screen, w, h) -> onInit(screen));
//#endif
    }

//#if not FABRIC
    private static void onInit(ScreenEvent.Init.Post event) {
        Screen screen = event.getScreen();
//#else
    private static void onInit(Screen screen) {
//#endif
        if (screen instanceof PauseScreen) {
            if (!HideSettingsButtonFeature.hidden()) {
//#if not FABRIC
                addToPause(event, screen);
//#else
                addToPause(screen);
//#endif
            }
            return;
        }
        if (!(screen instanceof TitleScreen) || HideSettingsButtonFeature.hidden()) {
            return;
        }
        List<? extends GuiEventListener> children = screen.children();
        // 言語・アクセシビリティのボタン（20×20）が並ぶ段: 「シングルプレイ」の 72 下
        int row = screen.height / 4 + 48 + 72 + 12;
        int[] modsRow = rightOfModsRow(children);
        int[][] candidates = {
                modsRow,                              // 「Mod」の段のいちばん右の横
                {screen.width / 2 - 124 - 24, row},  // 言語ボタンの左
                {screen.width / 2 + 104 + 24, row},  // アクセシビリティの右
                {screen.width / 2 - 124 - 48, row},
                {screen.width / 2 + 104 + 48, row},
        };
        for (int[] c : candidates) {
            if (c != null && free(children, c[0], c[1])) {
                Button button = new IconButton(c[0], c[1], 20, 20, Component.empty(), IconButton.stack(Items.COMPARATOR),
                        b -> Minecraft.getInstance().setScreen(new TweakConfigScreen(screen)));
                button.setTooltip(Tooltip.create(Component.translatable("minecrafttweak.title_button")));
//#if not FABRIC
                event.addListener(button);
//#else
                Screens.getButtons(screen).add(button);
//#endif
                return;
            }
        }
    }

    /** ポーズ画面: 「設定…」の段のいちばん右の横、だめなら「ゲームに戻る」の左か右。 */
//#if not FABRIC
    private static void addToPause(ScreenEvent.Init.Post event, Screen screen) {
//#else
    private static void addToPause(Screen screen) {
//#endif
        List<? extends GuiEventListener> children = screen.children();
        AbstractWidget options = find(children, "menu.options");
        AbstractWidget back = find(children, "menu.returnToGame");
        if (options == null && back == null) {
            return; // F3+Esc の、ボタンのないポーズ画面
        }
        int[][] candidates = {
                options == null ? null : rightOfRow(children, options),
                back == null ? null : new int[]{back.getX() - 24, back.getY()},
                back == null ? null : new int[]{back.getX() + back.getWidth() + 4, back.getY()},
        };
        for (int[] c : candidates) {
            if (c != null && free(children, c[0], c[1])) {
                Button button = new IconButton(c[0], c[1], 20, 20, Component.empty(), IconButton.stack(Items.COMPARATOR),
                        b -> Minecraft.getInstance().setScreen(new TweakConfigScreen(screen)));
                button.setTooltip(Tooltip.create(Component.translatable("minecrafttweak.title_button")));
//#if not FABRIC
                event.addListener(button);
//#else
                Screens.getButtons(screen).add(button);
//#endif
                return;
            }
        }
    }

    private static AbstractWidget find(List<? extends GuiEventListener> children, String key) {
        for (GuiEventListener child : children) {
            if (child instanceof AbstractWidget w && w.visible
                    && w.getMessage().getContents() instanceof TranslatableContents t && t.getKey().equals(key)) {
                return w;
            }
        }
        return null;
    }

    private static int[] rightOfRow(List<? extends GuiEventListener> children, AbstractWidget anchor) {
        int right = anchor.getX() + anchor.getWidth();
        for (GuiEventListener child : children) {
            if (child instanceof AbstractWidget w && w.visible && w.getY() == anchor.getY()) {
                right = Math.max(right, w.getX() + w.getWidth());
            }
        }
        return new int[]{right + 4, anchor.getY()};
    }

    /** 「Mod」ボタンと同じ段にあるボタンの、いちばん右の横の場所（見つからなければ null）。 */
    private static int[] rightOfModsRow(List<? extends GuiEventListener> children) {
        AbstractWidget mods = null;
        for (GuiEventListener child : children) {
            if (child instanceof AbstractWidget w && w.visible
//#if not FABRIC
                    && w.getMessage().getContents() instanceof TranslatableContents t && t.getKey().equals("fml.menu.mods")) {
//#else
                    && w.getMessage().getContents() instanceof TranslatableContents t && (t.getKey().equals("modmenu.title") || t.getKey().equals("fml.menu.mods"))) {
//#endif
                mods = w;
                break;
            }
        }
        if (mods == null) {
            return null;
        }
        int right = mods.getX() + mods.getWidth();
        for (GuiEventListener child : children) {
            if (child instanceof AbstractWidget w && w.visible && w.getY() == mods.getY()) {
                right = Math.max(right, w.getX() + w.getWidth());
            }
        }
        return new int[]{right + 4, mods.getY()};
    }

    private static boolean free(List<? extends GuiEventListener> children, int x, int y) {
        for (GuiEventListener child : children) {
            if (child instanceof AbstractWidget w && w.visible
                    && x < w.getX() + w.getWidth() && x + 20 > w.getX()
                    && y < w.getY() + w.getHeight() && y + 20 > w.getY()) {
                return false;
            }
        }
        return true;
    }
}
