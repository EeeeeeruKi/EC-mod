//#file-if RESTART
package com.eeeeeeruki.minecrafttweak.client.restart;

import com.eeeeeeruki.minecrafttweak.feature.world.RestartNoticeFeature;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * 再起動の予告を受け取って知らせる（チャット・トースト・読み上げ）。
 * 「いまから再起動」を受け取ったあとに切れたら、切断の画面の代わりに再接続の画面を出す。
 */
public final class RestartClient {
    private static final SystemToast.SystemToastId TOAST = new SystemToast.SystemToastId(8000L);
    private static ServerData target;
    private static long deadline;
    private static int tries;

    private RestartClient() {
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(RestartClient::onScreen);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingIn e) -> target = null);
    }

    public static void onNotice(int seconds) {
        if (!RestartNoticeFeature.on()) {
            return;
        }
        RestartNoticeFeature f = RestartNoticeFeature.INSTANCE;
        Minecraft mc = Minecraft.getInstance();
        if (seconds == 0) {
            ServerData server = mc.getCurrentServer();
            if (RestartNoticeFeature.get(f.autoReconnect, true) && server != null && !server.isLan()) {
                target = server;
                deadline = System.currentTimeMillis() + RestartNoticeFeature.get(f.reconnectTimeout, 600) * 1000L;
                tries = 0;
            }
            return;
        }
        String text = seconds < 0 ? I18n.get("minecrafttweak.restart.cancelled")
                : I18n.get("minecrafttweak.restart.warn", time(seconds));
        if (RestartNoticeFeature.get(f.showChat, true)) {
            mc.gui.getChat().addMessage(Component.literal(text).withStyle(ChatFormatting.YELLOW));
        }
        if (RestartNoticeFeature.get(f.showToast, true)) {
            SystemToast.addOrUpdate(mc.getToasts(), TOAST, Component.translatable("minecrafttweak.restart.title"), Component.literal(text));
        }
        if (RestartNoticeFeature.get(f.readAloud, true)) {
//#if VOICE
            com.eeeeeeruki.minecrafttweak.client.voice.VoiceReader.announce(text);
//#endif
        }
    }

    static String time(int seconds) {
        int m = seconds / 60;
        int s = seconds % 60;
        if (m > 0 && s > 0) {
            return I18n.get("minecrafttweak.restart.min_sec", m, s);
        }
        return m > 0 ? I18n.get("minecrafttweak.restart.min", m) : I18n.get("minecrafttweak.restart.sec", s);
    }

    private static boolean pending() {
        return target != null && System.currentTimeMillis() < deadline;
    }

    private static void onScreen(ScreenEvent.Opening event) {
        // つないでいる途中で「キャンセル」を押すなどしてメニューに戻ったら、入りなおすのをやめる
        // （残したままだと、別のサーバーで切れたときに前のサーバーへ入りなおそうとする）
        if (event.getNewScreen() instanceof net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen
                || event.getNewScreen() instanceof net.minecraft.client.gui.screens.TitleScreen) {
            target = null;
        }
        if (event.getNewScreen() instanceof DisconnectedScreen && pending()) {
            int delay = tries == 0 ? RestartNoticeFeature.get(RestartNoticeFeature.INSTANCE.reconnectDelay, 20) : 10;
            event.setNewScreen(new ReconnectScreen(target, delay));
        }
    }

    static void tried() {
        tries++;
    }

    static void cancel() {
        target = null;
    }
}
