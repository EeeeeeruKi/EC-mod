package com.mcadminpanel.client.compat;

import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** 1.19.3-style {@code Button.builder} for 1.18.2. */
public final class Btn {
    private final Component text;
    private final Button.OnPress onPress;
    private int x;
    private int y;
    private int w = 150;
    private int h = 20;
    @Nullable
    private Tooltip tooltip;

    private Btn(Component text, Button.OnPress onPress) {
        this.text = text;
        this.onPress = onPress;
    }

    public static Btn builder(Component text, Button.OnPress onPress) {
        return new Btn(text, onPress);
    }

    public Btn bounds(int x, int y, int w, int h) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        return this;
    }

    public Btn size(int w, int h) {
        this.w = w;
        this.h = h;
        return this;
    }

    public Btn pos(int x, int y) {
        this.x = x;
        this.y = y;
        return this;
    }

    public Btn tooltip(@Nullable Tooltip tooltip) {
        this.tooltip = tooltip;
        return this;
    }

    public Button build() {
        Tooltip t = tooltip;
        if (t == null) return new Button(x, y, w, h, text, onPress);
        return new Button(x, y, w, h, text, onPress, (b, pose, mx, my) -> {
            // 1.18.2 はフォーカス中でも呼ばれるので、マウスが乗っている時だけ出す
            if (mx >= b.x && my >= b.y && mx < b.x + b.getWidth() && my < b.y + b.getHeight()) Tooltip.show(t, mx, my);
        });
    }
}
