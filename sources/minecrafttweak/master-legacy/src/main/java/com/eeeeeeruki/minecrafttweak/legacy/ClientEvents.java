package com.eeeeeeruki.minecrafttweak.legacy;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraftforge.client.event.ClientChatEvent;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.fml.client.config.GuiUtils;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * クライアント側の共通のイベント（1.12.2 版）。
 * サーバーへのあいさつと、チャットを送るときに機能が横取りする仕組み（新しい版の ChatScreenMixin の代わり）。
 */
public final class ClientEvents {
    /** チャットを送るときに順に呼ぶ。true を返したら、その機能が送ったのでバニラでは送らない。 */
    private static final List<Predicate<String>> SEND_HOOKS = new ArrayList<>();
    private static final java.lang.reflect.Field BUTTON_LIST =
            Reflect.field(net.minecraft.client.gui.GuiScreen.class, "field_146292_n", "buttonList");
    private static boolean helloSent;
    private static boolean registered;

    private ClientEvents() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        MinecraftForge.EVENT_BUS.register(new Handler());
    }

    public static void onSend(Predicate<String> hook) {
        SEND_HOOKS.add(hook);
    }

    public static final class Handler {
        @SubscribeEvent
        public void onConnect(FMLNetworkEvent.ClientConnectedToServerEvent event) {
            Net.serverHasMod = false;
            helloSent = false;
        }

        @SubscribeEvent
        public void onDisconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
            Net.serverHasMod = false;
            helloSent = false;
        }

        @SubscribeEvent
        public void onJoin(EntityJoinWorldEvent event) {
            if (event.getWorld().isRemote && !helloSent && event.getEntity() == Minecraft.getMinecraft().player) {
                helloSent = true;
                Net.sendToServer(Net.HELLO, buf -> {
                });
            }
        }

        /** バニラの画面に足した LButton を押したとき（バニラの画面は知らないボタンなので、こちらで動かす）。 */
        @SubscribeEvent
        public void onAction(GuiScreenEvent.ActionPerformedEvent.Pre event) {
            if (event.getButton() instanceof LButton && !(event.getGui() instanceof LScreen)) {
                event.getButton().playPressSound(Minecraft.getMinecraft().getSoundHandler());
                ((LButton) event.getButton()).press();
                event.setCanceled(true);
            }
        }

        /** バニラの画面に足した LButton のツールチップ。 */
        @SubscribeEvent
        public void onDraw(GuiScreenEvent.DrawScreenEvent.Post event) {
            if (event.getGui() instanceof LScreen) {
                return;
            }
            @SuppressWarnings("unchecked")
            java.util.List<GuiButton> list = (java.util.List<GuiButton>) Reflect.get(BUTTON_LIST, event.getGui());
            if (list == null) {
                return;
            }
            for (GuiButton b : list) {
                if (b instanceof LButton && ((LButton) b).tooltip != null && ((LButton) b).isHovered(event.getMouseX(), event.getMouseY())) {
                    Minecraft mc = Minecraft.getMinecraft();
                    GuiUtils.drawHoveringText(java.util.Collections.singletonList(((LButton) b).tooltip.getFormatted()),
                            event.getMouseX(), event.getMouseY(), event.getGui().width, event.getGui().height, 200, mc.fontRenderer);
                    return;
                }
            }
        }

        @SubscribeEvent(priority = EventPriority.HIGH)
        public void onChat(ClientChatEvent event) {
            String message = event.getMessage();
            if (message == null || message.isEmpty()) {
                return;
            }
            for (Predicate<String> hook : SEND_HOOKS) {
                if (hook.test(message)) {
                    event.setCanceled(true);
                    return;
                }
            }
        }
    }
}
