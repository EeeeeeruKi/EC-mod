package com.eeeeeeruki.callai.client;

import com.eeeeeeruki.callai.network.GuiActionPacket;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

/** クライアント側：設定画面を開くキーと、サーバーとのやりとり */
public final class ClientGui {
    public static final KeyMapping OPEN = new KeyMapping("key.callai.open", InputConstants.UNKNOWN.getValue(), "key.categories.callai");

    private ClientGui() {}

    public static void init(IEventBus modBus) {
        modBus.addListener((RegisterKeyMappingsEvent e) -> e.register(OPEN));
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> tick());
    }

    private static void tick() {
        Minecraft mc = Minecraft.getInstance();
        while (OPEN.consumeClick()) {
            if (mc.player == null || mc.screen != null) return;
            if (!serverHasMod()) {
                mc.player.displayClientMessage(Component.literal("このサーバーには Call AI が入っていないので、設定画面を開けません。"), false);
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
            return c != null && c.hasChannel(GuiActionPacket.TYPE);
        } catch (Throwable e) {
            return true;
        }
    }

    public static void sendAction(String json) {
        PacketDistributor.sendToServer(new GuiActionPacket(json));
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
