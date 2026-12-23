package com.example.recipecraft.client;

import com.example.recipecraft.network.ResultPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

public final class ClientPacketHandler {
    private ClientPacketHandler() {
    }

    public static void handle(ResultPacket packet) {
        RecipeEditorScreen.track(packet);
        Screen screen = Minecraft.getInstance().screen;
        if (packet.action().name().startsWith("BACKUP_")) {
            if (screen instanceof BackupScreen backup) {
                backup.onResult(packet); // バックアップ画面を閉じたあとに届いた分は捨てる
            }
        } else if (screen instanceof RecipeEditorScreen editor) {
            editor.onResult(packet);
        }
    }
}
