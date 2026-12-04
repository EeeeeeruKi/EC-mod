package com.eeeeeeruki.minecrafttweak.compat;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * 1.19.3 より前の版のための、Button.builder と setTooltip の代わり。
 * tools/targets.json の rules で com.eeeeeeruki.minecrafttweak.compat.Buttons.builder( と ○○.setTooltip( がこちらに置きかわる。
 */
public final class Buttons {
    private static final Map<AbstractWidget, Tooltip> TIPS = new WeakHashMap<>();

    private Buttons() {
    }

    public static Builder builder(Component message, Button.OnPress onPress) {
        return new Builder(message, onPress);
    }

    public static void setTooltip(AbstractWidget widget, Tooltip tooltip) {
        if (tooltip == null) {
            TIPS.remove(widget);
        } else {
            TIPS.put(widget, tooltip);
        }
    }

    /** ボタンにマウスが乗っているときに説明を出す（Button.OnTooltip）。 */
    public static void renderTip(Button button, PoseStack pose, int mouseX, int mouseY) {
        Tooltip tip = TIPS.get(button);
        Screen screen = Minecraft.getInstance().screen;
        if (tip != null && screen != null) {
            screen.renderTooltip(pose, Minecraft.getInstance().font.split(tip.text, 200), mouseX, mouseY);
        }
    }

    public static final class Builder {
        private final Component message;
        private final Button.OnPress onPress;
        private int x, y, width = 150, height = 20;
        private Tooltip tooltip;

        Builder(Component message, Button.OnPress onPress) {
            this.message = message;
            this.onPress = onPress;
        }

        public Builder bounds(int x, int y, int width, int height) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
            return this;
        }

        public Builder pos(int x, int y) {
            this.x = x;
            this.y = y;
            return this;
        }

        public Builder size(int width, int height) {
            this.width = width;
            this.height = height;
            return this;
        }

        public Builder width(int width) {
            this.width = width;
            return this;
        }

        public Builder tooltip(Tooltip tooltip) {
            this.tooltip = tooltip;
            return this;
        }

        public Button build() {
            Button button = new Button(x, y, width, height, message, onPress, Buttons::renderTip);
            if (tooltip != null) {
                TIPS.put(button, tooltip);
            }
            return button;
        }
    }
}
