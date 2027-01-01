package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.compat.Tooltip;
import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.Features;
import com.eeeeeeruki.minecrafttweak.core.OtherSection;
import com.eeeeeeruki.minecrafttweak.legacy.Component;
import com.eeeeeeruki.minecrafttweak.legacy.LButton;
import com.eeeeeeruki.minecrafttweak.legacy.LScreen;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.text.TextFormatting;

import java.util.List;

/** 設定のホームの右下から開く「その他の設定」（1.12.2 版）。修正・機能・サーバー設定の3つに分かれる。 */
public class OtherSettingsScreen extends LScreen {
    private static final int BUTTON_WIDTH = 160, FIRST_ROW_Y = 70, ROW_HEIGHT = 24;

    private final GuiScreen parent;

    public OtherSettingsScreen(GuiScreen parent) {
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
                        .withStyle(on > 0 ? TextFormatting.GREEN : TextFormatting.GRAY));
            }
            LButton button = addButton(new LButton(width / 2 - BUTTON_WIDTH / 2, FIRST_ROW_Y + i * ROW_HEIGHT, BUTTON_WIDTH, 20, label,
                    b -> mc.displayGuiScreen(new CategoryScreen(this, section))).icon(TweakConfigScreen.icon(section)));
            com.eeeeeeruki.minecrafttweak.compat.Buttons.setTooltip(button,
                    Tooltip.create(Component.translatable(section.translationKey() + ".tooltip")));
        }
        addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(width / 2 - 100, height - 30, 200, 20).build());
    }

    @Override
    protected void render(int mouseX, int mouseY, float partialTick) {
        drawCentered(title, width / 2, 15, 0xFFFFFF);
        drawCentered(Component.translatable("minecrafttweak.config.home_help"), width / 2, 40, 0xAAAAAA);
    }

    @Override
    protected GuiScreen parentScreen() {
        return parent;
    }
}
