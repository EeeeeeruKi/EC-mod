package com.eeeeeeruki.compacttoasts;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextComponent;
import net.minecraft.network.chat.TranslatableComponent;

import javax.annotation.Nullable;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;

public class ToastsConfigScreen extends Screen {
    @Nullable
    private final Screen parent;
    private int max;
    private int threshold;
    private HeaderMode headerMode;
    private IntSlider thresholdSlider;

    public ToastsConfigScreen(@Nullable Screen parent) {
        super(new TranslatableComponent("compacttoasts.config.title"));
        this.parent = parent;
        this.max = ToastsConfig.maxToasts();
        this.threshold = ToastsConfig.compactThreshold();
        this.headerMode = ToastsConfig.headerMode();
    }

    @Override
    protected void init() {
        int x = this.width / 2 - 100;
        int y = this.height / 4;
        this.addRenderableWidget(new IntSlider(x, y, 200, 20, 1, ToastsConfig.MAX_LIMIT, this.max,
                v -> new TranslatableComponent("compacttoasts.config.maxToasts", v),
                v -> {
                    this.max = v;
                    if (this.thresholdSlider != null) this.thresholdSlider.refresh();
                }));
        this.thresholdSlider = this.addRenderableWidget(new IntSlider(x, y + 40, 200, 20, 1, ToastsConfig.MAX_LIMIT + 1, this.threshold,
                v -> v > this.max
                        ? new TranslatableComponent("compacttoasts.config.compactOff")
                        : new TranslatableComponent("compacttoasts.config.compactThreshold", v),
                v -> this.threshold = v));
        this.addRenderableWidget(new Button(x, y + 80, 200, 20, headerLabel(), b -> {
            this.headerMode = this.headerMode.next();
            b.setMessage(headerLabel());
        }));
        this.addRenderableWidget(new Button(x, y + 124, 200, 20, new TranslatableComponent("compacttoasts.config.test"), b -> {
            this.apply();
            for (int i = 1; i <= 6; i++) {
                SystemToast.add(this.minecraft.getToasts(), SystemToast.SystemToastIds.WORLD_BACKUP,
                        new TranslatableComponent("compacttoasts.test.title", i),
                        new TranslatableComponent("compacttoasts.test.message"));
            }
        }));
        this.addRenderableWidget(new Button(x, y + 150, 200, 20, CommonComponents.GUI_DONE, b -> this.onClose()));
    }

    private Component headerLabel() {
        return new TranslatableComponent("compacttoasts.config.header", new TranslatableComponent(this.headerMode.key()));
    }

    private void apply() {
        ToastsConfig.save(this.max, this.threshold, this.headerMode);
    }

    @Override
    public void onClose() {
        this.apply();
        this.minecraft.setScreen(this.parent);
    }

    @Override
    public void render(PoseStack pose, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(pose);
        super.render(pose, mouseX, mouseY, partialTick);
        int y = this.height / 4;
        drawCenteredString(pose, this.font, this.title, this.width / 2, y - 24, 0xFFFFFF);
        drawCenteredString(pose, this.font, new TranslatableComponent("compacttoasts.config.hint1"), this.width / 2, y + 23, 0xA0A0A0);
        drawCenteredString(pose, this.font, new TranslatableComponent("compacttoasts.config.hint2"), this.width / 2, y + 63, 0xA0A0A0);
        drawCenteredString(pose, this.font, new TranslatableComponent("compacttoasts.config.hint3"), this.width / 2, y + 103, 0xA0A0A0);
    }

    private static final class IntSlider extends AbstractSliderButton {
        private final int min;
        private final int max;
        private final IntFunction<Component> label;
        private final IntConsumer onChange;

        IntSlider(int x, int y, int w, int h, int min, int max, int current, IntFunction<Component> label, IntConsumer onChange) {
            super(x, y, w, h, TextComponent.EMPTY, (Math.max(min, Math.min(max, current)) - min) / (double) (max - min));
            this.min = min;
            this.max = max;
            this.label = label;
            this.onChange = onChange;
            this.updateMessage();
        }

        int current() {
            return this.min + (int) Math.round(this.value * (this.max - this.min));
        }

        void refresh() {
            this.updateMessage();
        }

        @Override
        protected void updateMessage() {
            if (this.label != null) this.setMessage(this.label.apply(this.current()));
        }

        @Override
        protected void applyValue() {
            this.onChange.accept(this.current());
        }
    }
}
