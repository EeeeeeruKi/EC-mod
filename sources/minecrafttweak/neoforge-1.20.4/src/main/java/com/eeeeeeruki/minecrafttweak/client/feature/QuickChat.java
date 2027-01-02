package com.eeeeeeruki.minecrafttweak.client.feature;

import com.eeeeeeruki.minecrafttweak.client.FeatureDetailScreen;
import com.eeeeeeruki.minecrafttweak.client.QuickChatScreen;
import com.eeeeeeruki.minecrafttweak.client.QuickChatWheelScreen;
import com.eeeeeeruki.minecrafttweak.feature.client.QuickChatFeature;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.common.NeoForge;

/** クイックチャットを開くキー（登録は InventoryPeek と一緒にする）。 */
public final class QuickChat {
    public static final KeyMapping KEY = new KeyMapping("key.minecrafttweak.quick_chat",
            InputConstants.Type.KEYSYM, 89, "key.categories.minecrafttweak");

    private static boolean wasHeld;

    private QuickChat() {
    }

    public static void register() {
        // twEEk の詳細設定からも、編集画面を開ける
        FeatureDetailScreen.EXTRA.put("quick_chat", QuickChatScreen::new);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.TickEvent.ClientTickEvent e) -> {
            if (e.phase == net.neoforged.neoforge.event.TickEvent.Phase.END) onTick();
        });
    }

    private static void onTick() {
        Minecraft mc = Minecraft.getInstance();
        boolean held = mc.player != null && HeldKeys.held(KEY);
        boolean pressed = held && !wasHeld;
        wasHeld = held;
        if (pressed && mc.screen == null && mc.isWindowActive() && QuickChatFeature.on()) {
            mc.setScreen(new QuickChatWheelScreen());
        }
    }
}
