//#file-if not LEGACY
package com.eeeeeeruki.minecrafttweak.client.feature;

import com.eeeeeeruki.minecrafttweak.client.FeatureDetailScreen;
import com.eeeeeeruki.minecrafttweak.client.QuickChatScreen;
import com.eeeeeeruki.minecrafttweak.client.QuickChatWheelScreen;
import com.eeeeeeruki.minecrafttweak.feature.client.QuickChatFeature;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
//#if NEO21
import net.neoforged.neoforge.common.NeoForge;
//#elif FORGELIKE
import net.minecraftforge.common.MinecraftForge;
//#else
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
//#endif

/** クイックチャットを開くキー（登録は InventoryPeek と一緒にする）。 */
public final class QuickChat {
    public static final KeyMapping KEY = new KeyMapping("key.minecrafttweak.quick_chat",
//#if MC>=260300
            InputConstants.Type.KEYBOARD, InputConstants.KEY_Y, KeyMapping.Category.MISC);
//#elif MC>=12109
            InputConstants.Type.KEYSYM, 89, KeyMapping.Category.MISC);
//#else
            InputConstants.Type.KEYSYM, 89, "key.categories.minecrafttweak");
//#endif

    private static boolean wasHeld;

    private QuickChat() {
    }

    public static void register() {
        // twEEk の詳細設定からも、編集画面を開ける
        FeatureDetailScreen.EXTRA.put("quick_chat", QuickChatScreen::new);
//#if NEO21
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.ClientTickEvent.Post e) -> onTick());
//#elif FORGELIKE
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.TickEvent.ClientTickEvent e) -> {
            if (e.phase == net.minecraftforge.event.TickEvent.Phase.END) onTick();
        });
//#else
        ClientTickEvents.END_CLIENT_TICK.register(mc -> onTick());
//#endif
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
