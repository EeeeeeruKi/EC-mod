package com.eeeeeeruki.minecrafttweak.compat;

import com.eeeeeeruki.minecrafttweak.legacy.Component;
import com.eeeeeeruki.minecrafttweak.legacy.LButton;
import com.eeeeeeruki.minecrafttweak.legacy.LTextBox;

import java.util.function.Consumer;

/** 新しい版の Button.builder と同じ書き方で、1.12.2 のボタンを作る。 */
public final class Buttons {
    private Buttons() {
    }

    public static Builder builder(Component message, Consumer<LButton> onPress) {
        return new Builder(message, onPress);
    }

    public static void setTooltip(Object widget, Component tooltip) {
        if (widget instanceof LButton) {
            ((LButton) widget).tooltip = tooltip;
        } else if (widget instanceof LTextBox) {
            ((LTextBox) widget).tooltip = tooltip;
        }
    }

    public static final class Builder {
        private final Component message;
        private final Consumer<LButton> onPress;
        private int x, y, width = 150, height = 20;
        private Component tooltip;

        Builder(Component message, Consumer<LButton> onPress) {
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

        public Builder tooltip(Component tooltip) {
            this.tooltip = tooltip;
            return this;
        }

        public LButton build() {
            return new LButton(x, y, width, height, message, onPress).tooltip(tooltip);
        }
    }
}
