package com.eeeeeeruki.minecrafttweak.client.feature;

import com.eeeeeeruki.minecrafttweak.client.QuickChatScreen;
import com.eeeeeeruki.minecrafttweak.feature.client.QuickChatFeature;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.Display;

/** クイックチャットを開くキー（1.12.2 版）。 */
public final class QuickChat {
    public static final KeyBinding KEY = new KeyBinding("key.minecrafttweak.quick_chat", Keyboard.KEY_Y, "key.categories.minecrafttweak");
    private static boolean registered;
    private static boolean wasHeld;

    private QuickChat() {
    }

    public static void register() {
        if (!registered) {
            registered = true;
            ClientRegistry.registerKeyBinding(KEY);
            MinecraftForge.EVENT_BUS.register(new Handler());
        }
    }

    public static final class Handler {
        @SubscribeEvent
        public void onTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) {
                return;
            }
            Minecraft mc = Minecraft.getMinecraft();
            boolean held = mc.player != null && HeldKeys.held(KEY);
            boolean pressed = held && !wasHeld;
            wasHeld = held;
            if (pressed && mc.currentScreen == null && Display.isActive() && QuickChatFeature.on()) {
                mc.displayGuiScreen(new QuickChatScreen());
            }
        }
    }
}
