package com.eeeeeeruki.minecrafttweak.server;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.feature.client.LongChatFeature;
import com.eeeeeeruki.minecrafttweak.feature.client.SectionCodesFeature;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 長いチャット・コマンドのサーバー側。
 * チャットは「<名前> 文」の形で全員に流し、コマンドはそのプレイヤーが打ったのと同じように実行する（権限もそのまま）。
 */
public final class LongChatServer {
    private static final Map<UUID, Long> LAST = new HashMap<>();

    private LongChatServer() {
    }

    public static int maxLength() {
        try {
            return LongChatFeature.INSTANCE.maxLength.get();
        } catch (Exception e) {
            return 2048;
        }
    }

    public static void onMessage(ServerPlayer player, boolean command, String text) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        // 「§」の入った文は、長いチャットがオフでも256文字までなら受け取る（セクションの有効化）
        boolean longChat = LongChatFeature.INSTANCE != null && LongChatFeature.INSTANCE.isEnabled();
        boolean section = SectionCodesFeature.on() && SectionCodesFeature.has(text);
        int max = longChat ? maxLength() : 256;
        if (!longChat && !section) {
            com.eeeeeeruki.minecrafttweak.compat.Texts.sendSystem(player, new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.longer_chat.server_off").withStyle(ChatFormatting.RED));
            return;
        }
        if (text.length() > max) {
            com.eeeeeeruki.minecrafttweak.compat.Texts.sendSystem(player, new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.longer_chat.too_long", max).withStyle(ChatFormatting.RED));
            return;
        }
        long now = System.currentTimeMillis();
        Long last = LAST.get(player.getUUID());
        if (last != null && now - last < 500) {
            com.eeeeeeruki.minecrafttweak.compat.Texts.sendSystem(player, new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.longer_chat.wait").withStyle(ChatFormatting.RED));
            return;
        }
        LAST.put(player.getUUID(), now);
        if (command) {
            String cmd = text.startsWith("/") ? text.substring(1) : text;
            if (!SectionCodesFeature.on()) {
                cmd = SectionCodesFeature.strip(cmd);
            }
            MinecraftTweak.LOGGER.info("minEcraft twEEk: {} issued a long command ({} characters)", player.getName().getString(), cmd.length());
            server.getCommands().performCommand(player.createCommandSourceStack(), cmd);
            return;
        }
        String clean = clean(text);
        if (clean.isBlank()) {
            return;
        }
        Component message = ChatPipe.line(player, clean, null);
        if (message == null) {
            return; // ミュートなどで止められた
        }
        server.getPlayerList().broadcastMessage(message, net.minecraft.network.chat.ChatType.SYSTEM, net.minecraft.Util.NIL_UUID);
        DiceBot.onChat(player, clean); // Forge・NeoForge では、チャットのイベントから届く
    }

    /** バニラのチャットで使えない文字（制御文字と、セクションの有効化がオフなら「§」）を取る。 */
    private static String clean(String text) {
        boolean section = SectionCodesFeature.on();
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= ' ' && c != 127 && (c != '§' || section)) {
                sb.append(c);
            }
        }
        return sb.toString().strip();
    }

    public static void onLogout(UUID uuid) {
        LAST.remove(uuid);
    }
}
