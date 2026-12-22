package io.github.eeeeeeruki.moreae2block.client;

import java.util.function.BooleanSupplier;

import io.github.eeeeeeruki.moreae2block.MoreAe2Block;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;

public abstract class MachineScreen<M extends AbstractContainerMenu> extends AbstractContainerScreen<M> {
    protected static final int TEXT_COLOR = 0x404040;
    private static final ResourceLocation ICONS = MoreAe2Block.id("textures/gui/icons.png");

    private final ResourceLocation background;

    protected MachineScreen(M menu, Inventory inventory, Component title, String texture) {
        super(menu, inventory, title);
        this.background = MoreAe2Block.id("textures/gui/" + texture + ".png");
        this.imageHeight = 176;
        this.inventoryLabelY = 83;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        g.blit(background, leftPos, topPos, 0, 0, imageWidth, imageHeight, 256, 256);
    }

    protected ResourceLocation background() {
        return background;
    }

    protected void press(int button) {
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId, button);
    }

    /** 2つの状態を絵で切り替えるボタン。押すとメニューの button 番を送る。 */
    public class ToggleButton extends Button {
        private final BooleanSupplier state;
        private final int iconOff;
        private final int iconOn;
        private final Component textOff;
        private final Component textOn;
        private Boolean shown;

        public ToggleButton(int x, int y, int button, BooleanSupplier state, int iconOff, int iconOn, String key) {
            super(leftPos + x, topPos + y, 20, 20, Component.empty(), b -> press(button), DEFAULT_NARRATION);
            this.state = state;
            this.iconOff = iconOff;
            this.iconOn = iconOn;
            this.textOff = Component.translatable("gui.moreae2block." + key + ".off");
            this.textOn = Component.translatable("gui.moreae2block." + key + ".on");
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean on = state.getAsBoolean();
            if (shown == null || shown != on) {
                shown = on;
                Component text = on ? textOn : textOff;
                setTooltip(Tooltip.create(text));
            }
            super.renderWidget(g, mouseX, mouseY, partialTick);
            g.blit(ICONS, getX() + 2, getY() + 2, (on ? iconOn : iconOff) * 16, 0, 16, 16, 128, 16);
        }
    }
}
