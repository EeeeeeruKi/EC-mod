//#file-if SAVESCREEN
package com.eeeeeeruki.minecrafttweak.client.save;

import com.eeeeeeruki.minecrafttweak.feature.client.SaveScreenFeature;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * 「ワールドを保存中」の画面。タイトルの上に最近の作業、下に「もう一度保存」と「強制終了」を出す。
 * ボタンは設定の秒数がたつまで押せない（残りの秒数を表示する）。
 */
public class SavingScreen extends Screen {
    private final long opened = System.currentTimeMillis();
    private Button retry;
    private Button force;

    public SavingScreen(Screen original) {
        super(original != null && !(original instanceof net.minecraft.client.gui.screens.DisconnectedScreen) ? original.getTitle() : Component.translatable("menu.savingLevel"));
    }

    @Override
    protected void init() {
        int w = 150;
        int y = height / 2 + 20;
        retry = addRenderableWidget(Button.builder(Component.translatable("minecrafttweak.save_screen.retry"), b -> SaveWatch.retry())
                .bounds(width / 2 - w - 4, y, w, 20).build());
        retry.setTooltip(Tooltip.create(Component.translatable("minecrafttweak.save_screen.retry.desc")));
        force = addRenderableWidget(Button.builder(Component.translatable("minecrafttweak.save_screen.force"), b -> SaveWatch.force())
                .bounds(width / 2 + 4, y, w, 20).build());
        force.setTooltip(Tooltip.create(Component.translatable("minecrafttweak.save_screen.force.desc")));
        update();
    }

    private static int option(int fallback, boolean retryOption) {
        SaveScreenFeature f = SaveScreenFeature.INSTANCE;
        if (f == null) {
            return fallback;
        }
        try {
            return retryOption ? f.retryDelay.get() : f.forceDelay.get();
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private void update() {
        if (retry == null || force == null) {
            return;
        }
        long now = System.currentTimeMillis();
        long retryAt = Math.max(opened, SaveWatch.lastRetryEnd()) + option(5, true) * 1000L;
        if (SaveWatch.retrying()) {
            retry.active = false;
            retry.setMessage(Component.translatable("minecrafttweak.save_screen.retrying"));
        } else if (now < retryAt) {
            retry.active = false;
            retry.setMessage(Component.translatable("minecrafttweak.save_screen.retry_wait", seconds(retryAt - now)));
        } else {
            retry.active = true;
            retry.setMessage(Component.translatable("minecrafttweak.save_screen.retry"));
        }
        long forceAt = opened + option(15, false) * 1000L;
        long remain = SaveWatch.abortRemaining();
        if (remain >= 0L) {
            force.active = false;
            retry.active = false;
            force.setMessage(Component.translatable("minecrafttweak.save_screen.stopping", seconds(remain)));
        } else if (now < forceAt) {
            force.active = false;
            force.setMessage(Component.translatable("minecrafttweak.save_screen.force_wait", seconds(forceAt - now)));
        } else {
            force.active = true;
            force.setMessage(Component.translatable("minecrafttweak.save_screen.force"));
        }
    }

    private static long seconds(long ms) {
        return (ms + 999) / 1000;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        update();
        super.render(g, mouseX, mouseY, partialTick);
        int titleY = height / 2 - 4;
        g.drawCenteredString(font, title, width / 2, titleY, 0xFFFFFF);
        int lines = 3;
        try {
            lines = SaveScreenFeature.INSTANCE != null ? SaveScreenFeature.INSTANCE.activityLines.get() : 3;
        } catch (RuntimeException ignored) {
        }
        List<SaveWatch.Entry> recent = SaveWatch.recent(lines);
        int y = titleY - 16;
        for (int i = 0; i < recent.size(); i++) {
            SaveWatch.Entry e = recent.get(i);
            String text = font.plainSubstrByWidth(e.text(), width - 20);
            int color = e.error() ? (i == 0 ? 0xFF6060 : 0xC05050) : (i == 0 ? 0xFFFFFF : 0xA0A0A0);
            g.drawCenteredString(font, text, width / 2, y, color);
            y -= 11;
        }
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
