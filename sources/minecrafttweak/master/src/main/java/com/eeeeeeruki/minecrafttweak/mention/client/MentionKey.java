//#file-if MENTION
//#if NEOFORGE
package com.eeeeeeruki.minecrafttweak.mention.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

/**
 * 「@」キーで、最初から「@」が入った状態のチャットを開く（「/」でコマンドを開くのと同じ感じ）。
 * 初期値は日本語キーボードの「@」キー（英語配列の「[」の位置）。操作設定で変えられる。
 */
public final class MentionKey {
    public static final KeyMapping OPEN = new KeyMapping("key.minecrafttweak.open_mention",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_BRACKET, "key.categories.minecrafttweak");

    private MentionKey() {}

    public static void init(IEventBus modBus) {
        modBus.addListener(MentionKey::onRegister);
        NeoForge.EVENT_BUS.addListener(MentionKey::onTick);
    }

    private static void onRegister(RegisterKeyMappingsEvent event) {
        event.register(OPEN);
    }

    private static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        while (OPEN.consumeClick()) {
            if (mc.screen == null && mc.player != null && com.eeeeeeruki.minecrafttweak.feature.client.MentionFeature.on()) {
                mc.setScreen(new ChatScreen("@"));
            }
        }
    }
}
//#else
package com.eeeeeeruki.minecrafttweak.mention.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
//#if MC>=11900
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
//#endif
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import org.lwjgl.glfw.GLFW;

/**
 * 「@」キーで、最初から「@」が入った状態のチャットを開く（「/」でコマンドを開くのと同じ感じ）。
 * 初期値は日本語キーボードの「@」キー（英語配列の「[」の位置）。操作設定で変えられる。
 */
public final class MentionKey {
    public static final KeyMapping OPEN = new KeyMapping("key.minecrafttweak.open_mention",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_BRACKET, "key.categories.minecrafttweak");

    private MentionKey() {}

    public static void init(IEventBus modBus) {
        modBus.addListener(MentionKey::onRegister);
        MinecraftForge.EVENT_BUS.addListener(MentionKey::onTick);
    }

//#if MC>=11900
    private static void onRegister(RegisterKeyMappingsEvent event) {
        event.register(OPEN);
    }
//#else
    // 1.19 より前の Forge は、クライアントの準備のときに登録する
    private static void onRegister(net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent event) {
        net.minecraftforge.client.ClientRegistry.registerKeyBinding(OPEN);
    }
//#endif

    private static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        while (OPEN.consumeClick()) {
            if (mc.screen == null && mc.player != null && com.eeeeeeruki.minecrafttweak.feature.client.MentionFeature.on()) {
                mc.setScreen(new ChatScreen("@"));
            }
        }
    }
}
//#endif
