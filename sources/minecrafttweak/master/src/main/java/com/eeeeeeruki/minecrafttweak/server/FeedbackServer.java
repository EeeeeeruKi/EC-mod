package com.eeeeeeruki.minecrafttweak.server;

import com.eeeeeeruki.minecrafttweak.core.Feedback;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 意見箱（サーバー側）: プレイヤーから届いたバグ報告・意見を config/minecrafttweak/feedback/inbox/ に残し、
 * オンラインのOPにチャットで知らせる。1人60秒に1回まで。
 */
public final class FeedbackServer {
    private static final Map<UUID, Long> LAST = new HashMap<>();

    private FeedbackServer() {
    }

    public static void onUpload(ServerPlayer player, int total, byte[] data) {
        long now = System.currentTimeMillis();
        Long last = LAST.get(player.getUUID());
        if (total != 1 || (last != null && now - last < Feedback.COOLDOWN_MS)) {
            return;
        }
        Feedback.Entry e = Feedback.receive(data, player.getName().getString());
        if (e == null) {
            return;
        }
        LAST.put(player.getUUID(), now);
        if (LAST.size() > 256) {
            LAST.clear(); // メモリの方針: ずっとためこまない
        }
        player.sendSystemMessage(Component.translatableWithFallback("minecrafttweak.feedback.server_received",
                "意見箱に届きました。ありがとうございます！").withStyle(ChatFormatting.GREEN));
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        String kindKey = "minecrafttweak.feedback.kind." + e.kind;
        Component note = Component.translatableWithFallback("minecrafttweak.feedback.op_notice", "[意見箱] %s から%s: %s",
                e.from, Component.translatableWithFallback(kindKey, "bug".equals(e.kind) ? "バグ報告" : "意見"), e.subject)
                .withStyle(ChatFormatting.GOLD);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p != player && isOp(p)) {
                p.sendSystemMessage(note);
            }
        }
        com.eeeeeeruki.minecrafttweak.MinecraftTweak.LOGGER.info("{}", note.getString()); // サーバーのログにも残す
    }

    private static boolean isOp(ServerPlayer p) {
//#if MC>=260400
        return p.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER);
//#elif MC>=12111
        return net.minecraft.commands.Commands.LEVEL_GAMEMASTERS.check(p.permissions());
//#else
        return p.hasPermissions(2);
//#endif
    }
}
