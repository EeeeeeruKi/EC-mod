package com.eeeeeeruki.minecrafttweak.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import com.eeeeeeruki.minecrafttweak.compat.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import com.eeeeeeruki.minecrafttweak.feature.client.HideSettingsButtonFeature;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.resources.ResourceLocation;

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
        // ほかのMOD（Essential など）がボタンを足し終わってから置く
        ResourceLocation late = new ResourceLocation("minecrafttweak", "late");
        ScreenEvents.AFTER_INIT.addPhaseOrdering(Event.DEFAULT_PHASE, late);
        ScreenEvents.AFTER_INIT.register(late, (client, screen, w, h) -> onInit(screen));
    }

    private static void onInit(Screen screen) {
        if (screen instanceof PauseScreen) {
            if (!HideSettingsButtonFeature.hidden()) {
                addToPause(screen);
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
                Button button = new IconButton(c[0], c[1], 20, 20, net.minecraft.network.chat.TextComponent.EMPTY.copy(), IconButton.stack(Items.COMPARATOR),
                        b -> Minecraft.getInstance().setScreen(new TweakConfigScreen(screen)));
                com.eeeeeeruki.minecrafttweak.compat.Buttons.setTooltip(button, Tooltip.create(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.title_button")));
                Screens.getButtons(screen).add(button);
                return;
            }
        }
    }

    /** ポーズ画面: 「設定…」の段のいちばん右の横、だめなら「ゲームに戻る」の左か右。 */
    private static void addToPause(Screen screen) {
        List<? extends GuiEventListener> children = screen.children();
        AbstractWidget options = find(children, "menu.options");
        AbstractWidget back = find(children, "menu.returnToGame");
        if (options == null && back == null) {
            return; // F3+Esc の、ボタンのないポーズ画面
        }
        int[][] candidates = {
                options == null ? null : rightOfRow(children, options),
                back == null ? null : new int[]{back.x - 24, back.y},
                back == null ? null : new int[]{back.x + back.getWidth() + 4, back.y},
        };
        for (int[] c : candidates) {
            if (c != null && free(children, c[0], c[1])) {
                Button button = new IconButton(c[0], c[1], 20, 20, net.minecraft.network.chat.TextComponent.EMPTY.copy(), IconButton.stack(Items.COMPARATOR),
                        b -> Minecraft.getInstance().setScreen(new TweakConfigScreen(screen)));
                com.eeeeeeruki.minecrafttweak.compat.Buttons.setTooltip(button, Tooltip.create(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.title_button")));
                Screens.getButtons(screen).add(button);
                return;
            }
        }
    }

    private static AbstractWidget find(List<? extends GuiEventListener> children, String key) {
        for (GuiEventListener child : children) {
            if (child instanceof AbstractWidget w && w.visible
                    && w.getMessage() instanceof net.minecraft.network.chat.TranslatableComponent t && t.getKey().equals(key)) {
                return w;
            }
        }
        return null;
    }

    private static int[] rightOfRow(List<? extends GuiEventListener> children, AbstractWidget anchor) {
        int right = anchor.x + anchor.getWidth();
        for (GuiEventListener child : children) {
            if (child instanceof AbstractWidget w && w.visible && w.y == anchor.y) {
                right = Math.max(right, w.x + w.getWidth());
            }
        }
        return new int[]{right + 4, anchor.y};
    }

    /** 「Mod」ボタンと同じ段にあるボタンの、いちばん右の横の場所（見つからなければ null）。 */
    private static int[] rightOfModsRow(List<? extends GuiEventListener> children) {
        AbstractWidget mods = null;
        for (GuiEventListener child : children) {
            if (child instanceof AbstractWidget w && w.visible
                    && w.getMessage() instanceof net.minecraft.network.chat.TranslatableComponent t && (t.getKey().equals("modmenu.title") || t.getKey().equals("fml.menu.mods"))) {
                mods = w;
                break;
            }
        }
        if (mods == null) {
            return null;
        }
        int right = mods.x + mods.getWidth();
        for (GuiEventListener child : children) {
            if (child instanceof AbstractWidget w && w.visible && w.y == mods.y) {
                right = Math.max(right, w.x + w.getWidth());
            }
        }
        return new int[]{right + 4, mods.y};
    }

    private static boolean free(List<? extends GuiEventListener> children, int x, int y) {
        for (GuiEventListener child : children) {
            if (child instanceof AbstractWidget w && w.visible
                    && x < w.x + w.getWidth() && x + 20 > w.x
                    && y < w.y + w.getHeight() && y + 20 > w.y) {
                return false;
            }
        }
        return true;
    }
}
