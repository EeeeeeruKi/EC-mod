//#file-if RESTART
package com.eeeeeeruki.minecrafttweak.client.restart;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;

/** サーバーの再起動を待って、時間になったら入りなおす画面。 */
public class ReconnectScreen extends Screen {
    private final ServerData server;
    private final long connectAt;
    private boolean connecting;

    public ReconnectScreen(ServerData server, int delaySeconds) {
        super(Component.translatable("minecrafttweak.restart.reconnect_title"));
        this.server = server;
        this.connectAt = System.currentTimeMillis() + delaySeconds * 1000L;
    }

    @Override
    protected void init() {
        int x = width / 2 - 100;
        addRenderableWidget(Button.builder(Component.translatable("minecrafttweak.restart.reconnect_now"), b -> connect())
                .bounds(x, height / 2 + 10, 200, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> {
            RestartClient.cancel();
            minecraft.setScreen(new JoinMultiplayerScreen(new TitleScreen()));
        }).bounds(x, height / 2 + 34, 200, 20).build());
    }

    @Override
    public void tick() {
        if (System.currentTimeMillis() >= connectAt) {
            connect();
        }
    }

    private void connect() {
        if (connecting) {
            return;
        }
        connecting = true;
        RestartClient.tried();
        ConnectScreen.startConnecting(new JoinMultiplayerScreen(new TitleScreen()), minecraft,
                ServerAddress.parseString(server.ip), server, false, null);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int left = (int) Math.max(0, Math.ceil((connectAt - System.currentTimeMillis()) / 1000.0));
        g.drawCenteredString(font, title, width / 2, height / 2 - 40, 0xFFFFFF);
        g.drawCenteredString(font, Component.translatable("minecrafttweak.restart.reconnect_in", left), width / 2, height / 2 - 20, 0xAAAAAA);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }
}
