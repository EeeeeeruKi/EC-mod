package com.eeeeeeruki.callai.client;

import com.eeeeeeruki.callai.network.CallAINetwork;
import com.eeeeeeruki.callai.network.GuiActionPacket;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;

/** クライアント側：設定画面を開くキーと、サーバーとのやりとり */
public final class ClientGui {
    public static final KeyMapping OPEN = new KeyMapping("key.callai.open", InputConstants.UNKNOWN.getValue(), "key.categories.callai");

    private ClientGui() {}

    public static void init(IEventBus modBus) {
        modBus.addListener((net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent e) -> net.minecraftforge.client.ClientRegistry.registerKeyBinding(OPEN));
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent e) -> {
            if (e.phase == TickEvent.Phase.END) tick();
        });
    }

    private static void tick() {
        Minecraft mc = Minecraft.getInstance();
        while (OPEN.consumeClick()) {
            if (mc.player == null || mc.screen != null) return;
            if (!serverHasMod()) {
                mc.player.displayClientMessage(new net.minecraft.network.chat.TextComponent("このサーバーには Call AI が入っていないので、設定画面を開けません。"), false);
                return;
            }
            JsonObject o = new JsonObject();
            o.addProperty("open", true);
            sendAction(o.toString());
        }
    }

    private static boolean serverHasMod() {
        var c = Minecraft.getInstance().getConnection();
        try {
            return c != null && CallAINetwork.CHANNEL.isRemotePresent(c.getConnection());
        } catch (Exception e) {
            return true;
        }
    }

    public static void sendAction(String json) {
        CallAINetwork.CHANNEL.sendToServer(new GuiActionPacket(json));
    }

    public static void onData(String json) {
        JsonObject d;
        try {
            d = JsonParser.parseString(json).getAsJsonObject();
        } catch (Exception e) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof CallAIScreen s) {
            s.update(d);
        } else if (d.has("open") && d.get("open").getAsBoolean()) {
            mc.setScreen(new CallAIScreen(d));
        }
    }
}
