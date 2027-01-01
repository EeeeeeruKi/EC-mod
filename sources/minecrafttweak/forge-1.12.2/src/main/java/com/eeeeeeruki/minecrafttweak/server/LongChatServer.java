package com.eeeeeeruki.minecrafttweak.server;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.compat.Texts;
import com.eeeeeeruki.minecrafttweak.feature.client.LongChatFeature;
import com.eeeeeeruki.minecrafttweak.feature.client.SectionCodesFeature;
import com.eeeeeeruki.minecrafttweak.legacy.Component;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.text.TextFormatting;
import net.minecraftforge.common.ForgeHooks;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 長いチャット・コマンドのサーバー側（1.12.2 版）。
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

    public static void onMessage(EntityPlayerMP player, boolean command, String text) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        // 「§」の入った文は、長いチャットがオフでも256文字までなら受け取る（セクションの有効化）
        boolean longChat = LongChatFeature.INSTANCE != null && LongChatFeature.INSTANCE.isEnabled();
        boolean section = SectionCodesFeature.on() && SectionCodesFeature.has(text);
        int max = longChat ? maxLength() : 256;
        if (!longChat && !section) {
            Texts.sendSystem(player, Component.translatable("minecrafttweak.longer_chat.server_off").withStyle(TextFormatting.RED));
            return;
        }
        if (text.length() > max) {
            Texts.sendSystem(player, Component.translatable("minecrafttweak.longer_chat.too_long", max).withStyle(TextFormatting.RED));
            return;
        }
        long now = System.currentTimeMillis();
        Long last = LAST.get(player.getUniqueID());
        if (last != null && now - last < 500) {
            Texts.sendSystem(player, Component.translatable("minecrafttweak.longer_chat.wait").withStyle(TextFormatting.RED));
            return;
        }
        LAST.put(player.getUniqueID(), now);
        if (command) {
            String cmd = text.startsWith("/") ? text.substring(1) : text;
            if (!SectionCodesFeature.on()) {
                cmd = SectionCodesFeature.strip(cmd);
            }
            MinecraftTweak.LOGGER.info("minEcraft twEEk: {} issued a long command ({} characters)", player.getName(), cmd.length());
            server.getCommandManager().executeCommand(player, cmd);
            return;
        }
        String clean = clean(text);
        if (clean.isEmpty()) {
            return;
        }
        // ふつうのチャットと同じイベントを通す（ミュートなどで止められたら流さない。ダイスボットもここから届く）
        Component line = Component.translatable("chat.type.text", Component.of(player.getDisplayName()),
                Component.of(ForgeHooks.newChatWithLinks(clean)));
        net.minecraft.util.text.ITextComponent message = ForgeHooks.onServerChatEvent(player.connection, clean, line.toVanilla());
        if (message == null) {
            return;
        }
        server.getPlayerList().sendMessage(message, false);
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
        return sb.toString().trim();
    }

    public static void onLogout(UUID uuid) {
        LAST.remove(uuid);
    }
}
