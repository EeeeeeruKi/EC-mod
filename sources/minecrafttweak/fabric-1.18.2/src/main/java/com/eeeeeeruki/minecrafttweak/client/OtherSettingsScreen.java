package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.Features;
import com.eeeeeeruki.minecrafttweak.core.OtherSection;
import net.minecraft.ChatFormatting;
import com.eeeeeeruki.minecrafttweak.compat.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import com.eeeeeeruki.minecrafttweak.compat.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.List;

/** 「サーバー」の画面の右下から開く「その他の設定」。修正・機能・サーバー設定の3つに分かれる。 */
public class OtherSettingsScreen extends Screen {
    private static final int BUTTON_WIDTH = 160, FIRST_ROW_Y = 70, ROW_HEIGHT = 24;

    private final Screen parent;

    public OtherSettingsScreen(Screen parent) {
        super(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.other"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        OtherSection[] sections = OtherSection.values();
        for (int i = 0; i < sections.length; i++) {
            OtherSection section = sections[i];
            List<Feature> features = Features.visibleInOther(section);
            Component label = new net.minecraft.network.chat.TranslatableComponent(section.translationKey());
            if (!features.isEmpty() && section != OtherSection.SERVER) {
                long on = features.stream().filter(Feature::isEnabled).count();
                label = label.copy().append(new net.minecraft.network.chat.TextComponent(" (" + on + "/" + features.size() + ")")
                        .withStyle(on > 0 ? ChatFormatting.GREEN : ChatFormatting.GRAY));
            }
            Button button = addRenderableWidget(new IconButton(width / 2 - BUTTON_WIDTH / 2, FIRST_ROW_Y + i * ROW_HEIGHT,
                    BUTTON_WIDTH, 20, label, TweakConfigScreen.icon(section), b -> {
                if (minecraft != null) {
                    minecraft.setScreen(new CategoryScreen(this, section));
                }
            }));
            com.eeeeeeruki.minecrafttweak.compat.Buttons.setTooltip(button, Tooltip.create(new net.minecraft.network.chat.TranslatableComponent(section.translationKey() + ".tooltip")));
        }
        addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(CommonComponents.GUI_DONE, b -> onClose())
                .bounds(width / 2 - 100, height - 30, 200, 20).build());
    }

    @Override
    public void render(com.mojang.blaze3d.vertex.PoseStack poseStack, int mouseX, int mouseY, float partialTick) {
        GuiGraphics graphics = new GuiGraphics(poseStack);
        renderBackground(graphics.pose());
        super.render(graphics.pose(), mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 15, 0xFFFFFF);
        graphics.drawCenteredString(font, new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.config.home_help"), width / 2, 40, 0xAAAAAA);
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }
}
