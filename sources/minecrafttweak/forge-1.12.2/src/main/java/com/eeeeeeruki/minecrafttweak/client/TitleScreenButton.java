package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.feature.client.HideSettingsButtonFeature;
import com.eeeeeeruki.minecrafttweak.legacy.Component;
import com.eeeeeeruki.minecrafttweak.legacy.LButton;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import java.util.List;

/** タイトル画面とポーズ画面に、設定を開くボタン（コンパレーターのアイコン）を足す（1.12.2 版）。 */
public final class TitleScreenButton {
    private TitleScreenButton() {
    }

    public static void register() {
        MinecraftForge.EVENT_BUS.register(new Handler());
    }

    public static final class Handler {
        @SubscribeEvent(priority = EventPriority.LOWEST)
        public void onInit(GuiScreenEvent.InitGuiEvent.Post event) {
            GuiScreen screen = event.getGui();
            if (HideSettingsButtonFeature.hidden()) {
                return;
            }
            List<GuiButton> buttons = event.getButtonList();
            int[][] candidates;
            if (screen instanceof GuiIngameMenu) {
                GuiButton options = find(buttons, I18n.format("menu.options"));
                GuiButton back = find(buttons, I18n.format("menu.returnToGame"));
                if (options == null && back == null) {
                    return;
                }
                candidates = new int[][]{
                        options == null ? null : rightOfRow(buttons, options),
                        back == null ? null : new int[]{back.x - 24, back.y},
                        back == null ? null : new int[]{back.x + back.width + 4, back.y},
                };
            } else if (screen instanceof GuiMainMenu) {
                // 「設定…」「ゲームを終了」の段（「シングルプレイ」の 84 下）
                int row = screen.height / 4 + 48 + 72 + 12;
                candidates = new int[][]{
                        {screen.width / 2 + 104, row},       // 「ゲームを終了」の右
                        {screen.width / 2 - 124 - 24, row},  // 言語ボタンの左
                        {screen.width / 2 + 104 + 24, row},
                };
            } else {
                return;
            }
            for (int[] c : candidates) {
                if (c != null && free(buttons, c[0], c[1])) {
                    LButton button = new LButton(c[0], c[1], 20, 20, Component.empty(),
                            b -> Minecraft.getMinecraft().displayGuiScreen(new TweakConfigScreen(screen)))
                            .icon(new ItemStack(Items.COMPARATOR))
                            .tooltip(Component.translatable("minecrafttweak.title_button"));
                    buttons.add(button);
                    return;
                }
            }
        }
    }

    private static GuiButton find(List<GuiButton> buttons, String text) {
        for (GuiButton b : buttons) {
            if (b.visible && text.equals(b.displayString)) {
                return b;
            }
        }
        return null;
    }

    private static int[] rightOfRow(List<GuiButton> buttons, GuiButton anchor) {
        int right = anchor.x + anchor.width;
        for (GuiButton b : buttons) {
            if (b.visible && b.y == anchor.y) {
                right = Math.max(right, b.x + b.width);
            }
        }
        return new int[]{right + 4, anchor.y};
    }

    private static boolean free(List<GuiButton> buttons, int x, int y) {
        for (GuiButton b : buttons) {
            if (b.visible && x < b.x + b.width && x + 20 > b.x && y < b.y + b.height && y + 20 > b.y) {
                return false;
            }
        }
        return true;
    }
}
