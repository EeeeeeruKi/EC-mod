//#file-if not LEGACY
package com.eeeeeeruki.minecrafttweak.server;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureOption;
import com.eeeeeeruki.minecrafttweak.core.Features;
import com.eeeeeeruki.minecrafttweak.core.HostSettings;
import com.eeeeeeruki.minecrafttweak.core.TextSettings;
import com.eeeeeeruki.minecrafttweak.network.ChatImageNetwork;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.nio.charset.StandardCharsets;

/**
 * OP（レベル3以上）が、設定画面からサーバーの twEEk の設定を変える（サーバー側）。
 * 届くのは {"f": 機能の id, "on": true/false} か {"f": 機能の id, "o": 設定の id, "v": 値}。
 * 変えたら、このMODが入っている全員にホストの設定を送りなおす。
 */
public final class HostEditServer {
    private HostEditServer() {
    }

    /** 設定を変えてよいのは OP レベル3以上。 */
    public static final int LEVEL = 3;

    private static boolean allowed(ServerPlayer p) {
//#if MC>=260400
        return p.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_ADMIN);
//#elif MC>=12111
        return net.minecraft.commands.Commands.LEVEL_ADMINS.check(p.permissions());
//#else
        return p.hasPermissions(LEVEL);
//#endif
    }

    private static boolean owner(ServerPlayer p) {
//#if MC>=260400
        return p.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_OWNER);
//#elif MC>=12111
        return net.minecraft.commands.Commands.LEVEL_OWNERS.check(p.permissions());
//#else
        return p.hasPermissions(4);
//#endif
    }

    private static String nameOf(ServerPlayer p) {
//#if MC>=12109
        return p.getGameProfile().name();
//#else
        return p.getGameProfile().getName();
//#endif
    }

    private static Feature find(String id) {
        for (Feature f : Features.all()) {
            if (!f.available()) {
                continue;
            }
            if (id.equals(f.id()) ? f.hostControlled() : f.hasServerRule() && id.equals(f.id() + HostSettings.LIMIT)) {
                return f;
            }
        }
        return null;
    }

    /** プレイヤーから「サーバーの設定を変えて」が届いた（サーバーのメインスレッド）。 */
    public static void onUpload(ServerPlayer player, byte[] data) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        if (!allowed(player)) {
            player.sendSystemMessage(Component.translatable("minecrafttweak.host_edit.no_permission").withStyle(ChatFormatting.RED));
            return;
        }
        JsonObject in;
        try {
            in = JsonParser.parseString(new String(data, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (RuntimeException e) {
            return;
        }
        String id = in.has("f") ? in.get("f").getAsString() : "";
        Feature feature = find(id);
        if (feature == null) {
            player.sendSystemMessage(Component.translatable("minecrafttweak.host_edit.unknown", id).withStyle(ChatFormatting.RED));
            resend(server, player);
            return;
        }
        if (feature.editLevel() >= 4 && !owner(player)) {
            player.sendSystemMessage(Component.translatable("minecrafttweak.host_edit.owner_only").withStyle(ChatFormatting.RED));
            resend(server, player);
            return;
        }
        boolean limit = id.endsWith(HostSettings.LIMIT); // 「サーバーが許可するか・上限」の側
        Component name = Component.translatable(limit ? feature.banNameKey() : feature.nameKey());
        Component shown;
        String what;
        if (in.has("o")) {
            String optionId = in.get("o").getAsString();
            FeatureOption option = null;
            for (FeatureOption o : limit ? feature.limits() : feature.options()) {
                if (o.id().equals(optionId) && !o.local() && !o.secret()) {
                    option = o;
                }
            }
            if (option == null || !in.has("v")) {
                player.sendSystemMessage(Component.translatable("minecrafttweak.host_edit.unknown", id + "." + optionId).withStyle(ChatFormatting.RED));
                resend(server, player);
                return;
            }
            String raw = in.get("v").getAsString();
            if (raw.length() > (option.type() == FeatureOption.Type.STRING ? 256 : 64)) {
                return;
            }
            Component error = option.type() == FeatureOption.Type.STRING ? option.applyEdit(raw) : option.apply(raw);
            if (error != null) {
                player.sendSystemMessage(Component.translatable("minecrafttweak.host_edit.error", error).withStyle(ChatFormatting.RED));
                resend(server, player);
                return;
            }
            name = option.name();
            shown = option.displayValue();
            what = feature.id() + "." + option.id() + " = " + (option.type() == FeatureOption.Type.STRING ? option.editText() : option.textValue());
        } else if (in.has("on")) {
            boolean on = in.get("on").getAsBoolean();
            if (limit) {
                feature.setServerBan(!on);
                shown = TextSettings.allowed(on);
            } else {
                feature.setEnabled(on);
                shown = TextSettings.onOff(on);
            }
            what = id + " = " + on;
        } else {
            return;
        }
        MinecraftTweak.LOGGER.info("[twEEk] {} changed a server setting: {}", nameOf(player), what);
        player.sendSystemMessage(Component.translatable("minecrafttweak.host_edit.done", name, shown).withStyle(ChatFormatting.GREEN));
        byte[] bytes = HostSettings.build();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p == player || DiceThrow.isModded(server, p)) {
                ChatImageNetwork.sendData(p, HostSettings.REQUEST_ID, 0, 1, bytes);
            }
        }
    }

    /** うまくいかなかったとき、画面の値を元に戻すために今の設定を送る。 */
    private static void resend(MinecraftServer server, ServerPlayer player) {
        ChatImageNetwork.sendData(player, HostSettings.REQUEST_ID, 0, 1, HostSettings.build());
    }
}
