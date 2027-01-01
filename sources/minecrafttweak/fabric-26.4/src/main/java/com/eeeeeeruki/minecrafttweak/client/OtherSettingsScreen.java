package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.Features;
import com.eeeeeeruki.minecrafttweak.core.OtherSection;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.List;

/** 「サーバー」の画面の右下から開く「その他の設定」。修正・機能・サーバー設定の3つに分かれる。 */
public class OtherSettingsScreen extends Screen {
    private static final int BUTTON_WIDTH = 160, FIRST_ROW_Y = 70, ROW_HEIGHT = 24;

    private final Screen parent;

    public OtherSettingsScreen(Screen parent) {
        super(Component.translatable("minecrafttweak.other"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        OtherSection[] sections = OtherSection.values();
        for (int i = 0; i < sections.length; i++) {
            OtherSection section = sections[i];
            List<Feature> features = Features.visibleInOther(section);
            Component label = Component.translatable(section.translationKey());
            if (!features.isEmpty() && section != OtherSection.SERVER) {
                long on = features.stream().filter(Feature::isEnabled).count();
                label = label.copy().append(Component.literal(" (" + on + "/" + features.size() + ")")
                        .withStyle(on > 0 ? ChatFormatting.GREEN : ChatFormatting.GRAY));
            }
            Button button = addRenderableWidget(new IconButton(width / 2 - BUTTON_WIDTH / 2, FIRST_ROW_Y + i * ROW_HEIGHT,
                    BUTTON_WIDTH, 20, label, TweakConfigScreen.icon(section), b -> {
                if (minecraft != null) {
                    minecraft.gui.setScreen(new CategoryScreen(this, section));
                }
            }));
            button.setTooltip(Tooltip.create(Component.translatable(section.translationKey() + ".tooltip")));
        }
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose())
                .bounds(width / 2 - 100, height - 30, 200, 20).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX(), mouseY = graphics.mouseY();
        float partialTick = graphics.partialTicks();
        super.extractRenderState(graphics);
        com.eeeeeeruki.minecrafttweak.compat.Draw.drawCenteredString(graphics, font, title, width / 2, 15, 0xFFFFFF);
        com.eeeeeeruki.minecrafttweak.compat.Draw.drawCenteredString(graphics, font, Component.translatable("minecrafttweak.config.home_help"), width / 2, 40, 0xAAAAAA);
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.gui.setScreen(parent);
        }
    }
}
