package com.mcadminpanel.client.widget;

import com.mcadminpanel.client.compat.Btn;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import com.mcadminpanel.client.compat.GuiGraphics;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

/** A scrollable list of rows that can hold widgets, sized to an arbitrary rectangle. */
public class PanelList extends ContainerObjectSelectionList<PanelList.Row> {
    public static final int ROW_HEIGHT = 22;

    public PanelList(Minecraft mc, int x, int y, int width, int height) {
        super(mc, width, height, y, y + height, ROW_HEIGHT);
        setLeftPos(x);
        setRenderBackground(false);
        setRenderTopAndBottom(false);
    }

    @Override
    public int getRowWidth() {
        return width - 12;
    }

    @Override
    protected int getScrollbarPosition() {
        return getRight() - 6;
    }

    @Override
    public void render(PoseStack pose, int mouseX, int mouseY, float partialTick) {
        GuiGraphics g = new GuiGraphics(pose);
        g.fill(getLeft(), getTop(), getRight(), getBottom(), 0x66000000);
        g.fill(getLeft(), getTop() - 1, getRight(), getTop(), 0x33FFFFFF);
        g.fill(getLeft(), getBottom(), getRight(), getBottom() + 1, 0x33FFFFFF);
        // 1.18.2 のリストは範囲外を切り取らないので、自分で切り取る
        com.mojang.blaze3d.platform.Window window = Minecraft.getInstance().getWindow();
        double s = window.getGuiScale();
        com.mojang.blaze3d.systems.RenderSystem.enableScissor((int) (getLeft() * s),
                (int) (window.getHeight() - getBottom() * s), (int) ((getRight() - getLeft()) * s),
                (int) ((getBottom() - getTop()) * s));
        super.render(pose, mouseX, mouseY, partialTick);
        com.mojang.blaze3d.systems.RenderSystem.disableScissor();
    }

    public void setRows(List<? extends Row> rows) {
        double scroll = getScrollAmount();
        replaceEntries(new ArrayList<>(rows));
        setScrollAmount(scroll);
    }

    public void addRow(Row row) {
        addEntry(row);
    }

    public List<Row> rows() {
        return children();
    }

    public abstract static class Row extends ContainerObjectSelectionList.Entry<Row> {
        protected final List<AbstractWidget> widgets = new ArrayList<>();

        @Override
        public List<? extends GuiEventListener> children() {
            return widgets;
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return widgets;
        }
    }

    /** A section heading. */
    public static class HeaderRow extends Row {
        private final Font font;
        private final Component text;

        public HeaderRow(Font font, Component text) {
            this.font = font;
            this.text = text;
        }

        @Override
        public void render(PoseStack pose, int index, int top, int left, int width, int height, int mouseX, int mouseY,
                           boolean hovering, float partialTick) {
            GuiGraphics g = new GuiGraphics(pose);
            g.drawString(font, text, left + 2, top + (height - 8) / 2, 0xFFE0A030);
            g.fill(left + 2, top + height - 3, left + width - 4, top + height - 2, 0x44E0A030);
        }
    }

    /** A plain line of text (e.g. "loading..."). */
    public static class TextRow extends Row {
        private final Font font;
        private final Component text;
        private final int color;

        public TextRow(Font font, Component text, int color) {
            this.font = font;
            this.text = text;
            this.color = color;
        }

        @Override
        public void render(PoseStack pose, int index, int top, int left, int width, int height, int mouseX, int mouseY,
                           boolean hovering, float partialTick) {
            GuiGraphics g = new GuiGraphics(pose);
            g.drawString(font, font.substrByWidth(text, width - 4).getString(), left + 2, top + (height - 8) / 2, color);
        }
    }

    /** A full-width selectable button; draws a highlight when {@code selected} is true. */
    public static class ButtonRow extends Row {
        private final Button button;
        private final BooleanSupplier selected;
        private final Component fullText;
        private int fittedWidth = -1;

        public ButtonRow(Component text, BooleanSupplier selected, Runnable onPress) {
            this.button = Btn.builder(text, b -> onPress.run()).size(100, 20).build();
            this.selected = selected;
            this.fullText = text;
            widgets.add(button);
        }

        @Override
        public void render(PoseStack pose, int index, int top, int left, int width, int height, int mouseX, int mouseY,
                           boolean hovering, float partialTick) {
            GuiGraphics g = new GuiGraphics(pose);
            button.x = left;
            button.y = top;
            button.setWidth(width - 4);
            if (fittedWidth != width) {
                fittedWidth = width;
                Font font = Minecraft.getInstance().font;
                int max = width - 12;
                button.setMessage(font.width(fullText) <= max ? fullText : new net.minecraft.network.chat.TextComponent(
                        font.substrByWidth(fullText, max - font.width("...")).getString() + "..."));
            }
            button.render(g.pose(), mouseX, mouseY, partialTick);
            if (selected.getAsBoolean()) {
                g.renderOutline(left - 1, top - 1, width - 2, 22, 0xFFFFFFFF);
            }
        }
    }

    /** A label on the left and widgets aligned to the right. Hovering the label shows {@code tooltip}. */
    public static class WidgetRow extends Row {
        private final Font font;
        private Component label;
        @Nullable
        private final List<FormattedCharSequence> tooltip;

        public WidgetRow(Font font, Component label, @Nullable List<FormattedCharSequence> tooltip, AbstractWidget... right) {
            this.font = font;
            this.label = label;
            this.tooltip = tooltip;
            widgets.addAll(List.of(right));
        }

        public void setLabel(Component label) {
            this.label = label;
        }

        @Override
        public void render(PoseStack pose, int index, int top, int left, int width, int height, int mouseX, int mouseY,
                           boolean hovering, float partialTick) {
            GuiGraphics g = new GuiGraphics(pose);
            int x = left + width - 4;
            for (int i = widgets.size() - 1; i >= 0; i--) {
                AbstractWidget w = widgets.get(i);
                x -= w.getWidth();
                w.x = x;
                w.y = top + (height - 2 - w.getHeight()) / 2;
                x -= 2;
            }
            int labelWidth = x - left - 4;
            FormattedCharSequence text = font.split(label, Math.max(10, labelWidth)).stream().findFirst()
                    .orElse(FormattedCharSequence.EMPTY);
            g.drawString(font, text, left + 2, top + (height - 10) / 2, 0xFFFFFFFF);
            for (AbstractWidget w : widgets) w.render(g.pose(), mouseX, mouseY, partialTick);

            boolean overLabel = mouseX >= left && mouseX < x && mouseY >= top && mouseY < top + height;
            if (overLabel && tooltip != null && !tooltip.isEmpty()
                    && Minecraft.getInstance().screen instanceof com.mcadminpanel.client.screen.AdminPanelScreen s) {
                s.setTooltipForNextRenderPass(tooltip);
            }
        }
    }
}
